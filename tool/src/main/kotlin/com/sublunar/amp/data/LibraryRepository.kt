package com.sublunar.amp.data

import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.transformLatest
import com.sublunar.amp.data.db.AlbumEntity
import com.sublunar.amp.log.logRef
import com.sublunar.amp.data.db.ArtistImageEntity
import com.sublunar.amp.data.db.DownloadFile
import com.sublunar.amp.data.db.LibraryDao
import com.sublunar.amp.data.db.LikedArtistEntity
import com.sublunar.amp.data.db.MAX_BOUND_IDS
import com.sublunar.amp.data.db.TopSongEntity
import com.sublunar.amp.data.db.toAlbum
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.source.PhoneFavorites
import com.sublunar.amp.source.PhoneLibrary
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One read of the chosen library's songs and what the badges and the playlist
 * narrowing work out from it, each on first use and then kept for as long as
 * this is the library. Held in [LibraryRepository.indexed], so it lets go of
 * its songs when the next read replaces it.
 */
internal class Indexed(val tracks: List<Track>) {
    /** How many tracks each album has. */
    val albumSizes: Map<String, Int> by lazy { tracks.mapNotNull { it.albumId }.groupingBy { it }.eachCount() }

    /** How many tracks each album artist has. */
    val artistSizes: Map<String, Int> by lazy { tracks.flatMap { it.albumArtistNames() }.groupingBy { it }.eachCount() }

    /** How many tracks credit each song artist. */
    val songArtistSizes: Map<String, Int> by lazy { tracks.flatMap { it.songArtistNames() }.groupingBy { it }.eachCount() }

    val byId: Map<String, Track> by lazy { tracks.associateBy { it.id } }

    val ids: Set<String> by lazy { tracks.mapTo(HashSet()) { it.id } }
}

data class SearchResults(
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val tracks: List<Track> = emptyList(),
) {
    val isEmpty: Boolean get() = artists.isEmpty() && albums.isEmpty() && tracks.isEmpty()
}

/**
 * The library as the screens read it: lists observed from the active source's
 * Room cache (instant on launch, kept fresh by [LibrarySync]), reads of albums,
 * artists and radio, likes and ratings, and search. Playlists are
 * [LibraryPlaylists]'.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class LibraryRepository(
    /**
     * The active source's DAO. A flow because switching sources switches the
     * whole database: the observed lists re-subscribe, and everything derived
     * from them follows.
     */
    private val daos: StateFlow<LibraryDao?>,
    private val serverClient: StateFlow<MusicServer?>,
    /** The one library chosen, for the server calls that narrow to one — see LibrarySync's. */
    private val libraryId: Flow<String?>,
    /** The libraries chosen, or null for all — what the lists show. */
    libraries: Flow<Set<String>?>,
    /** True when only downloaded media can be had from the server's library — see App.offlineOnly. */
    offlineOnly: Flow<Boolean>,
    /** True when the lists show only downloaded media — see App.listsNarrowed. */
    listsNarrowed: Flow<Boolean> = offlineOnly,
    /** Whether the server may be spoken to at all — see App.metadataAllowed. */
    private val metadataAllowed: () -> Boolean,
    /** Where likes and ratings go when the server can't be told about them. */
    private val pending: PendingActions,
    /** Puts a line in front of the user — a write the server refused, after its screen has gone. See App.tell. */
    private val tell: (String) -> Unit,
    /** For the handful of things cached in preferences rather than in a table. */
    private val settings: AppSettings,
    private val scope: CoroutineScope,
    /** What the sync has written, and to which database — see [observing]. */
    private val sync: LibrarySync,
) {
    /** The database in use right now, for the imperative half of this class. */
    private val dao: LibraryDao get() = daos.value ?: error("Library database not ready")

    /**
     * [daos] as a flow of tables, for the observed half.
     *
     * Every list empties the moment the database changes, before the new one has
     * answered. Otherwise everything downstream serves the *previous* source's
     * rows for the seconds Room takes, and whatever acts on them meanwhile (a
     * download top-up, a cover fetch) sends one server's ids to another. The cost
     * is a blink of empty lists on a source switch, which is the truth.
     *
     * Each list is also read afresh whenever [rereads] moves — see
     * LibrarySync.reread — without blanking: same source, so an empty list would
     * only flicker.
     *
     * A [paced] list is read at most once every [SYNC_REREAD_MS] while its own
     * source syncs — see [pacedWhileSyncing].
     */
    private fun <T> observing(
        empty: T,
        rereads: StateFlow<Int> = sync.reread,
        paced: Boolean = false,
        select: (LibraryDao) -> Flow<T>,
    ): Flow<T> =
        daos.flatMapLatest { current ->
            current?.let { dao ->
                rereads.flatMapLatest { n ->
                    if (paced) select(dao).pacedWhileSyncing(dao) { rereads.value != n } else select(dao)
                }.onStart { emit(empty) }
            } ?: emptyFlow()
        }

    /** Moved by every like and rating made here — see [pacedWhileSyncing]. */
    private val localWrites = MutableStateFlow(0)

    private fun wroteHere() = localWrites.update { it + 1 }

    /**
     * Each read handed on at once; the next one, while [dao]'s sync runs, not
     * before [SYNC_REREAD_MS], the sync's end, or a like or rating made here.
     *
     * Room re-reads the whole table after every write, and a first sync writes
     * forty albums at a time: on a large library, a whole read (with artists, tag
     * lists and sorts behind it) every half second runs the heap out. Room's flow
     * keeps only the latest change while its reader is busy, so holding the
     * reader here after each list is what bounds the reads.
     *
     * Edits made here end the wait too: held back, a like reopened still read
     * "Like", and a second tap liked it twice rather than taking it back.
     *
     * The sync's end both ends the wait and asks for its re-read, in no set
     * order; a wait ended first would read what the re-read reads anyway. So once
     * [superseded], it waits to be cancelled instead.
     */
    private fun <T> Flow<T>.pacedWhileSyncing(dao: LibraryDao, superseded: () -> Boolean): Flow<T> = flow {
        // Taken before each read, so an edit landing while one runs still ends the wait after it.
        var writes = localWrites.value
        collect { rows ->
            emit(rows)
            if (sync.syncingDao.value === dao) {
                withTimeoutOrNull(SYNC_REREAD_MS) {
                    combine(sync.syncingDao, localWrites) { syncing, n -> syncing !== dao || n != writes }.first { it }
                }
                if (superseded()) awaitCancellation()
            }
            writes = localWrites.value
        }
    }

    /**
     * The downloads table, read once for everything derived from it. Room re-runs
     * *every* observer of a table after every write to it, so one observer here
     * beats one query per derivation; it carries fileName and format for the
     * player, a few bytes a row against a whole extra scan. Lyrics stay out —
     * see [LibraryDao.observeDownloads].
     */
    val downloadFiles: StateFlow<List<DownloadFile>> =
        observing(emptyList()) { dao -> dao.observeDownloads().onEach { downloadsLoaded.value = true } }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * Whether [downloadFiles] has heard from the database yet: its empty seed and
     * "no downloads" are the same value, so this is set by the table's own answer,
     * never by the seed [observing] puts first. Playback must wait for this before it
     * chooses between a file and a stream, or it streams tracks that are on the
     * disk — see PlaybackController.
     */
    val downloadsLoaded: MutableStateFlow<Boolean> = MutableStateFlow(false)

    /** Track ids with a completed download. */
    val downloadedTrackIds: StateFlow<Set<String>> =
        downloadFiles.map { rows -> rows.mapTo(HashSet()) { it.trackId } }
            .stateIn(scope, SharingStarted.Eagerly, emptySet())

    internal val offline: StateFlow<Boolean> =
        offlineOnly.stateIn(scope, SharingStarted.Eagerly, false)

    /** The lists narrowed to downloads — see App.listsNarrowed. */
    internal val narrowed: StateFlow<Boolean> =
        listsNarrowed.stateIn(scope, SharingStarted.Eagerly, false)

    init {
        // Sweep every library as it is opened, not only when a sync succeeds: a
        // sync prunes only when the server answers, so a library behind an
        // expired login would keep another server's songs for good. A track whose
        // album isn't in the same database is always debris — nothing writes one
        // on purpose (a sync writes an album before its tracks).
        scope.launch {
            daos.filterNotNull().collect { d ->
                val orphans = runCatching { d.orphanedTrackCount() }.noteOom("orphan count").getOrDefault(0)
                if (orphans > 0) {
                    Log.w("AmpSync", "dropping $orphans orphaned track(s) on open")
                    runCatching { d.deleteOrphanedTracks() }.noteOom("orphan sweep")
                }
            }
        }
    }

    /**
     * The last whole read of the tracks table, and the database it came from:
     * what the next read of the same database reuses unchanged songs from. Only
     * ever the browsed database's — [cachedTracks] drops it when the lists change
     * over, so the source left behind isn't kept alive for its objects.
     */
    @Volatile private var lastTracksRead: Pair<LibraryDao, TrackGeneration>? = null

    /**
     * The songs the lists hold right now, if they were read from [dao]; none
     * otherwise. For a page reading several sources' databases (App.downloadsBySource)
     * that wants the browsed one's as the objects already in memory.
     */
    fun loadedTracks(dao: LibraryDao): List<Track> =
        lastTracksRead?.takeIf { it.first === dao }?.second?.tracks.orEmpty()

    /**
     * Every cached track, whichever library it belongs to: the one read of the
     * table, which [fullTracks] narrows by a filter rather than a second scan. A
     * playlist can list songs beyond the chosen library.
     *
     * Room says when to read: it re-counts the table after every write and hands
     * each count on, changed or not, so a count arriving is the signal and its
     * value only sizes the read. [readTracks] keeps the songs that didn't change.
     */
    val cachedTracks: StateFlow<List<Track>> =
        observing(emptyList(), sync.rereadTracks, paced = true) { dao ->
            if (lastTracksRead?.first !== dao) lastTracksRead = null
            dao.observeTrackCount().map { count -> readTracks(dao, count) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The tracks table as [dao] holds it now, in storage order, reusing unchanged songs — see [TrackRead]. */
    private suspend fun readTracks(dao: LibraryDao, count: Int): List<Track> {
        val previous = lastTracksRead?.takeIf { it.first === dao }?.second ?: TrackGeneration.EMPTY
        val read = TrackRead(previous, count)
        dao.readTracks(TRACK_PAGE) { page -> page.forEach { read.add(it.rowId, it.track) } }
        val next = read.finish()
        // Only while still the browsed database's: a read finishing just after a
        // switch would otherwise hold the source left behind until the next read.
        if (daos.value === dao) lastTracksRead = dao to next
        return next.tracks
    }

    /** Which of the server's libraries are chosen, or null for all of them. */
    internal val selectedLibrary: StateFlow<Set<String>?> =
        libraries.stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * The libraries the user hid, which are hidden everywhere — All Libraries,
     * search, the tabs, playlists — and not fetched by a sync. Their rows stay
     * cached, so showing one again is instant. See MusicSource.hiddenLibraryIds.
     */
    internal val hiddenLibraries: StateFlow<Set<String>> =
        settings.activeSource
            .map { it?.hiddenLibraries.orEmpty() }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** The album table as stored, library tags and all. */
    internal val albumRows: StateFlow<List<AlbumEntity>> =
        observing(emptyList(), paced = true) { it.observeAlbums() }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * The chosen library's albums, filtered out of the cache rather than fetched:
     * every library the source has stays cached, so switching works with no
     * server at all.
     *
     * A row with no library recorded shows under every one: there is nothing to
     * file it under, and hiding it would lose albums that are right there.
     */
    private val allAlbums: StateFlow<List<Album>> =
        combine(albumRows, selectedLibrary, hiddenLibraries) { rows, library, hidden ->
            val view = LibraryView(library, hidden)
            rows.asSequence()
                // Tracks, artists, search and the liked filters all narrow from
                // here, so this one line hides a library everywhere they look.
                .filter { view.showsAlbum(it.libraryId) }
                .map { it.toAlbum() }
                .toList()
                .also { shown -> logView(view, shown.size, rows.size) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The last view logged — see [logView]. */
    @Volatile private var loggedView: LibraryView? = null

    /** Once per change of chosen libraries, how much of the library they show: the evidence for a library test. */
    private fun logView(view: LibraryView, shown: Int, of: Int) {
        if (view == loggedView || of == 0) return
        loggedView = view
        Log.i(
            "AmpSync",
            "library view: ${view.selected?.let { "${it.size} libraries" } ?: "all libraries"} show $shown of $of albums",
        )
    }

    /**
     * And its songs: a track belongs to whichever library its album does, so one
     * column is kept in step, not two. A track with no album at all is kept.
     *
     * Ignores the offline narrowing. The download top-up's trigger keys on this,
     * never on [tracks], which offline narrows to what is downloaded and so moves
     * on the wrong changes — see App.boot.
     */
    val fullTracks: StateFlow<List<Track>> =
        combine(cachedTracks, allAlbums) { rows, albums ->
            val visible = albums.mapTo(HashSet()) { it.id }
            rows.filter { it.albumId == null || it.albumId in visible }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * The library as the UI should see it: with no link, or off Wi-Fi in Wi-Fi
     * Only, narrowed to what's downloaded ([narrowed]),
     * so browsing, search and queue-building all follow without each screen checking.
     */
    val tracks: StateFlow<List<Track>> =
        combine(fullTracks, downloadedTrackIds, narrowed) { list, downloaded, narrowedNow ->
            if (narrowedNow) list.filter { it.id in downloaded } else list
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val albums: StateFlow<List<Album>> =
        combine(allAlbums, tracks, narrowed) { list, visible, narrowedNow ->
            if (!narrowedNow) {
                list
            } else {
                val ids = visible.mapNotNull { it.albumId }.toSet()
                list.filter { it.id in ids }
            }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * [fullTracks] with what is worked out from it, each part on first use — see
     * [Indexed]. Built again only when the library changes, so a completed
     * download costs the downloads, not a pass over the library.
     */
    internal val indexed: StateFlow<Indexed> =
        fullTracks.map(::Indexed).stateIn(scope, SharingStarted.Eagerly, Indexed(emptyList()))

    /**
     * Albums whose every cached track is downloaded — drives the download badge.
     * Counts downloaded rows per album against the album's size, so a download
     * costs the number of downloads, not the size of the library.
     */
    val downloadedAlbumIds: StateFlow<Set<String>> =
        combine(indexed, downloadFiles) { library, rows ->
            if (rows.isEmpty()) return@combine emptySet()
            val sizes = library.albumSizes
            val have = HashMap<String, Int>()
            for (row in rows) {
                val album = row.albumId ?: continue
                have[album] = (have[album] ?: 0) + 1
            }
            have.entries.mapNotNullTo(mutableSetOf()) { (album, n) ->
                album.takeIf { sizes[album] == n }
            }
        }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    /**
     * Artists whose every cached track is downloaded — drives the artist list's
     * download badge, the same way [downloadedAlbumIds] drives the album one.
     */
    val downloadedArtistNames: StateFlow<Set<String>> =
        downloadedNames(ArtistCredit.ALBUM).stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** The same for the song artists, worked out once the Artists list first asks for them. */
    private val downloadedSongArtistNames: StateFlow<Set<String>> =
        downloadedNames(ArtistCredit.SONG).stateIn(scope, SharingStarted.Lazily, emptySet())

    fun downloadedArtistNames(credit: ArtistCredit): StateFlow<Set<String>> =
        if (credit == ArtistCredit.ALBUM) downloadedArtistNames else downloadedSongArtistNames

    private fun downloadedNames(credit: ArtistCredit): Flow<Set<String>> =
        combine(indexed, downloadFiles) { library, rows ->
            if (rows.isEmpty()) return@combine emptySet()
            val sizes = if (credit == ArtistCredit.ALBUM) library.artistSizes else library.songArtistSizes
            val byId = library.byId
            val have = HashMap<String, Int>()
            for (row in rows) {
                val credits = byId[row.trackId]?.let(credit::names) ?: continue
                for (artist in credits) {
                    have[artist] = (have[artist] ?: 0) + 1
                }
            }
            have.entries.mapNotNullTo(mutableSetOf()) { (artist, n) ->
                artist.takeIf { sizes[artist] == n }
            }
        }

    /**
     * The artists liked on the server. Not derived from [artists], which narrows
     * with the offline view and the chosen library: a like is not a fact about
     * what is on screen.
     */
    val likedArtistNames: StateFlow<Set<String>> =
        observing(emptyList()) { it.observeLikedArtists() }.map { names -> names.toSet() }
            .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /**
     * Each artist's picture from the server's own record, keyed by name — filled
     * by [primeArtistImages]. Null until the server has been asked: an empty map
     * is a server with no artist pictures, not one to ask again.
     */
    private val _artistImages = MutableStateFlow<Map<String, String>?>(null)

    val artists: StateFlow<List<Artist>> = artistsFlow(ArtistCredit.ALBUM, SharingStarted.Eagerly)

    /**
     * Everyone a song credits, a compilation's performers and a feature among
     * them: the Artists list's Artist order. Worked out once it is first chosen.
     */
    private val songArtists: StateFlow<List<Artist>> = artistsFlow(ArtistCredit.SONG, SharingStarted.Lazily)

    fun artists(credit: ArtistCredit): StateFlow<List<Artist>> = if (credit == ArtistCredit.ALBUM) artists else songArtists

    private fun artistsFlow(credit: ArtistCredit, started: SharingStarted): StateFlow<List<Artist>> =
        combine(tracks, likedArtistNames, _artistImages) { list, liked, images ->
            deriveArtists(list, liked, images.orEmpty(), credit)
        }.stateIn(scope, started, emptyList())

    /** One pass over every credit, tallied per name in the order names first appear. */
    private fun deriveArtists(
        list: List<Track>,
        liked: Set<String>,
        images: Map<String, String>,
        credit: ArtistCredit,
    ): List<Artist> {
        val tallies = LinkedHashMap<String, ArtistTally>()
        for (track in list) {
            for (name in credit.names(track)) {
                val tally = tallies.getOrPut(name, ::ArtistTally)
                track.albumId?.let { tally.albumIds += it }
                tally.tracks++
                tally.plays += track.playCount
            }
        }
        return tallies.map { (name, tally) ->
            Artist(
                name = name,
                imageId = images[name],
                albumCount = tally.albumIds.size,
                trackCount = tally.tracks,
                playCount = tally.plays,
                liked = name in liked,
            )
        }.sortedByKeyOnce { sortName(it.name) }
    }

    private class ArtistTally {
        val albumIds = HashSet<String>()
        var tracks = 0
        var plays = 0
    }

    /**
     * The artists' pictures: the stored index first, so they draw with no
     * network at all, then the server's, once per source per launch — one
     * request, asked by the pages that show artists rather than by every sync.
     * Its answer is stored for next time, and for the cover sync to fetch on
     * Wi-Fi. Failure leaves the map as it was.
     */
    suspend fun primeArtistImages() {
        if (artistImagesAsked) return
        val pinned = daos.value ?: return
        if (_artistImages.value == null) {
            val stored = runCatching { pinned.artistImages() }.getOrDefault(emptyList())
            if (stored.isNotEmpty() && daos.value === pinned) {
                _artistImages.value = stored.associate { it.name to it.imageId }
            }
        }
        if (!metadataAllowed()) return
        val client = serverClient.value ?: return
        val refs = runCatching { client.getArtistIndex(libraryId.first()) }.noteOom("artist index").getOrNull() ?: return
        // A switch meanwhile: the answer is the other server's.
        if (daos.value !== pinned) return
        artistImagesAsked = true
        // The same call is the id index that liking needs.
        if (artistIds == null) artistIds = refs.associate { it.name to it.id }
        val images = refs
            .mapNotNull { ref -> ref.imageId?.takeIf { it.isNotBlank() }?.let { ref.name to it } }
            .toMap()
        _artistImages.value = images
        runCatching { pinned.replaceArtistImages(images.map { (name, id) -> ArtistImageEntity(name, id) }) }
    }

    /** Whether this launch has had the server's index — see [primeArtistImages]. */
    @Volatile
    private var artistImagesAsked = false

    // Whether there is anything liked, which is all the library index asks:
    // eager, so a page's first frame already knows.
    val hasLikedArtists: StateFlow<Boolean> =
        artists.map { list -> list.any { it.liked } }.stateIn(scope, SharingStarted.Eagerly, false)

    val hasLikedTracks: StateFlow<Boolean> =
        tracks.map { list -> list.any { it.liked } }.stateIn(scope, SharingStarted.Eagerly, false)

    val hasLikedAlbums: StateFlow<Boolean> =
        albums.map { list -> list.any { it.liked } }.stateIn(scope, SharingStarted.Eagerly, false)

    /** What counts as a favorite on the browsed source — see [FavoriteRule]. */
    val favoriteRule: StateFlow<FavoriteRule> = run {
        fun rule(source: MusicSource?, rating: FavoriteRating, all: Map<String, Map<String, Int>>) =
            FavoriteRule.forSource(source, rating, source?.let { all[it.id] }.orEmpty())
        combine(settings.activeSource.state, settings.favoriteRating.state, settings.artistRatings, ::rule)
            .stateIn(
                scope,
                SharingStarted.Eagerly,
                rule(settings.activeSource.value, settings.favoriteRating.value, settings.artistRatings.value),
            )
    }

    /** The last [holdings] shown, which a new one is weighed against; the source's saved one at launch. */
    @Volatile private var shownHoldings: Holdings =
        settings.activeSource.value?.id?.let { settings.lastHoldings.value[it] } ?: Holdings()

    /** [Holdings] as the lists stand this moment, the source's last answer while they are empty. */
    private val currentHoldings: Flow<Holdings> =
        combine(
            tracks,
            albums,
            artists,
            downloadedTrackIds,
            combine(settings.activeSource.state, favoriteRule, ::Pair),
        ) { songs, albumList, artistList, downloaded, (source, favorite) ->
            if (songs.isEmpty()) {
                source?.id?.let { settings.lastHoldings.value[it] } ?: Holdings()
            } else {
                Holdings.of(songs, albumList, artistList, downloaded, favorite)
            }
        }


    /**
     * See [Holdings]. A source changed to shows its last answer at once — at
     * launch too, before the library has been read — so the library home
     * doesn't draw without its Liked, Downloaded and Genres and then gain them.
     *
     * A change of source or library then hands the lists over one at a time —
     * the songs, the albums, the artists, the downloads — and for a moment they
     * disagree. So an answer counts only once the lists have stood still for
     * [HOLDINGS_SETTLE_MS], and a row goes away only once it has had nothing for
     * [HOLDINGS_HIDE_MS] more: a list still on its way never takes a row out
     * and puts it straight back.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val holdings: StateFlow<Holdings> =
        settings.activeSource.state.map { it?.id }.distinctUntilChanged().flatMapLatest { id ->
            val saved = id?.let { settings.lastHoldings.value[it] }
            flow {
                if (saved != null) {
                    shownHoldings = saved
                    emit(saved)
                }
                emitAll(
                    currentHoldings.debounce(HOLDINGS_SETTLE_MS).transformLatest { next ->
                        if (next.hidesAnyOf(shownHoldings)) delay(HOLDINGS_HIDE_MS)
                        shownHoldings = next
                        emit(next)
                    },
                )
            }
        }.stateIn(scope, SharingStarted.Eagerly, shownHoldings)

    /**
     * Kept for next launch once it has stood a while: by then the lists are all
     * the chosen source's, where a moment into a switch they can still be the last one's.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private val holdingsSaver = scope.launch {
        holdings.debounce(HOLDINGS_SAVE_MS).collect { held ->
            val id = settings.activeSource.value?.id ?: return@collect
            if (settings.lastHoldings.value[id] != held) settings.setLastHoldings(id, held)
        }
    }

    // Whether the library home has anything to list under these: a source
    // that doesn't fill the field leaves the category off.
    // Artist name -> server artist id, resolved once and reused for liking.
    private var artistIds: Map<String, String>? = null

    // Artist name -> popular songs, so revisiting an artist page doesn't ask the
    // server again, and the order stays stable within a session.
    private val topSongs = ConcurrentHashMap<String, List<Track>>()

    // --- Reads ---------------------------------------------------------------

    /** An album's tracks, from cache when present, otherwise fetched and cached. */
    suspend fun getAlbumTracks(albumId: String): List<Track> {
        // Both ends pinned, and the write dropped if the source changed meanwhile — see LibrarySync.runSync.
        val pinned = dao
        val client = serverClient.value
        val cached = pinned.tracksForAlbum(albumId)
        if (cached.isNotEmpty()) return narrowedToDownloads(cached).sortedWith(TRACK_ORDER)
        if (client == null) return emptyList()
        val fresh = try {
            client.getAlbumTracks(albumId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Album pages call this from an effect, where a throw ends Amp and
            // prints the request's URL, login and all, into the crash record.
            Log.w("AmpSync", "album tracks: server read failed: ${e.logName()}")
            return emptyList()
        }
        if (daos.value === pinned) pinned.upsertTracks(fresh)
        return narrowedToDownloads(fresh).sortedWith(TRACK_ORDER)
    }

    /**
     * An album's songs read again from its server, and stored — what opening its
     * page does, so a record someone is looking at is never older than the
     * server. Null where the server can't be asked or didn't answer.
     *
     * Likes stay as this phone has them: one made offline may not have reached
     * the server yet, and a sync reconciles the rest.
     */
    suspend fun refreshAlbumTracks(albumId: String): List<Track>? {
        if (!metadataAllowed() || offline.value) return null
        // Both ends pinned, and the write dropped if the source changed meanwhile — see LibrarySync.runSync.
        val dao = daos.value ?: return null
        val client = serverClient.value ?: return null
        val fresh = runCatching { client.getAlbumTracks(albumId) }.getOrNull()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val cached = dao.tracksForAlbum(albumId)
        val liked = cached.associate { it.id to it.liked }
        val merged = fresh.map { it.copy(liked = liked[it.id] ?: it.liked) }
        if (daos.value !== dao) return null
        // Written only if something moved — see fetchAndStoreSongs.
        if (songsChanged(cached, merged)) {
            dao.replaceAlbumTracks(listOf(albumId), merged)
        }
        return narrowedToDownloads(merged).sortedWith(TRACK_ORDER)
    }

    /** What of these are downloaded, while [tracks] narrows to them; all of them otherwise. */
    private fun narrowedToDownloads(tracks: List<Track>): List<Track> {
        if (!narrowed.value) return tracks
        val downloaded = downloadedTrackIds.value
        return tracks.filter { it.id in downloaded }
    }

    /** An album's songs from the cache, in running order. */
    suspend fun albumQueue(albumId: String): List<Track> =
        dao.tracksForAlbum(albumId).sortedWith(TRACK_ORDER)

    /** Tracks for the given ids, preserving id order (used by playlists/queue restore). */
    suspend fun getTracksByIds(ids: List<String>): List<Track> {
        if (ids.isEmpty()) return emptyList()
        val byId = ids.chunked(MAX_BOUND_IDS).flatMap { dao.tracksByIds(it) }.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    /** All tracks for an artist, from cache, ordered by album then track. */
    fun tracksForArtist(name: String, credit: ArtistCredit = ArtistCredit.ALBUM): List<Track> =
        tracks.value.filter { name in credit.names(it) }
            .sortedWith(compareBy({ titleKey(it.album) }, { it.discNumber ?: 0 }, { it.trackNumber ?: 0 }))

    /**
     * An artist's most popular songs, in popularity order: a short top-tracks
     * list (Navidrome's comes from its Last.fm agent), not the discography.
     *
     * Kept in the source's database, so an artist's page opens with it, offline
     * too (narrowed to downloads like every list). Popularity drifts over weeks,
     * so a stored list is served as it stands and refreshed in the background
     * once older than [TOP_SONGS_TTL_MS]. Only ids are stored, matched back onto
     * the library's rows — see TopSongEntity.
     *
     * An empty answer is never stored: "ranks nothing" and "couldn't be reached"
     * look the same here, and kept, a moment's failure would stay.
     */
    suspend fun topSongsForArtist(name: String): List<Track> {
        topSongs[name]?.let { return it }
        val stored = runCatching { dao.topSongs(name) }.getOrDefault(emptyList())
        if (stored.isNotEmpty()) {
            val byId = tracks.value.associateBy { it.id }
            val held = stored.mapNotNull { byId[it.trackId] }
            val stale = System.currentTimeMillis() - stored.first().fetchedAtMs > TOP_SONGS_TTL_MS
            if (stale && !offline.value && serverClient.value != null) {
                scope.launch { refreshTopSongs(name) }
            }
            if (held.isNotEmpty()) {
                topSongs[name] = held
                return held
            }
            // Stored, but none of it playable here (offline, nothing downloaded).
            // Online, ask again rather than show nothing.
            if (offline.value) return emptyList()
        }
        return refreshTopSongs(name)
    }

    /** Ask the server, store what it says, answer with the library's own rows. */
    private suspend fun refreshTopSongs(name: String): List<Track> {
        val pinned = daos.value ?: return emptyList()
        val client = serverClient.value ?: return emptyList()
        val answered = runCatching { client.getTopSongs(name) }.getOrDefault(emptyList())
        if (answered.isEmpty()) return emptyList()
        // A switch meanwhile: the answer is the server left behind's, for neither
        // the new database nor the memo forgetDerived has just emptied.
        if (daos.value !== pinned) return emptyList()
        val now = System.currentTimeMillis()
        runCatching {
            pinned.replaceTopSongs(name, answered.mapIndexed { i, t -> TopSongEntity(name, i, t.id, now) })
        }
        val byId = tracks.value.associateBy { it.id }
        // Fresh from the server, a song the library doesn't hold is shown this
        // once — it plays through the server like any other.
        val result = answered.map { byId[it.id] ?: it }
        topSongs[name] = result
        return result
    }

    /**
     * A radio seeded by [seed]: the song itself, then what the server thinks
     * follows from it. Server rows are swapped for cached ones so likes, plays
     * and downloads agree with the rest of the UI, and the seed can't play twice.
     * Empty when the server has nothing: the caller says so rather than shuffling
     * the library and calling it radio.
     */
    suspend fun radioFrom(seed: Track): List<Track> {
        val client = serverClient.value ?: return emptyList()
        val answered = client.getSimilarSongs(seed.id)
        // Matched after the answer, on only the songs it named: a whole-library map
        // made before the call would hold that library for as long as the server took.
        val named = answered.mapTo(HashSet()) { it.id }
        val byId = tracks.value.filter { it.id in named }.associateBy { it.id }
        val similar = answered
            .filter { it.id != seed.id }
            .distinctBy { it.id }
            .map { byId[it.id] ?: it }
        return if (similar.isEmpty()) emptyList() else listOf(seed) + similar
    }

    /** The albums [songs] are on, as a discography: oldest release first, undated last. */
    fun albumsOf(songs: List<Track>): List<Album> {
        val albumIds = songs.mapNotNullTo(HashSet()) { it.albumId }
        return albums.value.filter { it.id in albumIds }.sortedWith(RELEASE_ORDER)
    }

    // --- Likes, ratings and plays --------------------------------------------

    /**
     * The server, when it may be spoken to *and* the mode allows the bytes; null
     * otherwise, so a like or rating is queued rather than sent over a link the
     * mode forbids (as PlaybackController queues plays).
     */
    private fun reachableClient(): MusicServer? =
        if (metadataAllowed()) serverClient.value else null

    // One like or rating at a time, in the order tapped: side by side, two taps
    // on the same heart could reach the server the wrong way round.
    private val likeWrites = Mutex()

    /** How many times each thing has been liked or rated — see [mirror]. */
    private val taps = ConcurrentHashMap<String, Int>()

    /**
     * The server's half of a like or a rating the phone already shows: sent,
     * or queued for when the server is back — see PendingActions.attempt. A
     * refusal takes the phone's half back with [undo] (as the next sync would,
     * silently) and says so, when [say] — only while no later tap on the same
     * thing has replaced this one, which must not be taken back with it.
     *
     * [client] is the one there at the tap, like the dao [undo] writes to: a
     * source switched away from meanwhile still gets its own answer.
     */
    private suspend fun mirror(
        action: PendingAction,
        client: MusicServer?,
        say: Boolean,
        undo: suspend () -> Unit,
    ): WriteResult {
        val key = "${action.sourceId}:${action.kind.group()}:${action.id}"
        val tap = taps.merge(key, 1, Int::plus)!!
        return likeWrites.withLock {
            val result = pending.attempt(action, client) { name -> client?.let { artistIdFor(name, it) } }
            if (client != null && result != WriteResult.Saved) {
                Log.w("AmpSync", "${action.kind} → ${result::class.simpleName}")
            }
            if (result is WriteResult.Refused && taps[key] == tap) {
                undo()
                if (say) tell("Couldn't save\n${result.reason}")
            }
            result
        }
    }

    /**
     * A like of the phone's own music: there is no server to tell, and the
     * favorites file is what outlasts a rescan, so it is saved there first and
     * [show]n only once it has been.
     */
    private suspend fun likeOnPhone(
        phone: PhoneLibrary,
        save: suspend (PhoneFavorites) -> Boolean,
        show: suspend () -> Unit,
    ) {
        if (save(phone.favorites)) {
            show()
            wroteHere()
        } else {
            tell("Couldn't save\nCouldn't change the favorites file")
        }
    }

    private suspend fun activePhoneLibrary(): PhoneLibrary? = settings.activeSource.first()?.phoneLibrary

    /**
     * Like or unlike a song. The local row is the truth the moment it's tapped,
     * and stays so when the server can't be told — it is told later. A server
     * that answers no is different: that like is taken back and said — see [mirror].
     */
    suspend fun setTrackLiked(track: Track, liked: Boolean) {
        val pinned = dao
        activePhoneLibrary()?.let { phone ->
            return likeOnPhone(phone, { it.setSong(track, liked) }) {
                pinned.setTrackLiked(track.id, liked)
                _songLikes.update { it + (track.id to liked) }
            }
        }
        val client = reachableClient()
        pinned.setTrackLiked(track.id, liked)
        _songLikes.update { it + (track.id to liked) }
        wroteHere()
        val source = settings.activeSource.first()?.id
        mirror(
            PendingAction(likeKind(LikeTarget.SONG, liked), track.id, sourceId = source), client, say = true,
            undo = {
                pinned.setTrackLiked(track.id, !liked)
                _songLikes.update { it + (track.id to !liked) }
                wroteHere()
            },
        )
    }

    private val _songLikes = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /**
     * Songs liked or unliked here since the app started, by id. A page that read
     * its songs before (a playlist, an artist's popular songs) holds them as they
     * were: it shows a song's like from here where there is one.
     */
    val songLikes: StateFlow<Map<String, Boolean>> get() = _songLikes

    /**
     * Like an artist: stored by name (the app's artists come from track tags) and
     * mirrored to the server's artist of that name. A name the server has no
     * artist for (a featured guest, a tag-only spelling) is refused: it could
     * never be told, and the next sync would drop it unseen.
     */
    suspend fun setArtistLiked(name: String, liked: Boolean) {
        val pinned = dao
        activePhoneLibrary()?.let { phone ->
            return likeOnPhone(phone, { it.setArtist(name, liked) }) {
                if (liked) pinned.likeArtists(listOf(LikedArtistEntity(name))) else pinned.unlikeArtist(name)
            }
        }
        val client = reachableClient()
        if (liked) pinned.likeArtists(listOf(LikedArtistEntity(name))) else pinned.unlikeArtist(name)
        val source = settings.activeSource.first()?.id
        mirror(
            PendingAction(likeKind(LikeTarget.ARTIST, liked), name, sourceId = source), client, say = true,
            undo = { if (liked) pinned.unlikeArtist(name) else pinned.likeArtists(listOf(LikedArtistEntity(name))) },
        )
    }

    /**
     * Server-side id for an artist name, from a lazily built index. A name the
     * index lacks has it read again (the artist may be newer); a failed read
     * throws, so it counts as unreachable rather than as no such artist. The
     * index is the active source's: a write for a source switched away from
     * asks its own server and leaves the index alone.
     */
    private suspend fun artistIdFor(name: String, client: MusicServer): String? {
        val current = client === serverClient.value
        if (current) artistIds?.get(name)?.let { return it }
        val fresh = client.getArtistIndex().associate { it.name to it.id }
        if (current && fresh.isNotEmpty()) artistIds = fresh
        return fresh[name]
    }

    suspend fun setAlbumLiked(album: Album, liked: Boolean) {
        val pinned = dao
        activePhoneLibrary()?.let { phone ->
            return likeOnPhone(phone, { it.setAlbum(album, liked) }) { pinned.setAlbumLiked(album.id, liked) }
        }
        val client = reachableClient()
        pinned.setAlbumLiked(album.id, liked)
        wroteHere()
        val source = settings.activeSource.first()?.id
        mirror(
            PendingAction(likeKind(LikeTarget.ALBUM, liked), album.id, sourceId = source), client, say = true,
            undo = {
                pinned.setAlbumLiked(album.id, !liked)
                wroteHere()
            },
        )
    }

    /**
     * Rate a song or album, 0 to clear: applied locally at once and queued when
     * the server can't be reached, as a like is. One the server refuses goes back
     * to [previous], and the answer is the caller's to say — see [mirror].
     */
    suspend fun setRating(id: String, stars: Int, isAlbum: Boolean, previous: Int): WriteResult {
        ratingsMade.incrementAndGet()
        val pinned = dao
        val client = reachableClient()
        val store: suspend (Int) -> Unit = {
            if (isAlbum) pinned.setAlbumRating(id, it) else pinned.setTrackRating(id, it)
            wroteHere()
        }
        store(stars)
        val source = settings.activeSource.first()?.id
        val kind = if (isAlbum) PendingAction.Kind.RATE_ALBUM else PendingAction.Kind.RATE_SONG
        return mirror(
            PendingAction(kind, id, value = stars, sourceId = source), client, say = false,
            undo = { store(previous) },
        )
    }

    /** The browsed source's artist ratings, by name — see [primeArtistRatings]. */
    val artistRatings: StateFlow<Map<String, Int>> =
        combine(settings.artistRatings, settings.activeSource) { all, source -> source?.let { all[it.id] }.orEmpty() }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** How many ratings have been made here, so [refreshRating] can tell one made while it asked. */
    private val ratingsMade = java.util.concurrent.atomic.AtomicLong()

    /** Artists rated here since the app started, as source and name: the server's answer may be older. */
    private val artistsRatedHere: MutableSet<Pair<String, String>> = ConcurrentHashMap.newKeySet()

    /** The source whose artist ratings this launch has read, until another is browsed. */
    @Volatile
    private var artistRatingsFrom: String? = null

    /**
     * The server's artist ratings, over what is kept: once per source per
     * launch, asked by the menus that show one. One rated here, or still to be
     * sent, stays as it is. Failure leaves them as they were.
     */
    suspend fun primeArtistRatings() {
        val source = settings.activeSource.first() ?: return
        if (!source.supportsArtistRatings || artistRatingsFrom == source.id || !metadataAllowed()) return
        val client = serverClient.value ?: return
        // All of them, as [artistIdFor] looks a name up among all of them.
        val refs = runCatching { client.getArtistIndex() }.noteOom("artist ratings").getOrNull() ?: return
        // A switch meanwhile: the answer is the other server's.
        if (client !== serverClient.value) return
        if (refs.isEmpty()) return
        Log.i("AmpSync", "artist ratings: ${refs.count { it.rating > 0 }} of ${refs.size} rated on ${source.logRef}")
        val waiting = pending.artistsRated(source.id)
        settings.editArtistRatings(source.id) { kept ->
            refs.associate { ref ->
                val ours = ref.name in waiting || (source.id to ref.name) in artistsRatedHere
                ref.name to if (ours) kept[ref.name] ?: 0 else ref.rating
            }
        }
        artistRatingsFrom = source.id
    }

    /** Rated artists are favorites too, so their ratings are read once a server answers — see [FavoriteRule]. */
    private val artistRatingsReader = scope.launch {
        combine(serverClient, favoriteRule) { client, rule -> client?.takeIf { rule.stars > 0 } }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { primeArtistRatings() }
    }

    /**
     * One item's rating read again from its server, as its menu opens: another
     * app (Plexamp, the server's own pages) may have changed it since the
     * library was read. [id] is an artist's name for [LikeTarget.ARTIST]. Kept
     * only if it moved, and never over one still waiting to be sent.
     */
    suspend fun refreshRating(target: LikeTarget, id: String) {
        val source = settings.activeSource.first() ?: return
        if (!metadataAllowed() || offline.value) return
        val edits = ratingsMade.get()
        val pinned = daos.value ?: return
        val client = serverClient.value ?: return
        val stars = runCatching {
            val serverId = if (target == LikeTarget.ARTIST) artistIdFor(id, client) else id
            serverId?.let { client.getRating(target, it) }
        }.getOrNull() ?: return
        if (client !== serverClient.value || daos.value !== pinned) return
        // Rated here while the answer was on its way: the answer is older.
        if (ratingsMade.get() != edits) return
        val kind = when (target) {
            LikeTarget.SONG -> PendingAction.Kind.RATE_SONG
            LikeTarget.ALBUM -> PendingAction.Kind.RATE_ALBUM
            LikeTarget.ARTIST -> PendingAction.Kind.RATE_ARTIST
        }
        if (id in pending.waiting(source.id, kind)) return
        when (target) {
            LikeTarget.SONG -> if (tracks.value.firstOrNull { it.id == id }?.rating != stars) pinned.setTrackRating(id, stars)
            LikeTarget.ALBUM -> if (albums.value.firstOrNull { it.id == id }?.rating != stars) pinned.setAlbumRating(id, stars)
            LikeTarget.ARTIST -> if ((artistRatings.value[id] ?: 0) != stars) {
                settings.editArtistRatings(source.id) { kept -> kept + (id to stars) }
            }
        }
    }

    /** When [refreshFavoriteRatings] last asked each source, so pages opened in a row ask once. */
    private val favoriteRatingsAsked = ConcurrentHashMap<String, Long>()

    /**
     * Every rating read again from the server, as Favorites, or a list marking
     * favorites, opens: one made in another app (Plexamp, the server's own
     * pages) reaches no sync. Only the rated are asked for, so it stays small,
     * and once a minute at most. Kept where it moved, never over one still to
     * be sent or made here while this asked.
     */
    suspend fun refreshFavoriteRatings() {
        val source = settings.activeSource.first() ?: return
        if (favoriteRule.value.stars == 0 || !metadataAllowed() || offline.value) return
        val now = System.currentTimeMillis()
        val asked = favoriteRatingsAsked[source.id]
        if (asked != null && now - asked < FAVORITE_RATINGS_EVERY_MS) return
        favoriteRatingsAsked[source.id] = now
        val pinned = daos.value ?: return
        val client = serverClient.value ?: return
        val edits = ratingsMade.get()
        if (source.supportsArtistRatings) {
            artistRatingsFrom = null
            primeArtistRatings()
        }
        val rated = runCatching { client.getRated(libraryId.first()) }.noteOom("favorite ratings").getOrNull() ?: return
        if (client !== serverClient.value || daos.value !== pinned || ratingsMade.get() != edits) return
        var moved = 0
        rated.albums?.let { server ->
            val waiting = pending.waiting(source.id, PendingAction.Kind.RATE_ALBUM)
            for (album in albums.value) {
                val stars = server[album.id] ?: 0
                if (stars == album.rating || album.id in waiting) continue
                pinned.setAlbumRating(album.id, stars)
                moved++
            }
        }
        rated.songs?.let { server ->
            val waiting = pending.waiting(source.id, PendingAction.Kind.RATE_SONG)
            for (track in tracks.value) {
                val stars = server[track.id] ?: 0
                if (stars == track.rating || track.id in waiting) continue
                pinned.setTrackRating(track.id, stars)
                moved++
            }
        }
        Log.i("AmpSync", "favorite ratings: $moved moved on ${source.logRef}")
    }

    /** Rate an artist, 0 to clear — as [setRating], by name as [setArtistLiked]. */
    suspend fun setArtistRating(name: String, stars: Int, previous: Int): WriteResult {
        ratingsMade.incrementAndGet()
        val client = reachableClient()
        val source = settings.activeSource.first()?.id ?: return WriteResult.Refused("No source")
        val store: suspend (Int) -> Unit = { settings.editArtistRatings(source) { kept -> kept + (name to it) } }
        // Before it is kept, so an answer read meanwhile can't go over it.
        artistsRatedHere += source to name
        store(stars)
        return mirror(
            PendingAction(PendingAction.Kind.RATE_ARTIST, name, value = stars, sourceId = source), client, say = false,
            undo = { store(previous) },
        )
    }

    /**
     * Note a play against the cached row, so Recently Played is right at once;
     * the next sync brings the server's own figures, other clients' plays included.
     */
    suspend fun markPlayed(trackId: String) {
        dao.markPlayed(trackId, System.currentTimeMillis())
    }

    /**
     * Send everything that happened while the server couldn't be told — through
     * [reachableClient], so a queue held back by the mode isn't sent the moment
     * this is called. Only this source's entries: the queue holds every source's.
     * Refusals are said once, however many; the log has how many, and of what kind.
     */
    suspend fun flushPending() {
        val client = reachableClient() ?: return
        val source = settings.activeSource.first()?.id ?: return
        // Behind any like still on its way, so neither overtakes the other.
        val refused = likeWrites.withLock {
            pending.flush(client, source) { name -> artistIdFor(name, client) }
        }
        refused.firstOrNull()?.let { tell("Couldn't save something done offline\n$it") }
    }

    // --- Search --------------------------------------------------------------

    /**
     * Folded search text for every track ("olafur" must reach "Ólafur Arnalds"),
     * cached on the list instance because folding the whole library per
     * keystroke is visibly slow. Kept only while that list is the library: it
     * holds every song in it.
     */
    @Volatile private var haystack: Pair<List<Track>, List<String>>? = null

    init {
        scope.launch { tracks.collect { list -> if (haystack?.first !== list) haystack = null } }
    }

    private fun haystack(list: List<Track>): List<String> {
        haystack?.let { (forList, hay) -> if (forList === list) return hay }
        val hay = list.map { titleKey(it.title + "\n" + it.artist + "\n" + it.album) }
        haystack = list to hay
        // A newer list may have arrived while this one was folded; then drop it here.
        if (tracks.value !== list) haystack = null
        return hay
    }

    fun search(query: String): SearchResults {
        if (query.isBlank()) return SearchResults()
        val q = titleKey(query)
        if (q.isBlank()) return SearchResults()
        val trackList = tracks.value
        val hay = haystack(trackList)
        val matchingTracks = trackList
            .filterIndexed { i, _ -> hay[i].contains(q) }
            .take(SEARCH_LIMIT)
        // Albums and artists are far fewer than tracks, so they fold in place.
        val matchingAlbums = albums.value.filter {
            titleKey(it.title).contains(q) || titleKey(it.artist).contains(q)
        }.take(SEARCH_LIMIT)
        val matchingArtists = artists.value.filter {
            titleKey(it.name).contains(q)
        }.take(SEARCH_LIMIT)
        return SearchResults(matchingArtists, matchingAlbums, matchingTracks)
    }

    suspend fun clearCache() {
        dao.clearTracks()
        dao.clearAlbums()
        dao.clearAllTopSongs()
        dao.clearArtistImages()
        dao.clearLyrics()
        forgetDerived()
    }

    /**
     * Throw away everything held in memory *about* the library, leaving the rows
     * alone — on a source switch. None of it is keyed by source, so kept it would
     * answer for the new one: [topSongs] by artist name, the memos. The playlists
     * have their own — see LibraryPlaylists.forget.
     *
     * Separate from [clearCache], which also deletes rows: a switch must not
     * delete the rows of the source being switched *to*.
     */
    fun forgetDerived() {
        topSongs.clear()
        artistIds = null
        _artistImages.value = null
        artistImagesAsked = false
        artistRatingsFrom = null
        haystack = null
        // Not lastTracksRead: the database hasn't changed over yet, and a write
        // the cancelled sync lands first is read against it; cachedTracks drops it
        // when the lists change over, and [indexed] goes with them.
    }

    companion object {
        /** Rows per page of a library read: one CursorWindow fill, and the new objects held at once. See readTracks. */
        private const val TRACK_PAGE = 1_000

        /** At most one read of the library this often while its own sync writes. See pacedWhileSyncing. */
        private const val SYNC_REREAD_MS = 10_000L

        private const val SEARCH_LIMIT = 100

        /** How long the lists must stand still before [holdings] takes them in. */
        private const val HOLDINGS_SETTLE_MS = 400L

        /** How often [refreshFavoriteRatings] asks again: pages opened a minute apart see another app's ratings. */
        private const val FAVORITE_RATINGS_EVERY_MS = 60_000L

        /** How long a row of the library home must have nothing more before it goes — see [holdings]. */
        private const val HOLDINGS_HIDE_MS = 600L

        /** How long [holdings] must stand before it is kept for next launch. */
        private const val HOLDINGS_SAVE_MS = 2_000L

        /** How long a stored popular-songs list is served before being refreshed. */
        private const val TOP_SONGS_TTL_MS = 7L * 24 * 60 * 60 * 1000

        /** Chronological by release date, or the year alone; albums with neither sort to the end. */
        internal val RELEASE_ORDER: Comparator<Album> = compareBy(
            { if (it.releaseKey == 0L) Long.MAX_VALUE else it.releaseKey },
            { it.title.lowercase() },
        )

        private val TRACK_ORDER: Comparator<Track> =
            compareBy({ it.discNumber ?: 0 }, { it.trackNumber ?: 0 }, { it.title.lowercase() })
    }
}
