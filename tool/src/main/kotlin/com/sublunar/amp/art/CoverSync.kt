package com.sublunar.amp.art

/** What one attempt to fetch a cover came to. */
sealed interface CoverFetch {
    class Got(val bytes: ByteArray) : CoverFetch

    /**
     * The server answered, and has no such picture — a 404, or a 200 that is
     * not an image. Asking again tomorrow gets the same answer. [why] is for the log.
     */
    data class None(val why: String) : CoverFetch

    /** No usable answer: a timeout, a 5xx, the rule closing. Worth another try, another day. */
    data class Failed(val why: String) : CoverFetch
}

/** How a run went, for the log. */
data class CoverSyncResult(
    val wanted: Int,
    val missing: Int,
    val fetched: Int,
    val fetchedBytes: Long,
    /** Why it stopped short, or null when it got to the end. */
    val stopped: String?,
    /** Of the missing: the server has no such picture. */
    val none: Int = 0,
    /** Of the missing: the server answered with something that isn't a picture. */
    val notPictures: Int = 0,
    /** Of the missing: no usable answer, to be asked again another day. */
    val failed: Int = 0,
)

/**
 * Fetch the covers a library wants and the disk doesn't have, one at a time.
 *
 * The decisions of the cover sync — what is missing, when to stop, what never
 * to ask for again — with the disk and server handed in, so it runs against
 * fakes. [ArtworkLoader.syncCovers] supplies the real ones and says why it exists.
 *
 * One at a time, in the order given: this is background work on a link someone
 * may be listening over, so it takes one of the loader's fetch slots, and
 * [mayContinue] is asked before every cover to step aside for a starting stream
 * and stop the moment the link stops being free.
 */
class CoverSync(
    private val isOnDisk: (String) -> Boolean,
    private val fetch: suspend (String) -> CoverFetch,
    /** Write it; false when the bytes are not a picture after all, or the write failed. */
    private val store: (String, ByteArray) -> Boolean,
    private val cacheBytes: () -> Long,
    /**
     * Bring the cache back under [budgetBytes] by dropping what was used
     * least recently — never this library's covers, never a downloaded
     * album's — and say what it comes to now.
     */
    private val makeRoom: suspend () -> Long,
    private val budgetBytes: Long,
    private val mayContinue: suspend () -> Boolean,
    /**
     * Covers the server has said it doesn't have, remembered for the life of
     * the process so that every sync doesn't ask for the same forty again.
     */
    private val knownMissing: MutableSet<String>,
    /**
     * Told how many are missing before the first fetch, then every [PROGRESS_EVERY]
     * covers fetched, so a run of many minutes shows it is moving.
     */
    private val onProgress: (fetched: Int, missing: Int) -> Unit = { _, _ -> },
) {
    suspend fun run(wanted: Collection<String>): CoverSyncResult {
        val ids = wanted.filter { it.isNotBlank() }.distinct()
        val missing = ids.filter { it !in knownMissing && !isOnDisk(it) }
        var fetched = 0
        var fetchedBytes = 0L
        var stopped: String? = null
        var none = 0
        var notPictures = 0
        var failed = 0
        if (missing.isEmpty()) return CoverSyncResult(ids.size, 0, 0, 0L, null)

        onProgress(0, missing.size)
        var total = cacheBytes()
        var failuresInARow = 0
        for (id in missing) {
            if (!mayContinue()) {
                stopped = "no longer allowed"
                break
            }
            when (val answer = fetch(id)) {
                is CoverFetch.Got -> {
                    failuresInARow = 0
                    if (!store(id, answer.bytes)) {
                        knownMissing += id
                        notPictures++
                        continue
                    }
                    fetched++
                    if (fetched % PROGRESS_EVERY == 0) onProgress(fetched, missing.size)
                    fetchedBytes += answer.bytes.size
                    total += answer.bytes.size
                    if (total > budgetBytes) {
                        total = makeRoom()
                        // This library and the downloads are the whole budget:
                        // carrying on would only fetch covers to evict covers.
                        if (total > budgetBytes) {
                            stopped = "cache full"
                            break
                        }
                    }
                }
                is CoverFetch.None -> {
                    failuresInARow = 0
                    knownMissing += id
                    none++
                }
                is CoverFetch.Failed -> {
                    failed++
                    // A server that has stopped answering isn't asked for every cover left, a timeout each.
                    if (++failuresInARow >= MAX_FAILURES_IN_A_ROW) {
                        stopped = "server not answering (${answer.why})"
                        break
                    }
                }
            }
        }
        return CoverSyncResult(ids.size, missing.size, fetched, fetchedBytes, stopped, none, notPictures, failed)
    }

    private companion object {
        const val MAX_FAILURES_IN_A_ROW = 5
        const val PROGRESS_EVERY = 500
    }
}

/**
 * Fetch [saved] pictures again, each taking the place of its old copy only once
 * the new one is here ([replace]): whatever goes wrong, the old one stays.
 *
 * [done] is what this refresh has dealt with, so one cut short carries on from
 * there. A picture the server no longer has counts, and one it didn't answer
 * for doesn't. Nothing is added, so there is no room to make.
 */
internal suspend fun refreshPictures(
    saved: Collection<String>,
    fetch: suspend (String) -> CoverFetch,
    /** False when the bytes aren't a picture, or weren't written. */
    replace: (String, ByteArray) -> Boolean,
    mayContinue: suspend () -> Boolean,
    done: MutableSet<String>,
): CoverSyncResult = CoverSync(
    isOnDisk = { it in done },
    fetch = fetch,
    store = { id, bytes -> replace(id, bytes).also { if (it) done += id } },
    cacheBytes = { 0L },
    makeRoom = { 0L },
    budgetBytes = Long.MAX_VALUE,
    mayContinue = mayContinue,
    knownMissing = done,
).run(saved)
