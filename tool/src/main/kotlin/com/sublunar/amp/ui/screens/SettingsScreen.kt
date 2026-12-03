package com.sublunar.amp.ui.screens

import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ROW_TYPE
import com.sublunar.amp.ui.pxSp
import com.sublunar.amp.data.FavoriteRating
import com.sublunar.amp.data.RowMark
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sublunar.amp.App
import com.sublunar.amp.data.ArtworkMode
import com.sublunar.amp.data.LayoutMode
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.StreamFormat
import com.sublunar.amp.data.formatBytes
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.TextRow
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A source's download quality as its settings row shows it: the choice, and
 * plainly when this server can't meet it, since the row is where that gets fixed.
 */
private fun downloadQualityLabel(source: MusicSource): String = when {
    source.downloadsRefused -> "Not allowed by the server"
    source.downloadFormatAvailable -> formatLabel(source.downloadFormat, source)
    else -> "${formatLabel(source.downloadFormat, source)} — unavailable"
}

/** A format as [source] is asked for it: at its own bitrate, which a server may cap lower. */
internal fun formatLabel(format: StreamFormat, source: MusicSource?): String {
    source?.let { it.provider.qualityLabel(it, format) }?.let { return it }
    val kbps = source?.kbps(format) ?: format.maxBitRate
    return when (format) {
        StreamFormat.MP3 -> "MP3 ($kbps kbps)"
        StreamFormat.OPUS -> "Opus ($kbps kbps)"
        StreamFormat.FLAC -> "FLAC (lossless)"
        StreamFormat.RAW -> "Original file"
    }
}

/** The hub: one plain row per page. */
class SettingsScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val sources by App.settings.sources.state.collectAsState()
        // Any server, not the active source: streaming and downloads still have
        // their page while the phone's own music is the one playing. Data Mode
        // stays for everyone: the phone's own music still looks up lyrics.
        val hasServers = sources.any { it.hasServer }
        val dataMode by App.settings.dataMode.state.collectAsState()

        ListScreen(onBack = { goBack() }, title = "Settings", headingRows = true) {
            ScrollableList {
                item { TextRow(title = "Sources") { go { SourceListScreen(it) } } }
                item { TextRow(title = "Library") { go { LibrarySettingsScreen(it) } } }
                item { TextRow(title = "Audio") { go { AudioScreen(it) } } }
                // The one row that says where it stands: it decides what works
                // away from Wi-Fi, so it's worth seeing without a tap.
                item {
                    TextRow(title = "Data", subtitle = cellularLabel(dataMode)) {
                        go { CellularScreen(it) }
                    }
                }
                if (hasServers) {
                    item { TextRow(title = "Downloads") { go { DownloadSettingsScreen(it) } } }
                }
                item { TextRow(title = "About") { go { AboutScreen(it) } } }
                item { TextRow(title = "Test") { go { TestScreen(it) } } }
            }
        }
    }
}

/** How the audio itself is treated on the way out: levels, not sources. */
class AudioScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val replayGain by App.settings.replayGain.state.collectAsState()

        ListScreen(onBack = { goBack() }, title = "Audio", headingRows = true) {
            ScrollableList {
                item {
                    // From the loudness the server or the file measured. Only
                    // ever turns a song down, so it cannot clip. A song with no
                    // measurement plays untouched.
                    ToggleRow("Replay Gain", replayGain) {
                        App.scope.launch { App.settings.replayGain.set(!replayGain) }
                    }
                }
            }
        }
    }
}

/** How the app looks — every switch, none of them about any one source. */
class LibrarySettingsScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val rowMark by App.settings.rowMark.state.collectAsState()
        val favoriteRating by App.settings.favoriteRating.state.collectAsState()
        val sources by App.settings.sources.state.collectAsState()
        val layoutMode by App.settings.layoutMode.state.collectAsState()

        ListScreen(onBack = { goBack() }, title = "Library", headingRows = true) {
            ScrollableList {
                // Only where there is something to mark: favorites, or music
                // that can be downloaded rather than being on the phone already.
                if (sources.any { it.supportsLikes || it.supportsRatings || it.supportsDownloads }) {
                    item {
                        TextRow(title = "Indicator Icon", value = rowMark.label) { go { RowMarkScreen(it) } }
                    }
                }
                if (sources.any { it.supportsRatings }) {
                    item {
                        TextRow(title = "Favorite Ratings", value = favoriteRating.label) { go { FavoriteRatingScreen(it) } }
                    }
                }
                item { TextRow(title = "Artwork") { go { ArtworkScreen(it) } } }
                // The home list is the simple layout's alone: the tabs' bar is fixed.
                if (layoutMode == LayoutMode.SIMPLIFIED) {
                    item { TextRow(title = "Library Home") { go { HomeLayoutScreen(it) } } }
                }
                item {
                    // On, the default, is the phone's own three buttons with the
                    // library as a page. Off spreads the four tabs across the bar.
                    val simple = layoutMode == LayoutMode.SIMPLIFIED
                    ToggleRow("Simple Library View", simple) {
                        // Each layout's own front page, as at launch: the index
                        // for the three buttons, the last tab for the tabs.
                        LibraryNav.libraryIndex.value = !simple
                        App.scope.launch {
                            App.settings.layoutMode.set(
                                if (simple) LayoutMode.STANDARD else LayoutMode.SIMPLIFIED,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What the margin before a list's rows marks — see [AppSettings.rowMark]. */
class RowMarkScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val current by App.settings.rowMark.state.collectAsState()
        ListScreen(onBack = { goBack() }, title = "Indicator Icon", headingRows = true) {
            ScrollableList {
                items(RowMark.entries.toList()) { mark ->
                    TextRow(title = mark.label, checked = mark == current) {
                        App.scope.launch { App.settings.rowMark.set(mark) }
                        goBack()
                    }
                }
            }
        }
    }
}

/** How many stars make a favorite — see [AppSettings.favoriteRating]. */
class FavoriteRatingScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val current by App.settings.favoriteRating.state.collectAsState()
        ListScreen(onBack = { goBack() }, title = "Favorite Ratings", headingRows = true) {
            ScrollableList {
                items(FavoriteRating.entries.toList()) { rating ->
                    TextRow(title = rating.label, checked = rating == current) {
                        App.scope.launch { App.settings.favoriteRating.set(rating) }
                        goBack()
                    }
                }
            }
        }
    }
}

/** TEMPORARY: switches on trial, gathered so none is forgotten under another page. */
class TestScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val grey by App.settings.greyArtwork.state.collectAsState()
        val searchHeadings by App.settings.searchStyleHeadings.state.collectAsState()
        val headingIndent by App.settings.headingIndent.state.collectAsState()
        ListScreen(onBack = { goBack() }, title = "Test", headingRows = true) {
            ScrollableList {
                item {
                    ToggleRow("Greyscale", grey, subtitle = "Covers in grey, artwork on") {
                        App.scope.launch { App.settings.greyArtwork.set(!grey) }
                    }
                }
                item {
                    ToggleRow("Search Headings", searchHeadings, subtitle = "Artist page groups headed as in Search") {
                        App.scope.launch { App.settings.searchStyleHeadings.set(!searchHeadings) }
                    }
                }
                item {
                    ToggleRow("Heading Indent", headingIndent, subtitle = "With Search Headings, headings start where album titles do") {
                        App.scope.launch { App.settings.headingIndent.set(!headingIndent) }
                    }
                }
            }
        }
    }
}

/** Where covers and pictures show: everywhere or nowhere first, then each place. */
class ArtworkScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val artwork by App.settings.artwork.state.collectAsState()
        val settings = App.settings
        val sources by settings.sources.state.collectAsState()
        val artistPhotos = sources.any { it.supportsArtistPhotos }
        // The artists' switch is stored the other way round: see AppSettings.hideArtistImages.
        val places = listOfNotNull(
            "Album Pages" to settings.albumPageArtwork,
            ("Artist Pages" to settings.artistPageArtwork).takeIf { artistPhotos },
            "Now Playing" to settings.nowPlayingArtwork,
            "Album Art in Lists" to settings.listArtwork,
            ("Artist Photos in Lists" to null).takeIf { artistPhotos },
        )
        val hideArtistImages by settings.hideArtistImages.state.collectAsState()

        ListScreen(onBack = { goBack() }, title = "Artwork", headingRows = true) {
            ScrollableList {
                item {
                    // Covers everywhere or none, which also stops the app
                    // fetching and decoding them.
                    val shown = artwork != ArtworkMode.NONE
                    ToggleRow("Enable Artwork", shown) {
                        App.scope.launch { settings.enableArtwork(!shown) }
                    }
                }
                // With Enable Artwork off, every place has already lost its covers;
                // each keeps its own answer for when it is back on.
                if (artwork != ArtworkMode.NONE) {
                    items(places) { (name, pref) ->
                        if (pref == null) {
                            ToggleRow(name, !hideArtistImages) {
                                App.scope.launch { settings.hideArtistImages.set(!hideArtistImages) }
                            }
                        } else {
                            val on by pref.state.collectAsState()
                            ToggleRow(name, on) { App.scope.launch { pref.set(!on) } }
                        }
                    }
                }
            }
        }
    }
}

/**
 * What playing and keeping music costs: each server's qualities and what it
 * fetches unasked, then the phone's storage.
 *
 * Qualities are per server because only some servers can transcode — see
 * MusicSource.streamFormats.
 */
class DownloadSettingsScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val sources by App.settings.sources.state.collectAsState()
        val limit by App.settings.downloadLimit.state.collectAsState()
        val downloadedIds by App.library.downloadedTrackIds.collectAsState()
        // Off the disk, and again as downloads land or go; blank until measured.
        var used by remember { mutableStateOf<Long?>(null) }
        LaunchedEffect(downloadedIds) { used = withContext(Dispatchers.IO) { App.downloads.usedBytesEverywhere() } }

        ListScreen(onBack = { goBack() }, title = "Downloads", headingRows = true) {
            ScrollableList {
                item {
                    TextRow(title = "Downloaded Music", trailing = { used?.let { RightValue(formatBytes(it)) } }) {
                        go { DownloadsOverviewScreen(it) }
                    }
                }
                item { TextRow(title = "Storage Limit", trailing = { RightValue(formatBytes(limit)) }) { go { SizeLimitScreen(it) } } }
                // The stream qualities are on the Data page, with the cellular switch.
                ServerSetting.entries.filter { it != ServerSetting.CELLULAR && it != ServerSetting.WIFI }.forEach { setting ->
                    val servers = setting.servers(sources)
                    if (servers.isNotEmpty()) {
                        item(key = setting.name) {
                            // One server: straight to its choice. Several: which first.
                            TextRow(title = setting.title) {
                                val only = servers.singleOrNull()
                                if (only != null) setting.open(this@DownloadSettingsScreen, only)
                                else go { ServerSettingScreen(it, setting) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A figure at a settings row's right edge, grey, at the size of Downloaded Music's. */
@Composable
internal fun RightValue(text: String) {
    AppText(
        text,
        pxSp(ROW_TYPE.titlePx),
        lineHeight = pxSp(ROW_TYPE.titleLinePx),
        role = ROW_TYPE.titleRole,
        dim = true,
        maxLines = 1,
    )
}

/** A setting each server keeps its own of, set from [DownloadSettingsScreen] and [CellularScreen]. */
enum class ServerSetting(val title: String) {
    WIFI("Wi-Fi Stream Quality"),
    CELLULAR("Cellular Stream Quality"),
    DOWNLOAD("Download Quality"),
    AUTO_DOWNLOAD("Auto-Download"),
    ;

    /**
     * The servers it applies to: any that streams, or only those that download
     * — and, for a quality, only those with more than one to choose between
     * (Bandcamp has one), so a choice that isn't one is never shown.
     */
    fun servers(sources: List<MusicSource>): List<MusicSource> = when (this) {
        WIFI, CELLULAR -> sources.filter { it.hasServer && it.streamFormats.size > 1 }
        DOWNLOAD -> sources.filter { it.supportsDownloads && it.downloadFormats.size > 1 }
        AUTO_DOWNLOAD -> sources.filter { it.supportsDownloads }
    }

    /** What it is set to on [server], for the list of servers. */
    fun value(server: MusicSource): String = when (this) {
        WIFI -> formatLabel(server.wifiFormat, server)
        CELLULAR -> formatLabel(server.cellularFormat, server)
        DOWNLOAD -> downloadQualityLabel(server)
        AUTO_DOWNLOAD -> offlineModeLabel(server.offlineMode)
    }

    /** From one row for every server: one server goes straight to its choice, several ask which first. */
    fun openFor(from: SimpleLightScreen<*>, servers: List<MusicSource>) {
        val only = servers.singleOrNull()
        if (only != null) open(from, only) else from.go { ServerSettingScreen(it, this) }
    }

    fun open(from: SimpleLightScreen<*>, server: MusicSource) {
        from.go {
            when (this) {
                WIFI -> FormatPickerScreen(it, server.id, FormatSlot.WIFI)
                CELLULAR -> FormatPickerScreen(it, server.id, FormatSlot.CELLULAR)
                DOWNLOAD -> FormatPickerScreen(it, server.id, FormatSlot.DOWNLOAD)
                AUTO_DOWNLOAD -> OfflineModeScreen(it, server.id)
            }
        }
    }
}

/** With several servers, which one's [setting] to change, each saying its own. */
class ServerSettingScreen(
    sealed: SealedLightActivity,
    private val setting: ServerSetting,
) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val sources by App.settings.sources.state.collectAsState()
        ListScreen(onBack = { goBack() }, title = setting.title, headingRows = true) {
            ScrollableList {
                items(setting.servers(sources), key = { it.id }) { server ->
                    TextRow(title = server.name, value = setting.value(server)) {
                        setting.open(this@ServerSettingScreen, server)
                    }
                }
            }
        }
    }
}

/** Which of a source's three qualities a [FormatPickerScreen] sets, under the title it carries. */
enum class FormatSlot(val title: String) {
    WIFI("Wi-Fi Stream Quality"),
    CELLULAR("Cellular Stream Quality"),
    DOWNLOAD("Download Quality"),
    ;

    fun current(source: MusicSource): StreamFormat = when (this) {
        WIFI -> source.wifiFormat
        CELLULAR -> source.cellularFormat
        DOWNLOAD -> source.downloadFormat
    }

    /**
     * Only what this server will actually send — see MusicSource.streamFormats.
     * Downloads have their own list: a server with no `download` call can still
     * download, but never the original file — see downloadFormats.
     */
    fun choices(source: MusicSource): List<StreamFormat> =
        if (this == DOWNLOAD) source.downloadFormats else source.streamFormats

    suspend fun set(sourceId: String, format: StreamFormat) {
        when (this) {
            WIFI -> App.settings.setStreamFormat(sourceId, format)
            CELLULAR -> App.settings.setCellularFormat(sourceId, format)
            DOWNLOAD -> App.settings.setSourceDownloadFormat(sourceId, format)
        }
    }
}

/** One quality of one source, which isn't necessarily the active one. */
class FormatPickerScreen(
    sealed: SealedLightActivity,
    private val sourceId: String,
    private val slot: FormatSlot,
) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val sources by App.settings.sources.state.collectAsState()
        val source = sources.firstOrNull { it.id == sourceId }
        val current = source?.let(slot::current) ?: StreamFormat.DEFAULT
        ListScreen(onBack = { goBack() }, title = slot.title, headingRows = true) {
            ScrollableList {
                items(source?.let(slot::choices) ?: StreamFormat.entries.toList()) { format ->
                    TextRow(
                        title = formatLabel(format, source),
                        onClick = {
                            App.scope.launch { slot.set(sourceId, format) }
                            goBack()
                        },
                        checked = format == current,
                    )
                }
            }
        }
    }
}

/** A switch before its label, as on the phone's own settings pages (APN Enabled). */
@Composable
fun ToggleRow(label: String, value: Boolean, subtitle: String? = null, onToggle: () -> Unit) {
    TextRow(
        title = label,
        subtitle = subtitle,
        onClick = onToggle,
        leading = { ToggleMark(value) },
    )
}

/** The switch alone, for a row that does more than toggle. */
@Composable
fun ToggleMark(on: Boolean) {
    LightIcon(
        icon = if (on) LightIcons.TOGGLE_STATE_ON else LightIcons.TOGGLE_STATE_OFF,
        size = 2.2f,
    )
}
