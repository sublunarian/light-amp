package com.sublunar.amp.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Song Info's release date — see [releaseDateOf]. */
class SongInfoTest {

    @Test
    fun `a date shows as far as it is known`() {
        assertEquals("November 18, 2026", releaseDateOf(20261118, 2026))
        assertEquals("November 2026", releaseDateOf(20261100, 2026))
        assertEquals("2026", releaseDateOf(20260000, 2026))
    }

    @Test
    fun `january 1 stands for a bare year`() {
        assertEquals("1973", releaseDateOf(19730101, 1973))
        assertEquals("January 2, 1973", releaseDateOf(19730102, 1973))
    }

    @Test
    fun `with no date the year stands in, and with neither there is nothing`() {
        assertEquals("1973", releaseDateOf(0, 1973))
        assertNull(releaseDateOf(0, 0))
        assertNull(releaseDateOf(0, null))
    }
}
