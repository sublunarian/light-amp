package com.sublunar.amp.ui.screens

import com.sublunar.amp.data.ArtistCredit
import com.sublunar.amp.App
import com.sublunar.amp.data.LastSection
import com.sublunar.amp.data.Track
import com.sublunar.amp.ui.components.ScrollAnchors
import com.sublunar.amp.ui.components.SelectionState
import com.sublunar.amp.ui.components.Selections
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import java.util.WeakHashMap
import kotlinx.coroutines.launch

/**
 * Library navigation state shared by the shell and every library sub-page.
 *
 * The tab bar is visible on sub-pages too, so a screen several levels deep has to
 * be able to select a tab. It records the choice here and unwinds to the root
 * screen, which owns the shell and observes this.
 */
object LibraryNav {
    val currentTab = MutableStateFlow(LibraryTab.ALBUMS)
    val searchActive = MutableStateFlow(false)
    val searchQuery = MutableStateFlow("")

    /** The query the search results' scroll place belongs to: a new query starts them at the top. */
    internal var resultsQuery = ""

    /**
     * Show the search page, empty: a search starts afresh rather than on the
     * last one. Straight to typing [withKeyboard] (the header's magnifier).
     */
    fun openSearch(withKeyboard: Boolean = false) {
        ScrollAnchors.clear("search")
        resultsQuery = ""
        searchQuery.value = ""
        searchActive.value = true
        typing.value = withKeyboard
    }

    /**
     * Whether the keyboard is up.
     *
     * Search is two states of one page: typing, with the keyboard at the bottom
     * and the results above it, and reading, with the nav bar back. Return moves
     * from the first to the second and the results never go away, which is why
     * this isn't LightOS's full-screen keyboard.
     */
    val typing = MutableStateFlow(false)

    /**
     * The library index, where the bar's library button leads.
     *
     * A state of the shell rather than a screen, because what it opens onto is a
     * tab, and tabs are states too. The index takes the shell's place the way
     * search does, a chosen tab replaces it, and that tab's header carries a back
     * arrow to the index. A real screen pushed from it leaves this set, so
     * backing out of one lands here too.
     */
    val libraryIndex = MutableStateFlow(false)

    /** Which of the index's pages shows while [libraryIndex] is set: the home list, or one it leads to. */
    val indexPage = MutableStateFlow(IndexPage.HOME)

    /** The index page the current tab was opened from, where its back arrow leads. */
    internal var tabParent = IndexPage.HOME

    /**
     * Moves on each time the library being browsed changes, another source or
     * other libraries of it. A page opened before then goes back to the root
     * list (see [leaveOnLibraryChange]), and every list starts at its top.
     */
    val libraryGeneration = MutableStateFlow(0)

    /** The generation each library page was first drawn in, so it knows on its return that it is stale. */
    internal val openedIn = WeakHashMap<SimpleLightScreen<*>, Int>()

    internal fun libraryChanged() {
        ScrollAnchors.clearAll()
        closeSearch()
        // Another library may have no Downloaded or Favorites to stand on.
        indexPage.value = IndexPage.HOME
        tabParent = IndexPage.HOME
        libraryGeneration.value++
    }

    /** Show the index at [page], leaving whatever was showing. */
    fun openLibraryIndex(page: IndexPage = IndexPage.HOME) {
        closeSearch()
        indexPage.value = page
        libraryIndex.value = true
    }

    /** [tab], chosen on the index's [page]: its back arrow returns there. */
    fun openFromIndex(tab: LibraryTab, page: IndexPage) {
        selectTab(tab)
        tabParent = page
    }

    /**
     * The bar's library button, pressed while the shell is showing.
     *
     * From search it comes back to the library as it was left. On the library it
     * goes up to the index, and pressing it there again does nothing: it is not
     * a toggle back down to the page.
     */
    fun pressLibrary() {
        if (searchActive.value) {
            closeSearch()
            return
        }
        indexPage.value = IndexPage.HOME
        libraryIndex.value = true
    }

    fun setQuery(query: String) {
        searchQuery.value = query
        searchActive.value = true
    }

    /** Leave the search page; the query goes with it (see [openSearch]). */
    fun closeSearch() {
        searchQuery.value = ""
        searchActive.value = false
        typing.value = false
        record(LastSection.LIBRARY)
    }

    /**
     * Note where the app is, so it can reopen there.
     *
     * Silent until the app has booted: navigation can fire before the settings
     * store exists, and where the app reopens is not worth a crash on the way in.
     */
    internal fun record(section: LastSection) {
        if (!App.isReady) return
        App.scope.launch { App.settings.lastSection.set(section) }
    }

    fun selectTab(tab: LibraryTab) {
        closeSearch()
        // Choosing from the index is leaving it — see [libraryIndex].
        libraryIndex.value = false
        tabParent = IndexPage.HOME
        // A selection belongs to the list it was made in: changing tabs abandons
        // it rather than leaving a stale count waiting on some other page.
        Selections.clearAll()
        // The tab keeps its scroll position.
        currentTab.value = tab
        if (App.isReady) App.scope.launch { App.settings.lastTab.set(tab.name) }
    }
}

/**
 * A page of the simplified layout's library index. [downloaded]: under the
 * home list's Downloaded, so everything it opens is narrowed to downloads.
 */
data class IndexPage(val kind: Kind, val downloaded: Boolean = false) {
    enum class Kind { HOME, FAVORITES, GENRES }

    /** Where its back arrow leads; null for the home list, which has none. */
    val parent: IndexPage?
        get() = when {
            kind != Kind.HOME -> IndexPage(Kind.HOME, downloaded)
            downloaded -> HOME
            else -> null
        }

    companion object {
        val HOME = IndexPage(Kind.HOME)
    }
}

/**
 * Which library page More was opened over, so it can show that list's view, sort
 * and filter. The page's header corner names it.
 *
 * A page identity rather than the settings themselves: More reads those live,
 * so a sort changed and stepped back from shows what it now is.
 */
enum class LibraryPage {
    /** The four tabs. */
    ALBUMS,
    SONGS,
    ARTISTS,
    PLAYLISTS,

    /** The library index of everything there is to browse. */
    LIBRARY,

    /** A playlist's own page, whose songs can be put in another order. */
    PLAYLIST,

    /** An artist's pages, whose order is the discography's or the server's. */
    ARTIST,
}

/**
 * Push a screen that returns no result, as `go { SomeScreen(it) }`. [navigateTo]
 * takes an optional result callback last, which would capture the trailing lambda.
 */
fun SimpleLightScreen<*>.go(factory: (SealedLightActivity) -> SimpleLightScreen<Unit>) {
    navigateTo(factory)
}

/**
 * Push the bulk-action sheet for [tracks] and leave selection mode only if an
 * action actually ran — backing out of the sheet keeps a selection that may have
 * taken a while to build.
 */
fun SimpleLightScreen<*>.openSelectionActions(
    tracks: List<Track>,
    selection: SelectionState,
    /** See [SelectionActionsScreen.fromQueue]. */
    fromQueue: Boolean = false,
) {
    if (tracks.isEmpty()) return
    navigateTo<Boolean>(
        { SelectionActionsScreen(it, tracks, fromQueue) },
        resultCallback = { acted -> if (acted) selection.clear() },
    )
}

/**
 * Open the player from a long-press sheet, taking the sheet off the stack: back
 * from the player should land on the list the sheet was opened over.
 */
fun SimpleLightScreen<Unit>.replaceWithPlayer() {
    goBack()
    go { NowPlayingScreen(it) }
}

/**
 * Ask for a name and make a playlist of it holding [trackIds]. [onCreated] runs
 * once a name was given; backing out makes nothing.
 */
fun SimpleLightScreen<*>.newPlaylist(trackIds: List<String> = emptyList(), onCreated: () -> Unit = {}) {
    enterText("New Playlist", "", TextKind.NAME) { name ->
        if (name.isBlank()) return@enterText
        // The songs are part of the create, not a second pass: Plex makes
        // playlists no other way. Past a hundred the rest follow — see createInChunks.
        App.scope.launch { App.playlists.createPlaylist(name, trackIds) }
        onCreated()
    }
}

/** Long-press sheet for a track in a list that supports multi-select. */
fun SimpleLightScreen<*>.openTrackActions(
    trackId: String,
    selection: SelectionState?,
    onAlbumPage: String? = null,
    onArtistPage: String? = null,
    downloaded: Boolean = false,
) {
    go {
        TrackActionsScreen(
            it,
            trackId,
            onSelect = selection?.let { s -> { s.begin(trackId) } },
            onAlbumPage = onAlbumPage,
            onArtistPage = onArtistPage,
            downloaded = downloaded,
        )
    }
}

/**
 * The songs a page opened from a Downloaded list keeps to, as downloads come
 * and go: what it shows, plays and queues, as offline. Null for any other page,
 * which has them all. Whatever such a page opens is passed [downloaded] on.
 */
@Composable
internal fun downloadedIdsIf(downloaded: Boolean): Set<String>? =
    if (downloaded) App.library.downloadedTrackIds.collectAsState().value else null

/**
 * Where the page being opened belongs.
 *
 * Back returns to the page you were on, so a page opens over the one it was
 * opened from, a link sideways to an album or artist included (see [openPlace]).
 * The bar's own buttons start again from the root, which is the quick way out.
 *
 * [Walk] is for such a link: once so many pages are open that one more could
 * outrun [backToRoot], it unwinds to the library and lays down the page's own
 * ancestors instead. Walking down a list is always [Here].
 */
sealed interface Parent {
    /** The page doing the opening — so simply push onto it. */
    data object Here : Parent

    /**
     * A link. Its ancestors, for when they have to be laid down: unwind to the
     * library, select [tab], and — for a page that lives under an artist, as an
     * album lives under its artist's discography — push [artist] first.
     */
    data class Walk(val tab: LibraryTab, val artist: String? = null) : Parent

    companion object {
        /** A tab's own list, which is the top of its hierarchy. */
        fun tab(tab: LibraryTab): Parent = Walk(tab)

        /** An artist's discography, under Artists — where an album belongs. */
        fun artist(name: String): Parent =
            // A track carrying no artist at all has no discography to sit
            // under, so the album list is the nearest true parent left.
            if (name.isBlank()) Walk(LibraryTab.ALBUMS) else Walk(LibraryTab.ARTISTS, name)
    }
}

/**
 * Back to the library shell, however deep this page is: one back per screen
 * above it, all in this turn, so only the shell gets drawn. It stops at the
 * shell, because a back from there closes Amp.
 */
/**
 * A song's row tapped: [tracks] start playing from [index] and the player opens.
 * The song already playing just opens the player, rather than starting over.
 * [fromDownloads]: a list under Downloaded or narrowed to downloads, whose songs play their downloads.
 */
fun SimpleLightScreen<*>.playFromRow(tracks: List<Track>, index: Int, fromDownloads: Boolean = false) {
    if (App.playback.currentTrack.value?.id != tracks.getOrNull(index)?.id) {
        App.playback.playQueue(tracks, index, fromDownloads = fromDownloads, pickedRow = true)
    }
    go { NowPlayingScreen(it) }
}

/**
 * For a page of the library being browsed (an album, an artist, a playlist):
 * opened before the library changed, it goes back to the root
 * list, which the new library has. Its own records may not be in it.
 */
@Composable
fun SimpleLightScreen<*>.leaveOnLibraryChange() {
    if (libraryChangedSinceOpened()) LaunchedEffect(Unit) { backToRoot() }
}

/** Whether the library being browsed has changed since this page was first drawn. */
@Composable
fun SimpleLightScreen<*>.libraryChangedSinceOpened(): Boolean {
    val generation by LibraryNav.libraryGeneration.collectAsState()
    val opened = remember(this) { LibraryNav.openedIn.getOrPut(this) { generation } }
    return generation != opened
}

fun SimpleLightScreen<*>.backToRoot() {
    var popped = 0
    while (!BootScreen.isShowing && popped < MAX_UNWIND) {
        goBack()
        popped++
    }
}

private const val MAX_UNWIND = 64

/** Put [parent] on the stack, so that whatever is pushed next sits on top of it. */
private fun SimpleLightScreen<*>.layDown(parent: Parent, downloaded: Boolean) {
    if (parent !is Parent.Walk) return
    backToRoot()
    LibraryNav.selectTab(parent.tab)
    parent.artist?.let { artist -> go { ArtistDetailScreen(it, artist, downloaded = downloaded) } }
}

/**
 * Open the page at [place] with [open], over the page it was opened from, so
 * back returns there. A link closes its menu on the way, and one to the page
 * right behind goes back to it — see [Trail.stepTo] — unless the trail is so
 * long that it starts again from the root, where [parent] says.
 */
private fun SimpleLightScreen<*>.openPlace(place: String, parent: Parent, downloaded: Boolean, open: () -> Unit) {
    val overThisPage = parent is Parent.Walk && BackTrail.size < MAX_TRAIL
    if (!overThisPage) {
        layDown(parent, downloaded)
        open()
        return
    }
    // From the player (its queue is the same page) the link takes the player's
    // place, with anything over it: back from a library page never returns to the
    // player, so a walk between them doesn't build up. Otherwise only a menu closes.
    val overPlayer = BackTrail.fromFirst { it is NowPlayingScreen }
    if (overPlayer > 0) repeat(overPlayer) { goBack() } else if (this is LinkingMenu) goBack()
    when (BackTrail.stepTo(place)) {
        Trail.Step.STAY -> Unit
        Trail.Step.BACK -> goBack()
        Trail.Step.OPEN -> open()
    }
    // The player can be under this page now, and Amp reopens on what shows.
    LibraryNav.record(LastSection.LIBRARY)
}

/** [downloaded]: from a Downloaded list, or a page under one — see [downloadedIdsIf]. */
fun SimpleLightScreen<*>.openAlbum(albumId: String, parent: Parent, downloaded: Boolean = false) =
    openPlace(albumPlace(albumId, downloaded), parent, downloaded) {
        go { AlbumDetailScreen(it, albumId, downloaded) }
    }

/** [downloaded] as for [openAlbum]. */
fun SimpleLightScreen<*>.openArtist(
    name: String,
    parent: Parent,
    credit: ArtistCredit = ArtistCredit.ALBUM,
    downloaded: Boolean = false,
) {
    if (name.isBlank()) return
    openPlace(artistPlace(name, downloaded), parent, downloaded) {
        go { ArtistDetailScreen(it, name, credit, downloaded) }
    }
}
