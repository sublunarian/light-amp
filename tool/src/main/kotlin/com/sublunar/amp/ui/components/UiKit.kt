@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.sublunar.amp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import com.thelightphone.sdk.ui.LocalHapticsEnabled
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.App
import com.sublunar.amp.art.ArtworkNeed
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Waits between tries for the cover in front of the user, see [rememberArtwork]. */
private val FOCUSED_RETRY_MS = longArrayOf(3_000L, 8_000L, 20_000L)

@Composable
fun rememberArtwork(
    coverArtId: String?,
    sizePx: Int,
    need: ArtworkNeed = ArtworkNeed.BROWSING,
    /** The source the cover belongs to, where it isn't the browsed one — see ArtworkLoader.load. */
    fromSource: String? = null,
): ImageBitmap? = rememberArtworkLoad(coverArtId, sizePx, need, fromSource).image

/**
 * A cover as it loads. [settled] once the first try is over: from then on a null
 * [image] means the track has no cover to show, though a later try may still
 * bring one.
 */
class ArtworkLoad(val image: ImageBitmap?, val settled: Boolean)

/** [rememberArtwork], saying also whether there is still a cover to wait for. */
@Composable
fun rememberArtworkLoad(
    coverArtId: String?,
    sizePx: Int,
    need: ArtworkNeed = ArtworkNeed.BROWSING,
    fromSource: String? = null,
): ArtworkLoad {
    // Gated here, the only way into the artwork cache, so hiding covers also stops
    // fetching and decoding them.
    val hidden by App.hideArtwork.collectAsState()
    // Seeded from the memory cache so a decoded cover is there on the first frame.
    val cached = if (hidden) null else App.artwork.peek(coverArtId, sizePx, fromSource)
    // State keyed on the cover, not held across the change: produceState kept its
    // value across a key change until the producer assigned one, so a cover served
    // from the memory cache left the previous track's sleeve on screen.
    var image by remember(coverArtId, sizePx, hidden, fromSource) { mutableStateOf(cached) }
    var settled by remember(coverArtId, sizePx, hidden, fromSource) {
        mutableStateOf(cached != null || hidden || coverArtId.isNullOrBlank())
    }
    // Whether the cover may be fetched now is part of the effect's key, so a cover
    // refused once is asked for again when the rules allow it. Read unconditionally
    // (ARCHITECTURE.md on conditional reads).
    val rules by App.rules.collectAsState()
    val allowed = when (need) {
        ArtworkNeed.FOCUSED -> rules.mayFetchFocusedArt
        ArtworkNeed.BROWSING -> rules.mayMoveHeavyBytes
    }
    LaunchedEffect(coverArtId, sizePx, hidden, allowed, fromSource) {
        if (image != null) return@LaunchedEffect
        if (hidden || coverArtId.isNullOrBlank()) return@LaunchedEffect
        image = App.artwork.load(coverArtId, sizePx, need, fromSource)
        settled = true
        // The cover in front of the user is worth asking for again: on poor
        // reception the first request loses to its song. A list row isn't, the
        // next scroll asks.
        if (need == ArtworkNeed.FOCUSED && allowed) {
            for (wait in FOCUSED_RETRY_MS) {
                if (image != null) break
                delay(wait)
                image = App.artwork.load(coverArtId, sizePx, need, fromSource)
            }
        }
    }
    return ArtworkLoad(image, settled)
}

/**
 * Haptics for presses: the phone's own click for taps, the heavier pattern for
 * holds. The LP3 draws no press indication, so this is the only confirmation a
 * tap registered. The tap is the SDK buttons' click, through the vibrator and
 * the phone's haptics setting: Android's text-handle tick, used before, was too
 * light for the LP3 to play at all.
 */
@Composable
fun rememberTapHaptics(): Pair<() -> Unit, () -> Unit> {
    val haptics = LocalHapticFeedback.current
    val enabled = LocalHapticsEnabled.current
    return remember(haptics, enabled) {
        Pair(
            { if (enabled) App.vibrator?.click() },
            { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
        )
    }
}

/**
 * A long press held for [LONG_PRESS_MS], a little longer than the platform's
 * ~400–500ms, which let a thumb resting mid-scroll open a context menu.
 */
@Composable
fun Modifier.slowLongPress(onClick: () -> Unit, onLongPress: () -> Unit): Modifier {
    val (tick, thud) = rememberTapHaptics()
    // Read through state rather than keyed on, so a recomposing row doesn't
    // restart the gesture mid-press.
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLongPress)
    return this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown()
            val startedAt = System.currentTimeMillis()
            val up = withTimeoutOrNull(LONG_PRESS_MS) { waitForUpOrCancellation() }
            when {
                up != null -> {
                    tick()
                    click()
                }
                // Null means the hold outlasted the deadline or a scroll took the
                // pointer away. Only the clock tells them apart.
                System.currentTimeMillis() - startedAt >= LONG_PRESS_MS -> {
                    thud()
                    long()
                    // Swallow the release so it doesn't also read as a tap.
                    waitForUpOrCancellation()
                }
            }
        }
    }
}

/**
 * Every hold in the app, text fields included: long enough that a thumb resting
 * mid-scroll doesn't open a menu, short enough not to feel slow. (900ms was
 * safe but sluggish.)
 */
const val LONG_PRESS_MS = 600L

/**
 * A row that responds to a tap, and optionally to a long press through
 * [slowLongPress], so every long press in the app is the same length.
 * `combinedClickable` can't be given a timeout: it reads Android's ~400ms from the
 * ambient ViewConfiguration, and the local that overrides it is blocked in the SDK
 * sandbox.
 */
@Composable
fun Modifier.rowClickable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
): Modifier {
    if (onLongClick != null) {
        return this.slowLongPress(onClick = onClick, onLongPress = onLongClick)
    }
    val interaction = remember { MutableInteractionSource() }
    val (tick, _) = rememberTapHaptics()
    return this.combinedClickable(
        interactionSource = interaction,
        indication = null,
        onClick = { tick(); onClick() },
    )
}

/**
 * A finger pressed and slid along the element, as a fraction of its width:
 * [onMove] on the press and at every step while it is held, [onEnd] once with
 * where it lifted. Nothing while not [enabled].
 */
@Composable
fun Modifier.horizontalScrub(
    enabled: Boolean = true,
    onMove: (Float) -> Unit,
    onEnd: (Float) -> Unit,
): Modifier {
    // Read through state rather than keyed on, so a value the callbacks use
    // changing mid-scrub (the track's length arriving) doesn't end the gesture.
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    return this.pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            fun ratioAt(x: Float) = (x / size.width).coerceIn(0f, 1f)
            var ratio = ratioAt(down.position.x)
            move(ratio)
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull() ?: break
                ratio = ratioAt(change.position.x)
                move(ratio)
                if (!change.pressed) break
                change.consume()
            }
            end(ratio)
        }
    }
}

/** Icon and button counterpart to [rowClickable]: the SDK's clickable, which clicks as a finger lands. */
@Composable
fun Modifier.appClickable(onClick: () -> Unit): Modifier = this.lightClickable(onClick = onClick)

/**
 * A menu row, drawn the way the phone's own menus are: one line for a row that does
 * something, and for a setting its name small above its value large. The line is
 * Copy, one step below the stock menus' Heading, which shouted on a page of rows.
 */
@Composable
fun TextRow(
    title: String,
    modifier: Modifier = Modifier,
    /** A setting's current value, drawn large under the title, which becomes its label. */
    value: String? = null,
    /** A glyph on the [value]'s line, just after it: a sort's direction. */
    valueTrailing: (@Composable () -> Unit)? = null,
    /** Drawn in the [value]'s place, which still names it to anything reading the row. */
    valueContent: (@Composable () -> Unit)? = null,
    /**
     * A line under the title saying what the row does or how it stands. One line
     * unless [subtitleLines] says otherwise, so a list of names doesn't go ragged.
     */
    subtitle: String? = null,
    subtitleLines: Int = 1,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /**
     * On a picker, whether this is the choice in effect, ticked at the row's end
     * where there is no [trailing]; null on a row that isn't a choice.
     */
    checked: Boolean? = null,
    /** TRIAL: the line one SDK step up, at the stock menus' Heading. */
    heading: Boolean = LocalMenuHeading.current,
    /** A hold, for a row that does a second thing (only with [onClick]). Before [onClick], so a trailing lambda stays the tap. */
    onLongClick: (() -> Unit)? = null,
    /**
     * Null for a row that states something rather than opening it (a setting with
     * only one possible value): it takes no press and its main line is dimmed.
     */
    onClick: (() -> Unit)? = null,
) {
    val list = LocalMenuListType.current
    // A one-line row takes a fixed pitch: the list's own on a list page, else
    // the Heading one, six under the header (seven on a page that asks).
    val oneLine = value == null && subtitle.isNullOrBlank()
    val pitch = when {
        !oneLine -> null
        list != null -> list.oneLinePx
        heading -> LocalHeadingRowPx.current
        else -> null
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .let { if (onClick == null) it else it.rowClickable(onClick, onLongClick) }
            .let { if (pitch == null) it else it.height(px(pitch)) }
            // Inset at the start only: the list already ends at its scroll bar's lane.
            .padding(
                // A library-list page lines its text up with the library's own lists.
                start = px(if (list != null) LIST_LEAD_PX else MENU_ROW_INSET_PX),
                top = px(if (pitch == null) MENU_PAD_PX else 0),
                bottom = px(if (pitch == null) MENU_PAD_PX else 0),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(px(MENU_GAP_PX)))
        }
        Column(modifier = Modifier.weight(1f)) {
            if (value != null) {
                MenuLabel(title)
                if (valueContent != null) {
                    valueContent()
                } else if (valueTrailing != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MenuLine(value, disabled = onClick == null, heading, list)
                        Spacer(Modifier.width(px(VALUE_GLYPH_GAP_PX)))
                        valueTrailing()
                    }
                } else {
                    MenuLine(value, disabled = onClick == null, heading, list)
                }
            } else {
                MenuLine(title, disabled = onClick == null, heading, list)
                if (!subtitle.isNullOrBlank()) MenuLabel(subtitle, maxLines = subtitleLines)
            }
        }
        when {
            trailing != null -> trailing()
            checked == true -> LightIcon(LightIcons.ACCEPT, size = CHECK_SCALE)
            // A picker's other choices keep the tick's room, so their text wraps
            // where the chosen one's does, as the queue keeps the grab bar's.
            checked == false -> LightIcon(LightIcons.ACCEPT, size = CHECK_SCALE, modifier = Modifier.alpha(0f), contentDescription = null)
        }
    }
}

/** TRIAL: whether this page's menu rows are drawn at Heading, set by [ListScreen]. */
val LocalMenuHeading = compositionLocalOf { false }

/** The library list type this page's menu rows take instead, set by [ListScreen]; null for menu type. */
val LocalMenuListType = compositionLocalOf<RowType?> { null }


/** The tick's size, as a multiple of the SDK icon's own. */
private const val CHECK_SCALE = 1.4f

/** A menu row's main line, in Light's Copy (see [TextRow]). */
@Composable
private fun MenuLine(
    text: String,
    disabled: Boolean,
    heading: Boolean = false,
    list: RowType? = null,
) {
    if (list != null) {
        AppText(text, pxSp(list.titlePx), lineHeight = pxSp(list.titleLinePx), role = list.titleRole, disabled = disabled, maxLines = 1)
        return
    }
    AppText(
        text,
        pxSp(if (heading) LightType.HEADING_PX else LightType.COPY_PX),
        lineHeight = pxSp(if (heading) LightType.HEADING_LINE_PX else MENU_LINE_PX),
        role = if (heading) TextRole.Heading else TextRole.Copy,
        disabled = disabled,
        maxLines = 1,
    )
}

/** A menu row's small line, above a value or under a verb: Light's Detail. */
@Composable
private fun MenuLabel(text: String, maxLines: Int = 1) {
    AppText(
        text,
        pxSp(LightType.DETAIL_PX),
        lineHeight = pxSp(MENU_LABEL_LINE_PX),
        role = TextRole.Detail,
        dim = true,
        maxLines = maxLines,
    )
}

/** A menu row's lines as the SDK sets copy (1.5× its size) and detail (1.45×) on the LP3. */
private const val MENU_LINE_PX = 93
private const val MENU_LABEL_LINE_PX = 60

/** Where a menu row's text starts: two grid units, as on the phone's own text-only lists. */
const val MENU_INSET_PX = 80

/** The same, measured inside a list, which already keeps [LIST_EDGE_PX] from the screen's edge. */
const val MENU_ROW_INSET_PX = MENU_INSET_PX - LIST_EDGE_PX

/** Above and below a row's text: with Copy's line, a 136px pitch. */
private const val MENU_PAD_PX = 32

/** Six to the 1080px under the header. */
internal const val HEADING_ROW_PX = 180

/** Seven to the 1080px under the header: the long-press menus and Library Home, which hold more. */
internal const val SEVEN_ROW_PX = 154

/** The pitch of a one-line row at Heading size on this page: [HEADING_ROW_PX] or [SEVEN_ROW_PX]. */
val LocalHeadingRowPx = compositionLocalOf { HEADING_ROW_PX }

/** Between a leading glyph and the text: one unit. */
private const val MENU_GAP_PX = 40

/** Between a value and the glyph after it: close enough to read as one. */
private const val VALUE_GLYPH_GAP_PX = 24

/**
 * One of Light's centred verbs: a word in capitals on its own line, as on the
 * first-run source list and the Clear a held field offers.
 */
@Composable
fun ChoiceButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .appClickable(onClick = onClick)
            .padding(vertical = px(40)),
        contentAlignment = Alignment.Center,
    ) {
        // Light's Button tracking, but Regular: the style asks for Medium, which
        // the phone lacks, and AppText would round it up to Bold.
        AppText(
            label,
            pxSp(LightType.COPY_PX),
            role = TextRole.Button,
            weight = FontWeight.Normal,
        )
    }
}

/** A short dim line in the middle of a page with nothing else to show yet ("Loading…"). */
@Composable
fun CenteredNote(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AppText(text, pxSp(LightType.DETAIL_PX), dim = true)
    }
}

/** What an empty page says, and a tap it offers beneath, if any: see [EmptyState]. */
class EmptyPage(val text: String, val action: String? = null, val onAction: () -> Unit = {})

@Composable
fun EmptyState(text: String) = EmptyState(EmptyPage(text))

/** The page's piece, dim in the middle; its action beneath at full strength, a line to tap. */
@Composable
fun EmptyState(page: EmptyPage) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppText(
                page.text,
                pxSp(LightType.COPY_PX),
                lineHeight = pxSp(LightType.COPY_LINE_PX),
                dim = true,
                align = TextAlign.Center,
            )
            page.action?.let { action ->
                AppText(
                    action,
                    pxSp(LightType.COPY_PX),
                    modifier = Modifier.appClickable(onClick = page.onAction).padding(vertical = px(40)),
                    lineHeight = pxSp(LightType.COPY_LINE_PX),
                    align = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun SectionLabel(
    text: String,
    /** Grey, as a note between rows; white where it heads a group of the rows below it. */
    dim: Boolean = true,
    /** Makes the whole line a button — with [trailing] to say so. */
    onClick: (() -> Unit)? = null,
    /** A glyph just after the words, on their line. */
    trailing: (@Composable () -> Unit)? = null,
    /** Where the words start in the list: the menus' inset unless a list lines them up elsewhere. */
    startPx: Int = MENU_ROW_INSET_PX,
    /** The air above the words, where the rows above don't already leave it. */
    topPx: Int = SECTION_TOP_PX,
) {
    Row(
        modifier = Modifier
            .then(if (onClick != null) Modifier.fillMaxWidth().appClickable(onClick = onClick) else Modifier)
            .padding(start = px(startPx), top = px(topPx), bottom = px(SECTION_BOTTOM_PX)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppText(
            text,
            pxSp(LightType.DETAIL_PX),
            lineHeight = pxSp(LightType.DETAIL_LINE_PX),
            role = TextRole.Detail,
            dim = dim,
        )
        if (trailing != null) {
            Spacer(Modifier.width(px(SECTION_GLYPH_GAP_PX)))
            trailing()
        }
    }
}

private const val SECTION_GLYPH_GAP_PX = 16


private const val SECTION_TOP_PX = 40
private const val SECTION_BOTTOM_PX = 12

/** How long a notice stays: long enough to read. */
const val NOTICE_MS = 2500L

/**
 * A word or two dead centre, above everything else: "Couldn't save", and on a
 * second line why. Inset so a long reason wraps instead of running off the screen.
 */
@Composable
fun BoxScope.NoticePill(text: String) {
    AppText(
        text,
        pxSp(ROW_TITLE_PX),
        align = TextAlign.Center,
        modifier = Modifier
            .align(Alignment.Center)
            .padding(horizontal = px(LIST_EDGE_PX))
            .clip(RoundedCornerShape(px(24)))
            // The page's own background, so it follows the theme and Invert Colours.
            .background(LightThemeTokens.colors.background)
            .padding(horizontal = px(44), vertical = px(28)),
    )
}
