package com.sublunar.amp.source.local

import com.sublunar.amp.data.PhoneFiles
import com.sublunar.amp.data.ReleaseType
import com.sublunar.amp.data.Track
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the last scan read from each file, so the next one opens only files
 * that are new or changed. Android's tag reader takes about 140 ms a file, so
 * reading every song again made adding one album as slow as the first scan.
 *
 * A file at the same path with the same size and date is taken to be the same
 * file. Every file is still listed on every scan, which is what catches songs
 * added, deleted or moved: a moved file has a new path, so it is read. What
 * this can miss is a tag edit that keeps the file's size and date both, so
 * every file is read again once [FULL_READ_EVERY_MS] has passed since the last
 * time they all were.
 */
@Serializable
internal data class ScanIndex(
    // No default, so it is always written: a property equal to its default is
    // left out of the JSON, and a missing version would load as the current one.
    val version: Int,
    val fullReadAtMs: Long = 0L,
    val files: Map<String, Entry> = emptyMap(),
) {
    @Serializable
    data class Entry(
        val size: Long,
        val modifiedMs: Long,
        val releaseType: String,
        val title: String,
        val artist: String,
        val album: String,
        val albumArtist: String,
        val albumId: String?,
        val durationMs: Long,
        val trackNumber: Int?,
        val discNumber: Int?,
        val year: Int?,
        val genre: String,
        val composer: String,
        val gainDb: Float?,
        /** False when the file names no album artist, and [albumArtist] stands in for one — see LocalLibrary.withAlbumArtists. */
        val albumArtistTagged: Boolean = true,
    ) {
        /** The track and release type as read when this was saved, or null if this can't say. */
        fun toTrack(path: String): Pair<Track, ReleaseType>? {
            val type = ReleaseType.entries.firstOrNull { it.name == releaseType } ?: return null
            val id = PhoneFiles.ID_PREFIX + path
            return Track(
                id = id,
                title = title,
                artist = artist,
                album = album,
                albumArtist = albumArtist,
                albumId = albumId,
                coverArtId = id,
                durationMs = durationMs,
                trackNumber = trackNumber,
                discNumber = discNumber,
                year = year,
                playCount = 0,
                lastPlayedMs = 0L,
                genre = genre,
                composer = composer,
                gainDb = gainDb,
            ) to type
        }

        companion object {
            fun of(
                track: Track,
                releaseType: ReleaseType,
                size: Long,
                modifiedMs: Long,
                albumArtistTagged: Boolean = true,
            ) = Entry(
                size = size,
                modifiedMs = modifiedMs,
                releaseType = releaseType.name,
                title = track.title,
                artist = track.artist,
                album = track.album,
                albumArtist = track.albumArtist,
                albumId = track.albumId,
                durationMs = track.durationMs,
                trackNumber = track.trackNumber,
                discNumber = track.discNumber,
                year = track.year,
                genre = track.genre,
                composer = track.composer,
                gainDb = track.gainDb,
                albumArtistTagged = albumArtistTagged,
            )
        }
    }

    /** What was read from [path] last time, if the file still has the size and date it had then. */
    fun unchanged(path: String, size: Long, modifiedMs: Long): Entry? =
        files[path]?.takeIf { modifiedMs > 0L && it.size == size && it.modifiedMs == modifiedMs }

    /** Whether every file should be read again: a week since they all were, or a clock that went back. */
    fun fullReadDue(nowMs: Long): Boolean = nowMs - fullReadAtMs >= FULL_READ_EVERY_MS || nowMs < fullReadAtMs

    companion object {
        /**
         * Raised when what an entry holds, or how a file is read, changes, so an
         * old index is read as none. 4: text tags read as each file states its
         * encoding (#37). 5: WAV's own tags (#48). 6: ID3v2.2. Indexes saved before 1.0.9
         * hold no version at all, so they read as none too.
         */
        const val VERSION = 6
        const val FULL_READ_EVERY_MS = 7L * 24 * 60 * 60 * 1000
    }
}

/** [ScanIndex] kept in one file in the app's own storage. */
internal class ScanIndexFile(private val file: File) {

    /** The saved index, or null when there is none this version can use. */
    fun load(): ScanIndex? = runCatching {
        json.decodeFromString<ScanIndex>(file.readText()).takeIf { it.version == ScanIndex.VERSION }
    }.getOrNull()

    /** Written beside and renamed over, so a scan cut off mid-write leaves the last good one. */
    fun save(index: ScanIndex) {
        runCatching {
            val partial = File(file.parentFile, file.name + ".partial")
            partial.writeText(json.encodeToString(ScanIndex.serializer(), index))
            if (!partial.renameTo(file)) partial.delete()
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
