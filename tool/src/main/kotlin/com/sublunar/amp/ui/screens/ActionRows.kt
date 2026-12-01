package com.sublunar.amp.ui.screens

import com.sublunar.amp.ui.components.RatingStars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
) {
    if (play) {
        TextRow(title = "Play") {
            if (tracks.isNotEmpty()) {
                onPlay()
                App.playback.playQueue(tracks, 0, name = queueName)
                replaceWithPlayer()
            }
        }
    }
    TextRow(title = "Shuffle") {
        if (tracks.isNotEmpty()) {
            onPlay()
            App.playback.playQueue(shuffled(tracks), 0, name = queueName)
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
fun SimpleLightScreen<*>.RatingRow(id: String, title: String, rating: Int, isAlbum: Boolean) =
    RatingRow(title, rating) { App.library.setRating(id, it, isAlbum, previous = rating) }

/** The same for an artist, whose rating is the server's as last read. */
@Composable
fun SimpleLightScreen<*>.ArtistRatingRow(name: String) {
    val rating = App.library.artistRatings.collectAsState().value[name] ?: 0
    LaunchedEffect(Unit) { App.library.primeArtistRatings() }
    RatingRow(name, rating) { App.library.setArtistRating(name, it, previous = rating) }
}

@Composable
private fun SimpleLightScreen<*>.RatingRow(title: String, rating: Int, save: suspend (Int) -> WriteResult) {
    TextRow(title = "Rating", value = "", valueContent = { RatingStars(rating) }) {
        go { RatingScreen(it, title, rating, save) }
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
 * Remove [tracks] from the phone once every one is there ([downloaded]), or
 * download them under [addLabel]. Nothing where the source has no downloads
 * (the phone's own music is there already), and no offer to download where it
 * refuses them (see MusicSource.mayDownload).
 */
@Composable
fun SimpleLightScreen<Unit>.DownloadRow(
    source: MusicSource,
    tracks: List<Track>,
    downloaded: Boolean,
    addLabel: String,
) {
    if (tracks.isEmpty()) return
    when {
        downloaded && source.supportsDownloads -> TextRow(title = "Remove from Downloads") {
            App.scope.launch { App.downloader.removeAll(tracks.map { it.id }) }
            goBack()
        }
        !downloaded && source.mayDownload -> TextRow(title = addLabel) {
            App.downloader.enqueue(tracks)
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
