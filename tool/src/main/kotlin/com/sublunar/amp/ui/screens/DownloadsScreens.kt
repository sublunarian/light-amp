package com.sublunar.amp.ui.screens

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sublunar.amp.App
import com.sublunar.amp.data.DataMode
import com.sublunar.amp.data.Downloader
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.OfflineMode
import com.sublunar.amp.data.formatBytes
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.TextRow
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.launch

fun offlineModeLabel(mode: OfflineMode): String = when (mode) {
    OfflineMode.MANUAL -> "Manual"
    OfflineMode.FAVORITES -> "Liked"
    OfflineMode.ALL -> "Everything"
}

private fun offlineModeDetail(mode: OfflineMode): String = when (mode) {
    OfflineMode.MANUAL -> "Hold a song, album or artist to download it"
    OfflineMode.FAVORITES -> "Liked albums, liked songs and playlists"
    OfflineMode.ALL -> "Liked first, then the rest of the library"
}

/** The explanations under each mode wrap in full: a capped one is cut mid-sentence on the LP3. */
private const val MODE_DETAIL_LINES = Int.MAX_VALUE

/** A row per server whose downloads are stuck, saying why and, where it can, what to do. */
internal fun LazyListScope.downloadProblems(
    screen: SimpleLightScreen<*>,
    unmet: List<MusicSource>,
    refused: List<MusicSource>,
    parked: List<MusicSource>,
    holds: Map<String, Downloader.Hold>,
) {
    unmet.forEach { source ->
        item(key = "unmet/${source.id}") {
            if (source.downloadsRefused) {
                RefusedDownloadsRow(source)
            } else {
                TextRow(
                    title = "${source.name} can't keep original files",
                    subtitle = "Choose another download quality",
                    subtitleLines = 2,
                    onClick = { screen.go { FormatPickerScreen(it, source.id, FormatSlot.DOWNLOAD) } },
                )
            }
        }
    }
    refused.forEach { source ->
        item(key = "refused/${source.id}") {
            if ((holds[source.id] as? Downloader.Hold.Refused)?.status == 401) {
                TextRow(
                    title = "${source.name} refused the login",
                    subtitle = "Sign in again in Sources",
                    subtitleLines = 2,
                    onClick = { screen.go { SourceDetailScreen(it, source.id) } },
                )
            } else {
                RefusedDownloadsRow(source)
            }
        }
    }
    parked.forEach { source ->
        item(key = "parked/${source.id}") {
            // A tap is someone saying the server is back: try now.
            TextRow(
                title = "${source.name} isn't answering",
                subtitle = listOfNotNull("Its downloads wait for it", (holds[source.id] as? Downloader.Hold.Parked)?.error).joinToString(" · "),
                subtitleLines = 2,
                onClick = { App.downloader.tryNow(source.id) },
            )
        }
    }
}

@Composable
private fun RefusedDownloadsRow(source: MusicSource) {
    TextRow(
        title = "${source.name} won't let this account download",
        subtitle = "Its owner can allow it in the server's user settings",
        subtitleLines = 2,
    )
}

/**
 * What one server downloads without being asked. Titled "Auto-Download", not after
 * the OfflineMode setting, which sounds like a switch that takes the app offline.
 *
 * A mode picked here is saved only on leaving the page: saved, it starts
 * downloading at once, and with several libraries some may be switched off
 * first. The library switches save as they are tapped.
 */
class OfflineModeScreen(
    sealed: SealedLightActivity,
    private val sourceId: String,
) : AmpScreen<Unit>(sealed) {

    /** The mode picked on this page, null until one is: on the screen, not in remember{}, to outlive the composition. */
    private var picked by mutableStateOf<OfflineMode?>(null)

    override fun onScreenDestroy() {
        val mode = picked ?: return
        App.scope.launch { App.settings.setSourceOfflineMode(sourceId, mode) }
    }

    @Composable
    override fun Content() {
        val sources by App.settings.sources.state.collectAsState()
        val source = sources.firstOrNull { it.id == sourceId }
        val current = picked ?: source?.offlineMode ?: OfflineMode.MANUAL
        // Which of its libraries it takes, where there is a choice and it takes any.
        val libraries = source?.visibleLibraries.orEmpty().takeIf { it.size > 1 && current != OfflineMode.MANUAL }.orEmpty()
        ListScreen(onBack = { goBack() }, title = "Auto-Download", headingRows = true) {
            ScrollableList {
                items(OfflineMode.entries.toList()) { mode ->
                    TextRow(
                        title = offlineModeLabel(mode),
                        subtitle = offlineModeDetail(mode),
                        subtitleLines = MODE_DETAIL_LINES,
                        onClick = { picked = mode },
                        checked = mode == current,
                    )
                }
                if (libraries.isNotEmpty()) {
                    item { SectionLabel("Libraries") }
                    items(libraries, key = { it.id }) { library ->
                        val on = library.id !in source?.autoSkippedLibraryIds.orEmpty()
                        ToggleRow(library.name, on) {
                            App.scope.launch {
                                // Its queue first, so the top-up the change starts refills it without that library.
                                App.downloader.dropAutoQueued(sourceId)
                                App.settings.setAutoDownloadLibrary(sourceId, library.id, !on)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * What Amp may do off Wi-Fi: cellular on or off, and with it on, downloads too
 * or not, and each server's cellular quality. Off, those don't show: they wait,
 * as set, for cellular to come back on. Each server's Wi-Fi quality is last,
 * shown either way.
 */
class CellularScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val mode by App.settings.dataMode.state.collectAsState()
        val sources by App.settings.sources.state.collectAsState()
        val on = mode != DataMode.WIFI_ONLY
        val cellularQualities = ServerSetting.CELLULAR.servers(sources)
        // For a network that can't keep up with the original: only servers that can convert.
        val wifiQualities = ServerSetting.WIFI.servers(sources)
        ListScreen(onBack = { goBack() }, title = "Data", headingRows = true) {
            ScrollableList {
                item {
                    // The phone's own music asks the internet too: lrclib.net for its lyrics.
                    val local = sources.any { !it.hasServer }
                    ToggleRow("Enable Cellular Data", on, subtitle = if (local) "Includes lyrics for Local Music" else null) {
                        App.scope.launch { App.settings.setCellular(!on) }
                    }
                }
                if (on) {
                    // Only a server has anything to download: the phone's own music is here already.
                    if (sources.any { it.hasServer }) item {
                        val downloads = mode == DataMode.MAKE_IT_HURT
                        ToggleRow("Cellular Downloads", downloads) {
                            App.scope.launch { App.settings.setCellularDownloads(!downloads) }
                        }
                    }
                    if (cellularQualities.isNotEmpty()) {
                        item {
                            TextRow(title = ServerSetting.CELLULAR.title) {
                                ServerSetting.CELLULAR.openFor(this@CellularScreen, cellularQualities)
                            }
                        }
                    }
                }
                if (wifiQualities.isNotEmpty()) {
                    item {
                        TextRow(title = ServerSetting.WIFI.title) {
                            ServerSetting.WIFI.openFor(this@CellularScreen, wifiQualities)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Size budget. The offered values stop at what the device can actually spare (see
 * [com.sublunar.amp.data.DownloadStore.maxSelectableBytes]).
 */
class SizeLimitScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val current by App.settings.downloadLimit.state.collectAsState()
        val max = remember { App.downloads.maxSelectableBytes() }
        val free = remember { App.downloads.freeBytes() }
        val used = remember { App.downloads.usedBytesEverywhere() }
        // Covers, artist photos and lyrics: inside the limit too — see CacheReserve. Off the disk; blank until read.
        var cache by remember { mutableStateOf<Long?>(null) }
        LaunchedEffect(Unit) { cache = App.artwork.cacheBytes() }
        val options = remember(max) {
            val gb = 1024L * 1024 * 1024
            listOf(1L, 2L, 5L, 10L, 20L, 32L, 48L).map { it * gb }.filter { it < max } + listOf(max)
        }

        ListScreen(onBack = { goBack() }, title = "Storage Limit", headingRows = true) {
            ScrollableList {
                // What the limit holds and what's left, because a limit is chosen against both.
                item {
                    SectionLabel(
                        listOfNotNull(
                            "Music ${formatBytes(used)}",
                            cache?.let { "Cache ${formatBytes(it)}" },
                            "${formatBytes(free)} free",
                        ).joinToString(" · "),
                    )
                }
                items(options) { bytes ->
                    TextRow(
                        title = formatBytes(bytes),
                        subtitle = if (bytes == max) "Maximum" else null,
                        onClick = {
                            App.scope.launch { App.settings.downloadLimit.set(bytes) }
                            goBack()
                        },
                        checked = bytes == current,
                    )
                }
            }
        }
    }
}
