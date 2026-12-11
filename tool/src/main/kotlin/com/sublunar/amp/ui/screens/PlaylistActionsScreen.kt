package com.sublunar.amp.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sublunar.amp.App
import com.sublunar.amp.data.Track
import com.sublunar.amp.ui.components.ActionList
import com.sublunar.amp.ui.components.CenteredNote
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.TextRow
import com.thelightphone.sdk.SealedLightActivity

/** Long-press actions for a playlist row: play, queue, download, edit, rename, delete. */
class PlaylistActionsScreen(
    sealed: SealedLightActivity,
    private val playlistId: String,
    private val playlistName: String,
    /** Opened from a list narrowed to downloads: its songs play their downloads. */
    private val downloaded: Boolean = false,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val source by App.source.collectAsState()
        var tracks by remember(playlistId) { mutableStateOf<List<Track>?>(null) }
        LaunchedEffect(playlistId) {
            tracks = App.playlists.playlistTracks(playlistId)
        }
        val list = tracks ?: emptyList()
        val playlist = App.playlists.allPlaylists.collectAsState().value.firstOrNull { it.id == playlistId }
        // Its name now: it can be renamed from here.
        val name = playlist?.name ?: playlistName
        val kind = if (playlist?.readOnly == true) "Smart playlist" else "Playlist"

        ListScreen(
            onBack = { goBack() },
            title = name,
            subtitle = kind,
            headingRows = true,
            sevenRows = true,
        ) {
            // Nothing until the songs are known: the rows that need them would
            // otherwise arrive late and push the rest down under a finger
            // already on its way to Edit or Delete.
            if (tracks == null) {
                CenteredNote("Loading…")
                return@ListScreen
            }
            ActionList {
                PlayRows(list, onPlay = { notePlaylistPlayed(playlistId) }, fromDownloads = downloaded)
                QueueRows(list)
                DownloadRows(source, list, "Download Playlist")
                // Its page, already editing, in this menu's place.
                TextRow(title = "Edit") {
                    goBack()
                    go { PlaylistDetailScreen(it, playlistId, name, startInEdit = true, fromDownloads = downloaded) }
                }
                RenameAndDeleteRows(playlistId, name, onDeleted = { goBack() })
            }
        }
    }
}
