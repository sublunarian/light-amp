package com.sublunar.amp.source.local

import com.sublunar.amp.data.ReleaseType
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The parser is fed real container bytes rather than a mock: every case here
 * is a file laid out the way the format says, so a change that breaks a real
 * library breaks a test first.
 */
class CustomTagsTest {

    // --- builders -------------------------------------------------------------

    private fun le32(value: Int) = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte(),
    )

    private fun be32(value: Int) = byteArrayOf(
        ((value shr 24) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte(),
    )

    private fun syncSafe(value: Int) = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    /** vendor string, count, then each `KEY=VALUE`, all little-endian. */
    private fun vorbisComments(vararg entries: String): ByteArray {
        val out = ByteArrayOutputStream()
        val vendor = "test".toByteArray()
        out.write(le32(vendor.size)); out.write(vendor)
        out.write(le32(entries.size))
        entries.forEach {
            val bytes = it.toByteArray(Charsets.UTF_8)
            out.write(le32(bytes.size)); out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun flac(vararg entries: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray())
        // A STREAMINFO block first, as every real FLAC has, so the walk has to
        // skip something before reaching the comments.
        val streamInfo = ByteArray(34)
        out.write(0x00); out.write(be32(streamInfo.size).copyOfRange(1, 4)); out.write(streamInfo)
        val comments = vorbisComments(*entries)
        // Last-block flag set, type 4.
        out.write(0x84); out.write(be32(comments.size).copyOfRange(1, 4)); out.write(comments)
        return out.toByteArray()
    }

    private fun oggPage(payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("OggS".toByteArray())
        out.write(ByteArray(22)) // version, type, granule, serial, seq, crc
        val segments = mutableListOf<Int>()
        var left = payload.size
        while (left >= 255) { segments.add(255); left -= 255 }
        segments.add(left)
        out.write(segments.size)
        segments.forEach { out.write(it) }
        out.write(payload)
        return out.toByteArray()
    }

    private fun opus(vararg entries: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(oggPage("OpusHead".toByteArray() + ByteArray(11)))
        out.write(oggPage("OpusTags".toByteArray() + vorbisComments(*entries)))
        return out.toByteArray()
    }

    private fun oggVorbis(vararg entries: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(oggPage(byteArrayOf(1) + "vorbis".toByteArray() + ByteArray(23)))
        out.write(oggPage(byteArrayOf(3) + "vorbis".toByteArray() + vorbisComments(*entries)))
        return out.toByteArray()
    }

    /** An ID3v2.4 tag holding TXXX frames, then a byte of audio. */
    private fun mp3(vararg entries: Pair<String, String>, major: Int = 4): ByteArray {
        val frames = ByteArrayOutputStream()
        entries.forEach { (key, value) ->
            val body = byteArrayOf(3) + // UTF-8
                key.toByteArray(Charsets.UTF_8) + byteArrayOf(0) +
                value.toByteArray(Charsets.UTF_8)
            frames.write("TXXX".toByteArray())
            frames.write(if (major >= 4) syncSafe(body.size) else be32(body.size))
            frames.write(byteArrayOf(0, 0))
            frames.write(body)
        }
        val tag = frames.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("ID3".toByteArray())
        out.write(byteArrayOf(major.toByte(), 0, 0))
        out.write(syncSafe(tag.size))
        out.write(tag)
        out.write(0xFF) // where the audio would start
        return out.toByteArray()
    }

    private fun atom(type: String, body: ByteArray): ByteArray =
        be32(body.size + 8) + type.toByteArray(Charsets.US_ASCII) + body

    private fun mp4(name: String, value: String): ByteArray {
        val mean = atom("mean", byteArrayOf(0, 0, 0, 0) + "com.apple.iTunes".toByteArray())
        val nameAtom = atom("name", byteArrayOf(0, 0, 0, 0) + name.toByteArray())
        val data = atom("data", byteArrayOf(0, 0, 0, 1) + byteArrayOf(0, 0, 0, 0) + value.toByteArray())
        val freeform = atom("----", mean + nameAtom + data)
        val ilst = atom("ilst", freeform)
        // `meta` is a full atom: version and flags precede its children.
        val meta = atom("meta", byteArrayOf(0, 0, 0, 0) + ilst)
        val udta = atom("udta", meta)
        // An `ftyp` first, and `moov` after the media data, as a real file has.
        return atom("ftyp", "M4A ".toByteArray()) + atom("mdat", ByteArray(64)) + atom("moov", udta)
    }

    private fun write(name: String, bytes: ByteArray): File {
        val file = File.createTempFile("rgtest", "-$name")
        file.deleteOnExit()
        file.writeBytes(bytes)
        return file
    }

    // --- per container --------------------------------------------------------

    @Test
    fun flacTrackGain() {
        val file = write("a.flac", flac("REPLAYGAIN_TRACK_GAIN=-7.15 dB", "TITLE=Something"))
        assertEquals(-7.15f, CustomTags.gainDb(file)!!, 0.001f)
    }

    @Test
    fun opusR128ConvertsToReplayGainReference() {
        // -1536 in Q7.8 is -6 dB against -23 LUFS, so -1 dB against -18.
        val file = write("a.opus", opus("R128_TRACK_GAIN=-1536"))
        assertEquals(-1f, CustomTags.gainDb(file)!!, 0.001f)
    }

    @Test
    fun opusPrefersReplayGainOverR128WhenBothPresent() {
        val file = write("a.opus", opus("R128_TRACK_GAIN=-1536", "REPLAYGAIN_TRACK_GAIN=-4.2 dB"))
        assertEquals(-4.2f, CustomTags.gainDb(file)!!, 0.001f)
    }

    @Test
    fun oggVorbisTrackGain() {
        val file = write("a.ogg", oggVorbis("REPLAYGAIN_TRACK_GAIN=-9.00 dB"))
        assertEquals(-9f, CustomTags.gainDb(file)!!, 0.001f)
    }

    @Test
    fun mp3Id3v24TrackGain() {
        val file = write("a.mp3", mp3("REPLAYGAIN_TRACK_GAIN" to "-5.42 dB"))
        assertEquals(-5.42f, CustomTags.gainDb(file)!!, 0.001f)
    }

    @Test
    fun mp3Id3v23UsesPlainFrameSizes() {
        val file = write("a.mp3", mp3("REPLAYGAIN_TRACK_GAIN" to "-3.00 dB", major = 3))
        assertEquals(-3f, CustomTags.gainDb(file)!!, 0.001f)
    }

    @Test
    fun mp4FreeformTrackGain() {
        val file = write("a.m4a", mp4("replaygain_track_gain", "-8.30 dB"))
        assertEquals(-8.3f, CustomTags.gainDb(file)!!, 0.001f)
    }

    // --- selection and refusal ------------------------------------------------

    @Test
    fun albumGainIsTheFallbackAndTrackGainWins() {
        val albumOnly = write("b.flac", flac("REPLAYGAIN_ALBUM_GAIN=-6.00 dB"))
        assertEquals(-6f, CustomTags.gainDb(albumOnly)!!, 0.001f)

        val both = write("c.flac", flac("REPLAYGAIN_ALBUM_GAIN=-6.00 dB", "REPLAYGAIN_TRACK_GAIN=-2.50 dB"))
        assertEquals(-2.5f, CustomTags.gainDb(both)!!, 0.001f)
    }

    @Test
    fun valueFormsAndCaseAreAccepted() {
        assertEquals(-7f, CustomTags.gainDb(write("d.flac", flac("REPLAYGAIN_TRACK_GAIN=-7dB")))!!, 0.001f)
        assertEquals(-7f, CustomTags.gainDb(write("e.flac", flac("REPLAYGAIN_TRACK_GAIN=-7")))!!, 0.001f)
        assertEquals(3.5f, CustomTags.gainDb(write("f.flac", flac("REPLAYGAIN_TRACK_GAIN=+3.50 dB")))!!, 0.001f)
        // Keys are matched case-insensitively; some taggers write them lower.
        assertEquals(-1f, CustomTags.gainDb(write("g.flac", flac("replaygain_track_gain=-1.0 dB")))!!, 0.001f)
    }

    @Test
    fun untaggedAndUnreadableFilesYieldNothing() {
        assertNull(CustomTags.gainDb(write("h.flac", flac("TITLE=No gain here"))))
        assertNull(CustomTags.gainDb(write("i.mp3", mp3("MUSICBRAINZ_TRACKID" to "abc"))))
        assertNull(CustomTags.gainDb(write("j.flac", byteArrayOf(1, 2, 3))))
        assertNull(CustomTags.gainDb(write("k.flac", ByteArray(0))))
        assertNull(CustomTags.gainDb(File("/nonexistent/nothing.flac")))
    }

    @Test
    fun nonsenseValuesAreRefusedRatherThanApplied() {
        assertNull(CustomTags.gainDb(write("l.flac", flac("REPLAYGAIN_TRACK_GAIN=not a number"))))
        // Outside any real measurement: evidence of a misparse, not a volume.
        assertNull(CustomTags.gainDb(write("m.flac", flac("REPLAYGAIN_TRACK_GAIN=-400 dB"))))
        assertNull(CustomTags.gainDb(write("n.flac", flac("REPLAYGAIN_TRACK_GAIN=999 dB"))))
    }

    @Test
    fun theContentDecidesWhenTheExtensionIsWrongOrMissing() {
        // A FLAC named .bin still reads, because the magic bytes are checked.
        val file = write("o.bin", flac("REPLAYGAIN_TRACK_GAIN=-2.00 dB"))
        assertEquals(-2f, CustomTags.gainDb(file)!!, 0.001f)
    }

    @Test
    fun aTruncatedFileStopsInsteadOfThrowing() {
        val whole = flac("REPLAYGAIN_TRACK_GAIN=-7.15 dB")
        for (cut in listOf(4, 8, 20, whole.size / 2, whole.size - 3)) {
            val file = write("p$cut.flac", whole.copyOfRange(0, cut))
            // Any answer is acceptable; throwing or hanging is not.
            assertTrue(CustomTags.gainDb(file) == null || CustomTags.gainDb(file)!!.isFinite())
        }
    }

    @Test
    fun `release types come from each container's own tag`() {
        assertEquals(ReleaseType.LIVE, CustomTags.releaseType(CustomTags.read(write("r1.flac", flac("RELEASETYPE=album; live"))), compilation = false))
        assertEquals(ReleaseType.EP, CustomTags.releaseType(CustomTags.read(write("r2.mp3", mp3("MusicBrainz Album Type" to "ep"))), compilation = false))
        assertEquals(ReleaseType.SOUNDTRACK, CustomTags.releaseType(CustomTags.read(write("r3.m4a", mp4("MusicBrainz Album Type", "album/soundtrack"))), compilation = false))
        assertEquals(ReleaseType.SINGLE, CustomTags.releaseType(CustomTags.read(write("r4.ogg", oggVorbis("RELEASETYPE=single"))), compilation = false))
    }

    @Test
    fun `a file with no release type is an album, unless flagged a compilation`() {
        val plain = CustomTags.read(write("r5.flac", flac("TITLE=Nothing about it")))
        assertEquals(ReleaseType.ALBUM, CustomTags.releaseType(plain, compilation = false))
        assertEquals(ReleaseType.COMPILATION, CustomTags.releaseType(plain, compilation = true))
        assertEquals(ReleaseType.COMPILATION, CustomTags.releaseType(CustomTags.read(write("r6.flac", flac("COMPILATION=1"))), compilation = false))
    }

    @Test
    fun `the year is the original release's, then the date's`() {
        val reissue = CustomTags.read(write("y1.flac", flac("DATE=2016-09-23", "ORIGINALDATE=1970-10-10")))
        assertEquals(1970, CustomTags.year(reissue))
        assertEquals(1975, CustomTags.year(CustomTags.read(write("y2.flac", flac("DATE=1975-01-01")))))
        assertEquals(1969, CustomTags.year(CustomTags.read(write("y3.mp3", mp3("originalyear" to "1969")))))
        assertNull(CustomTags.year(CustomTags.read(write("y4.flac", flac("DATE=unknown")))))
    }

    @Test
    fun `lyrics come from the lyrics tag`() {
        val tags = CustomTags.read(write("l1.flac", flac("LYRICS=[00:05.58] And disciplinary\n[00:08.10] Yes")))
        assertEquals("[00:05.58] And disciplinary\n[00:08.10] Yes", CustomTags.lyrics(tags))
        assertEquals("Plain words", CustomTags.lyrics(CustomTags.read(write("l2.ogg", oggVorbis("UNSYNCEDLYRICS=Plain words")))))
        assertNull(CustomTags.lyrics(CustomTags.read(write("l3.flac", flac("TITLE=Instrumental")))))
    }

    // --- ID3 text frames ------------------------------------------------------

    /** One ID3v2 frame: [body] is the encoding byte and the text. */
    private class Frame(val id: String, val body: ByteArray, val formatFlags: Int = 0)

    private fun frame(id: String, encoding: Int, bytes: ByteArray) = Frame(id, byteArrayOf(encoding.toByte()) + bytes)

    /** UTF-16 with a little-endian BOM. */
    private fun utf16(text: String) = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)

    private fun id3(vararg frames: Frame, major: Int = 4, tagFlags: Int = 0): ByteArray {
        val out = ByteArrayOutputStream()
        frames.forEach {
            out.write(it.id.toByteArray())
            out.write(if (major >= 4) syncSafe(it.body.size) else be32(it.body.size))
            out.write(byteArrayOf(0, it.formatFlags.toByte()))
            out.write(it.body)
        }
        val tag = out.toByteArray()
        return "ID3".toByteArray() + byteArrayOf(major.toByte(), 0, tagFlags.toByte()) + syncSafe(tag.size) + tag + byteArrayOf(0xFF.toByte())
    }

    private fun id3Text(bytes: ByteArray, frameId: String) = CustomTags.id3Text(CustomTags.read(write("t.mp3", bytes)), frameId)

    @Test
    fun `text frames are read in the encoding each declares`() {
        val tags = CustomTags.read(
            write(
                "t1.mp3",
                id3(
                    frame("TIT2", 1, utf16("Şehnaz Longa")),
                    frame("TALB", 1, utf16("Café İstanbul: Sirtolar ve Longalar")),
                    frame("TPE1", 1, utf16("Göksel Baktagir")),
                    major = 3,
                ),
            ),
        )
        assertEquals("Şehnaz Longa", CustomTags.id3Text(tags, "TIT2"))
        assertEquals("Café İstanbul: Sirtolar ve Longalar", CustomTags.id3Text(tags, "TALB"))
        assertEquals("Göksel Baktagir", CustomTags.id3Text(tags, "TPE1"))
        assertEquals("Βασίλης Τσιτσάνης", id3Text(id3(frame("TPE1", 3, "Βασίλης Τσιτσάνης".toByteArray())), "TPE1"))
        assertEquals("Μερακλίδικος", id3Text(id3(frame("TIT2", 2, "Μερακλίδικος".toByteArray(Charsets.UTF_16BE))), "TIT2"))
    }

    @Test
    fun `Latin-1 text frames are Latin-1 unless their bytes are UTF-8`() {
        assertEquals("Kaïmaklis", id3Text(id3(frame("TPE2", 0, "Kaïmaklis".toByteArray(Charsets.ISO_8859_1))), "TPE2"))
        assertEquals("Küssen Verboten", id3Text(id3(frame("TIT2", 0, "Küssen Verboten".toByteArray())), "TIT2"))
    }

    @Test
    fun `a text frame gives its first value`() {
        assertEquals("Aynur", id3Text(id3(frame("TPE1", 3, "Aynur\u0000Kalan".toByteArray())), "TPE1"))
        assertEquals("Aynur", id3Text(id3(frame("TPE1", 1, utf16("Aynur") + byteArrayOf(0, 0) + utf16("Kalan"))), "TPE1"))
    }

    @Test
    fun `text the parser can't read plainly is left to the platform`() {
        val title = frame("TIT2", 3, "Title".toByteArray())
        assertEquals("Title", id3Text(id3(title), "TIT2"))
        // Unsynchronised tag, a compressed frame, an empty frame, an unknown encoding.
        assertNull(id3Text(id3(title, tagFlags = 0x80), "TIT2"))
        assertNull(id3Text(id3(Frame("TIT2", title.body, formatFlags = 0x08)), "TIT2"))
        assertNull(id3Text(id3(frame("TIT2", 1, utf16(""))), "TIT2"))
        assertNull(id3Text(id3(frame("TIT2", 7, "Title".toByteArray())), "TIT2"))
        // TCON is not decoded.
        assertNull(id3Text(id3(frame("TCON", 3, "(17)".toByteArray())), "TCON"))
    }

    @Test
    fun `text frames sit beside TXXX frames without displacing them`() {
        val tags = CustomTags.read(
            write("t2.mp3", id3(frame("TIT2", 3, "Uşşak Sirto".toByteArray()), frame("TXXX", 3, "replaygain_track_gain\u00000.38 dB".toByteArray()))),
        )
        assertEquals("Uşşak Sirto", CustomTags.id3Text(tags, "TIT2"))
        assertEquals(0.38f, CustomTags.gainDb(tags)!!, 0.001f)
    }

    // --- text in every container -----------------------------------------------

    /** An MP4 whose `ilst` holds standard text atoms (name to data type and value), then [extra] items. */
    private fun mp4Text(vararg atoms: Pair<String, Pair<Int, String>>, extra: ByteArray = ByteArray(0)): ByteArray {
        val items = atoms.fold(ByteArray(0)) { all, (name, typed) ->
            val (type, value) = typed
            val data = atom("data", be32(type) + byteArrayOf(0, 0, 0, 0) + value.toByteArray())
            all + be32(data.size + 8) + name.toByteArray(Charsets.ISO_8859_1) + data
        }
        val meta = atom("meta", byteArrayOf(0, 0, 0, 0) + atom("ilst", items + extra))
        return atom("ftyp", "M4A ".toByteArray()) + atom("moov", atom("udta", meta))
    }

    private fun text(name: String, bytes: ByteArray, tag: CustomTags.TextTag) =
        CustomTags.text(CustomTags.read(write(name, bytes)), tag)

    @Test
    fun `Vorbis comments give the standard text`() {
        val tags = CustomTags.read(
            write("v.flac", flac("TITLE=Du mußt ein Schwein sein", "ALBUM=Küssen Verboten", "ARTIST=Die Prinzen", "ALBUMARTIST=Die Prinzen", "COMPOSER=Tobias Künzel")),
        )
        assertEquals("Du mußt ein Schwein sein", CustomTags.text(tags, CustomTags.TextTag.TITLE))
        assertEquals("Küssen Verboten", CustomTags.text(tags, CustomTags.TextTag.ALBUM))
        assertEquals("Die Prinzen", CustomTags.text(tags, CustomTags.TextTag.ARTIST))
        assertEquals("Die Prinzen", CustomTags.text(tags, CustomTags.TextTag.ALBUM_ARTIST))
        assertEquals("Tobias Künzel", CustomTags.text(tags, CustomTags.TextTag.COMPOSER))
        assertEquals("Jóga", text("v.opus", opus("TITLE=Jóga"), CustomTags.TextTag.TITLE))
        assertEquals("Björk", text("v.ogg", oggVorbis("ALBUM ARTIST=Björk"), CustomTags.TextTag.ALBUM_ARTIST))
        assertNull(text("v2.flac", flac("GENRE=Pop"), CustomTags.TextTag.TITLE))
    }

    @Test
    fun `MP4 text atoms give the standard text`() {
        val tags = CustomTags.read(
            write(
                "t.m4a",
                mp4Text(
                    "\u00A9nam" to (1 to "Du mußt ein Schwein sein"),
                    "\u00A9alb" to (1 to "Küssen Verboten"),
                    "\u00A9ART" to (1 to "Die Prinzen"),
                    "aART" to (1 to "Die Prinzen"),
                    "\u00A9wrt" to (1 to "Tobias Künzel"),
                ),
            ),
        )
        assertEquals("Du mußt ein Schwein sein", CustomTags.text(tags, CustomTags.TextTag.TITLE))
        assertEquals("Küssen Verboten", CustomTags.text(tags, CustomTags.TextTag.ALBUM))
        assertEquals("Die Prinzen", CustomTags.text(tags, CustomTags.TextTag.ARTIST))
        assertEquals("Die Prinzen", CustomTags.text(tags, CustomTags.TextTag.ALBUM_ARTIST))
        assertEquals("Tobias Künzel", CustomTags.text(tags, CustomTags.TextTag.COMPOSER))
        // Data that isn't typed as UTF-8 text is left to the platform.
        assertNull(text("t2.m4a", mp4Text("\u00A9nam" to (21 to "1")), CustomTags.TextTag.TITLE))
    }

    @Test
    fun `MP4 text atoms sit beside freeform ones`() {
        val freeform = atom(
            "----",
            atom("mean", byteArrayOf(0, 0, 0, 0) + "com.apple.iTunes".toByteArray()) +
                atom("name", byteArrayOf(0, 0, 0, 0) + "replaygain_track_gain".toByteArray()) +
                atom("data", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + "-3.00 dB".toByteArray()),
        )
        val tags = CustomTags.read(write("t3.m4a", mp4Text("\u00A9nam" to (1 to "Süße Träume"), extra = freeform)))
        assertEquals(-3f, CustomTags.gainDb(tags)!!, 0.001f)
        assertEquals("Süße Träume", CustomTags.text(tags, CustomTags.TextTag.TITLE))
    }

    @Test
    fun `an MP3 gives its text frames as the standard text`() {
        val bytes = id3(frame("TIT2", 0, "Jóga".toByteArray(Charsets.ISO_8859_1)), frame("TPE2", 3, "Björk".toByteArray()))
        assertEquals("Jóga", text("t5.mp3", bytes, CustomTags.TextTag.TITLE))
        assertEquals("Björk", text("t6.mp3", bytes, CustomTags.TextTag.ALBUM_ARTIST))
    }
}
