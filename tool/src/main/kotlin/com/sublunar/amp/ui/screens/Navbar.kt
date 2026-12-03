package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.sublunar.amp.App
import com.sublunar.amp.ui.components.TabGlyphs
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.SelectionState
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.px
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightThemeTokens

/**
 * The bottom bar: the library, search and the player as the phone's own three
 * buttons, laid out as the SDK's LightBottomBar lays out three: start, centre and
 * end, each glyph two grid units, its outer edge two units from the screen's.
 * Plain buttons, not tabs: all three white, none lit. On the home page the
 * library's slot stands empty, the others keeping their places.
 */
@Composable
fun Navbar(
    onSearch: () -> Unit,
    onNowPlaying: () -> Unit,
    /** The library button — see [LibraryNav.libraryIndex]. */
    onBrowse: () -> Unit,
    /** On the library's home page, where the library's slot stands empty. */
    onHome: Boolean = false,
) {
    SimplifiedNavbar(onSearch, onNowPlaying, onBrowse, onHome)
}

@Composable
private fun SimplifiedNavbar(
    onSearch: () -> Unit,
    onNowPlaying: () -> Unit,
    onBrowse: () -> Unit,
    onHome: Boolean,
) {
    val white = LightThemeTokens.colors.content
    ActionBar(
        start = {
            // The home page is the library: no button for it there.
            if (!onHome) {
                BarButton(onBrowse) {
                    AppIcon(AppIcons.Library, size = px(LIBRARY_GLYPH_PX), tint = white)
                }
            }
        },
        centre = {
            BarButton(onSearch) {
                Icon(
                    painterResource(LightIcons.SEARCH.drawableResource),
                    contentDescription = "Search",
                    tint = white,
                    modifier = Modifier.size(px(SDK_GLYPH_PX)),
                )
            }
        },
        end = {
            BarButton(onNowPlaying) {
                AppIcon(AppIcons.Waveform, size = px(SDK_GLYPH_PX), tint = white)
            }
        },
    )
}

/** A bar of up to three actions at the foot of a page, placed as the phone's own bar places them. */
@Composable
internal fun ActionBar(
    modifier: Modifier = Modifier,
    start: @Composable () -> Unit = {},
    centre: @Composable () -> Unit = {},
    end: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(px(BOTTOM_BAR_PX))
            .padding(horizontal = px(EDGE_GLYPH_PX - (BOTTOM_BAR_PX - SDK_GLYPH_PX) / 2)),
    ) {
        Box(Modifier.align(Alignment.CenterStart)) { start() }
        Box(Modifier.align(Alignment.Center)) { centre() }
        Box(Modifier.align(Alignment.CenterEnd)) { end() }
    }
}

/**
 * What a list's bar holds while its songs are being chosen: "+", what to do with
 * them, at the left. Where they can be taken out of the list ([onDelete]) that is
 * at the left instead, with "+" across from it. Neither does anything with none
 * chosen, and a null [onAdd] leaves "+" out.
 */
@Composable
internal fun SelectionBar(
    selection: SelectionState,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    onAdd: (() -> Unit)?,
) {
    val add = @Composable {
        if (onAdd != null) {
            BarButton({ if (selection.count > 0) onAdd() }) { AppIcon(AppIcons.Add, size = px(BAR_ADD_BOX_PX)) }
        }
    }
    if (onDelete == null) {
        ActionBar(modifier, start = add)
    } else {
        ActionBar(
            modifier,
            start = {
                BarButton({ if (selection.count > 0) onDelete() }) {
                    AppIcon(AppIcons.DeleteOutline, size = px(SDK_GLYPH_PX))
                }
            },
            end = add,
        )
    }
}

/** The bar's height square, the glyph centred: a tap target the full height of the bar. */
@Composable
internal fun BarButton(onClick: () -> Unit, glyph: @Composable () -> Unit) {
    Box(
        modifier = Modifier.size(px(BOTTOM_BAR_PX)).appClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { glyph() }
}

/** Height of the library's bottom bar: 4 grid units, as the stock LightOS bar. */
private const val BOTTOM_BAR_PX = 160

/** The glyph box every bar icon is scaled from. */
internal const val NAV_ICON_PX = 114

/**
 * Bringing the tab glyphs closer to one height.
 *
 * A Material icon fills its 24dp viewport differently depending on its shape, so
 * at one box size the bar ran from 66px (playlists) to 90px (artists): four icons
 * in three sizes. `*_DRAWN_PX` is what each glyph drew at the shared box, measured
 * off the panel, and the target is what it should draw instead. Re-measure rather
 * than guess if a glyph changes. The playlist glyph is the reference.
 */
private const val ALBUMS_DRAWN_PX = 105 // 89 measured under a 0.85 trim, so 89 / 0.85
private const val SONGS_DRAWN_PX = 86

/** The artists' microphone, from the glyph's own box, not yet measured on the panel. */
private const val LIGHT_MIC_DRAWN_PX = 108 // 38 of its 40 units


/** The SDK's bar glyph: two grid units (LightBarButtonDefaults.ICON_SIZE_UNITS). */
internal const val SDK_GLYPH_PX = 80

/** The plus fills three fifths of its box: 52px across, as the SDK's X is at its own size. */
private const val BAR_ADD_BOX_PX = 87

/**
 * The library glyph's box. Its stack fills 18.5 of its 24 units, so at the SDK's
 * 80 it drew 62px, the smallest of the three; at this it draws 70, and its lines
 * come to the magnifier's weight.
 */
private const val LIBRARY_GLYPH_PX = 91

/** Where the tall glyphs land: above the playlist's own 66, well under their 90. */
private const val TALL_TARGET_PX = 72

/** A mic is the narrowest of them, so it carries a little more height than the rest. */
private const val ARTISTS_TARGET_PX = 75

private fun navScale(drawnPx: Int, targetPx: Int): Float = targetPx.toFloat() / drawnPx

/** A tab glyph's trim inside a [NAV_ICON_PX] box. */
internal fun tabGlyphScale(tab: LibraryTab): Float = when (tab) {
    LibraryTab.PLAYLISTS -> PLAYLISTS_SCALE
    LibraryTab.ARTISTS -> navScale(LIGHT_MIC_DRAWN_PX, ARTISTS_TARGET_PX)
    LibraryTab.ALBUMS -> navScale(ALBUMS_DRAWN_PX, TALL_TARGET_PX)
    LibraryTab.SONGS -> navScale(SONGS_DRAWN_PX, TALL_TARGET_PX)
}

/** How far a tab glyph rises inside a [NAV_ICON_PX] box. */
internal fun tabGlyphLiftPx(tab: LibraryTab): Int = if (tab == LibraryTab.PLAYLISTS) PLAYLISTS_LIFT_PX else 0

/**
 * How far the outer edge of a glyph sits from the screen's edge, for the bars
 * that stand against them: the simplified nav bar, and the queue's shuffle and
 * repeat. About where a list row's artwork begins, and half the bar's height.
 */
const val EDGE_GLYPH_PX = 80

/** A shade off the reference size, and a shade higher in its box. Judged by eye. */
private const val PLAYLISTS_SCALE = 0.94f
private const val PLAYLISTS_LIFT_PX = 5


