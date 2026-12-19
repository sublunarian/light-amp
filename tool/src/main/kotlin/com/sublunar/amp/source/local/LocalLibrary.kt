package com.sublunar.amp.source.local

import com.sublunar.amp.data.ToolManagerFolders
import android.media.MediaMetadataRetriever
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.source.AccessOffer
import com.sublunar.amp.source.PhoneFavorites
import com.sublunar.amp.source.PhoneLibrary
import com.sublunar.amp.source.PhonePlaylists
import com.sublunar.amp.source.PhoneScan
import com.sublunar.amp.source.local.CustomTags.PlainTag
import com.sublunar.amp.source.local.CustomTags.TextTag
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import com.sublunar.amp.data.Album
import com.sublunar.amp.data.ReleaseType
import com.sublunar.amp.data.SourceLibrary
import com.sublunar.amp.data.PhoneFiles
import com.sublunar.amp.data.Track

/**
 * The phone's own music: the Music folder a computer fills through Light's
 * Tool Manager (see [ToolManagerFolders]), read straight off the filesystem.
 * It is Amp's own storage, so no permission is needed to read it. With music
 * access, Light's Music tool is read too, as a second library ([LightMusicFolder]).
 *
 * There is no MediaStore here: `android.content` is a blocked import for a
 * tool, and the phone's media index never looks at a tool's own files. Tags
 * are read with [MediaMetadataRetriever], which takes a plain path.
 *
 * Ids are the file's own path: see [PhoneFiles].
 */
object LocalLibrary : PhoneLibrary {

    override val label: String get() = "Amp/Music"

    override val playlists: PhonePlaylists get() = LocalPlaylists

    override val favorites: PhoneFavorites by lazy { FavoritesFile(LocalPlaylists.folder()) }

    override val libraries: List<SourceLibrary> get() = LightMusicFolder.LIBRARIES

    /** Local Music read Amp's folder alone before Light Music, and still does until it is ticked. */
    override val optInLibraries: Set<String> get() = setOf(LightMusicFolder.LIGHT_MUSIC.id)

    override val accessOffers: List<AccessOffer> get() = listOf(LightMusicFolder.offer)

    override fun emptyText(shown: Set<String>): String? =
        LightMusicFolder.EMPTY_TEXT.takeIf { shown == setOf(LightMusicFolder.LIGHT_MUSIC.id) }

    /**
     * What the phone can actually play, by extension. Not everything with
     * audio in it: `ape`, `wv` and `dsf` have no decoder here, and listing them
     * would put tracks in the library that fail the moment they are pressed.
     * `oga`, `mka` and `m4b` are ordinary Ogg, Matroska and MP4 audio under
     * other names.
     */
    internal val AUDIO_EXTENSIONS = setOf(
        "mp3", "flac", "m4a", "m4b", "aac", "ogg", "oga", "opus",
        "wav", "wma", "mp4", "mka", "aiff", "aif",
    )

    private fun roots(): List<File> = listOfNotNull(ToolManagerFolders.musicDir).filter { it.isDirectory }

    /** What the music folder takes up on the phone, everything in it; null where it can't be read. */
    override suspend fun bytesUsed(): Long? = withContext(Dispatchers.IO) {
        runCatching { roots().sumOf { root -> root.walkTopDown().filter { it.isFile }.sumOf { it.length() } } }.getOrNull()
    }

    override fun changedSince(ms: Long, hidden: Set<String>): Boolean =
        ToolManagerFolders.changedSince(ms) ||
            (LightMusicFolder.LIGHT_MUSIC.id !in hidden && LightMusicFolder.changedSince(ms))

    /** Set by [attach]: what the last scan read, so the next reads only what changed. */
    @Volatile
    private var scanIndex: ScanIndexFile? = null

    override fun rescanOwed(): Boolean = scanIndex?.load() == null

    override fun attach(filesDir: File) {
        scanIndex = ScanIndexFile(File(filesDir, "phone-scan.json"))
    }

    /**
     * Walk the folders, listing every file, and read the tags of those that
     * are new or changed since the last scan (see [ScanIndex]); on IO and
     * cancellable between files: a few thousand tracks is a few thousand
     * retriever opens when they all have to be read.
     */
    override suspend fun scan(hidden: Set<String>, onProgress: (Int) -> Unit): PhoneScan = withContext(Dispatchers.IO) {
        val startedMs = System.currentTimeMillis()
        val roots = roots().takeIf { LightMusicFolder.AMP.id !in hidden }.orEmpty()
        val files = mutableListOf<File>()
        roots.forEach { root -> collect(root, 0, files) }
        val ownFiles = files.size
        if (LightMusicFolder.LIGHT_MUSIC.id !in hidden) collect(LightMusicFolder.dir, 0, files)
        Log.i(TAG, "scan: ${roots.size} music folder(s), $ownFiles audio files, ${files.size - ownFiles} in Light Music")

        val store = scanIndex
        val previous = store?.load()
        val readAll = previous == null || previous.fullReadDue(startedMs)
        val known = previous.takeUnless { readAll }
        val entries = mutableMapOf<String, ScanIndex.Entry>()
        var opened = 0

        val retriever = MediaMetadataRetriever()
        val tracks = mutableListOf<Track>()
        val modifiedMs = mutableMapOf<String, Long>()
        val releaseTypes = mutableMapOf<String, ReleaseType>()
        val untagged = HashSet<String>()
        val unreadable = mutableMapOf<String, Int>()
        try {
            files.forEachIndexed { index, file ->
                coroutineContext.ensureActive()
                val path = file.absolutePath
                val size = file.length()
                val modified = file.lastModified()
                val read = known?.unchanged(path, size, modified)?.let { entry ->
                    entry.toTrack(path)?.let { (track, type) -> Read(track, type, entry.albumArtistTagged) }
                } ?: readTrack(retriever, file, unreadable).also { opened++ }
                read?.let { (track, releaseType, albumArtistTagged) ->
                    tracks += track
                    modifiedMs[track.id] = modified
                    releaseTypes[track.id] = releaseType
                    if (!albumArtistTagged) untagged += track.id
                    entries[path] = ScanIndex.Entry.of(track, releaseType, size, modified, albumArtistTagged)
                }
                if (index % PROGRESS_EVERY == 0) onProgress(index)
            }
        } finally {
            runCatching { retriever.release() }
        }
        store?.save(ScanIndex(ScanIndex.VERSION, fullReadAtMs = known?.fullReadAtMs ?: startedMs, files = entries))
        val settled = LightMusicFolder.separated(withAlbumArtists(tracks, untagged))
        val albums = albumsFrom(settled, modifiedMs, releaseTypes)
        Log.i(
            TAG,
            "scan done: ${tracks.size} tracks, ${albums.size} albums in ${System.currentTimeMillis() - startedMs} ms, " +
                "$opened file(s) read${if (readAll) " (all)" else ""}" +
                if (unreadable.isEmpty()) "" else "; unreadable: " + unreadable.entries.joinToString { "${it.value} ${it.key}" },
        )
        PhoneScan(settled, albums, LightMusicFolder.libraryOf(albums))
    }

    private fun collect(dir: File, depth: Int, into: MutableList<File>) {
        if (depth > ToolManagerFolders.MAX_DEPTH) return
        val entries = dir.listFiles() ?: return
        for (entry in entries) {
            when {
                // Hidden folders are caches and thumbnails, never someone's music.
                entry.name.startsWith(".") -> Unit
                entry.isDirectory -> collect(entry, depth + 1, into)
                entry.extension.lowercase() in AUDIO_EXTENSIONS -> into += entry
            }
        }
    }

    /** A file's track, the release type its tags give its album, and whether they name its album artist. */
    private data class Read(val track: Track, val releaseType: ReleaseType, val albumArtistTagged: Boolean)

    /**
     * The file's track as its tags have it. A file that can't be read is
     * counted in [unreadable] by its kind and failure: its name is a song's.
     */
    private fun readTrack(
        retriever: MediaMetadataRetriever,
        file: File,
        unreadable: MutableMap<String, Int>,
    ): Read? = runCatching {
        retriever.setDataSource(file.absolutePath)
        fun tag(key: Int): String = repaired(retriever.extractMetadata(key)?.trim().orEmpty())
        // ReplayGain and the release type are custom tags, which the retriever can't see.
        val custom = CustomTags.read(file)
        // The text as the file states it, else the retriever's value.
        fun text(key: Int, field: TextTag): String =
            CustomTags.text(custom, field)?.let(::repaired) ?: tag(key)
        // The retriever's value, else the file's own: what it reads from WAV is nothing (#48).
        fun plain(key: Int, field: PlainTag): String =
            tag(key).ifBlank { CustomTags.plain(custom, field).orEmpty() }
        // A file with no tags at all is still music: the name is what the Light
        // app shows for it, and the folder is as good an album as any.
        val title = text(MediaMetadataRetriever.METADATA_KEY_TITLE, TextTag.TITLE).ifBlank { file.nameWithoutExtension }
        val album = text(MediaMetadataRetriever.METADATA_KEY_ALBUM, TextTag.ALBUM).ifBlank { file.parentFile?.name.orEmpty() }
        val artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST, TextTag.ARTIST).ifBlank { UNKNOWN_ARTIST }
        val compilation = CustomTags.isCompilation(custom, tag(MediaMetadataRetriever.METADATA_KEY_COMPILATION) == "1")
        val taggedAlbumArtist = text(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST, TextTag.ALBUM_ARTIST)
        val albumArtist = albumArtistOf(taggedAlbumArtist, artist, compilation)
        val releaseType = CustomTags.releaseType(custom, compilation)
        val track = Track(
            id = PhoneFiles.idFor(file),
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            albumId = albumId(albumArtist, album),
            // The file is its own cover: ArtworkLoader reads the embedded
            // picture for any id that points at a path.
            coverArtId = PhoneFiles.idFor(file),
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L,
            trackNumber = plain(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER, PlainTag.TRACK)
                .substringBefore('/').trim().toIntOrNull(),
            discNumber = plain(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER, PlainTag.DISC)
                .substringBefore('/').trim().toIntOrNull(),
            year = CustomTags.year(custom)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.take(4)?.toIntOrNull(),
            // No server keeps a tally here, and a local one would make Most
            // Played mean something different from every other source.
            playCount = 0,
            lastPlayedMs = 0L,
            genre = plain(MediaMetadataRetriever.METADATA_KEY_GENRE, PlainTag.GENRE),
            composer = text(MediaMetadataRetriever.METADATA_KEY_COMPOSER, TextTag.COMPOSER),
            gainDb = CustomTags.gainDb(custom),
        )
        Read(track, releaseType, albumArtistTagged = taggedAlbumArtist.isNotBlank())
    }.getOrElse {
        unreadable.merge("${file.extension.lowercase()} (${it.logName()})", 1, Int::plus)
        null
    }

    /**
     * Albums are derived from the tags, the way the Artists list already is.
     * [modifiedMs] is each track's file date, [releaseTypes] what its tags say
     * its album is: the most specific any of the album's songs says.
     */
    private fun albumsFrom(
        tracks: List<Track>,
        modifiedMs: Map<String, Long>,
        releaseTypes: Map<String, ReleaseType>,
    ): List<Album> =
        tracks.groupBy { it.albumId }
            .mapNotNull { (id, group) ->
                if (id == null) return@mapNotNull null
                val first = group.first()
                Album(
                    id = id,
                    title = first.album,
                    artist = first.albumArtist,
                    coverArtId = group.firstNotNullOfOrNull { it.coverArtId },
                    durationMs = group.sumOf { it.durationMs },
                    songCount = group.size,
                    year = group.firstNotNullOfOrNull { it.year },
                    releaseDate = 0L,
                    // Newest file in the album, so "Recently Added" means what it
                    // does everywhere else.
                    createdMs = group.mapNotNull { modifiedMs[it.id] }.maxOrNull() ?: 0L,
                    releaseType = group.mapNotNull { releaseTypes[it.id] }
                        .filter { it != ReleaseType.ALBUM }
                        .minByOrNull { it.specificity } ?: ReleaseType.ALBUM,
                )
            }

    override suspend fun taggedLyrics(trackId: String): String? = withContext(Dispatchers.IO) {
        PhoneFiles.fileOf(trackId)?.let { CustomTags.lyrics(CustomTags.read(it)) }
    }

    /**
     * The tagged album artist, else Various Artists for a compilation, else the
     * song's own artist. Apple Music marks a compilation with its checkbox alone
     * and leaves Album Artist blank: read as the song's artist, a soundtrack
     * would split into a one-song album under every performer on it.
     */
    internal fun albumArtistOf(tagged: String, artist: String, compilation: Boolean): String =
        tagged.ifBlank { if (compilation) VARIOUS_ARTISTS else artist }

    /**
     * Songs whose files name no album artist, given one per album: the songs of
     * one folder with one album title are one album. Various Artists if any of
     * them is marked a compilation (see [albumArtistOf]), else the artist every
     * one of them is credited to ("Josh Groban" over "Josh Groban Feat. Faith
     * Hill"), else Various Artists. Read song by song, each credit was an album
     * of its own.
     */
    internal fun withAlbumArtists(tracks: List<Track>, untagged: Set<String>): List<Track> {
        val settled = HashMap<String, Track>()
        tracks.filter { it.id in untagged }
            .groupBy { PhoneFiles.pathOf(it.id)?.substringBeforeLast('/') to it.album.lowercase() }
            .values
            .forEach { album ->
                val compilation = album.any { it.albumArtist == VARIOUS_ARTISTS }
                val artist = if (compilation) VARIOUS_ARTISTS else sharedArtist(album.map { it.artist })
                album.forEach { settled[it.id] = it.copy(albumArtist = artist, albumId = albumId(artist, it.album)) }
            }
        return if (settled.isEmpty()) tracks else tracks.map { settled[it.id] ?: it }
    }

    /** The one of [artists] that every other begins with as a whole name, else Various Artists. */
    internal fun sharedArtist(artists: List<String>): String =
        artists.distinct().sortedBy { it.length }.firstOrNull { shared ->
            artists.all { it.equals(shared, ignoreCase = true) || it.startsWithName(shared) }
        } ?: VARIOUS_ARTISTS

    private fun String.startsWithName(name: String): Boolean =
        length > name.length && startsWith(name, ignoreCase = true) && !this[name.length].isLetterOrDigit()

    /**
     * Text the tag reader decoded as Latin-1 though the file holds UTF-8
     * ("KÃ¼ssen" for "Küssen", from some m4a files), decoded again as UTF-8.
     * Only text made wholly of Latin-1 characters whose bytes are whole, valid
     * UTF-8: real Latin-1 text almost never is.
     */
    internal fun repaired(text: String): String {
        if (text.none { it.code >= 0x80 } || text.any { it.code > 0xFF }) return text
        return runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(text.toByteArray(Charsets.ISO_8859_1)))
                .toString()
        }.getOrDefault(text)
    }

    internal fun albumId(albumArtist: String, album: String): String =
        PhoneFiles.ID_PREFIX + "album/" + albumArtist.lowercase() + "/" + album.lowercase()

    private const val UNKNOWN_ARTIST = "Unknown Artist"
    internal const val VARIOUS_ARTISTS = "Various Artists"
    private const val PROGRESS_EVERY = 25
    private const val TAG = "AmpLocal"
}
