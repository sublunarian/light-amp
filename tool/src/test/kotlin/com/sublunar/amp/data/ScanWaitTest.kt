package com.sublunar.amp.data

import com.sublunar.amp.data.ScanWait.End
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Sync Now's wait on a server's scan — see [waitForScan]. */
class ScanWaitTest {

    private class Refusal(status: Int) : ServerException("no", status)

    /** A wait that asks [answers] in turn, the last one for good. */
    private fun waitOn(limitMs: Long = 5_000, vararg answers: () -> Boolean): Pair<ScanWait, Int> = runBlocking {
        var asked = 0
        val wait = waitForScan(limitMs, pollMs = 1, checkMs = 1_000) {
            answers[minOf(asked++, answers.size - 1)]()
        }
        wait to asked
    }

    @Test
    fun `it waits until the scan has finished`() {
        val (wait, asked) = waitOn(5_000, { true }, { true }, { false })
        assertEquals(End.FINISHED, wait.how)
        assertEquals(3, asked)
        assertEquals(0, wait.unanswered)
    }

    @Test
    fun `a check that fails is not the end of the scan`() {
        val (wait, asked) = waitOn(
            5_000,
            { true },
            { throw IOException("timeout") },
            { throw Refusal(503) },
            { true },
            { false },
        )
        assertEquals(End.FINISHED, wait.how)
        assertEquals(5, asked)
        assertEquals(2, wait.unanswered)
    }

    @Test
    fun `a server that won't say is not asked again`() {
        for (status in listOf(403, 404)) {
            val (wait, asked) = waitOn(5_000, { throw Refusal(status) })
            assertEquals(End.CANT_ASK, wait.how, "$status")
            assertEquals(1, asked, "$status")
        }
    }

    @Test
    fun `it gives up on a scan that goes on, and on a server that never answers`() {
        assertEquals(End.OUT_OF_TIME, waitOn(60, { true }).first.how)
        val (silent, _) = waitOn(60, { throw IOException("timeout") })
        assertEquals(End.OUT_OF_TIME, silent.how)
        assertTrue(silent.unanswered > 0)
    }

    @Test
    fun `a check left hanging costs its own time, not the whole wait`() = runBlocking {
        var asked = 0
        val wait = waitForScan(limitMs = 5_000, pollMs = 1, checkMs = 30) {
            if (asked++ == 0) awaitCancellation() else false
        }
        assertEquals(End.FINISHED, wait.how)
        assertEquals(1, wait.unanswered)
    }

    @Test
    fun `the time the checks take counts`() = runBlocking {
        var clock = 0L
        var asked = 0
        // Each check takes ten seconds, so three of them are the thirty.
        val wait = waitForScan(limitMs = 30_000, pollMs = 1, checkMs = 5_000, nowMs = { clock }) {
            asked++
            clock += 10_000
            true
        }
        assertEquals(ScanWait(End.OUT_OF_TIME, 30_000, 0), wait)
        assertEquals(3, asked)
    }

    @Test
    fun `cancelled, it stops rather than calling the scan finished`() = runBlocking {
        val asking = CompletableDeferred<Unit>()
        var carriedOn = false
        val sync = launch {
            waitForScan(limitMs = 60_000, pollMs = 1, checkMs = 60_000) {
                asking.complete(Unit)
                awaitCancellation()
            }
            carriedOn = true
        }
        asking.await()
        sync.cancelAndJoin()
        assertFalse(carriedOn)
    }
}
