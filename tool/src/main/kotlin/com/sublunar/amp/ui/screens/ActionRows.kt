package com.sublunar.amp.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sublunar.amp.data.LikeTarget
import com.sublunar.amp.ui.components.StarRatingRow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.sublunar.amp.App
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.Track
import com.sublunar.amp.data.WriteResult
import com.sublunar.amp.data.shuffled
import com.sublunar.amp.ui.components.TextRow
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.launch

// The rows more than one long-press sheet offers. Each sheet keeps its own
// order and its own conditions; these are only what a row says and does.

/** Play [tracks] in order, or shuffled: the player takes the sheet's place. */
@Composable
fun SimpleLightScreen<Unit>.PlayRows(
    tracks: List<Track>,
    queueName: String? = null,
    onPlay: () -> Unit = {},
    /** False for Shuffle alone. */
    play: Boolean = true,
    /** Opened under Downloaded or from a list narrowed to downloads: the songs play their downloads. */
    fromDownloads: Boolean = false,
) {
    if (play) {
        TextRow(title = "Play") {
            if (tracks.isNotEmpty()) {
                onPlay()
                App.playback.playQueue(tracks, 0, name = queueName, fromDownloads = fromDownloads)
                replaceWithPlayer()
            }
        }
    }
    TextRow(title = "Shuffle") {
        if (tracks.isNotEmpty()) {
            onPlay()
            App.playback.playQueue(shuffled(tracks), 0, name = queueName, fromDownloads = fromDownloads)
            replaceWithPlayer()
        }
    }
}

/** Play Next and Add to Queue for [tracks], each leaving the menu. */
@Composable
fun SimpleLightScreen<Unit>.QueueRows(tracks: List<Track>) {
    TextRow(title = "Play Next") {
        if (tracks.isNotEmpty()) App.playback.playNext(tracks)
        goBack()
    }
    TextRow(title = "Add to Queue") {
        if (tracks.isNotEmpty()) App.playback.addToQueue(tracks)
        goBack()
    }
}

@Composable
fun SimpleLightScreen<Unit>.LikeTrackRow(track: Track) {
    TextRow(title = if (track.liked) "Unlike" else "Like") {
        App.scope.launch { App.library.setTrackLiked(track, !track.liked) }
        goBack()
    }
}

@Composable
fun RatingRow(id: String, rating: Int, isAlbum: Boolean) =
    RatingRow(rating, if (isAlbum) LikeTarget.ALBUM else LikeTarget.SONG, id) { stars, previous ->
        App.library.setRating(id, stars, isAlbum, previous)
    }

/** The same for an artist, whose rating is kept by name. */
@Composable
fun ArtistRatingRow(name: String) {
    val rating = App.library.artistRatings.collectAsState().value[name] ?: 0
    RatingRow(rating, LikeTarget.ARTIST, name) { stars, previous ->
        App.library.setArtistRating(name, stars, previous)
    }
}

/**
 * Stars to rate with right in the menu, which stays open. The rating shows at
 * once and goes to the server after, queued when it can't be reached, as a
 * like is; one refused goes back, and says why. The server is asked for the
 * rating as the menu opens: another app may have changed it.
 */
@Composable
private fun RatingRow(rating: Int, target: LikeTarget, id: String, save: suspend (Int, Int) -> WriteResult) {
    var shown by remember(rating) { mutableStateOf(rating) }
    // One at a time, in the order tapped, so the last tap is what the server keeps.
    val writes = remember { Mutex() }
    LaunchedEffect(target, id) { App.library.refreshRating(target, id) }
    StarRatingRow(shown) { stars ->
        val previous = shown
        if (stars == previous) return@StarRatingRow
        shown = stars
        App.scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val refused = writes.withLock { save(stars, previous) } as? WriteResult.Refused ?: return@launch
            App.tell("Couldn't save\n${refused.reason}")
        }
    }
}

/**
 * The playlist picker for [trackIds]. [onAdded] runs once it reports back, to
 * close this sheet too: a goBack() straight after the push would pop the picker.
 */
@Composable
fun SimpleLightScreen<*>.AddToPlaylistRow(trackIds: List<String>, onAdded: () -> Unit) {
    TextRow(title = "Add to Playlist") {
        navigateTo<Unit>({ AddToPlaylistScreen(it, trackIds) }, resultCallback = { onAdded() })
    }
}

/**
 * Download the rest of [tracks] under [addLabel] while any are neither on the
 * phone nor queued, and Remove from Downloads while any are either: it deletes
 * those on the phone and takes the rest out of the queue, so none arrive after.
 * A partly downloaded album, artist or playlist offers both. Nothing where the
 * source has no downloads (the phone's own music is there already), and no
 * offer to download where it refuses them (see MusicSource.mayDownload).
 */
@Composable
fun SimpleLightScreen<Unit>.DownloadRows(
    source: MusicSource,
    tracks: List<Track>,
    addLabel: String,
) {
    if (tracks.isEmpty() || !source.supportsDownloads) return
    val downloadedIds by App.library.downloadedTrackIds.collectAsState()
    // What is queued isn't a flow of its own: read again whenever the queue moves.
    val progress by App.downloader.progress.collectAsState()
    val onPhone = tracks.filter { it.id in downloadedIds }
    val queued = remember(tracks, downloadedIds, progress) {
        tracks.filter { it.id !in downloadedIds && App.downloader.isQueued(source.id, it.id) }
    }
    if (onPhone.size + queued.size < tracks.size && source.mayDownload) {
        TextRow(title = addLabel) {
            App.downloader.enqueue(tracks)
            goBack()
        }
    }
    if (onPhone.isNotEmpty() || queued.isNotEmpty()) {
        TextRow(title = "Remove from Downloads") {
            App.downloader.cancelQueued(source.id, queued.map { it.id })
            App.scope.launch { App.downloader.removeAll(onPhone.map { it.id }) }
            goBack()
        }
    }
}

/**
 * Rename and Delete for a playlist, each asking first. Neither for a Plex smart
 * playlist: deleting one there really deletes it (see Playlist.readOnly).
 * [onRenamed] and [onDeleted] run once it is done, for the menu to leave.
 */
@Composable
fun SimpleLightScreen<*>.RenameAndDeleteRows(
    playlistId: String,
    name: String,
    onRenamed: () -> Unit = {},
    onDeleted: () -> Unit,
) {
    if (App.playlists.allPlaylists.collectAsState().value.firstOrNull { it.id == playlistId }?.readOnly == true) return
    TextRow(title = "Rename") {
        enterText("Rename Playlist", name, TextKind.NAME) { newName ->
            if (newName.isBlank()) return@enterText
            App.scope.launch { App.playlists.renamePlaylist(playlistId, newName) }
            onRenamed()
        }
    }
    TextRow(title = "Delete Playlist") {
        confirm("Are you sure you want to delete this playlist?") {
            App.scope.launch { App.playlists.deletePlaylist(playlistId) }
            onDeleted()
        }
    }
}
