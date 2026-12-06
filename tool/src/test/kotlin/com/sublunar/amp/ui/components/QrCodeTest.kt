package com.sublunar.amp.ui.components

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test

class QrCodeTest {

    @Test
    fun `the smallest version that holds the text is used`() {
        assertEquals(21, QrCode.encode("https://a.b").size)
        assertEquals(29, QrCode.encode("https://github.com/sponsors/sublunarian").size)
        assertEquals(41, QrCode.encode("x".repeat(106)).size)
        assertFailsWith<IllegalArgumentException> { QrCode.encode("x".repeat(107)) }
    }

    @Test
    fun `finders sit in three corners`() {
        val qr = QrCode.encode("https://buymeacoffee.com/sublunarian")
        for ((ox, oy) in listOf(0 to 0, qr.size - 7 to 0, 0 to qr.size - 7)) {
            for (i in 0 until 7) {
                assertTrue(qr[ox + i, oy] && qr[ox + i, oy + 6] && qr[ox, oy + i] && qr[ox + 6, oy + i])
            }
            assertTrue(qr[ox + 3, oy + 3] && !qr[ox + 1, oy + 1])
        }
    }

    /** With QR_GRID_DIR set, writes the codes out as rows of 0 and 1, to be read by a real decoder. */
    @Test
    fun `codes can be written out for a decoder`() {
        val dir = System.getenv("QR_GRID_DIR")?.let(::File) ?: return
        dir.mkdirs()
        val texts = listOf(
            "https://github.com/sponsors/sublunarian",
            "https://buymeacoffee.com/sublunarian",
            "https://a.b",
            "https://example.com/" + "x".repeat(80),
        )
        texts.forEachIndexed { index, text ->
            val qr = QrCode.encode(text)
            val rows = (0 until qr.size).joinToString("\n") { y -> (0 until qr.size).joinToString("") { x -> if (qr[x, y]) "1" else "0" } }
            File(dir, "qr$index.grid").writeText(rows)
            File(dir, "qr$index.txt").writeText(text)
        }
    }
}
