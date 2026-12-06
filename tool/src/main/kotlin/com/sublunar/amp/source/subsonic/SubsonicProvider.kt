package com.sublunar.amp.source.subsonic

import com.sublunar.amp.data.MusicServer
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.ServerFeatures
import com.sublunar.amp.data.SourceKind
import com.sublunar.amp.data.StreamFormat
import com.sublunar.amp.data.allows
import com.sublunar.amp.data.promises
import com.sublunar.amp.source.AddAction
import com.sublunar.amp.source.AddEntry
import com.sublunar.amp.source.AddIcon
import com.sublunar.amp.source.ConnectionRow
import com.sublunar.amp.source.SourceCapabilities
import com.sublunar.amp.source.SourceProvider
import com.sublunar.amp.source.SourceUi

/**
 * A Subsonic-compatible server: Navidrome, Airsonic, gonic, Ampache, Bandcamp…
 *
 * Of the fields on a MusicSource, `username` and `password` are this kind's
 * own. Everything else on the record is shared.
 */
object SubsonicProvider : SourceProvider {
    override val kind = SourceKind.SUBSONIC

    /**
     * Everything the Subsonic API's `format` parameter defines, which a
     * server is expected to transcode to on demand. A deployment missing a
     * transcoder for one of these answers with its default instead — that is
     * a server-side gap, and the honest place to close it is the server.
     */
    override val streamFormats: List<StreamFormat> =
        listOf(StreamFormat.MP3, StreamFormat.OPUS, StreamFormat.RAW)

    /**
     * Bandcamp sends one file whatever it is asked for — the same MP3 V0 for
     * mp3 at 320, for opus and for raw, byte for byte (measured 2026-10-30) —
     * so it has one quality to offer, not three that are secretly one. The
     * only server named here: it can't be asked, and asking by streaming would
     * cost the server (see SubsonicClient.transcodes).
     */
    override fun streamFormatsFor(source: MusicSource): List<StreamFormat> =
        if (isBandcampAddress(source.baseUrl)) listOf(StreamFormat.MP3) else streamFormats

    override fun qualityLabel(source: MusicSource, format: StreamFormat): String? =
        if (isBandcampAddress(source.baseUrl) && format == StreamFormat.MP3) "MP3 V0 (about 245 kbps)" else null

    /**
     * Asked of this server rather than assumed of the protocol: not every
     * server that speaks Subsonic has every call — `setRating`,
     * `getSimilarSongs`, `download`, the scan — so each follows what the
     * probes found. See ServerFeatures.
     */
    override fun capabilities(features: ServerFeatures?) = SourceCapabilities(
        likes = true,
        ratings = features.allows(ServerFeatures.SET_RATING),
        radio = features.allows(ServerFeatures.SIMILAR_SONGS),
        downloads = true,
        originalDownload = features.allows(ServerFeatures.DOWNLOAD),
        serverScan = features.allows(ServerFeatures.SCAN_STATUS),
        libraries = true,
        releaseTypes = true,
        popularSongs = true,
        artistRatings = features.allows(ServerFeatures.SET_RATING) && features.ratesArtists(),
    )

    /**
     * Whether the server is one read to rate artists by the ids its getArtists
     * gives, and to send the rating back there. Named, as it can't be asked
     * without writing a rating, and a wrong guess isn't harmless: Airsonic
     * numbers artists and files apart, so its artist's id may be another thing's.
     * The name is what the server gave itself — see ServerFeatures.checkedVersion.
     */
    private fun ServerFeatures?.ratesArtists(): Boolean =
        this?.checkedVersion?.split('/')?.getOrNull(1)?.lowercase() in ARTIST_RATERS

    // Built again whenever the record changes, its features with it, so a
    // server found to take playback reports is sent them from then on.
    override fun createClient(source: MusicSource): MusicServer? =
        source.toSubsonicConfig()?.let {
            SubsonicClient(
                it,
                reportsPlayback = source.features.promises(ServerFeatures.REPORT_PLAYBACK),
                bitrates = source.features?.bitrates.orEmpty(),
            )
        }

    override val ui: SourceUi get() = SubsonicUi
}

private object SubsonicUi : SourceUi {
    // Bandcamp needs nothing self-hosted, so it is offered with the phone's own
    // music, ahead of the servers. It is a Subsonic server underneath — the
    // choice only fills in its address and says where its credentials come from.
    override val addEntries = listOf(
        AddEntry(
            "Bandcamp",
            AddIcon.SERVER,
            AddAction.OpenScreen { ServerScreen(it, sourceId = null, bandcamp = true) },
            selfHosted = false,
        ),
        AddEntry(
            "Subsonic Server",
            AddIcon.SERVER,
            AddAction.OpenScreen { ServerScreen(it, sourceId = null) },
            detail = "Navidrome, gonic and others",
        ),
    )

    // Named because "Subsonic" is the protocol, not the thing most people
    // run — someone with a Navidrome server needs telling that the Subsonic
    // choice is theirs.
    override val addNote = "Subsonic covers Navidrome, Airsonic and Ampache"

    override fun connection(source: MusicSource) = ConnectionRow(open = { ServerScreen(it, sourceId = source.id) })
}

/** Null unless this is a Subsonic server with somewhere to point; another kind of source is null too. */
fun MusicSource.toSubsonicConfig(): SubsonicConfig? =
    if (kind == SourceKind.SUBSONIC && baseUrl.isNotBlank()) {
        SubsonicConfig(baseUrl, username, password, playerName.ifBlank { null })
    } else {
        null
    }

private val ARTIST_RATERS = setOf("navidrome", "gonic")
