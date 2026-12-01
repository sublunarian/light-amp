package com.sublunar.amp.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * What the A–Z strip and the scroll bar need from a list: where it is, how long it
 * is, and how to move it, in item indices. Not a `LazyListState` because the album
 * lists can be a grid, whose state is a different type carrying the same facts.
 */
class ScrollTarget(
    val firstVisibleIndex: Int,
    val totalItems: Int,
    val visibleItems: Int,
    val scrollTo: suspend (Int) -> Unit,
    /**
     * How far down the list is, in items, counting the part of the top one scrolled
     * off: a list a part-row too long scrolls without its first item changing, and
     * the bar's thumb still has to move.
     */
    val position: Float = firstVisibleIndex.toFloat(),
    /** How many items the screen holds, in the same fractional measure. */
    val extent: Float = visibleItems.toFloat(),
)

@Composable
fun rememberScrollTarget(state: LazyListState): ScrollTarget {
    val info = state.layoutInfo
    // Only rows wholly on screen count as shown: a list a part-row too long still
    // scrolls, and with every row partly showing it would look as if it didn't.
    val shown = info.visibleItemsInfo.count {
        it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset
    }.coerceAtLeast(1)
    val items = info.visibleItemsInfo.map { ShownItem(it.index, it.offset - info.viewportStartOffset, it.size) }
    // Kept once seen: a page's head can be several rows tall, and the thumb would
    // jump as it left the screen and counted as one.
    val head = remember(state) { intArrayOf(0) }
    items.firstOrNull { it.index == 0 }?.let { head[0] = it.size }
    val (position, extent) = listPlace(
        info.totalItemsCount,
        items,
        info.viewportEndOffset - info.viewportStartOffset,
        head[0],
    ) ?: (state.firstVisibleItemIndex.toFloat() to shown.toFloat())
    return remember(state, info.totalItemsCount, shown, position, extent) {
        ScrollTarget(
            firstVisibleIndex = state.firstVisibleItemIndex,
            totalItems = info.totalItemsCount,
            visibleItems = shown,
            scrollTo = { state.scrollToItem(it) },
            position = position,
            extent = extent.coerceAtMost(info.totalItemsCount.toFloat()),
        )
    }
}

/** A list's item on screen, [offset] from the top of it, in pixels: or a grid's line of [count], [index] the first. */
internal data class ShownItem(val index: Int, val offset: Int, val size: Int, val count: Int = 1)

/**
 * How far down a list is and how much of it the screen holds, as
 * [ScrollTarget.position] and [ScrollTarget.extent], or null with nothing to go on.
 *
 * Worked out in pixels and only then put in items, so rows of different heights
 * still add up: nothing is above at the top, nothing below at the end, and the
 * thumb reaches both. What is off screen takes the average of the rows on it, an
 * item of a grid's line its share of the line, except the first item, which is
 * [headPx] tall where that is known (not 0).
 */
internal fun listPlace(total: Int, shown: List<ShownItem>, viewportPx: Int, headPx: Int): Pair<Float, Float>? {
    val first = shown.firstOrNull() ?: return null
    val last = shown.last()
    val rows = shown.filter { it.index > 0 }.ifEmpty { shown }
    val average = rows.sumOf { it.size }.toFloat() / rows.sumOf { it.count }
    if (average <= 0f || viewportPx <= 0) return null

    val head = if (headPx > 0) headPx.toFloat() else average
    fun heightOf(row: ShownItem) = if (row.index == 0 && headPx > 0) head else average * row.count
    fun heightBefore(index: Int) = if (index <= 0) 0f else head + (index - 1) * average
    fun share(hiddenPx: Int, size: Int) = if (size <= 0) 0f else hiddenPx.coerceIn(0, size).toFloat() / size

    val above = heightBefore(first.index) + share(-first.offset, first.size) * heightOf(first)
    val below = heightBefore(total) - heightBefore(last.index + last.count) +
        share(last.offset + last.size - viewportPx, last.size) * heightOf(last)
    val items = total / (above + viewportPx + below)
    return above * items to viewportPx * items
}

@Composable
fun rememberScrollTarget(state: LazyGridState): ScrollTarget {
    val info = state.layoutInfo
    // As a list's, a line of covers at a time: wholly on screen to count as shown,
    // and placed by its pixels, so the thumb moves with the covers and not a line at a go.
    val shown = info.visibleItemsInfo.count {
        it.offset.y >= info.viewportStartOffset && it.offset.y + it.size.height <= info.viewportEndOffset
    }.coerceAtLeast(1)
    val lines = info.visibleItemsInfo.groupBy { it.offset.y }.map { (top, items) ->
        val first = items.minOf { it.index }
        val isLast = first + items.size >= info.totalItemsCount
        ShownItem(
            first,
            top - info.viewportStartOffset,
            // With the gap under it, which scrolls by as well.
            items.maxOf { it.size.height } + if (isLast) 0 else info.mainAxisItemSpacing,
            items.size,
        )
    }.sortedBy { it.index }
    // The page's head, as in a list, where it has a line to itself.
    val head = remember(state) { intArrayOf(0) }
    lines.firstOrNull { it.index == 0 }?.let { head[0] = if (it.count == 1) it.size else 0 }
    val (position, extent) = listPlace(
        info.totalItemsCount,
        lines,
        info.viewportEndOffset - info.viewportStartOffset,
        head[0],
    ) ?: (state.firstVisibleItemIndex.toFloat() to shown.toFloat())
    return remember(state, info.totalItemsCount, shown, position, extent) {
        ScrollTarget(
            firstVisibleIndex = state.firstVisibleItemIndex,
            totalItems = info.totalItemsCount,
            visibleItems = shown,
            scrollTo = { state.scrollToItem(it) },
            position = position,
            extent = extent.coerceAtMost(info.totalItemsCount.toFloat()),
        )
    }
}

/**
 * The same facts from a plain scrolling column (the action sheets), counted in
 * pixels where a list counts items: the bar only shows proportions, and a sheet
 * a few pixels too long still has a bar.
 */
@Composable
fun rememberScrollTarget(state: ScrollState): ScrollTarget {
    val viewport = state.viewportSize
    val content = viewport + state.maxValue
    return remember(state, state.value, viewport, content) {
        ScrollTarget(
            firstVisibleIndex = state.value,
            totalItems = content,
            visibleItems = viewport,
            scrollTo = { state.scrollTo(it) },
        )
    }
}
