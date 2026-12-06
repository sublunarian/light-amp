package com.sublunar.amp.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import com.sublunar.amp.ui.currentScale
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.sublunar.amp.ui.px
import com.thelightphone.sdk.ui.LightIcons

/**
 * A rating set in place, a menu row tall: five of Light's stars centred on the
 * screen, not between the list's margins, which sit off-centre. The whole row
 * takes the tap: a star, or the gap halfway to the next, rates that many;
 * anywhere left of the first clears it, anywhere right of the last is five.
 */
@Composable
fun StarRatingRow(stars: Int, onRate: (Int) -> Unit) {
    val filled = ImageVector.vectorResource(LightIcons.STAR.drawableResource)
    val outline = ImageVector.vectorResource(LightIcons.STAR_OUTLINE.drawableResource)
    val (tick, _) = rememberTapHaptics()
    val star = with(LocalDensity.current) { px(STAR_ROW_STAR_PX).toPx() }
    val gap = with(LocalDensity.current) { px(STAR_ROW_GAP_PX).toPx() }
    val stars5 = 5 * star + 4 * gap
    val screenWidth = currentScale().windowWidthPx
    // Where the row starts on screen, so the stars can sit on the screen's middle.
    var rowLeft by remember { mutableFloatStateOf(0f) }
    val first = screenWidth / 2f - rowLeft - stars5 / 2
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(px(LocalHeadingRowPx.current))
            .onGloballyPositioned { rowLeft = it.positionInWindow().x }
            .pointerInput(first, star, gap) {
                detectTapGestures { at ->
                    val rated = if (at.x < first) 0 else ((at.x - first + gap / 2) / (star + gap)).toInt().coerceIn(0, 4) + 1
                    tick()
                    onRate(rated)
                }
            },
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(first.roundToInt(), 0) },
            horizontalArrangement = Arrangement.spacedBy(px(STAR_ROW_GAP_PX)),
        ) {
            repeat(5) { i -> AppIcon(if (i < stars) filled else outline, size = px(STAR_ROW_STAR_PX)) }
        }
    }
}

private const val STAR_ROW_STAR_PX = 76
private const val STAR_ROW_GAP_PX = 40

/**
 * Light's arrow pointing up. The SDK has only the down one, `ic_arrow_down_white`,
 * which is these strokes turned over; drawn as they are, they point up.
 */
val LightArrowUp: ImageVector by lazy {
    ImageVector.Builder(
        name = "LightArrowUp",
        defaultWidth = 60.dp,
        defaultHeight = 60.dp,
        viewportWidth = 60f,
        viewportHeight = 60f,
    ).apply {
        ARROW_STROKES.forEach { d ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
}

private val ARROW_STROKES = listOf(
    "M 38.0,21.21 L 30.25,13.46 L 22.0,21.71",
    "M 30.25,13.46 L 30.25,46.54",
)
