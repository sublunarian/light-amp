package com.sublunar.amp.ui.components

import androidx.compose.runtime.collectAsState
import com.sublunar.amp.App
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.px

/**
 * Screen chrome for the utility screens (settings, sort, action sheets): an
 * [AppHeader] with back and title, then the body.
 */
@Composable
fun ListScreen(
    onBack: () -> Unit,
    title: String,
    subtitle: String? = null,
    /**
     * Rows a step up, at the stock menus' Heading, as LightOS's own settings
     * are: Amp's settings pages — see [LocalMenuHeading]. The More page and the
     * ⋮ menus stay a step below.
     */
    headingRows: Boolean = false,
    /** Rows at an artless library list's type and pitch, for a page of things to listen to — see [LocalMenuListType]. */
    listRows: Boolean = false,
    /** A page under Settings: its one-line rows six to the screen, not seven — see [SETTINGS_ROW_PX]. */
    settingsPage: Boolean = false,
    /** Seven to the screen even with the Six-Row Menus trial on: the long-press menus, the genre list, Library Home. */
    sevenRows: Boolean = false,
    rightAction: HeaderAction? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val roomyMenus = headingRows && !sevenRows && App.settings.trialRoomyMenus.state.collectAsState().value
    PlayerTheme {
        CompositionLocalProvider(
            LocalMenuHeading provides headingRows,
            LocalMenuListType provides if (listRows) ROW_TYPE else null,
            LocalHeadingRowPx provides if (settingsPage || roomyMenus) SETTINGS_ROW_PX else HEADING_ROW_PX,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                AppHeader(
                    onBack = onBack,
                    title = if (subtitle == null) title else null,
                    // With a subtitle, the player's own two-line card, so a sheet
                    // opened from it doesn't restate the track at a different size.
                    titleContent = if (subtitle != null) {
                        { TitleCard(title, subtitle) }
                    } else {
                        null
                    },
                    rightAction = rightAction,
                )
                content()
            }
        }
    }
}

/**
 * The body of an action sheet: rows that scroll once there are more than fit.
 * Sheets are built from conditionals, so the longest ones overflow the screen,
 * and a plain Column would hide the rows past the bottom.
 */
@Composable
fun ActionList(content: @Composable ColumnScope.() -> Unit) {
    val state = rememberScrollState()
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state)
                .padding(start = px(LIST_EDGE_PX), end = px(SCROLLBAR_LANE_PX)),
            content = content,
        )
        // The lists' scroll bar, via rememberScrollTarget(ScrollState).
        ListScrollBar(rememberScrollTarget(state))
    }
}
