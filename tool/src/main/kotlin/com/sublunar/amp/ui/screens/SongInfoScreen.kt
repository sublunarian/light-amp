package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.App
import com.sublunar.amp.data.StreamFormat
import com.sublunar.amp.data.Track
import com.sublunar.amp.data.isLossless
import com.sublunar.amp.playback.PlayingAs
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.HEADER_BAR_PX
import com.sublunar.amp.ui.components.ListScrollBar
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.components.rememberScrollTarget
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * A song's details whole, for when the player or a list had to cut them short:
 * laid out as the stock podcast tool's episode details are, centred over a close.
 */
class SongInfoScreen(
    sealed: SealedLightActivity,
    private val track: Track,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        // As it was when the page opened: the page is a look, not a monitor.
        val details = remember {
            val album = App.library.albums.value.firstOrNull { it.id == track.albumId }
            val file = fileFormatOf(track)
            val playingAs = App.playback.playingAs(track.id)?.let { playingAsOf(track, it) }
            listOfNotNull(
                releaseDateOf(album?.releaseDate ?: 0L, album?.year ?: track.year),
                file,
                playingAs?.takeIf { it != file }?.let { "Playing as $it" },
            )
        }
        PlayerTheme {
            Column(modifier = Modifier.fillMaxSize()) {
                val scroll = rememberScrollState()
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scroll)
                            .padding(horizontal = px(INSET_PX), vertical = px(SCROLL_PAD_PX)),
                        verticalArrangement = Arrangement.spacedBy(px(GAP_PX)),
                    ) {
                        listOf(track.artist, track.title, track.album).filter { it.isNotBlank() }.forEach { MainLine(it) }
                        if (details.isNotEmpty()) Column { details.forEach { DetailLine(it) } }
                    }
                    ListScrollBar(rememberScrollTarget(scroll))
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(px(HEADER_BAR_PX))
                        .appClickable { goBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    LightIcon(LightIcons.CLOSE, size = 2f)
                }
            }
        }
    }

    @Composable
    private fun MainLine(text: String) = AppText(
        text,
        pxSp(LightType.COPY_PX),
        role = TextRole.Copy,
        align = TextAlign.Center,
        lineHeightOverride = pxSp(MAIN_LINE_PX),
        modifier = Modifier.fillMaxWidth(),
    )

    @Composable
    private fun DetailLine(text: String) = AppText(
        text,
        pxSp(LightType.DETAIL_PX),
        role = TextRole.Detail,
        align = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

// Measured off the podcast tool's page: its title's lines, and the gap between its blocks.
private const val MAIN_LINE_PX = 80
private const val GAP_PX = 84
private const val INSET_PX = 80

/** Clear of the screen's top and the close once the text is long enough to scroll. */
private const val SCROLL_PAD_PX = 40

/**
 * [date] (see Album.releaseDate) in words, as far as it is known: "November 18,
 * 2026", "November 2026" or "2026"; [year] where there is none. January 1 is
 * what servers fill in for a bare year, so it shows as one.
 */
internal fun releaseDateOf(date: Long, year: Int?): String? {
    val number = date.toInt()
    val day = number % 100
    val month = number / 100 % 100
    val known = (number / 10_000).takeIf { it > 0 } ?: return year?.takeIf { it > 0 }?.toString()
    if (month !in 1..12 || (month == 1 && day == 1)) return "$known"
    val name = Month.of(month).getDisplayName(TextStyle.FULL, Locale.US)
    return if (day == 0) "$name $known" else "$name $day, $known"
}

/**
 * The file as the server keeps it, "FLAC (1012 kbps)", in the quality picker's
 * style. An MP4 file is named by what it holds, told apart by its bitrate as
 * Amp tells them apart everywhere (see Track.isLossless); "M4A" where nothing says.
 */
private fun fileFormatOf(track: Track): String? {
    val name = when (track.codec) {
        "" -> null
        "opus" -> "Opus"
        "m4a", "mp4", "m4b" -> when (track.isLossless()) {
            true -> "ALAC"
            false -> "AAC"
            null -> track.codec.uppercase()
        }
        else -> track.codec.uppercase()
    }
    val rate = track.bitRateKbps?.takeIf { it > 0 }?.let { "$it kbps" }
    return if (name != null && rate != null) "$name ($rate)" else name ?: rate
}

/**
 * What reaches the phone, as [fileFormatOf] says the file: the file's own where
 * it plays as it is, a download's measured bitrate, or the quality a stream is
 * converted to.
 */
private fun playingAsOf(track: Track, playing: PlayingAs): String? {
    if (playing.format == StreamFormat.RAW) return fileFormatOf(track)
    val name = formatLabel(playing.format, null).substringBefore(" (")
    return playing.copyKbps?.let { "$name ($it kbps)" } ?: formatLabel(playing.format, App.source.value)
}
