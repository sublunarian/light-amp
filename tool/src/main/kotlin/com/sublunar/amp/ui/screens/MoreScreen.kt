package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.App
import com.sublunar.amp.BuildConfig
import com.sublunar.amp.data.ArtistAlbumOrder
import com.sublunar.amp.data.LayoutMode
import com.sublunar.amp.data.StreamProxy
import com.sublunar.amp.data.descendingByNature
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.LocalMenuHeading
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.components.rowClickable
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.launch

/**
 * A library page's own menu: where its music comes from, how it is drawn and
 * ordered, and a Filters section (genre, liked, downloaded), each row
 * stating its value. A modifier the page can't change has no row.
 */
class MoreScreen(
    sealed: SealedLightActivity,
    /** The list underneath, whose modifiers this page carries. */
    private val page: LibraryPage,
    /** What that list is called, where its name isn't a constant — an artist's. See [defaultTitle] for the rest. */
    private val pageTitle: String? = null,
    /** A playlist's page: where its own sort is stored — see playlistSortKey. */
    private val playlistSortKey: String? = null,
    /** A playlist's page: Edit, at the top, starts selecting its songs there. */
    private val onEdit: (() -> Unit)? = null,
    /** A playlist's page: which one, for Rename and Delete under Edit. */
    private val playlistId: String? = null,
    /** Runs once this menu has gone, where the playlist was deleted. */
    private val onDeleted: () -> Unit = {},
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        // Stays up through a library change (made from its Source row), but the
        // page it was opened over may not be in the new library: back from here
        // then goes to the root list rather than to that page.
        val stale = libraryChangedSinceOpened()
        val active by App.settings.activeSource.state.collectAsState()
        // Read here rather than at the row: a list's items are built outside
        // composition, where a @Composable can't be called.
        val view = viewOf(page)
        val sort = sortOf(page, playlistSortKey)
        // A switch only where it would narrow to something, or while it is on,
        // so it can be turned off again.
        val holdings = App.library.holdings.collectAsState().value
        val playlistsDownloaded = App.playlists.downloadedPlaylistIds.collectAsState().value.isNotEmpty()
        val likedOffered = likedFilterTab(page)
        val liked = likedOnly(likedOffered)
        val likedTab = likedOffered?.takeIf { tab ->
            liked || when (tab) {
                LibraryTab.ARTISTS -> holdings.likedArtists
                LibraryTab.ALBUMS -> holdings.likedAlbums
                else -> holdings.likedSongs
            }
        }
        val genre = genreSettingOf(page)
        // The phone's own music is all on the phone already: nothing to narrow to.
        val downloadedOffered = downloadedFilterTab(page)
            .takeIf { App.source.collectAsState().value.supportsDownloads }
        val downloaded = downloadedOnly(downloadedOffered)
        val downloadedTab = downloadedOffered?.takeIf { tab ->
            downloaded || if (tab == LibraryTab.PLAYLISTS) playlistsDownloaded else holdings.downloads
        }
        val source = App.source.collectAsState().value
        val grouping = App.settings.groupReleaseTypes.state.collectAsState().value
        val topSongs = App.settings.showPopularSongs.state.collectAsState().value
        val trimmed = moreMenuTrimmed()

        // Covers the tab bar: a menu that leaves the navigation showing reads as
        // another page rather than something on top of the one you were on.
        PlayerTheme {
            Column(modifier = Modifier.fillMaxSize()) {
                AppHeader(
                    // Named after the page it belongs to, as the sort menus are.
                    title = pageTitle ?: defaultTitle(page),
                    fitTitle = true,
                    onBack = { if (stale) backToRoot() else goBack() },
                    rightAction = if (trimmed) {
                        null
                    } else {
                        settingsAction()
                    },
                )
                CompositionLocalProvider(LocalMenuHeading provides true) {
                    ScrollableList {
                        if (onEdit != null) {
                            item {
                                TextRow(title = "Edit") {
                                    onEdit.invoke()
                                    goBack()
                                }
                            }
                        }
                        if (playlistId != null) {
                            item {
                                RenameAndDeleteRows(
                                    playlistId,
                                    pageTitle.orEmpty(),
                                    // Back to the page, where the new name is.
                                    onRenamed = { goBack() },
                                    onDeleted = {
                                        goBack()
                                        onDeleted()
                                    },
                                )
                            }
                        }
                        // There even with one source and one library: the page
                        // it opens is also where Sync Now lives.
                        if (!trimmed) {
                            item {
                                TextRow(
                                    title = "Source",
                                    value = active?.name,
                                    onClick = { go { SourcesScreen(it) } },
                                )
                            }
                        }
                        // Only where there is something to choose: a fixed order (a
                        // record plays as it was cut) is better said by the list.
                        if (view.open != null) item { Setting("View", view) }
                        if (sort.open != null) item { Setting("Sort by", sort) }
                        if (page == LibraryPage.ARTIST && source.supportsReleaseTypes) {
                            item {
                                ToggleRow("Group Release Types", grouping) {
                                    App.scope.launch { App.settings.groupReleaseTypes.set(!grouping) }
                                    goBack()
                                }
                            }
                        }
                        // Only a server can rank an artist's songs; the phone's own music has no plays to go on.
                        if (page == LibraryPage.ARTIST && source.supportsPopularSongs) {
                            item {
                                // Many artists have none, even where the server ranks songs
                                // (Navidrome needs Last.fm for it).
                                ToggleRow("Show Top Songs", topSongs, subtitle = "When available") {
                                    App.scope.launch { App.settings.showPopularSongs.set(!topSongs) }
                                    goBack()
                                }
                            }
                        }
                        // What is in the list, last, and unlabelled: the rows name
                        // themselves. Each closes this page once used, to show the list it changed.
                        // In both layouts: the simple layout's Genres page lists them, but narrowing
                        // the list in hand is quicker from here.
                        if (genre != null) item { Setting("Genre", genre) }
                        if (likedTab != null) {
                            item {
                                // Plain "Favorites", as "Downloaded" is: the page is already
                                // this tab's, and the header says "Favorite Albums" once on.
                                ToggleRow("Favorites", liked) {
                                    setLikedOnly(likedTab, !liked)
                                    goBack()
                                }
                            }
                        }
                        if (downloadedTab != null) {
                            item {
                                ToggleRow("Downloaded", downloaded) {
                                    App.scope.launch { setDownloadedOnly(downloadedTab, !downloaded) }
                                    goBack()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** A modifier's row: its name, its value, and a way in where there is one. */
    @Composable
    private fun Setting(
        name: String,
        state: PageSetting,
    ) {
        TextRow(
            title = name,
            value = state.value,
            valueTrailing = state.valueTrailing,
            onClick = state.open?.let { factory -> { change(factory) } },
        )
    }

    /**
     * Open a picker, and leave with it once it has been used: choosing a sort is
     * a request to see the reordered list. Backing out of a picker without
     * choosing reports nothing (see LightActivity.deliverResult) and lands here.
     */
    private fun change(factory: (SealedLightActivity) -> SimpleLightScreen<Unit>) {
        navigateTo(factory, resultCallback = { goBack() })
    }
}

/**
 * Whether the More pages go without their Source row and Settings: in the simple
 * layout, whose home reaches both. The tabs have no other way.
 */
@Composable
internal fun moreMenuTrimmed(): Boolean =
    App.settings.layoutMode.state.collectAsState().value == LayoutMode.SIMPLIFIED

/** What the page is called, for the pages whose name never changes. */
@Composable
private fun defaultTitle(page: LibraryPage): String = when (page) {
    LibraryPage.ALBUMS -> tabTitle(LibraryTab.ALBUMS, likedOnly(LibraryTab.ALBUMS))
    LibraryPage.SONGS -> tabTitle(LibraryTab.SONGS, likedOnly(LibraryTab.SONGS))
    LibraryPage.ARTISTS -> tabTitle(LibraryTab.ARTISTS, likedOnly(LibraryTab.ARTISTS))
    LibraryPage.PLAYLISTS -> LibraryTab.PLAYLISTS.title
    LibraryPage.LIBRARY -> "Library"
    LibraryPage.PLAYLIST -> "Playlist"
    LibraryPage.ARTIST_POPULAR -> "Popular Songs"
    // Named after the artist, so the page hands its own title over — see
    // MoreScreen.pageTitle.
    LibraryPage.ARTIST -> "Artist"
}

/**
 * What one modifier is set to on a given page, and where to change it. [open] is
 * null when the page offers no choice, and then [MoreScreen] drops the row.
 */
private class PageSetting(
    val value: String,
    val open: ((SealedLightActivity) -> SimpleLightScreen<Unit>)? = null,
    /** Just after the value, on its line: the sort direction. */
    val valueTrailing: (@Composable () -> Unit)? = null,
)

/**
 * List or grid.
 *
* Only album lists have the choice, and only while artwork is on — a grid of
 * blank squares is not a way of looking at anything. Album Art in Lists off
 * doesn't take it away: choosing the grid is choosing covers. The albums tab and an
 * artist's discography keep separate answers, so each names its own screen.
 */
@Composable
private fun viewOf(page: LibraryPage): PageSetting {
    val hidden = App.hideArtwork.collectAsState().value
    val grid = when (page) {
        LibraryPage.ALBUMS -> App.albumGrid.collectAsState().value
        LibraryPage.ARTIST -> App.artistAlbumGrid.collectAsState().value
        else -> false
    }
    val choosable = !hidden && (page == LibraryPage.ALBUMS || page == LibraryPage.ARTIST)
    return PageSetting(
        value = if (grid) "Grid" else "List",
        open = if (!choosable) null else {
            { AlbumViewScreen(it, forArtist = page == LibraryPage.ARTIST) }
        },
    )
}

/** The order the page is in. A fixed order has no [PageSetting.open], so its row is dropped. */
@Composable
private fun sortOf(page: LibraryPage, playlistSortKey: String?): PageSetting = when (page) {
    LibraryPage.ALBUMS -> {
        val sort by App.settings.albumSort.state.collectAsState()
        val reversed by App.settings.albumSortReversed.state.collectAsState()
        sortable(albumSortLabel(sort), sort.descendingByNature, reversed) {
            SortScreen(it, LibraryTab.ALBUMS)
        }
    }

    LibraryPage.SONGS -> {
        val sort by App.settings.songSort.state.collectAsState()
        val reversed by App.settings.songSortReversed.state.collectAsState()
        sortable(songSortLabel(sort), sort.descendingByNature, reversed) {
            SortScreen(it, LibraryTab.SONGS)
        }
    }

    LibraryPage.ARTISTS -> {
        val sort by App.settings.artistSort.state.collectAsState()
        val reversed by App.settings.artistSortReversed.state.collectAsState()
        sortable(artistSortLabel(sort), naturallyDescending = false, reversed) {
            SortScreen(it, LibraryTab.ARTISTS)
        }
    }

    LibraryPage.PLAYLISTS -> {
        val sort by App.settings.playlistSort.state.collectAsState()
        val reversed by App.settings.playlistSortReversed.state.collectAsState()
        sortable(playlistSortLabel(sort), sort.descendingByNature, reversed) {
            SortScreen(it, LibraryTab.PLAYLISTS)
        }
    }

    LibraryPage.ARTIST -> {
        val order by App.settings.artistAlbumOrder.state.collectAsState()
        val reversed by App.settings.artistAlbumOrderReversed.state.collectAsState()
        sortable(order.label, naturallyDescending = false, reversed) { ArtistAlbumOrderScreen(it) }
    }
    // Fixed orders, named as they actually are — see LibraryRepository.
    LibraryPage.PLAYLIST -> {
        val (order, reversed) = playlistSortOf(playlistSortKey.orEmpty())
        sortable(order.label, order.descendingByNature, reversed) { PlaylistTrackSortScreen(it, playlistSortKey.orEmpty()) }
    }
    LibraryPage.ARTIST_POPULAR -> PageSetting("Frequently Played")
    // A menu of places, in the order the app lists them.
    LibraryPage.LIBRARY -> PageSetting("Fixed")
}

/** A changeable order, with the arrow the sort menus use for its direction. */
private fun sortable(
    label: String,
    naturallyDescending: Boolean,
    reversed: Boolean,
    open: (SealedLightActivity) -> SimpleLightScreen<Unit>,
): PageSetting {
    // `reversed` inverts the option's natural direction, as in SortScreen.
    val descending = naturallyDescending != reversed
    return PageSetting(
        value = label,
        open = open,
        valueTrailing = {
            AppIcon(
                if (descending) AppIcons.ArrowDownward else AppIcons.ArrowUpward,
                size = px(SORT_ARROW_PX),
            )
        },
    )
}

/**
 * The tab this page can be narrowed to liked-only, or null where it can't —
 * including a source with no favorites (see FavoriteRule.offered). A switch
 * rather than a picker: liked and all are the only two answers.
 */
@Composable
private fun likedFilterTab(page: LibraryPage): LibraryTab? {
    if (!App.library.favoriteRule.collectAsState().value.offered) return null
    return filterTab(page)
}

/** The tab the Downloaded switch narrows: the filter tabs, and the playlists too. */
private fun downloadedFilterTab(page: LibraryPage): LibraryTab? =
    if (page == LibraryPage.PLAYLISTS) LibraryTab.PLAYLISTS else filterTab(page)

/** The tab whose lists a page's filters narrow: the albums, songs and artists tabs only. */
private fun filterTab(page: LibraryPage): LibraryTab? = when (page) {
    LibraryPage.ALBUMS -> LibraryTab.ALBUMS
    LibraryPage.SONGS -> LibraryTab.SONGS
    LibraryPage.ARTISTS -> LibraryTab.ARTISTS
    else -> null
}

/**
 * The genre this page has been narrowed to, where it can be: only the albums
 * and songs lists, and only where the library carries genres.
 */
@Composable
private fun genreSettingOf(page: LibraryPage): PageSetting? {
    // All read before the branch — see ARCHITECTURE.md on conditional
    // composable calls.
    val values = App.library.holdings.collectAsState().value.genres
    val albums = App.albumsTagFilter.collectAsState().value
    val songs = App.songsTagFilter.collectAsState().value
    val tab = when (page) {
        LibraryPage.ALBUMS -> LibraryTab.ALBUMS
        LibraryPage.SONGS -> LibraryTab.SONGS
        else -> return null
    }
    val chosen = (if (tab == LibraryTab.ALBUMS) albums else songs).genre
    // Offered where the library carries genres — or where a filter is set,
    // whatever the library carries: a row that hides while it is narrowing
    // the list leaves no way to un-narrow it.
    if (values.isEmpty() && chosen.isEmpty()) return null
    return PageSetting(
        value = chosen.ifEmpty { "All" },
        open = { TagFilterScreen(it, tab) },
    )
}

class AboutScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        ListScreen(onBack = { goBack() }, title = "About", headingRows = true) {
            Column(
                modifier = Modifier.fillMaxSize().padding(px(40)),
                verticalArrangement = Arrangement.spacedBy(px(26)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Held, the name or version opens the log: it is there for when a
                // bug report asks for it, so it has no row of its own.
                Column(
                    modifier = Modifier.rowClickable(onClick = {}, onLongClick = { go { LogScreen(it) } }),
                    verticalArrangement = Arrangement.spacedBy(px(26)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppText("Amp", pxSp(LightType.HEADING_PX))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AppText("Version ${BuildConfig.VERSION_NAME}", pxSp(LightType.DETAIL_PX), dim = true)
                        AppText("by sublunarian", pxSp(LightType.DETAIL_PX), dim = true)
                    }
                }
                // Only when the loopback stream proxy failed, and why: nothing
                // streams without it, and it can't be seen any other way without a cable.
                val proxy by App.streamProxy.state.collectAsState()
                (proxy as? StreamProxy.State.Off)?.let { off ->
                    AppText(
                        "Stream proxy off — ${off.reason}",
                        pxSp(LightType.DETAIL_PX),
                        dim = true,
                        align = TextAlign.Center,
                    )
                }
                // Plain text, not a link: LightOS has no browser to open it in.
                Column(
                    modifier = Modifier.padding(top = px(54)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppText(
                        "Amp will always remain free and private for all Light users. " +
                            "Please consider supporting me by buying me a vinyl!",
                        pxSp(LightType.DETAIL_PX),
                        lineHeight = pxSp(LightType.DETAIL_LINE_PX),
                        align = TextAlign.Center,
                    )
                    Spacer(Modifier.height(px(26)))
                    AppText("buymeacoffee.com/sublunarian", pxSp(LightType.PARAGRAPH_PX), dim = true)
                }
            }
        }
    }
}

/** The sort direction's arrow: about the picker pages' tick, and a multiple of 3 to stay sharp on the LP3. */
internal const val SORT_ARROW_PX = 76
