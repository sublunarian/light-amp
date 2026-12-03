package com.sublunar.amp.data

import com.sublunar.amp.log.Log
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Something the user did that the server hasn't been told about yet.
 *
 * [atMs] is when it happened, not when it is sent — a scrobble replayed after a
 * week offline should land in history where it belongs.
 */
@Serializable
data class PendingAction(
    val kind: Kind,
    /** Song id, album id, or artist *name* — artists are keyed by name here. */
    val id: String,
    /** Stars for the RATE kinds; unused otherwise. */
    val value: Int = 0,
    // Always written: left out, it would read back as the time it was read.
    @EncodeDefault val atMs: Long = System.currentTimeMillis(),
    /**
     * The source it was done on: the queue is shared by every source, and a like
     * replayed to a server that never had the song is refused and dropped. Null
     * for anything queued by a build that didn't record it, which goes to
     * whichever source is sent to first.
     */
    val sourceId: String? = null,
) {
    @Serializable
    enum class Kind {
        SCROBBLE,
        STAR_SONG,
        UNSTAR_SONG,
        STAR_ALBUM,
        UNSTAR_ALBUM,
        STAR_ARTIST,
        UNSTAR_ARTIST,
        RATE_SONG,
        RATE_ALBUM,
        RATE_ARTIST,
    }
}

/**
 * Plays, likes and ratings made while the server was out of reach, kept until it
 * comes back. The local database is the immediate truth; this is what still has
 * to be mirrored outward. Held in preferences, one queue for every source.
 *
 * Order is preserved and a run stops at the first write that went unanswered, so
 * "star, unstar, star" can never land out of order. A write the server refuses
 * is dropped and said instead: it would get the same answer every time, and
 * kept, it would hold everything behind it for good.
 *
 * Read one entry at a time. One this build can't read (a kind a newer build
 * added, a field whose type moved) is never sent and stays as stored, where it
 * was, so going back a version loses nothing. A later like or rating for the
 * same thing still replaces it.
 */
class PendingActions(private val settings: AppSettings) {

    private val lock = Mutex()

    suspend fun add(action: PendingAction) = lock.withLock {
        // A like or rating replaces the last one for the same thing: only the
        // final state matters. Plays are never collapsed.
        val queue = decode(settings.pendingActions()).filterNot { action.replaces(it.about) } + entry(action)
        val trimmed = if (queue.size > MAX_QUEUED) queue.takeLast(MAX_QUEUED) else queue
        settings.setPendingActions(encode(trimmed))
    }

    /**
     * A like or a rating just reached the server: anything still queued for the
     * same thing is older, and sent later it would undo this one.
     */
    suspend fun forget(landed: PendingAction) {
        if (landed.kind == PendingAction.Kind.SCROBBLE) return
        lock.withLock {
            val queue = decode(settings.pendingActions())
            val left = queue.filterNot { landed.replaces(it.about) }
            if (left.size == queue.size) return@withLock
            settings.setPendingActions(encode(left))
        }
    }

    /**
     * A source taken out of Amp: what is queued for it goes, since no server
     * will ever be sent it. One with no source is anyone's, and stays.
     */
    suspend fun forgetSource(sourceId: String) {
        lock.withLock {
            val queue = decode(settings.pendingActions())
            val left = queue.filterNot { it.about?.sourceId == sourceId }
            if (left.size == queue.size) return@withLock
            settings.setPendingActions(encode(left))
        }
    }

    /** The artists whose rating still waits for [sourceId]'s server, by name. */
    suspend fun artistsRated(sourceId: String): Set<String> = waiting(sourceId, PendingAction.Kind.RATE_ARTIST)

    /** What still waits for [sourceId]'s server as [kind]: ids, or an artist's name. */
    suspend fun waiting(sourceId: String, kind: PendingAction.Kind): Set<String> = lock.withLock {
        decode(settings.pendingActions()).mapNotNull { it.action }
            .filter { it.kind == kind && (it.sourceId == null || it.sourceId == sourceId) }
            .mapTo(HashSet()) { it.id }
    }

    /**
     * Send everything waiting for [sourceId], oldest first — see [replay] — and
     * return the reasons for what the server refused, for the caller to say.
     * Another source's entries are left where they are.
     */
    suspend fun flush(
        client: MusicServer,
        sourceId: String,
        artistId: suspend (String) -> String?,
    ): List<String> =
        lock.withLock {
            val queue = decode(settings.pendingActions())
            if (queue.isEmpty()) return@withLock emptyList()
            // One this build can't read is nobody's here: it waits for the build that can.
            val mine = { e: Entry -> e.action != null && (e.action.sourceId == null || e.action.sourceId == sourceId) }
            val refusedKinds = mutableSetOf<PendingAction.Kind>()
            val run = replay(queue, mine) { entry ->
                val action = entry.action!!
                send(action, client, artistId).also { if (it is WriteResult.Refused) refusedKinds += action.kind }
            }
            settings.setPendingActions(encode(run.left))
            val ours = queue.count(mine)
            if (ours > 0) {
                val unsent = run.left.count(mine)
                val kinds = if (refusedKinds.isEmpty()) "" else " (${refusedKinds.joinToString()})"
                Log.i(
                    "AmpSync",
                    "pending: ${ours - unsent - run.refused.size} sent, ${run.refused.size} refused$kinds, " +
                        "$unsent left for later, ${queue.count { it.action == null }} this build can't read",
                )
            }
            run.refused
        }

    /**
     * Send [action] now, and keep the queue in step with the answer — the one
     * way a write that may have to wait is sent. Saved: anything older still
     * queued for the same thing goes, since sent later it would undo this.
     * Unreachable, or no [client] to send it to: it is queued for later.
     * Refused: left to the caller to take back and say.
     *
     * [artistId] turns an artist's name into the server's id for it; a name
     * it can't find is refused.
     */
    suspend fun attempt(
        action: PendingAction,
        client: MusicServer?,
        artistId: suspend (String) -> String?,
    ): WriteResult {
        val result = if (client == null) WriteResult.Unreachable(UNREACHABLE) else send(action, client, artistId)
        when (result) {
            WriteResult.Saved -> forget(action)
            is WriteResult.Unreachable -> add(action)
            is WriteResult.Refused -> Unit
        }
        return result
    }

    private suspend fun send(
        action: PendingAction,
        client: MusicServer,
        artistId: suspend (String) -> String?,
    ): WriteResult = attemptWrite {
        val like = action.kind.like()
        when {
            like != null -> {
                val (target, liked) = like
                // An artist the server doesn't know by that name is refused, not
                // retried forever; the next sync brings back the server's own likes.
                val id = when (target) {
                    LikeTarget.ARTIST -> artistId(action.id) ?: throw RefusedWrite(NO_SUCH_ARTIST)
                    else -> action.id
                }
                client.setLiked(target, id, liked)
            }
            action.kind == PendingAction.Kind.SCROBBLE -> client.scrobble(action.id, action.atMs)
            action.kind == PendingAction.Kind.RATE_ARTIST ->
                client.setRating(artistId(action.id) ?: throw RefusedWrite(NO_SUCH_ARTIST), action.value)
            else -> client.setRating(action.id, action.value)
        }
    }

    /**
     * One stored entry, and what this build reads in it — null when it can't.
     * [about] is what a later like or rating for the same thing replaces.
     */
    private class Entry(val stored: JsonElement, val action: PendingAction?) {
        val about: PendingAction? = action ?: aboutOf(stored)
    }

    private fun entry(action: PendingAction) =
        Entry(json.encodeToJsonElement(PendingAction.serializer(), action), action)

    private fun decode(raw: String): List<Entry> {
        val stored = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonArray
        if (stored == null) {
            // Never the exception: its message quotes what was stored.
            if (raw.isNotBlank()) Log.w("AmpSync", "pending: the stored queue can't be read, so it reads as empty")
            return emptyList()
        }
        return stored.map { Entry(it, read(it)) }
    }

    /** As stored, character for character, which re-encoding wouldn't always be. */
    private fun encode(queue: List<Entry>): String =
        if (queue.isEmpty()) "" else JsonArray(queue.map { it.stored }).toString()

    private companion object {
        /** Weeks of offline listening, and still nothing near a preferences limit. */
        const val MAX_QUEUED = 2_000

        val ABOUT = setOf("kind", "id", "sourceId")

        val json = Json { ignoreUnknownKeys = true }

        fun read(stored: JsonElement): PendingAction? =
            runCatching { json.decodeFromJsonElement(PendingAction.serializer(), stored) }.getOrNull()

        /** Its kind, id and source alone, which may still read when the rest of it doesn't. */
        fun aboutOf(stored: JsonElement): PendingAction? =
            (stored as? JsonObject)?.let { entry -> read(JsonObject(entry.filterKeys { it in ABOUT })) }
    }
}

/** What a run through the queue left behind, and the reasons for what it dropped. */
internal data class Replay<T>(val left: List<T>, val refused: List<String>)

/**
 * Send [queue] in order through [send], skipping what isn't [mine].
 *
 * Saved goes, refused goes and is noted, and the first unanswered one ends the
 * run: it and everything after it stay, in order, unsent. What isn't [mine]
 * stays where it was.
 */
internal suspend fun <T> replay(
    queue: List<T>,
    mine: (T) -> Boolean,
    send: suspend (T) -> WriteResult,
): Replay<T> {
    val left = mutableListOf<T>()
    val refused = mutableListOf<String>()
    queue.forEachIndexed { i, action ->
        if (!mine(action)) {
            left += action
            return@forEachIndexed
        }
        when (val result = send(action)) {
            WriteResult.Saved -> Unit
            is WriteResult.Refused -> refused += result.reason
            is WriteResult.Unreachable -> return Replay(left + queue.drop(i), refused)
        }
    }
    return Replay(left, refused)
}

/**
 * Whether this makes [queued] moot. Plays are never collapsed: each one is its
 * own play. One this build can't read is nothing it knows to replace.
 */
internal fun PendingAction.replaces(queued: PendingAction?): Boolean =
    queued != null && kind != PendingAction.Kind.SCROBBLE && queued.supersededBy(this)

/**
 * Whether [next] sets the same piece of state on the same source. An entry with
 * no source is any source's — it is sent to whichever comes first, so the same
 * thing done again anywhere replaces it.
 */
internal fun PendingAction.supersededBy(next: PendingAction): Boolean =
    id == next.id && kind.group() == next.kind.group() && (sourceId == null || sourceId == next.sourceId)

/** The kind that stores a like or an unlike of [target] — the stored names stay as they are. */
internal fun likeKind(target: LikeTarget, liked: Boolean): PendingAction.Kind = when (target) {
    LikeTarget.SONG -> if (liked) PendingAction.Kind.STAR_SONG else PendingAction.Kind.UNSTAR_SONG
    LikeTarget.ALBUM -> if (liked) PendingAction.Kind.STAR_ALBUM else PendingAction.Kind.UNSTAR_ALBUM
    LikeTarget.ARTIST -> if (liked) PendingAction.Kind.STAR_ARTIST else PendingAction.Kind.UNSTAR_ARTIST
}

/** What a stored like or unlike is for, and which way — [likeKind] read back. Null for a play or a rating. */
internal fun PendingAction.Kind.like(): Pair<LikeTarget, Boolean>? = when (this) {
    PendingAction.Kind.STAR_SONG -> LikeTarget.SONG to true
    PendingAction.Kind.UNSTAR_SONG -> LikeTarget.SONG to false
    PendingAction.Kind.STAR_ALBUM -> LikeTarget.ALBUM to true
    PendingAction.Kind.UNSTAR_ALBUM -> LikeTarget.ALBUM to false
    PendingAction.Kind.STAR_ARTIST -> LikeTarget.ARTIST to true
    PendingAction.Kind.UNSTAR_ARTIST -> LikeTarget.ARTIST to false
    PendingAction.Kind.SCROBBLE,
    PendingAction.Kind.RATE_SONG, PendingAction.Kind.RATE_ALBUM, PendingAction.Kind.RATE_ARTIST,
    -> null
}

/** Which actions describe the same piece of state, whichever way they set it. */
internal fun PendingAction.Kind.group(): String = when (this) {
    PendingAction.Kind.STAR_SONG, PendingAction.Kind.UNSTAR_SONG -> "like-song"
    PendingAction.Kind.STAR_ALBUM, PendingAction.Kind.UNSTAR_ALBUM -> "like-album"
    PendingAction.Kind.STAR_ARTIST, PendingAction.Kind.UNSTAR_ARTIST -> "like-artist"
    PendingAction.Kind.RATE_SONG -> "rate-song"
    PendingAction.Kind.RATE_ALBUM -> "rate-album"
    PendingAction.Kind.RATE_ARTIST -> "rate-artist"
    PendingAction.Kind.SCROBBLE -> "scrobble"
}
