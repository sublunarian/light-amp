package com.sublunar.amp.playback

import com.sublunar.amp.data.AppSettings
import com.sublunar.amp.data.Track
import com.sublunar.amp.playback.output.QueueEdit
import com.thelightphone.sdk.audio.NO_MEDIA_ITEM
import kotlin.random.Random

/** The positions a shuffled queue of [size] tracks plays: [start] first, then all the rest in random order. */
internal fun shuffledFrom(size: Int, start: Int, random: Random = Random): List<Int> {
    val rest = IntArray(size - 1) { if (it < start) it else it + 1 }.apply { shuffle(random) }
    return listOf(start) + rest.asList()
}

/** [tracks] sorted back into the relative order they had in [original]. */
internal fun restoreOrder(tracks: List<Track>, original: List<Track>): List<Track> {
    val rank = original.withIndex().associate { (i, t) -> t.id to i }
    // Tracks queued after shuffling have no pre-shuffle rank; keep them last.
    return tracks.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
}

/** [index] as the player takes it in a queue of [size]: wrapped under repeat-queue, otherwise as given. */
internal fun wrappedIndex(index: Int, size: Int, repeatQueue: Boolean): Int =
    if (size > 0 && repeatQueue) ((index % size) + size) % size else index

/** A queue with tracks played next, where its playing row now is, and what an output is told of it, in order. */
internal class PlayedNext(val queue: List<Track>, val row: Int, val told: List<QueueEdit>)

/**
 * [queue] with [tracks] put straight after its playing [row], each after the
 * one before it, so an album played next keeps its order. A track already
 * queued is moved rather than copied: "play next" on something queued for
 * later means bring it forward, not play it twice. The playing track stays
 * where it is.
 */
internal fun playedNext(queue: List<Track>, row: Int, tracks: List<Track>): PlayedNext {
    val q = queue.toMutableList()
    var playing = row
    var slot = row + 1
    val told = mutableListOf<QueueEdit>()
    val added = mutableListOf<String>()
    for (track in tracks) {
        val from = q.indexOfFirst { it.id == track.id }
        if (from < 0) {
            val at = slot.coerceIn(0, q.size)
            q.add(at, track)
            added += track.id
            slot = at + 1
            continue
        }
        if (from == playing) continue
        // Destinations are read after the removal, so a track pulled from in
        // front of the slot lands one place earlier than one from behind it.
        val to = if (from < slot) slot - 1 else slot
        if (to in q.indices && to != from) {
            q.add(to, q.removeAt(from))
            // An output is told what the track now follows.
            told += QueueEdit.Moved(listOf(track.id), q.getOrNull(to - 1)?.id)
            // Pulled from behind the playing row, which moves up one.
            if (from < playing) playing--
        }
        slot = to + 1
    }
    // One edit for the added lot, in order, so an output keeps an album's order too.
    if (added.isNotEmpty()) told += QueueEdit.PlayNext(added)
    return PlayedNext(q, playing, told)
}

/**
 * [queue] with the tracks at [fromIndices] moved, as a block in their order,
 * to [insertAt] among the rest, and the index the block lands on. Null when
 * an index is out of range, the block is the whole queue, or nothing moves.
 */
internal fun movedAsBlock(queue: List<Track>, fromIndices: Set<Int>, insertAt: Int): Pair<List<Track>, Int>? {
    if (fromIndices.isEmpty() || fromIndices.any { it !in queue.indices }) return null
    val moving = queue.filterIndexed { i, _ -> i in fromIndices }
    if (moving.size == queue.size) return null
    val remaining = queue.filterIndexed { i, _ -> i !in fromIndices }
    val landsAt = insertAt.coerceIn(0, remaining.size)
    val moved = remaining.toMutableList().apply { addAll(landsAt, moving) }
    return if (moved == queue) null else moved to landsAt
}

/** Where row [row] is once the block at [fromIndices] has moved to [landsAt] — see [movedAsBlock]. */
internal fun rowAfterBlockMove(row: Int, fromIndices: Set<Int>, landsAt: Int): Int {
    val block = fromIndices.sorted()
    val rank = block.indexOf(row)
    if (rank >= 0) return landsAt + rank
    val amongRest = row - block.count { it < row }
    return if (amongRest < landsAt) amongRest else amongRest + block.size
}

/**
 * The rows of a queue of [queueSize] saved for the next launch: up to
 * [AppSettings.MAX_SAVED_QUEUE], centred on the playing [row], so a restore
 * lands on it however long the queue.
 */
internal fun savedRows(queueSize: Int, row: Int): IntRange {
    val most = AppSettings.MAX_SAVED_QUEUE
    val start = (row - most / 2).coerceIn(0, maxOf(0, queueSize - most))
    return start until minOf(queueSize, start + most)
}

/**
 * The single moves (from, to) that turn [from] into [to], the same tracks in
 * another order, applied one after another. Tracks are matched by identity:
 * the queue can hold the same song twice.
 */
internal fun stepwiseMoves(from: List<Track>, to: List<Track>): List<Pair<Int, Int>> {
    val working = from.toMutableList()
    val moves = mutableListOf<Pair<Int, Int>>()
    to.forEachIndexed { target, track ->
        val current = working.indexOfFirst { it === track }
        if (current != target) {
            moves += current to target
            working.add(target, working.removeAt(current))
        }
    }
    return moves
}

/** The most a far end's last report is carried on: one that stopped reporting isn't carried into the next song. */
private const val CARRY_ON_CAP_MS = 2_000L

/**
 * Where a far end that reported [reportedMs] has got to [sinceReportMs]
 * later: carried on while [playing], as its song is, by at most
 * [CARRY_ON_CAP_MS], and never past [durationMs] where that is known.
 */
internal fun carriedOn(
    reportedMs: Long,
    sinceReportMs: Long,
    playing: Boolean,
    durationMs: Long,
): Long {
    if (!playing) return reportedMs
    val at = reportedMs + sinceReportMs.coerceIn(0L, CARRY_ON_CAP_MS)
    return if (durationMs > 0L) at.coerceAtMost(durationMs) else at
}

/**
 * Whether a reopen has to put the queue back into the player — see the
 * re-cue in [PlaybackController.attachHandle]. Only for a handle that
 * connected holding nothing and making no sound, under the very queue and
 * track the controller carried across. Silence is asked for as well as
 * emptiness: a service making sound has a queue, and cueing over it would
 * stop the music the user came back to.
 */
internal fun needsRecue(
    carriedOver: Boolean,
    playerIndex: Int,
    playerPlaying: Boolean,
    casting: Boolean,
    parked: Boolean,
): Boolean = carriedOver && playerIndex == NO_MEDIA_ITEM && !playerPlaying && !casting && !parked

/**
 * Where in its track a handle that has just connected leaves playback, when
 * the service is on another track than the screen shows — see the landing
 * in [PlaybackController.attachHandle]. Null when there is nothing to land
 * on: the same track, an empty player, a queue just cued back in, a cast
 * (its renderer says where playback is), or a park (the service sits on the
 * failed track, and the screen's marker is the one the user moved).
 *
 * The service's own position, read from the same snapshot as its index.
 * Except on the track a next or previous pressed while the handle connected
 * went to ([pickedIndex]): that press reached the service after the
 * snapshot, so the track starts from the top.
 */
internal fun connectLanding(
    playerRow: Int,
    playerPositionMs: Long,
    shownIndex: Int,
    pickedIndex: Int,
    recued: Boolean,
    casting: Boolean,
    parked: Boolean,
): Long? = when {
    recued || casting || parked -> null
    playerRow < 0 || playerRow == shownIndex -> null
    playerRow == pickedIndex -> 0L
    else -> playerPositionMs
}

/**
 * Whether a tap on play/pause pauses. "Playing" includes a start on the phone
 * that hasn't sounded yet: a press while a stream buffers means stop trying,
 * not try again. [parked], a play on the player as it stands is silence, so a
 * press always tries again.
 */
internal fun tapWouldPause(casting: Boolean, parked: Boolean, playing: Boolean, buffering: Boolean): Boolean = when {
    casting -> playing
    parked -> false
    else -> playing || buffering
}
