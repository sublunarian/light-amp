package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import com.sublunar.amp.data.nameKey
import com.sublunar.amp.data.sortName
import com.sublunar.amp.data.sortNameKey
import com.sublunar.amp.ui.components.indexLetterOf
import kotlinx.coroutines.flow.MutableStateFlow
import com.sublunar.amp.data.titleKey
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ROW_TYPE
import com.sublunar.amp.ui.components.SelectionState
import com.sublunar.amp.ui.components.rememberSelection
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SimpleLightScreen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.sublunar.amp.App
import com.sublunar.amp.data.DownloadQueue
import com.sublunar.amp.data.Downloader
import com.sublunar.amp.data.Track
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.OfflineMode
import com.sublunar.amp.data.ShelfSort
import com.sublunar.amp.data.formatBytes
import com.sublunar.amp.data.formatGb
import com.sublunar.amp.data.primaryAlbumArtist
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.EmptyState
import com.sublunar.amp.ui.components.HeaderAction
import com.sublunar.amp.ui.components.LibraryList
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.components.TitleCard
import com.sublunar.amp.ui.components.TrackRow
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.px
import com.thelightphone.sdk.SealedLightActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar

/** One downloaded or queued song: where it's from, what it's filed under, and the room it takes. */
private class DownloadedSong(
    val source: MusicSource,
    val id: String,
    val title: String,
    val artist: String,
    /** Which of its source's libraries it's from: its album's, or blank where that isn't known. */
    val library: String,
    /** Its album's id, or its own where it has none, so it groups alone. */
    val albumKey: String,
    val album: String,
    val disc: Int,
    val number: Int,
    val bytes: Long,
    /** One its server's Auto-Download wants: removed, it would come back. */
    val kept: Boolean,
    /** Its place in the download queue; 0 for one downloaded. */
    val position: Int = 0,
) {
    // Worked out once each: a comparator asking for them would ask n log n times.
    val artistOrder = sortNameKey(artist)
    val albumOrder = titleKey(album)
    val titleOrder = nameKey(title)

    fun within(sourceId: String?, library: String?) =
        (sourceId == null || source.id == sourceId) && (library == null || this.library == library)
}

/** A row that opens to more: a source, one of its libraries, or an artist. Its [key] is what picking it holds. */
private class DownloadedGroup(
    val key: String,
    val title: String,
    val subtitle: String,
    val songs: List<DownloadedSong>,
    /** Its place on the A–Z strip, on a page of artists; null on the others, which are short. */
    val letter: Char?,
    val open: SimpleLightScreen<*>.() -> Unit,
)

/**
 * The rows a page shows for the songs within [sourceId] and [library] (null
 * for any): sources while there are several, then a source's libraries while it
 * has several, then artists. A level with one row is passed straight through.
 * [queued]: the songs are the download queue's, and each row opens to its part of it.
 */
private fun groupsOf(
    songs: List<DownloadedSong>,
    sourceId: String? = null,
    library: String? = null,
    queued: Boolean = false,
): List<DownloadedGroup> {
    val scoped = songs.filter { it.within(sourceId, library) }
    if (scoped.isEmpty()) return emptyList()
    val sources = scoped.groupBy { it.source }
    if (sourceId == null && sources.size > 1) {
        return sources.map { (source, theirs) ->
            val libraries = theirs.map { it.library }.distinct().map { libraryName(source, it) }.sortedBy { titleKey(it) }
            DownloadedGroup(
                key = "s\u0000${source.id}",
                title = source.name,
                subtitle = if (libraries.size > 1) andMore(libraries) else songCount(theirs.size),
                songs = theirs,
                letter = null,
            ) { go { DownloadedLevelScreen(it, source.name, source.id, queued = queued) } }
        }.sortedBy { titleKey(it.title) }
    }
    val source = sources.keys.single()
    val libraries = scoped.groupBy { it.library }
    if (library == null && libraries.size > 1) {
        return libraries.map { (key, theirs) ->
            val name = libraryName(source, key)
            DownloadedGroup(
                key = "l\u0000${source.id}\u0000$key",
                title = name,
                subtitle = andMore(theirs.map { it.artist }.distinct()),
                songs = theirs,
                letter = null,
            ) { go { DownloadedLevelScreen(it, name, source.id, key, queued) } }
        }.sortedBy { titleKey(it.title) }
    }
    val only = libraries.keys.single()
    return scoped.groupBy { it.artist }.map { (artist, theirs) ->
        DownloadedGroup(
            key = "a\u0000${source.id}\u0000$only\u0000$artist",
            title = artist,
            subtitle = andMore(theirs.distinctBy { it.albumKey }.map { it.album }.sortedBy { titleKey(it) }),
            songs = theirs,
            letter = indexLetterOf(sortName(artist)),
        ) { go { DownloadedArtistScreen(it, source.id, only, artist, queued) } }
    }.sortedBy { it.songs.first().artistOrder }
}

/** A library's name as its server gives it; blank (not recorded) or one since gone reads as Other. */
private fun libraryName(source: MusicSource, key: String): String =
    source.libraries.firstOrNull { it.id == key }?.name ?: "Other"

/** "First and 2 more". */
private fun andMore(names: List<String>): String =
    names.first() + if (names.size > 1) " and ${names.size - 1} more" else ""

/**
 * A level's rows under its All Songs: picked, All Songs picks every row, the
 * way to clear the lot. [allSize] is what All Songs says at its right.
 */
private fun LazyListScope.levelRows(
    screen: SimpleLightScreen<*>,
    groups: List<DownloadedGroup>,
    selection: SelectionState,
    allSize: String,
    /** Each row's song count at its right rather than its size: the queue's, not yet on the phone. */
    queued: Boolean,
    openAll: () -> Unit,
) {
    val everyKey = groups.map { it.key }.toSet()
    item(key = "all-songs") {
        val all = everyKey.isNotEmpty() && selection.selected.containsAll(everyKey)
        // As tall as the rows under it, with nothing on its second line.
        SizedRow("All Songs", sizeText = allSize, keepSubtitleLine = true, selected = if (selection.active) all else null) {
            if (selection.active) selection.set(if (all) emptySet() else everyKey) else openAll()
        }
    }
    items(groups, key = { it.key }) { group ->
        SizedRow(
            title = group.title,
            subtitle = group.subtitle,
            sizeText = if (queued) songCount(group.songs.size) else formatBytes(group.songs.sumOf { it.bytes }),
            selected = if (selection.active) group.key in selection.selected else null,
        ) {
            if (selection.active) selection.toggle(group.key) else group.open(screen)
        }
    }
}

/** The A–Z strip's letters for [groups]: artists only. */
private fun lettersOf(groups: List<DownloadedGroup>): List<Char> =
    if (groups.isNotEmpty() && groups.all { it.letter != null }) groups.map { it.letter!! } else emptyList()

/**
 * Downloaded Music: whether downloading is working, what is coming, and what
 * is on the phone and the room it takes — All Songs, then by source, library
 * and artist (see [groupsOf]), down to albums and their songs. EDIT picks some to remove.
 */
class DownloadsOverviewScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val progress by App.downloader.progress.collectAsState()
        val downloadedIds by App.library.downloadedTrackIds.collectAsState()
        val paused by App.settings.downloadsPaused.state.collectAsState()
        val sources by App.settings.sources.state.collectAsState()
        val active by App.settings.activeSource.state.collectAsState()
        val limit by App.settings.downloadLimit.state.collectAsState()
        val reserve by App.cacheReserve.bytes.collectAsState()
        val holds by App.downloader.holds.collectAsState()
        // Last open's answers until this one's are in, so the page draws at once.
        var queued by remember { mutableStateOf(lastQueued) }
        var bytes by remember { mutableStateOf(lastBytes) }
        // Read again as the queue moves and as downloads land or go, off the frame.
        LaunchedEffect(progress.pending, progress.completed, downloadedIds, sources) {
            val read = withContext(Dispatchers.IO) { App.downloader.queued().size to App.downloads.usedBytesEverywhere() }
            queued = read.first
            bytes = read.second
            lastQueued = read.first
            lastBytes = read.second
        }
        val loaded = rememberDownloadedSongs()
        val songs = loaded.orEmpty()
        val (sort, reversed) = shelfSortOf(queued = false)
        val groups = remember(songs, sort, reversed) { groupsOf(songs).groupsInOrder(sort, reversed) }
        val letters = remember(groups) { if (sort.byName(reversed)) lettersOf(groups) else emptyList() }
        val selection = rememberSelection("downloads")
        val severalServers = sources.count { it.supportsDownloads } > 1
        val unmet = sources.filter { it.supportsDownloads && !it.downloadFormatAvailable }
        val refused = sources.filter { holds[it.id] is Downloader.Hold.Refused && it !in unmet }
        val parked = sources.filter { holds[it.id] is Downloader.Hold.Parked && it !in unmet }
        val waiting = queued ?: 0
        val problems = unmet.size + refused.size + parked.size
        val downloading = progress.active || paused
        // Headed only while something is moving or stuck: otherwise the page is the downloads alone.
        val headed = downloading || waiting > 0 || problems > 0

        val pick = { picked: Set<String> -> groups.filter { it.key in picked }.flatMap { it.songs } }
        val everyKey = remember(groups) { groups.map { it.key }.toSet() }
        // One server holding everything while there are others: the list skips the
        // sources, so the header says whose downloads these are.
        val onlyHolder = songs.map { it.source }.distinctBy { it.id }.singleOrNull()?.name?.takeIf { severalServers }
        DownloadedPage(
            "Downloaded Music",
            selection,
            groups.isNotEmpty(),
            pick,
            subtitle = onlyHolder,
            everything = { it.containsAll(everyKey) },
        ) {
                // Blank until the first read: "nothing downloaded" would be wrong for that second.
                if (loaded == null || queued == null) return@DownloadedPage
                val nothingToShow = songs.isEmpty() && waiting == 0 && !progress.active &&
                    unmet.isEmpty() && refused.isEmpty() && parked.isEmpty()
                if (nothingToShow) {
                    EmptyState("Nothing downloaded yet.\nHold a song, album or artist and choose Download.")
                    return@DownloadedPage
                }
                val downloadedHeading = headed && songs.isNotEmpty()
                val aboveArtists = (if (songs.isNotEmpty()) 1 else 0) + if (selection.active) 0 else
                    listOf(headed, downloading || waiting > 0, downloadedHeading).count { it } + problems
                IndexedList("downloads-overview", letters, headerCount = aboveArtists) {
                  // While picking, only what can be picked: All Songs and the rows under it.
                  if (!selection.active) {
                    if (headed) item(key = "downloading-label") { SectionLabel("Downloading", dim = false, startPx = 0) }
                    downloadProblems(this@DownloadsOverviewScreen, unmet, refused, parked, holds)
                    // Opens what's waiting; the button at its right pauses and resumes.
                    if (downloading || waiting > 0) {
                        item(key = "status") {
                            val heldError = progress.error.takeIf { progress.currentSource == null }
                            TextRow(
                                title = progress.currentTitle ?: if (downloading) "Downloading" else "Waiting",
                                subtitle = if (!downloading) "${"%,d".format(waiting)} waiting" else listOfNotNull(
                                    when {
                                        paused -> "Paused"
                                        heldError != null -> heldError
                                        else -> "Downloading"
                                    },
                                    progress.currentSource.takeIf { severalServers && !paused && heldError == null },
                                    "${"%,d".format(progress.pending)} left".takeIf { progress.pending > 1 },
                                ).joinToString(" · "),
                                onClick = { go { DownloadQueueScreen(it) } },
                                trailing = if (!downloading) null else {
                                    {
                                        AppIcon(
                                            if (paused) AppIcons.PlayArrow else AppIcons.Pause,
                                            size = px(38),
                                            // Room around it to land a finger, kept off its right so it lines up as before.
                                            modifier = Modifier
                                                .appClickable { App.downloader.setUserPaused(!paused) }
                                                .padding(start = px(48), top = px(24), bottom = px(24)),
                                        )
                                    }
                                },
                            )
                        }
                    }
                    if (downloadedHeading) item(key = "downloaded-label") { SectionLabel("Downloaded", dim = false, startPx = 0) }
                  }
                    if (songs.isNotEmpty()) {
                        levelRows(
                            this@DownloadsOverviewScreen,
                            groups,
                            selection,
                            allSize = "${formatGb(bytes ?: songs.sumOf { it.bytes })} of ${formatGb(limit - reserve)}",
                            queued = false,
                        ) { go { DownloadedSongsScreen(it, "All Songs") } }
                    }
                }
        }
    }
}

/**
 * What's waiting to download, laid out as Downloaded Music is: All Songs in the
 * order they'll come, then by source, library and artist (see [groupsOf]).
 * EDIT picks some to clear from the queue.
 */
class DownloadQueueScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val sources by App.settings.sources.state.collectAsState()
        val loaded = rememberQueuedSongs()
        val songs = loaded.orEmpty()
        val (sort, reversed) = shelfSortOf(queued = true)
        val groups = remember(songs, sort, reversed) { groupsOf(songs, queued = true).groupsInOrder(sort, reversed) }
        val letters = remember(groups) { if (sort.byName(reversed)) lettersOf(groups) else emptyList() }
        val selection = rememberSelection("download-queue")
        // As on Downloaded Music: whose these are, when the list skips the sources.
        val onlyHolder = songs.map { it.source }.distinctBy { it.id }.singleOrNull()?.name
            ?.takeIf { sources.count { it.supportsDownloads } > 1 }
        DownloadedPage(
            "Download Queue",
            selection,
            groups.isNotEmpty(),
            { picked -> groups.filter { it.key in picked }.flatMap { it.songs } },
            subtitle = onlyHolder,
            queued = true,
        ) {
            if (loaded == null) return@DownloadedPage
            if (songs.isEmpty()) {
                EmptyState("Nothing waiting to download.")
                return@DownloadedPage
            }
            IndexedList("download-queue", letters, headerCount = 1) {
                levelRows(this@DownloadQueueScreen, groups, selection, allSize = songCount(songs.size), queued = true) {
                    go { DownloadedSongsScreen(it, "All Songs", queued = true) }
                }
            }
        }
    }
}

/** The order Downloaded Music's pages, or the queue's, are in, and whether it is turned round. */
@Composable
private fun shelfSortOf(queued: Boolean): Pair<ShelfSort, Boolean> {
    val sort = (if (queued) App.settings.queueSort else App.settings.downloadedSort).state.collectAsState().value
    val reversed = (if (queued) App.settings.queueSortReversed else App.settings.downloadedSortReversed).state.collectAsState().value
    return sort to reversed
}

/** A–Z, the one order the letter strip follows. */
private fun ShelfSort.byName(reversed: Boolean) = this == ShelfSort.TITLE && !reversed

/** Rows in [sort]: by name as [groupsOf] gives them, largest first, or as soon as their first song comes. */
private fun List<DownloadedGroup>.groupsInOrder(sort: ShelfSort, reversed: Boolean): List<DownloadedGroup> =
    when (sort) {
        ShelfSort.TITLE -> this
        ShelfSort.SIZE -> sortedByDescending { group -> group.songs.sumOf { it.bytes } }
        ShelfSort.QUEUE_ORDER -> sortedBy { group -> group.songs.minOf { it.position } }
    }.let { if (reversed) it.asReversed() else it }

private fun List<DownloadedSong>.songsInOrder(sort: ShelfSort, reversed: Boolean): List<DownloadedSong> =
    when (sort) {
        ShelfSort.TITLE -> sortedBy { it.titleOrder }
        ShelfSort.SIZE -> sortedByDescending { it.bytes }
        ShelfSort.QUEUE_ORDER -> sortedBy { it.position }
    }.let { if (reversed) it.asReversed() else it }

/** More on a Downloaded Music page or the queue's: Edit, where there is something to pick, then Sort by. */
class DownloadsMenuScreen(
    sealed: SealedLightActivity,
    private val title: String,
    private val queued: Boolean,
) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val (sort, reversed) = shelfSortOf(queued)
        ListScreen(onBack = { goBack() }, title = title, headingRows = true) {
            ScrollableList {
                item {
                    TextRow(
                        title = "Sort by",
                        value = sort.label,
                        valueTrailing = { SortArrow(sort.descendingByNature != reversed) },
                        // Leaves with the picker once it's used: a sort is a request to see the list.
                        onClick = { navigateTo({ ShelfSortScreen(it, queued) }, resultCallback = { goBack() }) },
                    )
                }
            }
        }
    }
}

/** "Sort by" for those pages, as the tabs' is: picking one applies it and closes, the current one again reverses it. */
class ShelfSortScreen(sealed: SealedLightActivity, private val queued: Boolean) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val (sort, reversed) = shelfSortOf(queued)
        val options = if (queued) listOf(ShelfSort.QUEUE_ORDER, ShelfSort.TITLE) else listOf(ShelfSort.TITLE, ShelfSort.SIZE)
        ListScreen(
            onBack = { goBack() },
            title = "Sort by",
            subtitle = if (queued) "Download Queue" else "Downloaded Music",
            headingRows = true,
        ) {
            ScrollableList {
                item { SectionLabel("Tap the current sort again to reverse it") }
                items(options) { option ->
                    val selected = option == sort
                    TextRow(
                        title = option.label,
                        onClick = {
                            App.scope.launch {
                                val sortPref = if (queued) App.settings.queueSort else App.settings.downloadedSort
                                val reversedPref = if (queued) App.settings.queueSortReversed else App.settings.downloadedSortReversed
                                if (selected) {
                                    reversedPref.set(!reversed)
                                } else {
                                    sortPref.set(option)
                                    reversedPref.set(false)
                                }
                            }
                            goBack(Unit)
                        },
                        trailing = { if (selected) SortArrow(option.descendingByNature != reversed) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SortArrow(descending: Boolean) {
    AppIcon(if (descending) AppIcons.ArrowDownward else AppIcons.ArrowUpward, size = px(SORT_ARROW_PX))
}

private fun songCount(n: Int): String = if (n == 1) "1 song" else "${"%,d".format(n)} songs"

/** The last read of every page here, so each opens drawn and is brought up to date after; null before the first. */
private val downloadedSongsRead = MutableStateFlow<List<DownloadedSong>?>(null)
private val queuedSongsRead = MutableStateFlow<List<DownloadedSong>?>(null)
private var lastQueued: Int? = null
private var lastBytes: Long? = null

/** Every downloaded song, artists by name, then albums, then running order: read again as downloads land or go. */
@Composable
private fun rememberDownloadedSongs(): List<DownloadedSong>? {
    val ids by App.library.downloadedTrackIds.collectAsState()
    val progress by App.downloader.progress.collectAsState()
    val sources by App.settings.sources.state.collectAsState()
    val songs by downloadedSongsRead.collectAsState()
    LaunchedEffect(ids, progress.completed, sources) {
        downloadedSongsRead.value = withContext(Dispatchers.IO) { downloadedSongs() }
    }
    return songs
}

private suspend fun downloadedSongs(): List<DownloadedSong> {
    val files = App.downloadFilesBySource()
    // The phone's own music is no download: nothing to list or remove.
    return App.downloadsBySource().filter { it.first.hasServer }.flatMap { (source, tracks) ->
        val fileOf = files[source.id].orEmpty().associateBy { it.trackId }
        songsOf(source, tracks, bytesOf = { fileOf[it.id]?.bytes ?: 0L })
    }.sortedWith(compareBy({ it.artistOrder }, { it.albumOrder }, { it.disc }, { it.number }))
}

/** Everything waiting to download, in the order it will come. */
@Composable
private fun rememberQueuedSongs(): List<DownloadedSong>? {
    val progress by App.downloader.progress.collectAsState()
    val sources by App.settings.sources.state.collectAsState()
    val songs by queuedSongsRead.collectAsState()
    LaunchedEffect(progress.pending, progress.completed, sources) {
        queuedSongsRead.value = withContext(Dispatchers.IO) { queuedSongs(sources) }
    }
    return songs
}

@Composable
private fun rememberSongs(queued: Boolean): List<DownloadedSong>? =
    if (queued) rememberQueuedSongs() else rememberDownloadedSongs()

private suspend fun queuedSongs(sources: List<MusicSource>): List<DownloadedSong> {
    val byId = sources.associateBy { it.id }
    val picked = App.downloader.queueWithCurrent()
    val positionOf = picked.withIndex().associate { (i, it) -> it.entry.key to i }
    return picked.groupBy { it.entry.sourceId }.flatMap { (sourceId, entries) ->
        val source = byId[sourceId] ?: return@flatMap emptyList()
        // What was asked for by hand carries its song; what Auto-Download queued, its id alone.
        val carried = entries.mapNotNull { it.entry.track }
        val read = App.tracksOf(source, entries.filter { it.entry.track == null }.map { it.entry.trackId })
        songsOf(source, carried + read, positionOf = { positionOf[DownloadQueue.Key(sourceId, it.id)] ?: 0 })
    }.sortedBy { it.position }
}

/** [tracks] of [source] as rows here: filed under their libraries, and whether Auto-Download would fetch each again. */
private suspend fun songsOf(
    source: MusicSource,
    tracks: List<Track>,
    bytesOf: (Track) -> Long = { 0L },
    positionOf: (Track) -> Int = { 0 },
): List<DownloadedSong> {
    val libraryOf = App.albumLibraries(source, tracks.mapNotNull { it.albumId }.toSet())
    val wanted: (String) -> Boolean = when (source.offlineMode) {
        OfflineMode.ALL -> { _ -> true }
        OfflineMode.FAVORITES -> App.downloader.autoKept(source.id)?.let { set -> { id: String -> id in set } } ?: { _ -> false }
        OfflineMode.MANUAL -> { _ -> false }
    }
    return tracks.map { track ->
        val library = track.albumId?.let { libraryOf[it] }.orEmpty()
        DownloadedSong(
            source = source,
            id = track.id,
            title = track.title,
            artist = track.primaryAlbumArtist(),
            library = library,
            albumKey = track.albumId ?: track.id,
            album = track.album.ifBlank { track.title },
            disc = track.discNumber ?: 0,
            number = track.trackNumber ?: 0,
            bytes = bytesOf(track),
            // A library switched off in Auto-Download, or hidden, is never fetched again.
            kept = library !in source.autoDownloadSkips && wanted(track.id),
            position = positionOf(track),
        )
    }
}

/**
 * A Downloaded Music page: its header, and a bar below with EDIT at the left
 * where there is something to pick. While picking, the count is above and the
 * bin below, once something is picked. [pick] turns the picked rows' keys into
 * their songs.
 */
@Composable
private fun SimpleLightScreen<*>.DownloadedPage(
    title: String,
    selection: SelectionState,
    hasRows: Boolean,
    pick: (Set<String>) -> List<DownloadedSong>,
    /** Whether a pick is every download there is: then the bin clears them all, files the index lost included. */
    everything: (Set<String>) -> Boolean = { false },
    /** A second line under [title], in the header's two-line card. */
    subtitle: String? = null,
    /** The download queue's: the bin clears the picked from it rather than removing downloads. */
    queued: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // The library's grey for the lines under the names.
    PlayerTheme(library = true) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (selection.active) {
                AppHeader(
                    leftAction = HeaderAction(AppIcons.Close) { selection.clear() },
                    title = if (selection.count == 0) "Select" else "${selection.count} selected",
                )
            } else {
                AppHeader(
                    onBack = { goBack() },
                    title = title.takeIf { subtitle == null },
                    titleContent = subtitle?.let { { TitleCard(title, it) } },
                    fitTitle = true,
                    // More, as the library's pages have: Sort by.
                    rightAction = HeaderAction(AppIcons.Sort) {
                        go { DownloadsMenuScreen(it, title, queued) }
                    },
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.fillMaxSize()) { content() }
            }
            if (selection.active) {
                SelectionBar(
                    selection,
                    onDelete = {
                        when {
                            queued -> confirmClearing(pick(selection.selected), selection)
                            everything(selection.selected) -> confirmRemovingAll(selection)
                            else -> confirmRemoval(pick(selection.selected), selection)
                        }
                    }.takeIf { selection.count > 0 },
                    onAdd = null,
                )
            } else {
                // The bar stays with nothing to pick, so the list and its A–Z strip keep their height.
                LightBottomBar(
                    // EDIT at the left, where the bin then stands: an empty end slot keeps it there.
                    items = if (hasRows) listOf(LightBarButton.Text(text = "EDIT", onClick = { selection.begin() }), null) else emptyList(),
                )
            }
        }
    }
}

/** All Songs picked: every source's downloads and folders go, and the queue with them — see App.deleteAllDownloads. */
private fun SimpleLightScreen<*>.confirmRemovingAll(selection: SelectionState) {
    confirm(
        "Are you sure you want to remove all downloads?",
        detail = "This removes every source's downloaded music from this phone and clears the download queue. " +
            "Your libraries on the servers are untouched. Auto-Download will download what it's set to again.",
        onBack = { selection.clear() },
    ) {
        selection.clear()
        App.scope.launch { App.deleteAllDownloads() }
    }
}

/** The bin's question; yes takes them off the phone. */
private fun SimpleLightScreen<*>.confirmRemoval(songs: List<DownloadedSong>, selection: SelectionState) {
    if (songs.isEmpty()) return
    val kept = songs.count { it.kept }
    confirm(
        if (songs.size == 1) "Are you sure you want to remove this download?"
        else "Are you sure you want to remove these ${"%,d".format(songs.size)} downloads?",
        detail = listOfNotNull(
            "This removes them from this phone. Your library on the server is untouched.",
            "Auto-Download will download ${if (kept == songs.size) "them" else "$kept of them"} again: change that in Auto-Download."
                .takeIf { kept > 0 },
        ).joinToString(" "),
        onBack = { selection.clear() },
    ) {
        selection.clear()
        App.scope.launch {
            songs.groupBy { it.source }.forEach { (source, theirs) -> App.downloader.removeFrom(source, theirs.map { it.id }) }
        }
    }
}

/** The bin's question on the Download Queue; yes clears them from it. */
private fun SimpleLightScreen<*>.confirmClearing(songs: List<DownloadedSong>, selection: SelectionState) {
    if (songs.isEmpty()) return
    val kept = songs.count { it.kept }
    confirm(
        if (songs.size == 1) "Are you sure you want to clear this song from the queue?"
        else "Are you sure you want to clear these ${"%,d".format(songs.size)} songs from the queue?",
        detail = listOfNotNull(
            "What's already downloaded stays.",
            "Auto-Download will queue ${if (kept == songs.size) "them" else "$kept of them"} again: change that in Auto-Download."
                .takeIf { kept > 0 },
        ).joinToString(" "),
        onBack = { selection.clear() },
    ) {
        selection.clear()
        songs.groupBy { it.source }.forEach { (source, theirs) -> App.downloader.cancelQueued(source.id, theirs.map { it.id }) }
    }
}

/** A row of Downloaded Music: its name, what is in it, and the room it takes at the right of both. */
@Composable
private fun SizedRow(
    title: String,
    subtitle: String = "",
    bytes: Long = 0L,
    sizeText: String = formatBytes(bytes),
    /** A two-line row's height and layout though [subtitle] is blank. */
    keepSubtitleLine: Boolean = false,
    selected: Boolean? = null,
    onClick: () -> Unit,
) {
    TrackRow(
        title = title,
        subtitle = subtitle,
        keepSubtitleLine = keepSubtitleLine,
        coverArtId = null,
        onClick = onClick,
        selected = selected,
        artworkHidden = true,
        trailing = if (sizeText.isEmpty()) null else {
            {
                // As large and as white as the names, on the name's line: half the
                // line under it above the row's middle, where there is one.
                AppText(
                    sizeText,
                    pxSp(ROW_TYPE.titlePx),
                    lineHeight = pxSp(ROW_TYPE.titleLinePx),
                    modifier = Modifier
                        .padding(start = px(SIZE_GAP_PX))
                        .offset(y = if (subtitle.isBlank() && !keepSubtitleLine) 0.dp else -px(ROW_TYPE.subLinePx) / 2),
                    role = ROW_TYPE.titleRole,
                    maxLines = 1,
                )
            }
        },
    )
}

/** Between a row's name and its size. */
private const val SIZE_GAP_PX = 32

/** One source's downloads by library, or one library's by artist — see [groupsOf]. */
class DownloadedLevelScreen(
    sealed: SealedLightActivity,
    private val title: String,
    private val sourceId: String,
    private val library: String? = null,
    private val queued: Boolean = false,
) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val all = rememberSongs(queued).orEmpty()
        val (sort, reversed) = shelfSortOf(queued)
        val groups = remember(all, sort, reversed) { groupsOf(all, sourceId, library, queued).groupsInOrder(sort, reversed) }
        val letters = remember(groups) { if (sort.byName(reversed)) lettersOf(groups) else emptyList() }
        val page = "downloads:$queued:$sourceId:$library"
        val selection = rememberSelection(page)
        DownloadedPage(title, selection, groups.isNotEmpty(), { picked -> groups.filter { it.key in picked }.flatMap { it.songs } }, queued = queued) {
            IndexedList(page, letters, headerCount = 1) {
                val songs = groups.flatMap { it.songs }
                val allSize = if (queued) songCount(songs.size) else formatBytes(songs.sumOf { it.bytes })
                levelRows(this@DownloadedLevelScreen, groups, selection, allSize, queued) {
                    go { DownloadedSongsScreen(it, "All Songs", sourceId, library, queued = queued) }
                }
            }
        }
    }
}

/** One artist's downloaded albums, each opening to its songs. */
class DownloadedArtistScreen(
    sealed: SealedLightActivity,
    private val sourceId: String,
    private val library: String,
    private val artist: String,
    private val queued: Boolean = false,
) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val all = rememberSongs(queued).orEmpty()
        val (sort, reversed) = shelfSortOf(queued)
        val albums = remember(all, sort, reversed) {
            val found = all.filter { it.within(sourceId, library) && it.artist == artist }.groupBy { it.albumKey }.toList()
            when (sort) {
                ShelfSort.TITLE -> found.sortedBy { titleKey(it.second.first().album) }
                ShelfSort.SIZE -> found.sortedByDescending { (_, songs) -> songs.sumOf { it.bytes } }
                ShelfSort.QUEUE_ORDER -> found.sortedBy { (_, songs) -> songs.minOf { it.position } }
            }.let { if (reversed) it.asReversed() else it }
        }
        val page = "downloads:$queued:$sourceId:$library:$artist"
        val selection = rememberSelection(page)
        DownloadedPage(artist, selection, albums.isNotEmpty(), { picked -> albums.filter { it.first in picked }.flatMap { it.second } }, queued = queued) {
            LibraryList(anchor = page) {
                items(albums, key = { it.first }) { (key, songs) ->
                    SizedRow(
                        title = songs.first().album,
                        subtitle = if (queued) "" else songCount(songs.size),
                        sizeText = if (queued) songCount(songs.size) else formatBytes(songs.sumOf { it.bytes }),
                        selected = if (selection.active) key in selection.selected else null,
                    ) {
                        if (selection.active) selection.toggle(key)
                        else go { DownloadedSongsScreen(it, songs.first().album, sourceId, library, key, queued) }
                    }
                }
            }
        }
    }
}

/**
 * Downloaded songs, each with the room it takes: all within [sourceId] and
 * [library] (null for any) in the page's sort, or with [albumKey] one album's in running order.
 */
class DownloadedSongsScreen(
    sealed: SealedLightActivity,
    private val title: String,
    private val sourceId: String? = null,
    private val library: String? = null,
    private val albumKey: String? = null,
    /** The download queue's songs rather than what's downloaded. */
    private val queued: Boolean = false,
) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val all = rememberSongs(queued).orEmpty()
        val (sort, reversed) = shelfSortOf(queued)
        val songs = remember(all, sort, reversed) {
            val within = all.filter { it.within(sourceId, library) }
            // An album keeps its own order: a record plays as it was cut.
            if (albumKey != null) within.filter { it.albumKey == albumKey } else within.songsInOrder(sort, reversed)
        }
        // By name, one run, so the A–Z strip; an album's own order and the others have none.
        val letters = remember(songs) {
            if (albumKey == null && sort.byName(reversed)) songs.map { indexLetterOf(titleKey(it.title)) } else emptyList()
        }
        val page = "downloads:songs:$queued:$sourceId:$library:$albumKey"
        val selection = rememberSelection(page)
        val key = { song: DownloadedSong -> "${song.source.id}\u0000${song.id}" }
        DownloadedPage(title, selection, songs.isNotEmpty(), { picked -> songs.filter { key(it) in picked } }, queued = queued) {
            IndexedList(page, letters, headerCount = 0) {
                items(songs, key = key) { song ->
                    SizedRow(
                        title = song.title,
                        // Not on the phone yet: nothing to size. Its artist, where the list is the whole queue.
                        subtitle = if (queued && albumKey == null) song.artist else "",
                        sizeText = if (queued) "" else formatBytes(song.bytes),
                        selected = if (selection.active) key(song) in selection.selected else null,
                    ) {
                        if (selection.active) selection.toggle(key(song))
                    }
                }
            }
        }
    }
}
