package com.sublunar.amp.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

/** How a wait on a server's scan ended: [how], after [ms], with [unanswered] checks along the way. */
internal data class ScanWait(val how: End, val ms: Long, val unanswered: Int) {
    enum class End {
        FINISHED,

        /** Still scanning, or still not answering, when the time was up. */
        OUT_OF_TIME,

        /** The server won't say, now or later, so there is nothing to wait on. */
        CANT_ASK,
    }
}

/**
 * Wait for a scan to finish, asking [scanning] every [pollMs], for [limitMs] at
 * most, the time the checks themselves take included.
 *
 * A check that isn't answered says nothing about the scan: a server is at its
 * slowest during one, and taking silence for "finished" syncs before the new
 * music is there. So it is asked again, and a check gets [checkMs], so that one
 * left hanging isn't the whole wait. A refusal would be the same next time —
 * see [writeResultOf] for which is which.
 */
internal suspend fun waitForScan(
    limitMs: Long,
    pollMs: Long,
    checkMs: Long,
    nowMs: () -> Long = ::monotonicMs,
    scanning: suspend () -> Boolean,
): ScanWait {
    val startedMs = nowMs()
    var unanswered = 0
    fun left() = limitMs - (nowMs() - startedMs)
    fun ended(how: ScanWait.End) = ScanWait(how, nowMs() - startedMs, unanswered)

    while (left() > 0) {
        delay(minOf(pollMs, left()))
        if (left() <= 0) break
        val busy = try {
            withTimeoutOrNull(minOf(checkMs, left())) { scanning() }
        } catch (e: Exception) {
            // The sync was cancelled: that isn't an answer, or the lack of one.
            currentCoroutineContext().ensureActive()
            if (e !is CancellationException && writeResultOf(e) is WriteResult.Refused) {
                return ended(ScanWait.End.CANT_ASK)
            }
            null
        }
        when (busy) {
            null -> unanswered++
            false -> return ended(ScanWait.End.FINISHED)
            true -> Unit
        }
    }
    return ended(ScanWait.End.OUT_OF_TIME)
}
