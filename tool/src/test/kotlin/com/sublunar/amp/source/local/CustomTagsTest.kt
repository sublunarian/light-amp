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
        val file = write("v.flac", flac("TITLE=Du mußt ein Schwein sein", "ALBUM=Küssen Verboten", "ARTIST=Die Prinzen", "ALBUMARTIST=Die Prinzen", "COMPOSER=Tobias Künzel"))
        val tags = CustomTags.read(file)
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
    fun `a repeated Vorbis comment gives its first value`() {
        val tags = CustomTags.read(write("r.flac", flac(
            "TITLE=So Far Away", "ARTIST=Martin Garrix", "ARTIST=David Guetta", "ARTIST=Jamie Scott", "ARTIST=Romy Dya",
            "ALBUMARTIST=Martin Garrix",
        )))
        assertEquals("Martin Garrix", CustomTags.text(tags, CustomTags.TextTag.ARTIST))
        assertEquals("Martin Garrix", CustomTags.text(tags, CustomTags.TextTag.ALBUM_ARTIST))
    }

    @Test
    fun `MP4 text atoms give the standard text`() {
        val m4a = mp4Text(
            "\u00A9nam" to (1 to "Du mußt ein Schwein sein"),
            "\u00A9alb" to (1 to "Küssen Verboten"),
            "\u00A9ART" to (1 to "Die Prinzen"),
            "aART" to (1 to "Die Prinzen"),
            "\u00A9wrt" to (1 to "Tobias Künzel"),
        )
        val tags = CustomTags.read(write("t.m4a", m4a))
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
        val bytes = taggedMp3(textFrame("TIT2", 0, "Jóga".toByteArray(Charsets.ISO_8859_1)), textFrame("TPE2", 3, "Björk".toByteArray()))
        assertEquals("Jóga", text("t5.mp3", bytes, CustomTags.TextTag.TITLE))
        assertEquals("Björk", text("t6.mp3", bytes, CustomTags.TextTag.ALBUM_ARTIST))
    }

    // --- ID3 text frames ------------------------------------------------------

    /** A frame for [taggedMp3]: its id, its contents, and the second of its two flag bytes. */
    private class Id3Frame(val id: String, val contents: ByteArray, val storageFlags: Int = 0)

    /** A standard text frame: the [encoding] byte, then [text] already in that encoding. */
    private fun textFrame(id: String, encoding: Int, text: ByteArray) = Id3Frame(id, byteArrayOf(encoding.toByte()) + text)

    /** An ID3v2.[major] tag of [frames] with header flags [tagFlags], then a byte of audio. */
    private fun taggedMp3(vararg frames: Id3Frame, major: Int = 4, tagFlags: Int = 0): ByteArray {
        val body = frames.fold(ByteArray(0)) { all, frame ->
            val size = if (major >= 4) syncSafe(frame.contents.size) else be32(frame.contents.size)
            all + frame.id.toByteArray(Charsets.US_ASCII) + size + byteArrayOf(0, frame.storageFlags.toByte()) + frame.contents
        }
        val header = "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(major.toByte(), 0, tagFlags.toByte()) + syncSafe(body.size)
        return header + body + byteArrayOf(0x55)
    }

    /** Big-endian UTF-16 behind its byte-order mark, as Java writes it. */
    private fun bomBigEndian(text: String) = text.toByteArray(Charsets.UTF_16)

    /** Little-endian UTF-16 behind its byte-order mark, as most taggers write it. */
    private fun bomLittleEndian(text: String) = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)

    private fun mp3Text(tag: CustomTags.TextTag, vararg frames: Id3Frame, major: Int = 4, tagFlags: Int = 0) =
        text("m.mp3", taggedMp3(*frames, major = major, tagFlags = tagFlags), tag)

    @Test
    fun `each text frame is decoded as its own encoding byte says`() {
        val v23 = taggedMp3(
            textFrame("TIT2", 1, bomBigEndian("Hoppípolla")),
            textFrame("TPE1", 1, bomLittleEndian("Antonín Dvořák")),
            textFrame("TPE2", 0, "Mötley Crüe".toByteArray(Charsets.ISO_8859_1)),
            major = 3,
        )
        val v24 = taggedMp3(
            textFrame("TALB", 3, "Песни о любви".toByteArray()),
            textFrame("TCOM", 2, "坂本龍一".toByteArray(Charsets.UTF_16BE)),
        )
        assertEquals("Hoppípolla", text("e1.mp3", v23, CustomTags.TextTag.TITLE))
        assertEquals("Antonín Dvořák", text("e1.mp3", v23, CustomTags.TextTag.ARTIST))
        assertEquals("Mötley Crüe", text("e1.mp3", v23, CustomTags.TextTag.ALBUM_ARTIST))
        assertEquals("Песни о любви", text("e2.mp3", v24, CustomTags.TextTag.ALBUM))
        assertEquals("坂本龍一", text("e2.mp3", v24, CustomTags.TextTag.COMPOSER))
    }

    @Test
    fun `UTF-8 written under the ISO-8859-1 mark reads as UTF-8`() {
        assertEquals("Łódź Blues", mp3Text(CustomTags.TextTag.ALBUM, textFrame("TALB", 0, "Łódź Blues".toByteArray())))
    }

    @Test
    fun `only a frame's first value is taken`() {
        assertEquals("Kraftwerk", mp3Text(CustomTags.TextTag.ARTIST, textFrame("TPE1", 3, "Kraftwerk\u0000Neu!".toByteArray())))
        val twoInUtf16 = bomLittleEndian("Can") + byteArrayOf(0, 0) + bomLittleEndian("Faust")
        assertEquals("Can", mp3Text(CustomTags.TextTag.ARTIST, textFrame("TPE1", 1, twoInUtf16), major = 3))
    }

    @Test
    fun `text that can't be read plainly is left to the platform`() {
        val title = textFrame("TIT2", 3, "Rumours".toByteArray())
        val stored = { flags: Int -> Id3Frame("TIT2", title.contents, storageFlags = flags) }
        assertEquals("Rumours", mp3Text(CustomTags.TextTag.TITLE, title))
        assertNull(mp3Text(CustomTags.TextTag.TITLE, title, tagFlags = 0x80)) // the whole tag unsynchronised
        assertNull(mp3Text(CustomTags.TextTag.TITLE, stored(0x08))) // compressed
        assertNull(mp3Text(CustomTags.TextTag.TITLE, stored(0x04))) // encrypted
        assertNull(mp3Text(CustomTags.TextTag.TITLE, textFrame("TIT2", 9, "Rumours".toByteArray()))) // no such encoding
        assertNull(mp3Text(CustomTags.TextTag.TITLE, textFrame("TIT2", 3, byteArrayOf(0xC3.toByte(), 0x28)))) // broken UTF-8
        assertNull(mp3Text(CustomTags.TextTag.TITLE, textFrame("TIT2", 3, "   ".toByteArray())))
        assertNull(mp3Text(CustomTags.TextTag.TITLE, textFrame("TIT2", 1, bomBigEndian(""))))
        assertNull(mp3Text(CustomTags.TextTag.TITLE, textFrame("TCON", 3, "Rock".toByteArray())))
    }

    @Test
    fun `text frames and TXXX frames are both kept`() {
        val gain = Id3Frame("TXXX", byteArrayOf(3) + "REPLAYGAIN_TRACK_GAIN".toByteArray() + byteArrayOf(0) + "-6.20 dB".toByteArray())
        val tags = CustomTags.read(write("k.mp3", taggedMp3(textFrame("TIT2", 3, "Teardrop".toByteArray()), gain)))
        assertEquals("Teardrop", CustomTags.text(tags, CustomTags.TextTag.TITLE))
        assertEquals(-6.2f, CustomTags.gainDb(tags)!!, 0.001f)
    }

    /** An ID3v2.2 tag: three-letter frames with three-byte sizes and no flags, as older iTunes wrote. */
    private fun v22Mp3(vararg frames: Pair<String, ByteArray>, tagFlags: Int = 0): ByteArray {
        val body = frames.fold(ByteArray(0)) { all, (id, contents) ->
            val size = contents.size
            all + id.toByteArray(Charsets.US_ASCII) + byteArrayOf((size shr 16).toByte(), (size shr 8).toByte(), size.toByte()) + contents
        }
        val header = "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(2, 0, tagFlags.toByte()) + syncSafe(body.size)
        return header + body + ByteArray(64) + byteArrayOf(0x55)
    }

    private fun v22Text(encoding: Int, text: ByteArray) = byteArrayOf(encoding.toByte()) + text

    @Test
    fun `an ID3v2_2 tag gives its text, a curly apostrophe and all`() {
        // As the reported file has it: the title in UTF-16, the rest in ISO-8859-1.
        val tags = CustomTags.read(
            write(
                "v22.mp3",
                v22Mp3(
                    "PIC" to ByteArray(300) { 7 },
                    "TP1" to v22Text(0, "The Velvet Underground & Nico\u0000".toByteArray(Charsets.ISO_8859_1)),
                    "TAL" to v22Text(0, "Café Tacvba\u0000".toByteArray(Charsets.ISO_8859_1)),
                    "TYE" to v22Text(0, "1967\u0000".toByteArray()),
                    "TT2" to v22Text(1, bomLittleEndian("I\u2019m Waiting for the Man") + byteArrayOf(0, 0)),
                    "TP2" to v22Text(0, "Björk".toByteArray(Charsets.ISO_8859_1)),
                    "TCM" to v22Text(3, "Lou Reed".toByteArray()),
                    "TRK" to v22Text(0, "2/11\u0000".toByteArray()),
                    "TPA" to v22Text(0, "1/1".toByteArray()),
                    "TCO" to v22Text(0, "(17)Rock\u0000".toByteArray()),
                ),
            ),
        )
        assertEquals("I\u2019m Waiting for the Man", CustomTags.text(tags, CustomTags.TextTag.TITLE))
        assertEquals("The Velvet Underground & Nico", CustomTags.text(tags, CustomTags.TextTag.ARTIST))
        assertEquals("Café Tacvba", CustomTags.text(tags, CustomTags.TextTag.ALBUM))
        assertEquals("Björk", CustomTags.text(tags, CustomTags.TextTag.ALBUM_ARTIST))
        assertEquals("Lou Reed", CustomTags.text(tags, CustomTags.TextTag.COMPOSER))
        assertEquals("2/11", CustomTags.plain(tags, CustomTags.PlainTag.TRACK))
        assertEquals("1/1", CustomTags.plain(tags, CustomTags.PlainTag.DISC))
        assertEquals("Rock", CustomTags.plain(tags, CustomTags.PlainTag.GENRE))
        assertEquals(1967, CustomTags.year(tags))
    }

    @Test
    fun `an ID3v2_2 tag that can't be read plainly is left to the platform`() {
        val title = "TT2" to v22Text(3, "Rumours".toByteArray())
        assertEquals("Rumours", text("p.mp3", v22Mp3(title), CustomTags.TextTag.TITLE))
        assertNull(text("u.mp3", v22Mp3(title, tagFlags = 0x80), CustomTags.TextTag.TITLE)) // unsynchronised
        assertNull(text("c.mp3", v22Mp3(title, tagFlags = 0x40), CustomTags.TextTag.TITLE)) // compressed
    }

    @Test
    fun `an ID3v2_2 TXX frame is kept like TXXX`() {
        val gain = "TXX" to (byteArrayOf(0) + "REPLAYGAIN_TRACK_GAIN".toByteArray() + byteArrayOf(0) + "-3.10 dB".toByteArray())
        assertEquals(-3.1f, CustomTags.gainDb(CustomTags.read(write("g.mp3", v22Mp3(gain))))!!, 0.001f)
    }

    // --- WAV (#48) ------------------------------------------------------------

    /** A RIFF chunk: id, little-endian size, body, and a pad byte when the size is odd. */
    private fun chunk(id: String, body: ByteArray): ByteArray =
        id.toByteArray(Charsets.US_ASCII) + le32(body.size) + body + (if (body.size % 2 == 1) byteArrayOf(0) else ByteArray(0))

    /** A `LIST` chunk of INFO fields, each a terminated string as taggers write it. */
    private fun info(vararg fields: Pair<String, String>): ByteArray =
        chunk("LIST", "INFO".toByteArray(Charsets.US_ASCII) + fields.fold(ByteArray(0)) { all, (id, value) ->
            all + chunk(id, value.toByteArray() + 0)
        })

    /** A WAV: format and audio first, then whatever tag [chunks] follow, as Mp3tag lays it out. */
    private fun wav(vararg chunks: ByteArray): ByteArray {
        val body = "WAVE".toByteArray(Charsets.US_ASCII) +
            chunk("fmt ", ByteArray(16)) + chunk("data", ByteArray(101)) + chunks.fold(ByteArray(0)) { all, c -> all + c }
        return "RIFF".toByteArray(Charsets.US_ASCII) + le32(body.size) + body
    }

    @Test
    fun `a WAV gives its RIFF INFO tags`() {
        val tags = CustomTags.read(write("i.wav", wav(info(
            "INAM" to "Jóga", "IART" to "Björk", "IPRD" to "Homogenic", "ITRK" to "3", "ICRD" to "1997", "IGNR" to "Electronic",
        ))))
        assertEquals("Jóga", CustomTags.text(tags, CustomTags.TextTag.TITLE))
        assertEquals("Björk", CustomTags.text(tags, CustomTags.TextTag.ARTIST))
        assertEquals("Homogenic", CustomTags.text(tags, CustomTags.TextTag.ALBUM))
        assertEquals("3", CustomTags.plain(tags, CustomTags.PlainTag.TRACK))
        assertEquals("Electronic", CustomTags.plain(tags, CustomTags.PlainTag.GENRE))
        assertEquals(1997, CustomTags.year(tags))
    }

    @Test
    fun `a WAV gives its ID3 chunk, which wins over INFO`() {
        val id3 = taggedMp3(
            textFrame("TIT2", 3, "Bachelorette".toByteArray()),
            textFrame("TPE1", 1, bomLittleEndian("Björk")),
            textFrame("TALB", 0, "Homogenic".toByteArray(Charsets.ISO_8859_1)),
            textFrame("TRCK", 0, "9/10".toByteArray()),
            textFrame("TPOS", 0, "1/1".toByteArray()),
            textFrame("TCON", 0, "(52)Electronic".toByteArray()),
            textFrame("TYER", 0, "1997".toByteArray()),
            major = 3,
        )
        val tags = CustomTags.read(write("d.wav", wav(info("INAM" to "Track 09", "IART" to "Unknown"), chunk("id3 ", id3))))
        assertEquals("Bachelorette", CustomTags.text(tags, CustomTags.TextTag.TITLE))
        assertEquals("Björk", CustomTags.text(tags, CustomTags.TextTag.ARTIST))
        assertEquals("Homogenic", CustomTags.text(tags, CustomTags.TextTag.ALBUM))
        assertEquals("9/10", CustomTags.plain(tags, CustomTags.PlainTag.TRACK))
        assertEquals("1/1", CustomTags.plain(tags, CustomTags.PlainTag.DISC))
        assertEquals("Electronic", CustomTags.plain(tags, CustomTags.PlainTag.GENRE))
        assertEquals(1997, CustomTags.year(tags))
    }

    @Test
    fun `a WAV's tags are found past odd-sized chunks and in either chunk order`() {
        val id3 = taggedMp3(textFrame("TIT2", 3, "Hunter".toByteArray()))
        val tags = CustomTags.read(write("o.wav", wav(chunk("junk", ByteArray(7)), chunk("ID3 ", id3), info("IPRD" to "Homogenic"))))
        assertEquals("Hunter", CustomTags.text(tags, CustomTags.TextTag.TITLE))
        assertEquals("Homogenic", CustomTags.text(tags, CustomTags.TextTag.ALBUM))
    }

    @Test
    fun `a WAV without tags, or a misnamed one, reads plainly`() {
        assertTrue(CustomTags.read(write("n.wav", wav())).isEmpty())
        val misnamed = CustomTags.read(write("m.bin", wav(info("INAM" to "Hunter"))))
        assertEquals("Hunter", CustomTags.text(misnamed, CustomTags.TextTag.TITLE))
    }

    @Test
    fun `a bare ID3v1 genre number is no genre`() {
        val tags = CustomTags.read(write("g.wav", wav(chunk("id3 ", taggedMp3(textFrame("TCON", 0, "17".toByteArray()))))))
        assertNull(CustomTags.plain(tags, CustomTags.PlainTag.GENRE))
    }
}
