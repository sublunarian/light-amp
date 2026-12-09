package com.sublunar.amp.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What every kind of source can do, with every kind of answer about what its
 * server has — the whole table at once, so a change to any one of them shows
 * as the row it moved rather than as a feature quietly appearing or going.
 *
 * Some of these mean nothing for their kind (an original download of the
 * phone's own files), and are pinned anyway: they are what the screens read.
 */
class CapabilitySnapshotTest {

    /** Every endpoint asked about, without the conversions, which have rows of their own. */
    private val endpoints = ServerFeatures.ALL - listOf(ServerFeatures.TRANSCODE_MP3, ServerFeatures.TRANSCODE_OPUS)

    private val featureSets = listOf(
        "never asked" to null,
        "nothing missing" to ServerFeatures(),
        "no probes" to ServerFeatures(missing = endpoints),
        "no copies" to ServerFeatures(missing = listOf(ServerFeatures.KEEP_COPIES)),
        "neither" to ServerFeatures(missing = endpoints + ServerFeatures.KEEP_COPIES),
        "MP3 only" to ServerFeatures(missing = listOf(ServerFeatures.TRANSCODE_OPUS)),
        "no conversions" to ServerFeatures(missing = listOf(ServerFeatures.TRANSCODE_MP3, ServerFeatures.TRANSCODE_OPUS)),
    )

    private fun source(kind: SourceKind, features: ServerFeatures? = null) =
        MusicSource(id = "s", kind = kind, name = "Source", features = features)

    /**
     * likes · ratings · radio · downloads ·
     * refused · may download · original download · server scan · libraries,
     * then what it streams | what it downloads.
     */
    private fun row(source: MusicSource): String {
        val flags = listOf(
            source.supportsLikes,
            source.supportsRatings,
            source.supportsRadio,
            source.supportsDownloads,
            source.downloadsRefused,
            source.mayDownload,
            source.supportsOriginalDownload,
            source.supportsServerScan,
            source.supportsLibraries,
        ).joinToString("") { if (it) "Y" else "." }
        return "$flags ${ids(source.streamFormats)} | ${ids(source.downloadFormats)}"
    }

    private fun ids(formats: List<StreamFormat>) = formats.joinToString(" ") { it.id }.ifEmpty { "-" }

    @Test
    fun `what every kind can do`() {
        val snapshot = SourceKind.entries.flatMap { kind ->
            featureSets.map { (label, features) -> "$kind, $label: ${row(source(kind, features))}" }
        }
        assertEquals(
            """
            SUBSONIC, never asked: YYYY.YYYY mp3 opus raw | mp3 opus raw
            SUBSONIC, nothing missing: YYYY.YYYY mp3 opus raw | mp3 opus raw
            SUBSONIC, no probes: Y..Y.Y..Y mp3 opus raw | mp3 opus
            SUBSONIC, no copies: YYYYY.YYY mp3 opus raw | mp3 opus raw
            SUBSONIC, neither: Y..YY...Y mp3 opus raw | mp3 opus
            SUBSONIC, MP3 only: YYYY.YYYY mp3 raw | mp3 raw
            SUBSONIC, no conversions: YYYY.YYYY raw | raw
            PLEX, never asked: .YYY.YYYY raw mp3 | raw mp3
            PLEX, nothing missing: .YYY.YYYY raw mp3 | raw mp3
            PLEX, no probes: .YYY.YYYY raw mp3 | raw mp3
            PLEX, no copies: .YYYY.YYY raw mp3 | raw mp3
            PLEX, neither: .YYYY.YYY raw mp3 | raw mp3
            PLEX, MP3 only: .YYY.YYYY raw mp3 | raw mp3
            PLEX, no conversions: .YYY.YYYY raw | raw
            JELLYFIN, never asked: Y.YY.YYYY mp3 opus raw | mp3 opus raw
            JELLYFIN, nothing missing: Y.YY.YYYY mp3 opus raw | mp3 opus raw
            JELLYFIN, no probes: Y.YY.YYYY mp3 opus raw | mp3 opus raw
            JELLYFIN, no copies: Y.YYY.YYY mp3 opus raw | mp3 opus raw
            JELLYFIN, neither: Y.YYY.YYY mp3 opus raw | mp3 opus raw
            JELLYFIN, MP3 only: Y.YY.YYYY mp3 raw | mp3 raw
            JELLYFIN, no conversions: Y.YY.YYYY raw | raw
            LOCAL, never asked: Y.....Y.Y - | -
            LOCAL, nothing missing: Y.....Y.Y - | -
            LOCAL, no probes: Y.....Y.Y - | -
            LOCAL, no copies: Y...Y.Y.Y - | -
            LOCAL, neither: Y...Y.Y.Y - | -
            LOCAL, MP3 only: Y.....Y.Y - | -
            LOCAL, no conversions: Y.....Y.Y - | -
            """.trimIndent(),
            snapshot.joinToString("\n"),
        )
    }

    /**
     * A stored format id, read for each kind: what isn't one falls back to
     * the default, and what the kind can't serve to the original. Null is
     * only possible for downloads, where it means never chosen.
     */
    @Test
    fun `a stored format reads as one the kind can serve`() {
        val stored = listOf(null, "mp3", "opus", "flac", "raw", "bogus")
        val expected = mapOf(
            // FLAC is no longer offered, so a stored choice of it is the original.
            SourceKind.SUBSONIC to "opus mp3 opus raw raw opus",
            // Downloads default small: MP3 where Opus can't be had.
            SourceKind.PLEX to "mp3 mp3 raw raw raw raw",
            SourceKind.JELLYFIN to "opus mp3 opus raw raw opus",
            // Nothing is converted here, so nothing chosen reads as the original.
            SourceKind.LOCAL to "raw mp3 opus flac raw opus",
        )
        for (kind in SourceKind.entries) {
            val source = source(kind)
            val download = stored.joinToString(" ") { source.copy(downloadFormatId = it).downloadFormat.id }
            assertEquals(expected[kind], download, "$kind downloads")
            for (id in stored.filterNotNull()) {
                val reads = source.copy(downloadFormatId = id).downloadFormat
                assertEquals(reads, source.copy(cellularFormatId = id).cellularFormat, "$kind cellular $id")
            }
        }
    }

    @Test
    fun `Bandcamp has one quality, whatever was chosen`() {
        // It sends the same MP3 V0 for every format asked, so that is all it offers.
        val bandcamp = source(SourceKind.SUBSONIC).copy(baseUrl = "https://bandcamp.com/api/subsonic/")
        assertEquals(listOf(StreamFormat.MP3), bandcamp.streamFormats)
        assertEquals(listOf(StreamFormat.MP3), bandcamp.downloadFormats)
        for (id in listOf(null, "mp3", "opus", "flac", "raw")) {
            if (id != null) assertEquals(StreamFormat.MP3, bandcamp.copy(cellularFormatId = id).cellularFormat, "cellular $id")
            assertEquals(StreamFormat.MP3, bandcamp.copy(downloadFormatId = id).downloadFormat, "download $id")
        }
    }

    @Test
    fun `Wi-Fi plays the original, and cellular and downloads the smaller default until chosen`() {
        val navidrome = source(SourceKind.SUBSONIC)
        assertEquals(StreamFormat.RAW, navidrome.wifiFormatFor(song("flac", 900)))
        assertEquals(StreamFormat.OPUS, navidrome.cellularFormat)
        assertEquals(StreamFormat.OPUS, navidrome.downloadFormat)
        assertEquals(StreamFormat.MP3, navidrome.copy(cellularFormatId = "mp3").cellularFormat)
        // A server found not to make Opus: MP3 instead, never the original.
        val noOpus = source(SourceKind.SUBSONIC, ServerFeatures(missing = listOf(ServerFeatures.TRANSCODE_OPUS)))
        assertEquals(StreamFormat.MP3, noOpus.cellularFormat)
        assertEquals(StreamFormat.MP3, noOpus.downloadFormat)
        val plex = source(SourceKind.PLEX)
        assertEquals(StreamFormat.RAW, plex.wifiFormatFor(song("flac", 900)))
        assertEquals(StreamFormat.MP3, plex.cellularFormat)
    }

    @Test
    fun `Apple Lossless comes converted on Wi-Fi, on cellular and to an Original download, the phone can't play it`() {
        val navidrome = source(SourceKind.SUBSONIC)
        assertEquals(StreamFormat.OPUS, navidrome.wifiFormatFor(song("alac", 900)))
        // Navidrome names an ALAC file by its suffix: an MP4 at a lossless bitrate.
        assertEquals(StreamFormat.OPUS, navidrome.wifiFormatFor(song("m4a", 900)))
        assertEquals(StreamFormat.RAW, navidrome.wifiFormatFor(song("m4a", 256)))
        val cellularOriginal = navidrome.copy(cellularFormatId = "raw")
        assertEquals(StreamFormat.OPUS, cellularOriginal.cellularFormatFor(song("alac", 900)))
        assertEquals(StreamFormat.RAW, cellularOriginal.cellularFormatFor(song("flac", 900)))
        val original = navidrome.copy(downloadFormatId = "raw")
        assertEquals(StreamFormat.OPUS, original.downloadFormatFor(song("m4a", 900)))
        assertEquals(StreamFormat.RAW, original.downloadFormatFor(song("flac", 900)))
    }

    private fun song(codec: String, kbps: Int) = Track(
        id = "t", title = "t", artist = "a", album = "b", albumArtist = "a", albumId = "b",
        coverArtId = null, durationMs = 0, trackNumber = null, discNumber = null, year = null,
        playCount = 0, lastPlayedMs = 0, codec = codec, bitRateKbps = kbps,
    )

    @Test
    fun `whether a chosen download quality can be met`() {
        val noProbes = ServerFeatures(missing = ServerFeatures.ALL)
        val noCopies = ServerFeatures(missing = listOf(ServerFeatures.KEEP_COPIES))
        assertFalse(source(SourceKind.SUBSONIC, noProbes).copy(downloadFormatId = "raw").downloadFormatAvailable)
        // Plex reads Opus as the original, which it can always hand over.
        assertTrue(source(SourceKind.PLEX).copy(downloadFormatId = "opus").downloadFormatAvailable)
        assertFalse(source(SourceKind.JELLYFIN, noCopies).downloadFormatAvailable)
        assertTrue(source(SourceKind.LOCAL).downloadFormatAvailable)
    }

    @Test
    fun `what is downloaded without asking`() {
        assertEquals(OfflineMode.MANUAL, source(SourceKind.SUBSONIC).offlineMode)
        assertEquals(OfflineMode.MANUAL, source(SourceKind.SUBSONIC).copy(offlineModeName = "bogus").offlineMode)
        assertEquals(OfflineMode.ALL, source(SourceKind.SUBSONIC).copy(offlineModeName = "ALL").offlineMode)
    }
}
