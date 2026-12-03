package com.sublunar.amp.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.sublunar.amp.data.Holdings
import com.sublunar.amp.data.RowMark
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.sublunar.amp.ui.components.ROW_TYPE
import com.sublunar.amp.ui.components.TabGlyphs
import com.sublunar.amp.ui.components.INNER_GLYPH_PX
import com.sublunar.amp.ui.components.LIST_EDGE_PX
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.sublunar.amp.App
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.Album
import com.sublunar.amp.data.HomeCategory
import com.sublunar.amp.data.titleKey
import com.sublunar.amp.data.LayoutMode
import com.sublunar.amp.data.SyncState
import com.sublunar.amp.data.TagFilter
import com.sublunar.amp.data.among
import com.sublunar.amp.data.shuffled
import com.sublunar.amp.source.PhoneAccess
import com.sublunar.amp.source.PhoneLibrary
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.AlbumGrid
import com.sublunar.amp.ui.components.AlphabetIndex
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ArtistRow
import com.sublunar.amp.ui.components.HeaderAction
import com.sublunar.amp.ui.components.LIST_LEAD_PX
import androidx.compose.ui.graphics.vector.ImageVector
import com.sublunar.amp.ui.components.ROW_ACTION_ICON_PX
import com.sublunar.amp.ui.components.ROW_GAP_PX
import com.sublunar.amp.ui.components.INDEX_STRIP_PX
import com.sublunar.amp.ui.components.LatestList
import com.sublunar.amp.ui.components.ListScrollBar
import com.sublunar.amp.ui.components.PlayAllRow
import com.sublunar.amp.ui.components.SCROLLBAR_LANE_PX
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.SelectionHeader
import com.sublunar.amp.ui.components.ShuffleRow
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.TitleCard
import com.sublunar.amp.ui.components.TrackRow
import com.sublunar.amp.ui.components.indexLetterOf
import com.sublunar.amp.ui.components.rememberGridAnchor
import com.sublunar.amp.ui.components.rememberLatest
import com.sublunar.amp.ui.components.rememberListAnchor
import com.sublunar.amp.ui.components.rememberScrollTarget
import com.sublunar.amp.ui.components.rememberSelection
import com.sublunar.amp.ui.components.rowClickable
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.sublunar.amp.ui.components.appClickable
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.rememberPermissionRequestLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class LibraryTab(val title: String) {
    PLAYLISTS("Playlists"),
    ARTISTS("Artists"),
    SONGS("Songs"),
    ALBUMS("Albums"),
}

/**
 * The library: a tab list, search or Simplified's index, over the bottom bar.
 * Drawn by the root screen, so everything it opens is pushed from there.
 */
@Composable
fun SimpleLightScreen<*>.LibraryShell() {
    val currentTab by LibraryNav.currentTab.collectAsState()
    val libraryIndex by LibraryNav.libraryIndex.collectAsState()
    val indexPage by LibraryNav.indexPage.collectAsState()
    val searchActive by LibraryNav.searchActive.collectAsState()
    val typing by LibraryNav.typing.collectAsState()
    PlayerTheme(library = true) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f)) {
                if (searchActive) {
                    SearchView()
                } else if (libraryIndex) {
                    LibraryIndex()
                } else {
                    TabContent(currentTab)
                }
            }
            val songs = rememberSelection("songs")
            if (songs.active && currentTab == LibraryTab.SONGS && !libraryIndex && !searchActive) {
                SelectionBar(songs) {
                    openSelectionActions(songs.pick(App.sortedSongs.value.items) { it.id }, songs)
                }
            } else if (!searchActive) {
                // Search is a page of its own, with no bar.
                Navbar(
                    current = if (libraryIndex || searchActive) null else currentTab,
                    onSelect = { LibraryNav.tapTab(it) },
                    onSearch = { startSearch() },
                    onNowPlaying = { go { NowPlayingScreen(it) } },
                    onBrowse = { LibraryNav.pressLibrary() },
                    // Only the home list itself: Favorites, Downloaded and Genres keep the way back to it.
                    onHome = libraryIndex && indexPage == IndexPage.HOME,
                )
            }
        }
    }
}

/**
 * One of the four tab lists, with or without the header it normally carries.
 *
 * Search borrows the body without the header — see [SearchView].
 */
@Composable
internal fun SimpleLightScreen<*>.TabContent(tab: LibraryTab, header: Boolean = true) {
    when (tab) {
        LibraryTab.ALBUMS -> AlbumsTab(header)
        LibraryTab.SONGS -> SongsTab(header)
        LibraryTab.ARTISTS -> ArtistsTab(header)
        LibraryTab.PLAYLISTS -> PlaylistsTab(header)
    }
}

/**
 * The header every tab shares: the page's name, More at the right corner (held,
 * Settings), and search beside it. Under Simplified, where the bar holds search,
 * the left corner is the way back to the library index instead.
 */
@Composable
private fun SimpleLightScreen<*>.TabHeader(tab: LibraryTab) {
    val simplified = App.settings.layoutMode.state.collectAsState().value == LayoutMode.SIMPLIFIED
    val liked = likedOnly(tab)
    val title = tabTitle(tab, liked)
    // Ratings decide favorites, and the marks beside a list's rows.
    val marksFavorites = App.settings.rowMark.state.collectAsState().value == RowMark.LIKED
    LaunchedEffect(tab, liked, marksFavorites) {
        if (liked || (marksFavorites && tab != LibraryTab.PLAYLISTS)) App.library.refreshFavoriteRatings()
    }
    // A filter shows as a second line, the title's own staying as it was.
    val filters = tabFilterLine(tab)
    AppHeader(
        title = if (filters == null) title else null,
        titleContent = filters?.let { line -> { TitleCard(title, line) } },
        onBack = if (simplified) ({ LibraryNav.openLibraryIndex(LibraryNav.tabParent) }) else null,
        // Beside the page's menu, as a way of narrowing the list like the sort
        // and filters. Straight to the keyboard: a magnifier is a request to type.
        innerAction = if (simplified) {
            null
        } else {
            HeaderAction(AppIcons.Search, iconPx = INNER_GLYPH_PX) { LibraryNav.openSearch(withKeyboard = true) }
        },
        fitTitle = true,
        rightAction = libraryCornerAction(tab.page),
    )
}

/** The tab, as the page whose modifiers More shows. */
val LibraryTab.page: LibraryPage
    get() = when (this) {
        LibraryTab.ALBUMS -> LibraryPage.ALBUMS
        LibraryTab.SONGS -> LibraryPage.SONGS
        LibraryTab.ARTISTS -> LibraryPage.ARTISTS
        LibraryTab.PLAYLISTS -> LibraryPage.PLAYLISTS
    }

/**
 * The genre a tab has been narrowed to — see [TagFilterScreen].
 *
 * Only the two lists of things a genre describes have one: an artist is not a
 * genre's, and a playlist is whatever was put in it.
 */
@Composable
fun tagFilter(tab: LibraryTab): TagFilter = when (tab) {
    LibraryTab.ALBUMS -> App.albumsTagFilter.collectAsState().value
    LibraryTab.SONGS -> App.songsTagFilter.collectAsState().value
    else -> TagFilter()
}

/**
 * Whether this tab is currently showing only liked items; false for no tab. All
 * three are read whatever the tab, so a caller whose tab changes keeps following
 * — see ARCHITECTURE.md on conditional composable calls.
 */
@Composable
fun likedOnly(tab: LibraryTab?): Boolean {
    val albums = App.settings.likedAlbumsOnly.state.collectAsState().value
    val songs = App.settings.likedSongsOnly.state.collectAsState().value
    val artists = App.settings.likedArtistsOnly.state.collectAsState().value
    return when (tab) {
        LibraryTab.ALBUMS -> albums
        LibraryTab.SONGS -> songs
        LibraryTab.ARTISTS -> artists
        // Nothing likes a playlist.
        LibraryTab.PLAYLISTS, null -> false
    }
}

/** What the tab is called: "Favorite" in front when only liked items show. The other filters get [tabFilterLine]. */
fun tabTitle(tab: LibraryTab, likedOnly: Boolean): String =
    if (likedOnly) "Favorite " + tab.title else tab.title

/**
 * The filters narrowing a tab other than Liked, which the title already names —
 * Downloaded, then the genre and the composer — for the line under it; null with
 * none. On a line of its own, as the title has no room for them.
 */
@Composable
fun tabFilterLine(tab: LibraryTab): String? {
    val downloaded = downloadedOnly(tab)
    val tags = tagFilter(tab)
    val parts = listOfNotNull("Downloaded".takeIf { downloaded }, tags.genre.ifEmpty { null })
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** The header's title for a page under Downloaded, saying so as [tabFilterLine] does; null for any other. */
internal fun downloadedTitle(title: String, downloaded: Boolean): (@Composable () -> Unit)? =
    if (downloaded) ({ TitleCard(title, HomeCategory.DOWNLOADED.title) }) else null

/** Whether the active source's music can be read: false only for a phone library not let in yet. */
@Composable
private fun rememberLocalAccess(): Boolean {
    val source = App.source.collectAsState().value
    val sync by App.librarySync.syncState.collectAsState()
    var readable by remember(source.id) { mutableStateOf(true) }
    LaunchedEffect(source.id, sync.lastSyncedMs) {
        readable = source.phoneLibrary?.let { it.access() == PhoneAccess.GRANTED } ?: true
    }
    return readable
}

/**
 * Asks LightOS to let this tool read [phone]'s folder — see lighttool.toml.
 * Does nothing for a source with a server.
 *
 * The launcher is made whatever the source, so this is never a conditional
 * composable call — see ARCHITECTURE.md.
 */
@Composable
internal fun rememberAccessRequest(phone: PhoneLibrary?): () -> Unit {
    val launcher = rememberPermissionRequestLauncher(phone?.permission.orEmpty())
    return { if (phone != null) launcher?.launch() }
}

/**
 * The rows a tab list shows above its content when something needs saying:
 *
 * - Allow Music Access, for a phone library not let in yet. Without it the tab
 *   is simply empty, which reads as "this phone has no music".
 * - Why the last sync gave up. A refused login leaves the cached rows in place,
 *   so this may sit above a library that looks fine and is no longer being
 *   updated. Tapping goes to Settings, the way to the source that needs fixing.
 * - What the sync is doing, while the list it is filling is still [empty]: a
 *   first sync of a large library takes minutes.
 *
 * A list counts them among its header rows, so an A–Z jump and a saved place
 * land on the right row.
 */
@Composable
private fun SimpleLightScreen<*>.libraryNotices(empty: Boolean): List<@Composable () -> Unit> {
    val needsAccess = !rememberLocalAccess()
    val askAccess = rememberAccessRequest(App.source.collectAsState().value.phoneLibrary)
    val sync = App.librarySync.syncState.collectAsState().value
    val error = sync.error
    return buildList<@Composable () -> Unit> {
        if (needsAccess) add { PlayAllRow(AppIcons.Smartphone, "Allow Music Access", onClick = askAccess) }
        if (!error.isNullOrBlank()) add { PlayAllRow(AppIcons.CloudOff, error) { go { SettingsScreen(it) } } }
        if (empty && sync.syncing) add { SectionLabel(syncProgressText(sync.phase)) }
    }
}

private val ALBUMS_PHASE = Regex("""Albums (\d+)/(\d+)""")

/** [SyncState.phase] in words — "Albums 120/1419" reads "Syncing… 120 of 1,419 albums". */
internal fun syncProgressText(phase: String): String {
    val counted = ALBUMS_PHASE.matchEntire(phase)
    if (counted != null) {
        val (done, total) = counted.destructured
        return "Syncing… %,d of %,d albums".format(done.toInt(), total.toInt())
    }
    return if (phase.isBlank()) "Syncing…" else "Syncing… ${phase.replaceFirstChar { it.lowercase() }}"
}

@Composable
private fun SimpleLightScreen<*>.AlbumsTab(header: Boolean = true) {
    val view by App.sortedAlbums.collectAsState()
    val sorted = view.items
    val rows = rememberLatest(sorted)
    val letters = view.letters
    val downloaded = view.narrowing.downloaded
    val reversed by App.settings.albumSortReversed.state.collectAsState()
    val downloadedAlbums by App.library.downloadedAlbumIds.collectAsState()
    val notices = libraryNotices(sorted.isEmpty())
    // Nothing to pick from in an empty list.
    val actionRows = if (sorted.isEmpty()) 0 else 1
    val grid = App.albumGrid.collectAsState().value
    Column(Modifier.fillMaxSize()) {
        if (header) TabHeader(LibraryTab.ALBUMS)
        if (grid) {
            if (header) rememberFolderCoverAsk()?.let { FolderCoverQuestion(it) }
            // Its own anchor, separate from the list's: see rememberGridAnchor.
            val gridState = rememberGridAnchor("tab:albums/grid", headerCount = actionRows + notices.size)
            // No strip: the covers take the width, and AlbumGrid adds its own bar
            // once the list is long.
            Box(modifier = Modifier.weight(1f)) {
                AlbumGrid(
                    albums = sorted,
                    onOpen = { openAlbum(it.id, Parent.Here, downloaded) },
                    onLongPress = { album -> go { AlbumActionsScreen(it, album.id, downloaded = downloaded) } },
                    state = gridState,
                ) {
                    if (actionRows > 0) {
                        item(span = { GridItemSpan(maxLineSpan) }) { RandomAlbumRow(rows, downloaded, tall = false) }
                    }
                    notices.forEach { notice -> item(span = { GridItemSpan(maxLineSpan) }) { notice() } }
                }
            }
        } else {
            IndexedList(
                anchor = "tab:albums",
                // The index only makes sense while the list is in name order.
                letters = letters,
                // The action row and the notices, so the A–Z strip lands on
                // the right album. Counted with or without the page's header:
                // search borrows the list, rows and all.
                headerCount = actionRows + notices.size,
                reversed = reversed,
                asksFolderCovers = header,
            ) {
                if (actionRows > 0) item { RandomAlbumRow(rows, downloaded, tall = true) }
                notices.forEach { notice -> item { notice() } }
                items(sorted.size, key = { rows[it]?.id ?: it }) { i ->
                    val album = rows[i] ?: return@items
                    TrackRow(
                        title = album.title,
                        subtitle = album.artist,
                        coverArtId = album.coverArtId,
                        fallback = AppIcons.Album,
                        downloaded = album.id in downloadedAlbums,
                        liked = App.library.favoriteRule.collectAsState().value.of(album),
                        onClick = { openAlbum(album.id, Parent.Here, downloaded) },
                        onLongClick = { go { AlbumActionsScreen(it, album.id, downloaded = downloaded) } },
                        tall = true,
                    )
                }
            }
        }
    }
}

/**
 * One record off the shelf, at random, played in its own order: an album is a
 * thing someone sequenced. Picks from the list as it stands, so a filter or a
 * search narrows what can come up.
 */
@Composable
private fun SimpleLightScreen<*>.RandomAlbumRow(albums: LatestList<Album>, downloaded: Boolean, tall: Boolean) {
    ShuffleRow("Play Random Album", tallList = tall) {
        val album = albums.items.randomOrNull() ?: return@ShuffleRow
        App.scope.launch {
            // The database read off Main, the player call on it: the player's
            // looper is Main — see PlaybackController.
            val onPhone = if (downloaded) App.library.downloadedTrackIds.value else null
            val queue = App.library.albumQueue(album.id).among(onPhone)
            if (queue.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                App.playback.playQueue(queue, 0)
                go { NowPlayingScreen(it) }
            }
        }
    }
}

/**
 * A library list with the A–Z jump strip down its right edge.
 *
 * [letters] is the bucket for each row (empty to hide the strip — it's meaningless
 * when the list isn't alphabetical). [headerCount] is how many rows sit above the
 * indexed content so a jump lands on the right item, and [anchor] names the list
 * so it can come back to where it was after a visit to another screen.
 */
@Composable
internal fun ColumnScope.IndexedList(
    anchor: String,
    letters: List<Char>,
    headerCount: Int,
    reversed: Boolean = false,
    /** A tab's own list: "Show Folder Covers?" is pinned over its top while it's asked. */
    asksFolderCovers: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberListAnchor(anchor, headerCount)
    val askFolderCovers = if (asksFolderCovers) rememberFolderCoverAsk() else null
    var questionPx by remember { mutableIntStateOf(0) }
    val questionHeight = with(LocalDensity.current) { if (askFolderCovers != null) questionPx.toDp() else 0.dp }
    Box(modifier = Modifier.weight(1f)) {
        val indexed = letters.isNotEmpty()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // Keeps titles clear of whichever bar is down the right edge; without
            // it a long album name ran underneath the letters. The question sits
            // over the top, not above the box, so the strip keeps its height.
            contentPadding = PaddingValues(
                start = px(LIST_EDGE_PX),
                top = questionHeight,
                end = px(if (indexed) INDEX_STRIP_PX else SCROLLBAR_LANE_PX),
            ),
            content = content,
        )
        askFolderCovers?.let { ask ->
            FolderCoverQuestion(ask, Modifier.align(Alignment.TopCenter).onSizeChanged { questionPx = it.height })
        }
        if (!indexed) ListScrollBar(listState)
        // A descending list keeps its index; the strip just reads Z→A to match.
        if (indexed) {
            AlphabetIndex(
                letters = letters,
                target = rememberScrollTarget(listState),
                headerCount = headerCount,
                reversed = reversed,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun SimpleLightScreen<*>.SongsTab(header: Boolean = true) {
    val view by App.sortedSongs.collectAsState()
    val sorted = view.items
    val rows = rememberLatest(sorted)
    val letters = view.letters
    val reversed by App.settings.songSortReversed.state.collectAsState()
    val downloadedIds by App.library.downloadedTrackIds.collectAsState()
    val selection = rememberSelection("songs")
    val notices = libraryNotices(sorted.isEmpty())
    // Nothing to shuffle in an empty list.
    val actionRows = if (sorted.isEmpty()) 0 else 1

    Column(Modifier.fillMaxSize()) {
        if (header) {
            if (selection.active) {
                SelectionHeader(selection)
            } else {
                TabHeader(LibraryTab.SONGS)
            }
        }
        IndexedList(
            anchor = "tab:songs",
            letters = letters,
            headerCount = if (selection.active) 0 else actionRows + notices.size,
            reversed = reversed,
            asksFolderCovers = header,
        ) {
            if (!selection.active) {
                if (actionRows > 0) item {
                    ShuffleRow {
                        App.playback.playQueue(shuffled(rows.items), 0)
                        go { NowPlayingScreen(it) }
                    }
                }
                notices.forEach { notice -> item { notice() } }
            }
            // Read through [rows], never captured — see LatestList.
            items(sorted.size, key = { rows[it]?.id ?: it }) { i ->
                val track = rows[i] ?: return@items
                TrackRow(
                    title = track.title,
                    subtitle = track.artist,
                    coverArtId = track.coverArtId,
                    downloaded = track.id in downloadedIds,
                    liked = App.library.favoriteRule.collectAsState().value.of(track),
                    selected = if (selection.active) track.id in selection.selected else null,
                    onClick = {
                        if (selection.active) {
                            selection.toggle(track.id)
                        } else {
                            val list = rows.items
                            val index = list.indexOfFirst { it.id == track.id }
                            playFromRow(list, index.coerceAtLeast(0))
                        }
                    },
                    onLongClick = {
                        if (!selection.active) openTrackActions(track.id, selection, downloaded = view.narrowing.downloaded)
                    },
                )
            }
        }
    }
}

@Composable
private fun SimpleLightScreen<*>.ArtistsTab(header: Boolean = true) {
    val view by App.sortedArtists.collectAsState()
    val sorted = view.items
    val rows = rememberLatest(sorted)
    val letters = view.letters
    val reversed by App.settings.artistSortReversed.state.collectAsState()
    val downloaded = view.narrowing.downloaded
    val credit = App.settings.artistSort.state.collectAsState().value.credit
    val downloadedArtists by App.library.downloadedArtistNames(credit).collectAsState()
    // One request for the server's own artist records, which is where their
    // pictures are: the library's artists come from track tags and have none.
    // Skipped while the pictures are switched off.
    val artistImages = !App.hideArtistImages.collectAsState().value
    LaunchedEffect(artistImages) { if (artistImages) App.library.primeArtistImages() }
    val notices = libraryNotices(sorted.isEmpty())
    Column(Modifier.fillMaxSize()) {
        if (header) TabHeader(LibraryTab.ARTISTS)
        IndexedList(
            anchor = "tab:artists",
            letters = letters,
            headerCount = notices.size,
            reversed = reversed,
            asksFolderCovers = header,
        ) {
            notices.forEach { notice -> item { notice() } }
            items(sorted.size, key = { rows[it]?.name ?: it }) { i ->
                val artist = rows[i] ?: return@items
                ArtistRow(
                    name = artist.name,
                    downloaded = artist.name in downloadedArtists,
                    liked = App.library.favoriteRule.collectAsState().value.of(artist),
                    imageId = artist.imageId,
                    onClick = { openArtist(artist.name, Parent.Here, credit, downloaded) },
                    onLongClick = { go { ArtistActionsScreen(it, artist.name, credit, downloaded) } },
                )
            }
        }
    }
}

@Composable
private fun SimpleLightScreen<*>.PlaylistsTab(header: Boolean = true) {
    val view by App.sortedPlaylists.collectAsState()
    val playlists = view.items
    val letters = view.letters
    val reversed by App.settings.playlistSortReversed.state.collectAsState()
    val downloadedPlaylists by App.playlists.downloadedPlaylistIds.collectAsState()
    // The playlist list carries no membership, so the downloaded badge has
    // nothing to go on until each playlist's tracks are fetched once. Keyed on
    // the link as well: on a metered connection the priming is put off (see
    // primePlaylistTrackIds), and Wi-Fi arriving is the moment to do it.
    val bulkAllowed = App.rules.collectAsState().value.mayMoveHeavyBytes
    // All of them, not only those listed: a playlist left out by its stored songs is re-read here too.
    val every by App.playlists.allPlaylists.collectAsState()
    LaunchedEffect(every, bulkAllowed) {
        App.playlists.primePlaylistTrackIds(every.map { it.id })
    }
    val source = App.source.collectAsState().value
    // Keyed on the source: playlists are dropped when it changes, and a shell
    // that stayed composed through the switch would otherwise sit on an empty
    // list for ever.
    LaunchedEffect(source.id) { App.playlists.refreshPlaylists() }
    Column(Modifier.fillMaxSize()) {
        if (header) TabHeader(LibraryTab.PLAYLISTS)
        IndexedList(
            anchor = "tab:playlists",
            letters = letters,
            headerCount = 0,
            reversed = reversed,
            asksFolderCovers = header,
        ) {
            items(playlists, key = { it.id }) { playlist ->
                TrackRow(
                    title = playlist.name,
                    subtitle = "",
                    coverArtId = playlist.coverArtId,
                    fallback = AppIcons.QueueMusic,
                    downloaded = playlist.id in downloadedPlaylists,
                    onClick = { go { PlaylistDetailScreen(it, playlist.id, playlist.name) } },
                    onLongClick = { go { PlaylistActionsScreen(it, playlist.id, playlist.name) } },
                )
            }
        }
    }
}

/**
 * Everything there is to browse: the simplified layout's library button lands
 * here. The home list shows the categories chosen in Settings, in their order
 * (see [HomeLayout]); Liked, Downloaded and Genres lead to lists
 * of their own on the same page (see [IndexPage]). The player and search are
 * in the bar below.
 */
@Composable
private fun SimpleLightScreen<*>.LibraryIndex() {
    val page by LibraryNav.indexPage.collectAsState()

    // A Column of its own: the shell hands each page a Box.
    Column(modifier = Modifier.fillMaxSize()) {
        IndexHeader(page)
        // Seven rows to exactly the space under the header.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Genres are library content, not categories: the Artists list's pitch and type.
            val asList = page.kind == IndexPage.Kind.GENRES
            val pitch = if (asList) px(ROW_TYPE.oneLinePx) else maxHeight / INDEX_ROWS_PER_SCREEN
            LaunchedEffect(page.kind) {
                if (page.kind == IndexPage.Kind.FAVORITES) App.library.refreshFavoriteRatings()
            }
            val lines = when (page.kind) {
                IndexPage.Kind.HOME -> homeLines(page)
                IndexPage.Kind.FAVORITES -> favoriteLines(page)
                IndexPage.Kind.GENRES -> genreLines(page)
            }
            val anchor = "index:${page.kind.name.lowercase()}:${page.downloaded}"
            val rows: LazyListScope.() -> Unit = {
                lines.forEach { line ->
                    item {
                        IndexLine(
                            line.title,
                            line.icon,
                            tabSizedScale(line),
                            if (line.tab != null) tabGlyphLiftPx(line.tab) * TAB_TO_INDEX else 0f,
                            pitch,
                            line.onLongClick,
                            asList,
                            line.onClick,
                        )
                    }
                }
            }
            if (page.kind == IndexPage.Kind.GENRES) {
                // Names in name order, long enough to want the tabs' A–Z strip.
                val letters = lines.map { indexLetterOf(titleKey(it.title)) }
                Column(Modifier.fillMaxSize()) { IndexedList(anchor, letters, headerCount = 0, content = rows) }
            } else {
                ScrollableList(state = rememberListAnchor(anchor, headerCount = 0), content = rows)
            }
        }
    }
}

/** One row of an index page. */
private class IndexEntry(
    val title: String,
    val icon: ImageVector?,
    /** The glyph's size in its slot, for one that draws larger than the rest. */
    val iconScale: Float = 1f,
    /** The tab whose glyph this is, where it is one's — see [tabSizedScale]. */
    val tab: LibraryTab? = null,
    /** Left at its own size by [tabSizedScale]: finer lines than the rest, which shrinking would lose. */
    val keepsSize: Boolean = false,
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

/**
 * The home list's header: the source's name with the SDK's chevron, a picker
 * as the library's name is at the top of Plexamp, and Settings in the corner.
 * With nothing else to pick, just "Library": Sync is in Settings > Sources.
 * The pages under it are named, with the way back.
 */
@Composable
private fun SimpleLightScreen<*>.IndexHeader(page: IndexPage) {
    val source by App.source.collectAsState()
    val sources by App.settings.sources.state.collectAsState()
    val parent = page.parent
    if (parent == null) {
        AppHeader(
            title = "Library".takeUnless { hasChoice(sources) },
            fitTitle = true,
            titleContent = if (hasChoice(sources)) ({ SourceTitle(source.name) { go { SourcesScreen(it) } } }) else null,
            rightAction = settingsAction(),
        )
        return
    }
    val title = when (page.kind) {
        IndexPage.Kind.HOME -> HomeCategory.DOWNLOADED.title
        IndexPage.Kind.FAVORITES -> HomeCategory.FAVORITES.title
        IndexPage.Kind.GENRES -> HomeCategory.GENRES.title
    }
    // Under Downloaded, a second line says so, as a narrowed tab's does.
    val narrowed = page.downloaded && page.kind != IndexPage.Kind.HOME
    AppHeader(
        title = title.takeUnless { narrowed },
        titleContent = if (narrowed) ({ TitleCard(title, HomeCategory.DOWNLOADED.title) }) else null,
        onBack = { LibraryNav.openLibraryIndex(parent) },
        fitTitle = true,
        // As on the home list: Downloaded and Favorites are more of its categories.
        // Genres is a list of the library's own, like a tab's.
        rightAction = if (page.kind == IndexPage.Kind.GENRES) null else settingsAction(),
    )
}

/**
 * The categories chosen for the home list, in their order, less those this
 * source can't fill: Liked without likes, Downloaded without downloads,
 * and Genres where the library carries none.
 * Under Downloaded, the same list without Downloaded itself.
 */
@Composable
private fun homeLines(page: IndexPage): List<IndexEntry> {
    val layout by App.settings.homeLayout.state.collectAsState()
    val holdings by App.library.holdings.collectAsState()
    val downloadedPlaylists by App.playlists.downloadedPlaylistIds.collectAsState()
    val downloaded = page.downloaded
    val downloadGlyph = AppIcons.Downloaded
    val likedGlyph = AppIcons.Favorite
    val liked = likedTabs(holdings, downloaded)
    return layout.listed.mapNotNull { category ->
        // Under Downloaded, each only with something downloaded to show. What
        // the source can do isn't asked: it changes over a frame apart from the
        // holdings on a switch, and a source with no likes or downloads has none.
        val available = when (category) {
            HomeCategory.PLAYLISTS -> !downloaded || downloadedPlaylists.isNotEmpty()
            HomeCategory.ARTISTS, HomeCategory.ALBUMS, HomeCategory.SONGS -> !downloaded || holdings.downloads
            HomeCategory.GENRES -> (if (downloaded) holdings.downloadedGenres else holdings.genres).isNotEmpty()
            HomeCategory.FAVORITES -> liked.isNotEmpty()
            HomeCategory.DOWNLOADED -> !downloaded && holdings.downloads
        }
        if (!available) return@mapNotNull null
        // Only one kind liked: still Favorites here, but straight to that list rather
        // than a page with one row. The list's own header names it.
        if (category == HomeCategory.FAVORITES && liked.size == 1) {
            val tab = liked.single()
            return@mapNotNull IndexEntry(category.title, likedGlyph) {
                openNarrowed(tab, page, App.Narrowing(liked = true, downloaded = downloaded))
            }
        }
        val open: () -> Unit = when (category) {
            HomeCategory.PLAYLISTS -> ({ openNarrowed(LibraryTab.PLAYLISTS, page, App.Narrowing(downloaded = downloaded)) })
            HomeCategory.ARTISTS -> ({ openNarrowed(LibraryTab.ARTISTS, page, App.Narrowing(downloaded = downloaded)) })
            HomeCategory.ALBUMS -> ({ openNarrowed(LibraryTab.ALBUMS, page, App.Narrowing(downloaded = downloaded)) })
            HomeCategory.SONGS -> ({ openNarrowed(LibraryTab.SONGS, page, App.Narrowing(downloaded = downloaded)) })
            HomeCategory.GENRES -> ({ LibraryNav.openLibraryIndex(IndexPage(IndexPage.Kind.GENRES, downloaded)) })
            HomeCategory.FAVORITES -> ({ LibraryNav.openLibraryIndex(IndexPage(IndexPage.Kind.FAVORITES, downloaded)) })
            HomeCategory.DOWNLOADED -> ({ LibraryNav.openLibraryIndex(IndexPage(IndexPage.Kind.HOME, downloaded = true)) })
        }
        val scale = if (category == HomeCategory.DOWNLOADED) DOWNLOADED_GLYPH_SCALE else 1f
        IndexEntry(
            category.title,
            iconFor(category, downloadGlyph),
            scale,
            tabOf(category),
            keepsSize = category == HomeCategory.GENRES,
            onClick = open,
        )
    }
}

/** Artists, Albums and Songs, each opening liked only — those with anything liked (and downloaded, under Downloaded). */
@Composable
private fun favoriteLines(page: IndexPage): List<IndexEntry> {
    val holdings by App.library.holdings.collectAsState()
    return likedTabs(holdings, page.downloaded).map { tab ->
        IndexEntry(tab.title, iconFor(tab), tab = tab) {
            openNarrowed(tab, page, App.Narrowing(liked = true, downloaded = page.downloaded))
        }
    }
}

/** The lists with anything liked in them, in the Liked page's order; under Downloaded, liked and downloaded both. */
private fun likedTabs(holdings: Holdings, downloaded: Boolean): List<LibraryTab> =
    LIKED_ORDER.filter { tab ->
        when (tab) {
            LibraryTab.ARTISTS -> if (downloaded) holdings.likedDownloadedArtists else holdings.likedArtists
            LibraryTab.ALBUMS -> if (downloaded) holdings.likedDownloadedAlbums else holdings.likedAlbums
            else -> if (downloaded) holdings.likedDownloadedSongs else holdings.likedSongs
        }
    }

/** The library's genres, by name, each opening Albums narrowed to it. Under Downloaded, only what the downloads carry. */
@Composable
private fun SimpleLightScreen<*>.genreLines(page: IndexPage): List<IndexEntry> {
    val holdings by App.library.holdings.collectAsState()
    val values = if (page.downloaded) holdings.downloadedGenres else holdings.genres
    return values.map { value ->
        IndexEntry(value, null, onLongClick = { go { GenreActionsScreen(it, value, page.downloaded) } }) {
            openNarrowed(LibraryTab.ALBUMS, page, App.Narrowing(downloaded = page.downloaded, tags = TagFilter(value)))
        }
    }
}

/** Whether the source picker has anything to pick: another source, or more than one library of this one. */
private fun hasChoice(sources: List<MusicSource>): Boolean =
    sources.size > 1 || sources.any { it.phoneLibrary == null && it.visibleLibraries.size >= 2 }

private val LIKED_ORDER = listOf(LibraryTab.ARTISTS, LibraryTab.ALBUMS, LibraryTab.SONGS)

/**
 * Opens [tab] from the index's [from], narrowed to [narrowing] and nothing
 * else, once its list is: the list is sorted off the main thread, and opening
 * at once drew a frame of the other list first. The wait is that one sort, so
 * a few milliseconds.
 */
private fun openNarrowed(tab: LibraryTab, from: IndexPage, narrowing: App.Narrowing) {
    setLikedOnly(tab, narrowing.liked)
    setDownloadedOnlyNow(tab, narrowing.downloaded)
    val settings = App.settings
    // What the tab's own list will say it is narrowed to: only the filters it has.
    val expected = when (tab) {
        LibraryTab.ALBUMS -> {
            settings.albumsGenre.setNow(narrowing.tags.genre)
            narrowing
        }
        LibraryTab.SONGS -> {
            settings.songsGenre.setNow(narrowing.tags.genre)
            narrowing
        }
        LibraryTab.ARTISTS -> App.Narrowing(narrowing.liked, narrowing.downloaded)
        LibraryTab.PLAYLISTS -> App.Narrowing(downloaded = narrowing.downloaded)
    }
    val view: Flow<App.SortedView<*>> = when (tab) {
        LibraryTab.ALBUMS -> App.sortedAlbums
        LibraryTab.SONGS -> App.sortedSongs
        LibraryTab.ARTISTS -> App.sortedArtists
        LibraryTab.PLAYLISTS -> App.sortedPlaylists
    }
    App.scope.launch(Dispatchers.Main.immediate) {
        // Bounded, so a sort that never comes can't keep the page shut.
        withTimeoutOrNull(NARROWED_WAIT_MS) { view.first { it.narrowing == expected } }
        LibraryNav.openFromIndex(tab, from)
    }
}

private const val NARROWED_WAIT_MS = 500L

/** A home category's glyph: a tab's as the tab bar draws it. [download] is the SDK's, read in a composition. */
@Composable
private fun iconFor(category: HomeCategory, download: ImageVector): ImageVector = when (category) {
    HomeCategory.PLAYLISTS -> iconFor(LibraryTab.PLAYLISTS)
    HomeCategory.ARTISTS -> iconFor(LibraryTab.ARTISTS)
    HomeCategory.ALBUMS -> iconFor(LibraryTab.ALBUMS)
    HomeCategory.SONGS -> iconFor(LibraryTab.SONGS)
    HomeCategory.GENRES -> AppIcons.Genres
    HomeCategory.FAVORITES -> AppIcons.Favorite
    HomeCategory.DOWNLOADED -> download
}

/** A tab's glyph, as the tab bar draws it. */
private fun iconFor(tab: LibraryTab): ImageVector = when (tab) {
    LibraryTab.PLAYLISTS -> AppIcons.QueueMusic
    LibraryTab.ARTISTS -> TabGlyphs.Microphone
    LibraryTab.ALBUMS -> AppIcons.AlbumStack
    LibraryTab.SONGS -> AppIcons.MusicNote
}

/** The tab a home category is, if it is one. */
private fun tabOf(category: HomeCategory): LibraryTab? = when (category) {
    HomeCategory.PLAYLISTS -> LibraryTab.PLAYLISTS
    HomeCategory.ARTISTS -> LibraryTab.ARTISTS
    HomeCategory.ALBUMS -> LibraryTab.ALBUMS
    HomeCategory.SONGS -> LibraryTab.SONGS
    HomeCategory.GENRES, HomeCategory.FAVORITES, HomeCategory.DOWNLOADED -> null
}

/**
 * [line]'s glyph in the tab bar's proportions. A tab's takes the bar's own
 * trim (see [tabGlyphScale]); one the bar doesn't have keeps its size beside Albums',
 * except Genres' masks, which keep their own.
 */
private fun tabSizedScale(line: IndexEntry): Float {
    if (line.keepsSize) return line.iconScale
    val trim = tabGlyphScale(line.tab ?: LibraryTab.ALBUMS)
    return line.iconScale * trim * NAV_ICON_PX * TAB_TO_INDEX / INDEX_GLYPH_PX
}

/** A row of the home list, as 0.8.2 drew it: the glyph, then the name at Copy, [pitch] tall. */
@Composable
private fun IndexLine(
    title: String,
    icon: ImageVector?,
    iconScale: Float,
    /** How far the glyph rises in its slot, in canvas pixels. */
    iconLiftPx: Float,
    pitch: Dp,
    onLongClick: (() -> Unit)?,
    /** In the lists' own type rather than the index's. */
    asList: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(pitch)
            .rowClickable(onClick = onClick, onLongClick = onLongClick)
            // The glyph where every library list's content starts, 72px from the screen's edge.
            .padding(start = px(LIST_LEAD_PX)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            // In a slot of the one size, so a smaller glyph moves no name.
            Box(Modifier.size(px(INDEX_GLYPH_PX)), contentAlignment = Alignment.Center) {
                AppIcon(
                    icon,
                    // A glyph's box can be larger than the slot its ink fits in.
                    modifier = Modifier.wrapContentSize(unbounded = true).offset(y = -px(1) * iconLiftPx),
                    size = px(INDEX_GLYPH_PX) * iconScale,
                )
            }
            Spacer(Modifier.width(px(INDEX_GLYPH_GAP_PX)))
        }
        AppText(
            title,
            pxSp(if (asList) ROW_TYPE.titlePx else LightType.COPY_PX),
            lineHeight = pxSp(if (asList) ROW_TYPE.titleLinePx else LightType.COPY_LINE_PX),
            role = if (asList) ROW_TYPE.titleRole else TextRole.Copy,
            maxLines = 1,
        )
    }
}

private const val INDEX_ROWS_PER_SCREEN = 7

/**
 * The glyph and the air after it, as an action row (Shuffle) sets
 * them beside its name, scaled from that row's Fine to this list's Copy.
 */
private const val INDEX_GLYPH_PX = ROW_ACTION_ICON_PX * LightType.COPY_PX / LightType.FINE_PX
private const val INDEX_GLYPH_GAP_PX = ROW_GAP_PX * LightType.COPY_PX / LightType.FINE_PX

/**
 * The home list's glyphs beside the tab bar's: Playlists', the widest, fits its slot.
 */
private const val TAB_TO_INDEX = 0.75f

/** Light's download arrow drew 67px tall here, the tallest of the list: this brings it to the Albums stack's 63. */
private const val DOWNLOADED_GLYPH_SCALE = 63f / 67f

/** Whether this tab is narrowed to what is downloaded — see AppSettings.downloadedAlbumsOnly. */
@Composable
fun downloadedOnly(tab: LibraryTab?): Boolean {
    val albums = App.settings.downloadedAlbumsOnly.state.collectAsState().value
    val songs = App.settings.downloadedSongsOnly.state.collectAsState().value
    val artists = App.settings.downloadedArtistsOnly.state.collectAsState().value
    val playlists = App.settings.downloadedPlaylistsOnly.state.collectAsState().value
    return when (tab) {
        LibraryTab.ALBUMS -> albums
        LibraryTab.SONGS -> songs
        LibraryTab.ARTISTS -> artists
        LibraryTab.PLAYLISTS -> playlists
        null -> false
    }
}

suspend fun setDownloadedOnly(tab: LibraryTab, value: Boolean) {
    when (tab) {
        LibraryTab.ALBUMS -> App.settings.downloadedAlbumsOnly.set(value)
        LibraryTab.SONGS -> App.settings.downloadedSongsOnly.set(value)
        LibraryTab.ARTISTS -> App.settings.downloadedArtistsOnly.set(value)
        LibraryTab.PLAYLISTS -> App.settings.downloadedPlaylistsOnly.set(value)
    }
}

/** [setDownloadedOnly] at once, for the same reason as [setLikedOnly]. */
private fun setDownloadedOnlyNow(tab: LibraryTab, value: Boolean) {
    when (tab) {
        LibraryTab.ALBUMS -> App.settings.downloadedAlbumsOnly.setNow(value)
        LibraryTab.SONGS -> App.settings.downloadedSongsOnly.setNow(value)
        LibraryTab.ARTISTS -> App.settings.downloadedArtistsOnly.setNow(value)
        LibraryTab.PLAYLISTS -> App.settings.downloadedPlaylistsOnly.setNow(value)
    }
}

/** At once, so a page opened right after draws its first frame already narrowed (or not). */
fun setLikedOnly(tab: LibraryTab, value: Boolean) {
    when (tab) {
        LibraryTab.ALBUMS -> App.settings.likedAlbumsOnly.setNow(value)
        LibraryTab.SONGS -> App.settings.likedSongsOnly.setNow(value)
        LibraryTab.ARTISTS -> App.settings.likedArtistsOnly.setNow(value)
        LibraryTab.PLAYLISTS -> Unit
    }
}

@Composable
private fun SourceTitle(name: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().appClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(
                name,
                pxSp(LightType.FINE_PX),
                role = TextRole.Subheading,
                maxLines = 1,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(px(SOURCE_CHEVRON_GAP_PX)))
            LightIcon(LightIcons.DOWN, size = SOURCE_CHEVRON_UNITS, contentDescription = "Choose source")
        }
    }
}

/** The chevron at one grid unit, about the title's cap height, a little apart from it. */
private const val SOURCE_CHEVRON_UNITS = 1f
private const val SOURCE_CHEVRON_GAP_PX = 16
