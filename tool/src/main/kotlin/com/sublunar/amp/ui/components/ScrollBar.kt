package com.sublunar.amp.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import com.sublunar.amp.ui.SDK_GREY
import com.sublunar.amp.ui.px
import com.thelightphone.sdk.ui.LightThemeTokens
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The thin bar down the right edge of a Light list, drawn the way the LP3 draws
 * its own: a hairline for the whole travel and a thicker bar over what's visible.
 * Drawn only when there is something to scroll (otherwise it reads as a border).
 */
@Composable
fun BoxScope.ListScrollBar(state: LazyListState) = ListScrollBar(rememberScrollTarget(state))

@Composable
fun BoxScope.ListScrollBar(target: ScrollTarget, lane: Dp = px(SCROLLBAR_LANE_PX)) {
    val total = target.totalItems
    val visible = target.visibleItems
    if (total == 0 || visible == 0 || visible >= total) return

    val fraction = (target.extent / total).coerceAtLeast(MIN_FRACTION)
    val travel = (target.position / (total - target.extent).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)

    val scope = rememberCoroutineScope()
    // The gesture reads the current target: a ScrollTarget is rebuilt on every
    // scroll, so keying the pointer input on it would cancel the drag at once.
    val latest by rememberUpdatedState(target)

    BoxWithConstraints(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .fillMaxHeight()
            .width(lane)
            .pointerInput(Unit) {
                // Where in the list a touch at this height points. The thumb's
                // length comes off the travel and half of it off the touch, so the
                // thumb centres on the finger instead of jumping a thumb down.
                fun indexAt(y: Float): Int {
                    val now = latest
                    if (now.totalItems == 0) return 0
                    val frac = (now.visibleItems.toFloat() / now.totalItems)
                        .coerceAtLeast(MIN_FRACTION)
                    val thumb = size.height * frac
                    val travelPx = (size.height - thumb).coerceAtLeast(1f)
                    val furthest = (now.totalItems - now.visibleItems).coerceAtLeast(0)
                    val at = ((y - thumb / 2f) / travelPx).coerceIn(0f, 1f)
                    return (at * furthest).roundToInt()
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    scope.launch { latest.scrollTo(indexAt(down.position.y)) }
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        scope.launch { latest.scrollTo(indexAt(change.position.y)) }
                        if (!change.pressed) break
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(px(TRACK_PX))
                .background(LightThemeTokens.colors.content),
        )
        val barHeight = maxHeight * fraction
        Box(
            modifier = Modifier
                .offset(y = (maxHeight - barHeight) * travel)
                .width(px(THUMB_PX))
                .height(barHeight)
                .background(LightThemeTokens.colors.content),
        )
    }
}

/**
 * Light's "inside" scroll bar (LightScrollView's), shown the way the stock Photos
 * tool shows it: over the content at the right edge while the list moves and for a
 * moment after, then gone. Grabbing it while it shows drags the list; hidden, it
 * takes no touches, so the covers under it stay tappable.
 *
 * [moreBelow] puts [MoreBelowDots] at its foot while it is away: they fade out as
 * the list starts to move, and in only once it has stopped and the bar is going.
 * [topPx] keeps the bar below a header the list runs behind.
 */
@Composable
fun BoxScope.OverlayScrollBar(
    target: ScrollTarget,
    scrolling: Boolean,
    moreBelow: Boolean = false,
    topPx: Int = 0,
) {
    var dragging by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(scrolling || dragging) {
        if (scrolling || dragging) {
            shown = true
        } else {
            delay(OVERLAY_LINGER_MS)
            shown = false
        }
    }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(if (shown) OVERLAY_FADE_IN_MS else OVERLAY_FADE_OUT_MS),
        label = "overlayScrollBar",
    )
    // A fade of their own, not the bar's turned round: scrolling up from the end puts
    // more below before the bar is up, and they would flash in. [scrolling] is read
    // beside [shown], which only follows it a frame later.
    val dotsShown = moreBelow && !scrolling && !dragging && !shown
    val dotsAlpha by animateFloatAsState(
        targetValue = if (dotsShown) 1f else 0f,
        animationSpec = tween(if (dotsShown) OVERLAY_FADE_IN_MS else OVERLAY_FADE_OUT_MS),
        label = "moreBelowDots",
    )
    if (dotsAlpha > 0f) MoreBelowDots(dotsAlpha)
    val total = target.totalItems
    val visible = target.visibleItems
    if (alpha == 0f || total == 0 || visible == 0 || visible >= total) return

    val fraction = (target.extent / total).coerceIn(OVERLAY_MIN_FRACTION, OVERLAY_MAX_FRACTION)
    val travel = (target.position / (total - target.extent).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
    val scope = rememberCoroutineScope()
    // Read live in the gesture, as in ListScrollBar.
    val latest by rememberUpdatedState(target)

    BoxWithConstraints(
        modifier = Modifier
            .align(Alignment.TopEnd)
            // The list's whole height, as the lists' own bar takes.
            .padding(top = px(topPx))
            .fillMaxHeight()
            // The lists' lane, so every bar in the app stands on one line.
            .width(px(SCROLLBAR_LANE_PX))
            .alpha(alpha)
            .then(
                if (!shown) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        // The thumb centred on the finger, as in ListScrollBar.
                        fun indexAt(y: Float): Int {
                            val now = latest
                            if (now.totalItems == 0) return 0
                            val frac = (now.visibleItems.toFloat() / now.totalItems)
                                .coerceIn(OVERLAY_MIN_FRACTION, OVERLAY_MAX_FRACTION)
                            val thumb = size.height * frac
                            val travelPx = (size.height - thumb).coerceAtLeast(1f)
                            val furthest = (now.totalItems - now.visibleItems).coerceAtLeast(0)
                            val at = ((y - thumb / 2f) / travelPx).coerceIn(0f, 1f)
                            return (at * furthest).roundToInt()
                        }
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            dragging = true
                            try {
                                scope.launch { latest.scrollTo(indexAt(down.position.y)) }
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    scope.launch { latest.scrollTo(indexAt(change.position.y)) }
                                    if (!change.pressed) break
                                    change.consume()
                                }
                            } finally {
                                dragging = false
                            }
                        }
                    }
                },
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(px(TRACK_PX))
                .background(LightThemeTokens.colors.content),
        )
        val barHeight = maxHeight * fraction
        Box(
            modifier = Modifier
                .offset(y = (maxHeight - barHeight) * travel)
                .width(px(THUMB_PX))
                .height(barHeight)
                .background(LightThemeTokens.colors.content),
        )
    }
}

/**
 * There is more to scroll to, as the stock Notes tool says it, here at the
 * foot of the bar's lane, where it covers nothing. Grey and small, and takes no
 * touches: the player's menu is the same glyph, large and white.
 */
@Composable
private fun BoxScope.MoreBelowDots(alpha: Float) {
    Box(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .width(px(SCROLLBAR_LANE_PX))
            .alpha(alpha),
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(AppIcons.More, size = px(MORE_DOTS_PX), tint = SDK_GREY)
    }
}

/**
 * Notes' dots: 38px across. The glyph is centred in a square box, which ends the
 * dots 16px above the bar, level with the last track's line on an album's page.
 */
private const val MORE_DOTS_PX = 40

/**
 * The SDK's inside bar on the LP3: a thumb between a tenth and most of the track.
 */
private const val OVERLAY_MIN_FRACTION = 0.1f
private const val OVERLAY_MAX_FRACTION = 0.85f

/** How long the bar stays once the list stops, before it fades. */
private const val OVERLAY_LINGER_MS = 1000L

/** Fades in and out rather than popping, as Photos' does. Judged by eye, not measured. */
private const val OVERLAY_FADE_IN_MS = 250
private const val OVERLAY_FADE_OUT_MS = 400

/**
 * The lane the bar lives in, which lists inset their content by. The A–Z strip's
 * width on purpose: both centre in their lane, so the bar and the letters share an
 * axis and swapping one for the other doesn't shift anything sideways.
 */
const val SCROLLBAR_LANE_PX = INDEX_STRIP_PX

/** Below this the bar is too short to grab hold of visually. */
private const val MIN_FRACTION = 0.06f
/** The SDK's own bar on the LP3: a 1dp line under a 5dp thumb. */
private const val TRACK_PX = 3
private const val THUMB_PX = 15
