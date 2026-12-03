package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.SETTINGS_GLYPH_PX
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.HeaderAction
import com.thelightphone.sdk.SimpleLightScreen

/**
 * Open library search from a sub-page: search is a state of the shell, so
 * unwind to the shell and start it there the way the shell's own search button
 * does, keyboard and all.
 */
fun SimpleLightScreen<*>.openLibrarySearch() {
    backToRoot()
    startSearch()
}

/**
 * A library page's right-hand corner: More.
 *
 * [page] tells More whose view, sort and filter it is showing, since the corner
 * is drawn by the page itself.
 */
@Composable
fun SimpleLightScreen<*>.libraryCornerAction(
    page: LibraryPage,
    /** Only where the page's name isn't a constant — see [MoreScreen]. */
    pageTitle: String? = null,
): HeaderAction =
    HeaderAction(AppIcons.Sort) { go { MoreScreen(it, page, pageTitle) } }

/** The Settings gear in a header's corner. */
@Composable
fun SimpleLightScreen<*>.settingsAction(): HeaderAction =
    HeaderAction(AppIcons.Settings, iconPx = SETTINGS_GLYPH_PX) { go { SettingsScreen(it) } }

/**
 * Chrome for every library sub-page (album, artist, playlist, …): the page's own
 * content with the library's bottom bar kept underneath it, or [bar] in its place.
 */
@Composable
fun SimpleLightScreen<*>.LibrarySubPage(
    bar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    leaveOnLibraryChange()
    PlayerTheme(library = true) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.fillMaxSize()) { content() }
            }
            if (bar != null) {
                bar()
                return@Column
            }
            Navbar(
                onSearch = { openLibrarySearch() },
                onNowPlaying = { go { NowPlayingScreen(it) } },
                // The top of the library, however deep this page is.
                onBrowse = {
                    LibraryNav.openLibraryIndex()
                    backToRoot()
                },
            )
        }
    }
}
