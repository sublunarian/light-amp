package com.sublunar.amp.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals

class RemovalQuestionTest {

    @Test
    fun `it says how many songs`() {
        assertEquals("Are you sure you want to remove 1 song from this playlist?", removalQuestion(1))
        assertEquals("Are you sure you want to remove 3 songs from this playlist?", removalQuestion(3))
    }
}
