package com.sublunar.amp.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sublunar.amp.App
import com.sublunar.amp.data.LayoutMode
import com.sublunar.amp.data.Track
import com.sublunar.amp.data.among
import com.sublunar.amp.ui.components.ActionList
import com.sublunar.amp.ui.components.CenteredNote
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.TextRow
import com.thelightphone.sdk.SealedLightActivity
import kotlinx.coroutines.launch

/** An album's actions, from a long-press or its page's menu: like it, play, queue or add it whole, rate, download, go to the artist. */
class AlbumActionsScreen(
    sealed: SealedLightActivity,
    private val albumId: String,
    /** The artist page this was opened on: no Go to Artist where it would go there. */
    private val onArtistPage: String? = null,
    /** Opened from the album page's corner, where the tabs' layout offers Settings as a list's More page does. */
    private val fromAlbumPage: Boolean = false,
    /** Opened under Downloaded: its downloaded songs only, but for the download row — see [downloadedIdsIf]. */
    private val downloaded: Boolean = false,
) : AmpScreen<Unit>(sealed), LinkingMenu {

    @Composable
    override fun Content() {
        val source by App.source.collectAsState()
        val albums by App.library.albums.collectAsState()
        val album = remember(albums, albumId) { albums.firstOrNull { it.id == albumId } }
        var tracks by remember(albumId) { mutableStateOf<List<Track>?>(null) }
        LaunchedEffect(albumId) { tracks = App.library.getAlbumTracks(albumId) }
        val whole = tracks.orEmpty()
        val list = whole.among(downloadedIdsIf(downloaded))
        val downloadedIds by App.library.downloadedTrackIds.collectAsState()
        val fullyDownloaded = whole.isNotEmpty() && whole.all { it.id in downloadedIds }
        val layout by App.settings.layoutMode.state.collectAsState()

        ListScreen(
            onBack = { goBack() },
            title = album?.title ?: "Album",
            headingRows = true,
            rightAction = if (fromAlbumPage && layout == LayoutMode.STANDARD) {
                settingsAction()
            } else {
                null
            },
        ) {
            // Nothing until the songs are known, as on a playlist's menu: rows
            // that need them would arrive late and push the rest down.
            if (tracks == null) {
                CenteredNote("Loading…")
                return@ListScreen
            }
            ActionList {
                if (album != null && source.supportsLikes) {
                    TextRow(title = if (album.liked) "Unlike Album" else "Like Album") {
                        App.scope.launch { App.library.setAlbumLiked(album, !album.liked) }
                        goBack()
                    }
                }
                if (album != null && source.supportsRatings) {
                    RatingRow(album.id, album.title, album.rating, isAlbum = true)
                }
                // The album's own page plays from its first track already.
                PlayRows(list, play = !fromAlbumPage)
                QueueRows(list)
                if (list.isNotEmpty()) AddToPlaylistRow(list.map { it.id }) { goBack() }
                DownloadRow(source, whole, fullyDownloaded, "Download Album")
                if (album != null && album.artist.isNotBlank() && album.artist != onArtistPage) {
                    TextRow(title = "Go to Artist") {
                        openArtist(album.artist, Parent.tab(LibraryTab.ARTISTS), downloaded = downloaded)
                    }
                }
            }
        }
    }
}

/**
 * The album page's "+" sheet, in place of its corner menu: like or rate
 * it, put its [songs] in the queue or a playlist, or the [whole] album on the
 * phone: under Downloaded the page has only some of it.
 */
class AlbumAddScreen(
    sealed: SealedLightActivity,
    private val albumId: String,
    private val songs: List<Track>,
    private val whole: List<Track>,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val source by App.source.collectAsState()
        val albums by App.library.albums.collectAsState()
        val album = remember(albums, albumId) { albums.firstOrNull { it.id == albumId } }
        val downloadedIds by App.library.downloadedTrackIds.collectAsState()
        val downloaded = whole.all { it.id in downloadedIds }

        ListScreen(onBack = { goBack() }, title = album?.title ?: "Album", headingRows = true) {
            ActionList {
                if (album != null && source.supportsLikes) {
                    TextRow(title = if (album.liked) "Unlike Album" else "Like Album") {
                        App.scope.launch { App.library.setAlbumLiked(album, !album.liked) }
                        goBack()
                    }
                }
                if (album != null && source.supportsRatings) {
                    RatingRow(album.id, album.title, album.rating, isAlbum = true)
                }
                QueueRows(songs)
                AddToPlaylistRow(songs.map { it.id }) { goBack() }
                DownloadRow(source, whole, downloaded, "Download Album")
            }
        }
    }
}
