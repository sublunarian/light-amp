package com.sublunar.amp.playback

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TapWouldPauseTest {

    @Test
    fun `a song playing or buffering on the phone pauses`() {
        assertTrue(tapWouldPause(casting = false, parked = false, playing = true, buffering = false))
        assertTrue(tapWouldPause(casting = false, parked = false, playing = false, buffering = true))
        assertFalse(tapWouldPause(casting = false, parked = false, playing = false, buffering = false))
    }

    @Test
    fun `a parked song always plays`() {
        assertFalse(tapWouldPause(casting = false, parked = true, playing = true, buffering = true))
    }

    @Test
    fun `while casting only playing counts, parked or not`() {
        assertTrue(tapWouldPause(casting = true, parked = true, playing = true, buffering = false))
        assertFalse(tapWouldPause(casting = true, parked = false, playing = false, buffering = true))
    }
}
