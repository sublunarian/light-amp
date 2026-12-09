package com.sublunar.amp.source.local

import com.sublunar.amp.data.Album
import com.sublunar.amp.data.PhoneFiles
import com.sublunar.amp.data.SourceLibrary
import com.sublunar.amp.data.Track
import com.sublunar.amp.log.Log
import com.sublunar.amp.source.AccessAnswer
import com.sublunar.amp.source.AccessOffer
import com.thelightphone.sdk.checkPermission
import com.thelightphone.sdk.shared.LightServiceMethod
import com.thelightphone.sdk.shared.asKotlinResult
import java.io.File
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The songs in Light's own Music tool, read where that tool keeps them: a
 * second library of Local Music, beside Amp's own folder. Nothing is copied,
 * and Amp only ever reads these files: they are the Music tool's.
 *
 * The Music tool keeps them flat in shared storage under random names, so
 * reading them takes music access; without it the folder lists as empty.
 */
object LightMusicFolder {

    /** Where the Music tool keeps what the Dashboard sends it. Its Podcasts sibling is not music. */
    val dir = File("/storage/emulated/0/Download/Persisted/Music")

    const val PERMISSION = "android.permission.READ_MEDIA_AUDIO"

    /** Light Music browsed alone and empty: the steps are the Music tool's, not Amp's. */
    const val EMPTY_TEXT = "No music in Light Music. Connect the phone to a computer via USB, " +
        "go to dashboard.thelightphone.com, open the Toolbox, choose Music, and upload your music."

    val AMP = SourceLibrary("amp", "Amp")
    val LIGHT_MUSIC = SourceLibrary("light-music", "Light Music")

    /** Whether any song in [folder] can be seen: without music access it lists as empty. */
    fun songsVisible(folder: File = dir): Boolean =
        folder.listFiles().orEmpty().any { it.isFile && it.extension.lowercase() in LocalLibrary.AUDIO_EXTENSIONS }

    /** Whether a song came, went or changed in [folder] after [ms]. The Music tool keeps no subfolders. */
    fun changedSince(ms: Long, folder: File = dir): Boolean =
        folder.lastModified() > ms || folder.listFiles().orEmpty().any { it.lastModified() > ms }

    /**
     * [tracks] with every song from [folder] moved to an album id of its own,
     * so an album in both libraries stays two albums, one in each.
     */
    internal fun separated(tracks: List<Track>, folder: File = dir): List<Track> {
        val inside = folder.absolutePath + File.separator
        return tracks.map { track ->
            val path = PhoneFiles.pathOf(track.id)
            val albumId = track.albumId
            if (path != null && path.startsWith(inside) && albumId != null && albumId.startsWith(ALBUM_PREFIX)) {
                track.copy(albumId = LIGHT_ALBUM_PREFIX + albumId.removePrefix(ALBUM_PREFIX))
            } else {
                track
            }
        }
    }

    /** The libraries Local Music has, and which each of [albums] is in. Which are read is the source's choice. */
    internal fun librariesOf(albums: List<Album>): Pair<List<SourceLibrary>, Map<String, String>> =
        listOf(AMP, LIGHT_MUSIC) to albums.associate { it.id to if (it.id.startsWith(LIGHT_ALBUM_PREFIX)) LIGHT_MUSIC.id else AMP.id }

    /** [hidden], or, for a source saved before Local Music had libraries, Light Music: such a source read Amp's folder alone. */
    internal fun hiddenOrAsBefore(hidden: Set<String>?): Set<String> = hidden ?: setOf(LIGHT_MUSIC.id)

    /**
     * Music access for Light Music. LightOS's word only rules it out
     * (blocked): its "granted" has been known to mean its policy allows it,
     * not that the grant is there.
     */
    val offer: AccessOffer = object : AccessOffer {
        override val libraryId = LIGHT_MUSIC.id
        override val permission = PERMISSION

        override suspend fun wanted(): Boolean =
            !songsVisible() && lightOsAnswer() != LightServiceMethod.GetPermission.Result.BlockedByServer

        override suspend fun answered(): AccessAnswer {
            val readable = songsVisible()
            val lightOs = lightOsAnswer()
            Log.i(TAG, "music access asked: Light Music readable=$readable (lightos=${lightOs ?: "no answer"})")
            return when {
                readable -> AccessAnswer.READABLE
                lightOs == LightServiceMethod.GetPermission.Result.Denied -> AccessAnswer.DENIED
                else -> AccessAnswer.UNSEEN
            }
        }
    }

    /** What LightOS says of music access, or null if it doesn't answer. */
    private suspend fun lightOsAnswer(): LightServiceMethod.GetPermission.Result? =
        withTimeoutOrNull(2_000) {
            checkPermission(PERMISSION).asKotlinResult.map { it.permissionResult }.getOrNull()
        }

    private const val TAG = "AmpLocal"

    private val ALBUM_PREFIX = PhoneFiles.ID_PREFIX + "album/"
    private val LIGHT_ALBUM_PREFIX = PhoneFiles.ID_PREFIX + "album@light-music/"
}
