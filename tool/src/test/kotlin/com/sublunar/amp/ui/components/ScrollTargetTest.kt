package com.sublunar.amp.ui.components

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where a list's scroll bar stands — see [listPlace]. */
class ScrollTargetTest {

    private val viewport = 920

    /** How far down its travel the thumb is for [sizes] scrolled [scrolled] pixels, as the bar works it out. */
    private fun travel(sizes: List<Int>, scrolled: Int, headPx: Int = sizes.first()): Float {
        var top = -scrolled
        val shown = sizes.mapIndexedNotNull { i, size ->
            val at = top
            top += size
            ShownItem(i, at, size).takeIf { at + size > 0 && at < viewport }
        }
        val (position, extent) = listPlace(sizes.size, shown, viewport, headPx)!!
        return position / (sizes.size - extent)
    }

    @Test
    fun `a short page under a tall head ends at the bar's foot`() {
        // One two-line song under a large cover, with its totals: the thumb stopped under halfway.
        val page = listOf(847, 215, 113)
        assertEquals(0f, travel(page, 0))
        assertEquals(1f, travel(page, page.sum() - viewport), 0.001f)
    }

    @Test
    fun `it ends there for a long page too, and for rows of any height`() {
        val page = listOf(784) + List(40) { if (it % 7 == 0) 88 else if (it % 3 == 0) 212 else 152 } + 131
        assertEquals(0f, travel(page, 0))
        assertEquals(1f, travel(page, page.sum() - viewport), 0.001f)
        assertEquals(1f, travel(page, page.sum() - viewport, headPx = 0), 0.001f)
    }

    @Test
    fun `the thumb only moves down as the page does, the tall head leaving included`() {
        val page = listOf(847) + List(30) { 152 } + 131
        var before = 0f
        for (scrolled in 0..page.sum() - viewport) {
            val now = travel(page, scrolled)
            assertTrue(now >= before - 0.001f, "at $scrolled: $before to $now")
            assertTrue(abs(now - before) < 0.02f, "jump at $scrolled: $before to $now")
            before = now
        }
    }

    /** As [travel], for a grid's [lines] of (height with its gap, items in it). */
    private fun gridTravel(lines: List<Pair<Int, Int>>, scrolled: Int): Float {
        var top = -scrolled
        var index = 0
        val shown = lines.mapNotNull { (height, count) ->
            val line = ShownItem(index, top, height, count)
            top += height
            index += count
            line.takeIf { it.offset + it.size > 0 && it.offset < viewport }
        }
        val headPx = lines.first().let { (height, count) -> if (count == 1) height else 0 }
        val (position, extent) = listPlace(index, shown, viewport, headPx)!!
        return position / (index - extent)
    }

    /** A tall head, then covers three to a line under two headings, the first group's last line short of one. */
    private val grid = listOf(776 to 1, 112 to 1) + List(6) { 354 to 3 } + listOf(354 to 2, 164 to 1) +
        List(8) { 354 to 3 } + listOf(342 to 3)

    @Test
    fun `a grid's thumb reaches both ends`() {
        assertEquals(0f, gridTravel(grid, 0))
        assertEquals(1f, gridTravel(grid, grid.sumOf { it.first } - viewport), 0.001f)
        val covers = List(20) { 354 to 3 } + listOf(342 to 1)
        assertEquals(0f, gridTravel(covers, 0))
        assertEquals(1f, gridTravel(covers, covers.sumOf { it.first } - viewport), 0.001f)
    }

    @Test
    fun `a grid's thumb moves with the covers, not a line at a time`() {
        val end = grid.sumOf { it.first } - viewport
        // A line of covers is about a twentieth of the way down: a thumb that waited for it would jump that far.
        var before = 0f
        for (scrolled in 1..end) {
            val now = gridTravel(grid, scrolled)
            assertTrue(abs(now - before) < 0.02f, "jump at $scrolled: $before to $now")
            before = now
        }
        // Partway through one line, it has moved.
        assertTrue(gridTravel(grid, 2100) > gridTravel(grid, 2000))
    }

    @Test
    fun `nothing on screen is nothing to go on`() {
        assertNull(listPlace(0, emptyList(), viewport, 0))
        assertNull(listPlace(3, listOf(ShownItem(0, 0, 0)), viewport, 0))
    }
}
