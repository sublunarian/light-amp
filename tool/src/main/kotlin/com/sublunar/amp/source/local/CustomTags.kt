package com.sublunar.amp.source.local

import com.sublunar.amp.data.ReleaseType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

/**
 * A file's custom tags, read straight out of the file: ReplayGain, and the
 * MusicBrainz release type.
 *
 * [MediaMetadataRetriever][android.media.MediaMetadataRetriever] — what
 * [LocalLibrary] reads everything else with — only answers a fixed list of
 * keys, and ReplayGain is not one of them. It is always a *custom* tag: a
 * `REPLAYGAIN_TRACK_GAIN` Vorbis comment in FLAC/Ogg/Opus, a `TXXX` frame in
 * MP3, an iTunes `----` atom in MP4. So the tag has to be read here, which is
 * cheap enough to do in the same pass that reads everything else: each parser
 * walks only the metadata at the front of the file (MP4 excepted, where `moov`
 * may sit at the end and is seeked to properly).
 *
 * The gain lands on [Track.gainDb] at scan time exactly as a server's does, so
 * a local file is no different from a Navidrome track.
 */
object CustomTags {

    /**
     * Track gain in dB, or null when the file carries none.
     *
     * Album gain is the fallback, matching what the Subsonic client does with
     * the two fields a server sends: a record tagged only album-wide still
     * normalises, just against the album's reference instead of the track's.
     */
    fun gainDb(file: File): Float? = gainDb(read(file))

    /** The same, from tags already [read]. */
    fun gainDb(tags: Map<String, String>): Float? = pick(tags)

    /**
     * Every custom tag the file carries, by its name uppercased: Vorbis comments
     * in FLAC/Ogg/Opus, `TXXX` descriptions in MP3, `----` atom names in MP4.
     * The standard text of [TextTag] is in it too, whichever container it came
     * from, for [text]. Empty for a file it can't read.
     */
    fun read(file: File): Map<String, String> = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            when (file.extension.lowercase()) {
                "flac" -> readFlac(raf)
                "ogg", "oga", "opus" -> readOgg(raf)
                "mp3" -> readId3(raf)
                "m4a", "m4b", "mp4", "aac" -> readMp4(raf)
                "wav" -> readWav(raf)
                // A container this doesn't know may still be one of the above
                // wearing the wrong name; the magic bytes decide.
                else -> bySignature(raf)
            }
        }
    }.getOrDefault(emptyMap())

    /**
     * The release type as MusicBrainz Picard and its kin write it: `RELEASETYPE`
     * in Vorbis comments, "MusicBrainz Album Type" as a `TXXX` frame or an MP4
     * `----` atom. Every value counts ("album; live" names two). [compilation]
     * is the file's own compilation flag, which the platform reads.
     */
    fun releaseType(tags: Map<String, String>, compilation: Boolean): ReleaseType {
        val types = RELEASE_TYPE_KEYS.mapNotNull { tags[it] }
        return ReleaseType.of(types, compilation = isCompilation(tags, compilation))
    }

    /** The platform's reading of the compilation flag, or a `COMPILATION` Vorbis comment it missed. */
    fun isCompilation(tags: Map<String, String>, platformFlag: Boolean): Boolean =
        platformFlag || tags["COMPILATION"]?.trim() == "1"

    /**
     * The year the album first came out, from the date tags the platform
     * ignores: it only answers a Vorbis `YEAR`, where FLAC taggers write
     * `DATE`. The original release wins because `DATE` is often a reissue's.
     */
    fun year(tags: Map<String, String>): Int? =
        YEAR_KEYS.firstNotNullOfOrNull { key -> tags[key]?.trim()?.take(4)?.toIntOrNull()?.takeIf { it > 0 } }

    /**
     * The standard tags whose text the platform can garble: it guesses one
     * charset for a file's title, album, artist and composer together, and a
     * short or mixed-language set gets guessed as windows-1252 or GB18030 even
     * when every container states its encoding (#37).
     */
    enum class TextTag(val id3Frame: String, val vorbisKeys: List<String>, val mp4Atom: String) {
        TITLE("TIT2", listOf("TITLE"), "\u00A9nam"),
        ALBUM("TALB", listOf("ALBUM"), "\u00A9alb"),
        ARTIST("TPE1", listOf("ARTIST"), "\u00A9ART"),
        ALBUM_ARTIST("TPE2", listOf("ALBUMARTIST", "ALBUM ARTIST"), "aART"),
        COMPOSER("TCOM", listOf("COMPOSER"), "\u00A9wrt"),
    }

    /**
     * [tag] as the file itself states it, in whatever container: an ID3 text
     * frame, a Vorbis comment, an MP4 text atom. Null when the file has none,
     * which leaves it to the platform.
     */
    fun text(tags: Map<String, String>, tag: TextTag): String? =
        tags[TEXT_KEY + tag.name]?.trim()?.takeIf { it.isNotBlank() }

    /**
     * Tags the platform reads from every container but WAV (#48), so they're
     * asked for only when it has nothing: as raw as the file states them.
     */
    enum class PlainTag(val key: String) {
        TRACK("TRACKNUMBER"),
        DISC("DISCNUMBER"),
        GENRE("GENRE"),
    }

    fun plain(tags: Map<String, String>, tag: PlainTag): String? =
        tags[tag.key]?.trim()?.takeIf { it.isNotBlank() }

    /** Lyrics tagged into the file, timed (LRC) or plain, which the platform never reads. */
    fun lyrics(tags: Map<String, String>): String? =
        LYRICS_KEYS.firstNotNullOfOrNull { key -> tags[key]?.takeIf { it.isNotBlank() } }

    // --- picking a value out of the collected tags ---------------------------

    private fun pick(tags: Map<String, String>): Float? {
        if (tags.isEmpty()) return null
        tags[TRACK_GAIN]?.let { parseDb(it) }?.let { return it }
        tags[ALBUM_GAIN]?.let { parseDb(it) }?.let { return it }
        // Opus states gain as R128: a Q7.8 fixed-point dB relative to -23 LUFS,
        // where ReplayGain's reference is -18 — hence the 5 dB shift, without
        // which every Opus file would play 5 dB quieter than the same music in
        // any other container.
        tags[R128_TRACK_GAIN]?.trim()?.toIntOrNull()?.let { return sane(it / 256f + R128_TO_RG_DB) }
        tags[R128_ALBUM_GAIN]?.trim()?.toIntOrNull()?.let { return sane(it / 256f + R128_TO_RG_DB) }
        return null
    }

    /** Values are written "-7.15 dB", "-7.15dB" or bare; take the number. */
    private fun parseDb(raw: String): Float? {
        val text = raw.trim().dropLastWhile { it == 'b' || it == 'B' || it == 'd' || it == 'D' }.trim()
        return sane(text.toFloatOrNull() ?: return null)
    }

    /**
     * A plausible gain, or nothing.
     *
     * A misparse is not a small error here — it is a volume the user did not
     * ask for — so a value outside what any real measurement produces is
     * treated as evidence the parse went wrong rather than applied.
     */
    private fun sane(db: Float): Float? =
        db.takeIf { it.isFinite() && it >= MIN_DB && it <= MAX_DB }

    // --- Vorbis comments (FLAC, Ogg, Opus) -----------------------------------

    /**
     * A comment list: a vendor string, a count, then `KEY=VALUE` entries, all
     * with little-endian lengths.
     */
    private fun vorbisComments(data: ByteArray, start: Int): Map<String, String> {
        val out = HashMap<String, String>()
        // A tag may repeat, one entry per value: four ARTIST comments for a song
        // with four artists. The standard text takes the first, as with ID3 (#41).
        val first = HashMap<String, String>()
        var p = start
        val vendorLen = le32(data, p) ?: return out
        if (vendorLen < 0) return out
        p += 4 + vendorLen
        val count = le32(data, p) ?: return out
        p += 4
        repeat(count.coerceIn(0, MAX_COMMENTS)) {
            val len = le32(data, p) ?: return out
            p += 4
            if (len < 0 || p + len > data.size) return out
            val entry = String(data, p, len, Charsets.UTF_8)
            p += len
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).uppercase()
                val value = entry.substring(eq + 1)
                out[key] = value
                first.putIfAbsent(key, value)
            }
        }
        TextTag.entries.forEach { tag ->
            tag.vorbisKeys.firstNotNullOfOrNull { first[it] }?.let { out[TEXT_KEY + tag.name] = it }
        }
        return out
    }

    /** Walk FLAC's metadata blocks to the Vorbis comment one (type 4). */
    private fun readFlac(raf: RandomAccessFile): Map<String, String> {
        raf.seek(0)
        val magic = ByteArray(4)
        if (raf.read(magic) != 4 || String(magic, Charsets.US_ASCII) != "fLaC") return emptyMap()
        repeat(MAX_BLOCKS) {
            val header = ByteArray(4)
            if (raf.read(header) != 4) return emptyMap()
            val last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7F
            val length = be24(header, 1)
            if (length < 0 || length > MAX_BLOCK_BYTES) return emptyMap()
            if (type == FLAC_VORBIS_COMMENT) {
                val block = ByteArray(length)
                if (raf.read(block) != length) return emptyMap()
                return vorbisComments(block, 0)
            }
            raf.seek(raf.filePointer + length)
            if (last) return emptyMap()
        }
        return emptyMap()
    }

    /**
     * Ogg: reassemble the front pages, then read whichever comment header the
     * stream carries.
     *
     * Only the first pages are needed — the comment header is required to come
     * second, right after the identification header — and reassembling them
     * sidesteps the packet that spans a page boundary, which is otherwise the
     * one case a front-of-file scan gets wrong.
     */
    private fun readOgg(raf: RandomAccessFile): Map<String, String> {
        val payload = oggPayload(raf) ?: return emptyMap()
        indexOf(payload, "OpusTags")?.let { return vorbisComments(payload, it + 8) }
        // Vorbis' comment header packet, found by its leading type byte of 3
        // *and* the codec name: "vorbis" alone also matches the identification
        // header on the page before it, which would parse as nonsense.
        indexOf(payload, "\u0003vorbis")?.let { return vorbisComments(payload, it + 7) }
        // FLAC inside Ogg carries FLAC's own metadata blocks.
        indexOf(payload, "fLaC")?.let { at ->
            return flacBlocks(payload.copyOfRange(at, payload.size))
        }
        return emptyMap()
    }

    private fun oggPayload(raf: RandomAccessFile): ByteArray? {
        raf.seek(0)
        val head = ByteArray(4)
        if (raf.read(head) != 4 || String(head, Charsets.US_ASCII) != "OggS") return null
        raf.seek(0)
        val out = ByteArrayOutputStream()
        repeat(MAX_OGG_PAGES) {
            val header = ByteArray(OGG_HEADER_BYTES)
            if (raf.read(header) != OGG_HEADER_BYTES) return out.toByteArray()
            if (String(header, 0, 4, Charsets.US_ASCII) != "OggS") return out.toByteArray()
            val segments = header[26].toInt() and 0xFF
            val table = ByteArray(segments)
            if (raf.read(table) != segments) return out.toByteArray()
            val length = table.sumOf { it.toInt() and 0xFF }
            val body = ByteArray(length)
            if (raf.read(body) != length) return out.toByteArray()
            out.write(body)
            if (out.size() > MAX_OGG_BYTES) return out.toByteArray()
        }
        return out.toByteArray()
    }

    /** FLAC metadata blocks already in memory (the Ogg-embedded case). */
    private fun flacBlocks(data: ByteArray): Map<String, String> {
        var p = 4 // past "fLaC"
        repeat(MAX_BLOCKS) {
            if (p + 4 > data.size) return emptyMap()
            val last = (data[p].toInt() and 0x80) != 0
            val type = data[p].toInt() and 0x7F
            val length = be24(data, p + 1)
            p += 4
            if (length < 0 || p + length > data.size) return emptyMap()
            if (type == FLAC_VORBIS_COMMENT) return vorbisComments(data, p)
            p += length
            if (last) return emptyMap()
        }
        return emptyMap()
    }

    // --- ID3v2 (MP3) ----------------------------------------------------------

    /** The ID3v2 tag starting at [at]: an MP3's front, or a WAV's `id3 ` chunk. */
    private fun readId3(raf: RandomAccessFile, at: Long = 0): Map<String, String> {
        raf.seek(at)
        val header = ByteArray(10)
        if (raf.read(header) != 10) return emptyMap()
        if (String(header, 0, 3, Charsets.US_ASCII) != "ID3") return emptyMap()
        val major = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val size = syncSafe(header, 6)
        if (size <= 0 || size > MAX_ID3_BYTES) return emptyMap()
        val body = ByteArray(size)
        if (raf.read(body) != size) return emptyMap()

        // v2.2, the first ID3v2 and what older iTunes wrote, names its frames in
        // three letters and sizes them in three bytes, with no flags of their own.
        // Its 0x40 flag means compression, which was never defined, so such a tag
        // is left to the platform.
        val v22 = major == 2
        if (v22 && flags and 0x40 != 0) return emptyMap()

        var p = 0
        // An extended header sits before the frames and states its own length.
        if (!v22 && flags and 0x40 != 0) {
            val extended = if (major >= 4) syncSafe(body, 0) else be32(body, 0) + 4
            if (extended <= 0 || extended >= size) return emptyMap()
            p += extended
        }

        // Standard text is taken only where nothing has to be undone first: a v2.2,
        // v2.3 or v2.4 tag that isn't unsynchronised as a whole. Otherwise the
        // platform's reading stands.
        val textReadable = major in 2..4 && flags and ID3_TAG_UNSYNCHRONISED == 0
        val frameHeader = if (v22) ID3V22_FRAME_HEADER else ID3_FRAME_HEADER
        val out = HashMap<String, String>()
        while (p + frameHeader <= size) {
            val named = String(body, p, if (v22) 3 else 4, Charsets.US_ASCII)
            // Padding: the frames are over and the rest of the tag is zeroes.
            if (named[0] == '\u0000') break
            // A v2.2 frame goes by its later name, so one table serves every version.
            val id = if (v22) ID3V22_FRAMES[named] ?: named else named
            // v2.4 made frame sizes syncsafe; v2.3 left them plain.
            val frameSize = when {
                v22 -> be24(body, p + 3)
                major >= 4 -> syncSafe(body, p + 4)
                else -> be32(body, p + 4)
            }
            // The second flag byte says how the contents are stored: compressed,
            // encrypted, unsynchronised. Any of those, and the text is left alone.
            val storedPlainly = v22 || body[p + 9].toInt() == 0
            p += frameHeader
            if (frameSize <= 0 || p + frameSize > size) break
            if (id == "TXXX") {
                txxx(body, p, frameSize)?.let { (key, value) -> out[key.uppercase()] = value }
            } else if (textReadable && storedPlainly) {
                TextTag.entries.firstOrNull { it.id3Frame == id }?.let { tag ->
                    standardText(body, p, frameSize)?.let { out[TEXT_KEY + tag.name] = it }
                }
                ID3_PLAIN_FRAMES[id]?.let { key ->
                    standardText(body, p, frameSize)?.let { if (key == "GENRE") genreName(it) else it }
                        ?.let { out.putIfAbsent(key, it) }
                }
            }
            p += frameSize
        }
        return out
    }

    /**
     * The value of a standard text frame, decoded as its encoding byte says.
     * Only the first value counts: v2.4 may hold several, each ended by a
     * terminator. Bytes marked ISO-8859-1 that make valid UTF-8 are UTF-8, since
     * taggers often write UTF-8 under that mark. Null for an encoding this
     * doesn't know, UTF-8 that doesn't decode, or nothing but blanks.
     */
    private fun standardText(body: ByteArray, at: Int, size: Int): String? {
        val start = at + 1
        val end = at + size
        val value = when (body[at].toInt() and 0xFF) {
            ID3_ISO_8859_1 -> untilNull(body, start, end).let { stop -> utf8OrNull(body, start, stop) ?: iso88591(body, start, stop) }
            ID3_UTF8 -> utf8OrNull(body, start, untilNull(body, start, end)) ?: return null
            ID3_UTF16_BOM -> utf16(body, start, end, Charsets.UTF_16)
            ID3_UTF16_BE -> utf16(body, start, end, Charsets.UTF_16BE)
            else -> return null
        }
        return value.trim { it == BOM || it.isWhitespace() }.ifEmpty { null }
    }

    /** Where a single-byte value ends: its terminator, or the frame's end. */
    private fun untilNull(data: ByteArray, from: Int, to: Int): Int = indexOfNull(data, from, to) ?: to

    /** UTF-16 up to its two-byte terminator, or to the frame's end less a stray odd byte. */
    private fun utf16(data: ByteArray, from: Int, to: Int, charset: Charset): String {
        val stop = indexOfDoubleNull(data, from, to) ?: (from + (to - from) / 2 * 2)
        return String(data, from, stop - from, charset)
    }

    private fun utf8OrNull(data: ByteArray, from: Int, to: Int): String? =
        runCatching { data.decodeToString(from, to, throwOnInvalidSequence = true) }.getOrNull()

    /** Each byte is the code point of the same number. */
    private fun iso88591(data: ByteArray, from: Int, to: Int): String =
        buildString(to - from) { for (i in from until to) append((data[i].toInt() and 0xFF).toChar()) }

    /** A TXXX frame: an encoding byte, then a description and a value. */
    private fun txxx(body: ByteArray, at: Int, size: Int): Pair<String, String>? {
        val encoding = body[at].toInt() and 0xFF
        val text = at + 1
        val end = at + size
        return when (encoding) {
            ID3_UTF16_BOM, ID3_UTF16_BE -> {
                val charset = if (encoding == ID3_UTF16_BE) Charsets.UTF_16BE else Charsets.UTF_16
                val split = indexOfDoubleNull(body, text, end) ?: return null
                val key = String(body, text, split - text, charset).trim(BOM)
                val value = String(body, split + 2, end - split - 2, charset).trim(BOM)
                key to value
            }
            else -> {
                val charset = if (encoding == ID3_UTF8) Charsets.UTF_8 else Charsets.ISO_8859_1
                val split = indexOfNull(body, text, end) ?: return null
                val key = String(body, text, split - text, charset)
                val value = String(body, split + 1, end - split - 1, charset).trimEnd(' ', '\u0000')
                key to value
            }
        }
    }

    // --- MP4 / M4A ------------------------------------------------------------

    /**
     * Walk down to `moov/udta/meta/ilst` and read the `----` freeform atoms,
     * which is where iTunes-style tags — ReplayGain among them — are kept, and
     * the standard text atoms of [TextTag].
     */
    private fun readMp4(raf: RandomAccessFile): Map<String, String> {
        val ilst = descend(raf, 0, raf.length(), listOf("moov", "udta", "meta", "ilst"))
            ?: return emptyMap()
        val out = HashMap<String, String>()
        var pos = ilst.first
        val end = ilst.second
        while (pos + ATOM_HEADER <= end) {
            val (size, type, body) = atom(raf, pos) ?: break
            if (type == "----") {
                freeform(raf, body, pos + size)?.let { (k, v) -> out[k.uppercase()] = v }
            }
            TextTag.entries.firstOrNull { it.mp4Atom == type }?.let { tag ->
                utf8Data(raf, body, pos + size)?.let { out[TEXT_KEY + tag.name] = it }
            }
            if (size <= 0) break
            pos += size
        }
        return out
    }

    /** The `mean`/`name`/`data` triplet inside one freeform atom. */
    private fun freeform(raf: RandomAccessFile, from: Long, end: Long): Pair<String, String>? {
        var pos = from
        var name: String? = null
        var value: String? = null
        while (pos + ATOM_HEADER <= end) {
            val (size, type, body) = atom(raf, pos) ?: return null
            val length = (pos + size - body).toInt()
            if (length < 0 || length > MAX_ATOM_BYTES) return null
            when (type) {
                // Carries 4 bytes of version and flags before its text.
                "name" -> name = readText(raf, body + 4, length - 4)
                // `data` adds a 4-byte locale after those.
                "data" -> value = readText(raf, body + 8, length - 8)
            }
            if (size <= 0) return null
            pos += size
        }
        return (name ?: return null) to (value ?: return null)
    }

    /**
     * The text of a standard atom's `data` child: 4 bytes of version and type,
     * 4 of locale, then the value. Only type 1, UTF-8, is text.
     */
    private fun utf8Data(raf: RandomAccessFile, from: Long, end: Long): String? {
        val (size, type, body) = atom(raf, from) ?: return null
        if (type != "data" || from + size > end) return null
        val length = (from + size - body).toInt()
        if (length < MP4_DATA_HEADER || length > MAX_ATOM_BYTES) return null
        raf.seek(body)
        val header = ByteArray(MP4_DATA_HEADER)
        if (raf.read(header) != MP4_DATA_HEADER || be32(header, 0) != MP4_UTF8) return null
        return readText(raf, body + MP4_DATA_HEADER, length - MP4_DATA_HEADER)
    }

    private fun descend(
        raf: RandomAccessFile,
        from: Long,
        to: Long,
        path: List<String>,
    ): Pair<Long, Long>? {
        var pos = from
        while (pos + ATOM_HEADER <= to) {
            val (size, type, body) = atom(raf, pos) ?: return null
            if (size <= 0) return null
            if (type == path.first()) {
                // `meta` is a full atom: version and flags come before its children.
                val start = if (type == "meta") body + 4 else body
                val end = pos + size
                return if (path.size == 1) start to end else descend(raf, start, end, path.drop(1))
            }
            pos += size
        }
        return null
    }

    /** One atom header: its total size, its type, and where its body starts. */
    private fun atom(raf: RandomAccessFile, at: Long): Triple<Long, String, Long>? {
        raf.seek(at)
        val header = ByteArray(ATOM_HEADER.toInt())
        if (raf.read(header) != ATOM_HEADER.toInt()) return null
        // Latin-1, because the standard tag atoms start with © (0xA9).
        val type = String(header, 4, 4, Charsets.ISO_8859_1)
        var size = be32(header, 0).toLong() and 0xFFFFFFFFL
        var body = at + ATOM_HEADER
        // A size of 1 means the real, 64-bit size follows the type.
        if (size == 1L) {
            val extended = ByteArray(8)
            if (raf.read(extended) != 8) return null
            size = be64(extended, 0)
            body += 8
        }
        if (size < ATOM_HEADER) return null
        return Triple(size, type, body)
    }

    private fun readText(raf: RandomAccessFile, at: Long, length: Int): String? {
        if (length <= 0 || length > MAX_ATOM_BYTES) return null
        raf.seek(at)
        val buffer = ByteArray(length)
        if (raf.read(buffer) != length) return null
        return String(buffer, Charsets.UTF_8)
    }

    // --- WAV (RIFF) -----------------------------------------------------------

    /**
     * WAV keeps its tags in chunks the platform never reads (#48): a `LIST`
     * chunk of RIFF `INFO` fields, and an `id3 ` chunk holding a whole ID3v2
     * tag. Either may come after the audio, so the walk hops chunk to chunk
     * rather than reading the file. Where both name a field, the ID3 tag wins:
     * it states its encoding, INFO doesn't.
     */
    private fun readWav(raf: RandomAccessFile): Map<String, String> {
        raf.seek(0)
        val header = ByteArray(12)
        if (raf.read(header) != 12) return emptyMap()
        if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF" || String(header, 8, 4, Charsets.US_ASCII) != "WAVE") {
            return emptyMap()
        }
        val info = HashMap<String, String>()
        var id3: Map<String, String> = emptyMap()
        val chunkHeader = ByteArray(8)
        var at = 12L
        var chunks = 0
        while (chunks++ < MAX_RIFF_CHUNKS && at + 8 <= raf.length()) {
            raf.seek(at)
            if (raf.read(chunkHeader) != 8) break
            val id = String(chunkHeader, 0, 4, Charsets.US_ASCII)
            val size = (le32(chunkHeader, 4) ?: break).toLong() and 0xFFFFFFFFL
            val body = at + 8
            when (id) {
                "LIST" -> if (size in 4..MAX_RIFF_INFO_BYTES) riffInfo(raf, body, size.toInt()).forEach { (k, v) -> info.putIfAbsent(k, v) }
                "id3 ", "ID3 " -> id3 = readId3(raf, body)
            }
            // An RF64 file's audio states no size it can be skipped by.
            if (size == 0xFFFFFFFFL) break
            // Every chunk is padded to an even length.
            at = body + size + (size and 1)
        }
        return info + id3
    }

    /** A `LIST` chunk's `INFO` fields: four-letter ids, each with a terminated string. */
    private fun riffInfo(raf: RandomAccessFile, from: Long, size: Int): Map<String, String> {
        val data = ByteArray(size)
        raf.seek(from)
        if (raf.read(data) != size || String(data, 0, 4, Charsets.US_ASCII) != "INFO") return emptyMap()
        val out = HashMap<String, String>()
        var p = 4
        while (p + 8 <= size) {
            val id = String(data, p, 4, Charsets.US_ASCII)
            val length = le32(data, p + 4) ?: break
            p += 8
            if (length < 0 || p + length > size) break
            val stop = untilNull(data, p, p + length)
            val value = (utf8OrNull(data, p, stop) ?: iso88591(data, p, stop)).trim()
            RIFF_INFO_KEYS[id]?.let { key -> if (value.isNotEmpty()) out.putIfAbsent(key, value) }
            p += length + (length and 1)
        }
        return out
    }

    /** ID3's genre may be a number from ID3v1's list, "(17)" or "17"; a name after it is the name. */
    private fun genreName(raw: String): String? =
        raw.replace(Regex("""^\(\d+\)"""), "").trim().takeUnless { it.isEmpty() || it.all(Char::isDigit) }

    // --- fallback -------------------------------------------------------------

    /** An unfamiliar extension: let the first bytes say what the file is. */
    private fun bySignature(raf: RandomAccessFile): Map<String, String> {
        raf.seek(0)
        val magic = ByteArray(4)
        if (raf.read(magic) != 4) return emptyMap()
        val four = String(magic, Charsets.US_ASCII)
        val three = String(magic, 0, 3, Charsets.US_ASCII)
        return when {
            four == "fLaC" -> readFlac(raf)
            four == "OggS" -> readOgg(raf)
            three == "ID3" -> readId3(raf)
            four == "RIFF" -> readWav(raf)
            else -> readMp4(raf)
        }
    }

    // --- byte helpers ---------------------------------------------------------

    private fun le32(data: ByteArray, at: Int): Int? {
        if (at < 0 || at + 4 > data.size) return null
        return (data[at].toInt() and 0xFF) or
            ((data[at + 1].toInt() and 0xFF) shl 8) or
            ((data[at + 2].toInt() and 0xFF) shl 16) or
            ((data[at + 3].toInt() and 0xFF) shl 24)
    }

    private fun be24(data: ByteArray, at: Int): Int {
        if (at + 3 > data.size) return -1
        return ((data[at].toInt() and 0xFF) shl 16) or
            ((data[at + 1].toInt() and 0xFF) shl 8) or
            (data[at + 2].toInt() and 0xFF)
    }

    private fun be32(data: ByteArray, at: Int): Int {
        if (at + 4 > data.size) return -1
        return ((data[at].toInt() and 0xFF) shl 24) or
            ((data[at + 1].toInt() and 0xFF) shl 16) or
            ((data[at + 2].toInt() and 0xFF) shl 8) or
            (data[at + 3].toInt() and 0xFF)
    }

    private fun be64(data: ByteArray, at: Int): Long {
        var value = 0L
        for (i in 0 until 8) value = (value shl 8) or (data[at + i].toLong() and 0xFF)
        return value
    }

    /** ID3's sizes drop the high bit of every byte so they can't fake a sync. */
    private fun syncSafe(data: ByteArray, at: Int): Int {
        if (at + 4 > data.size) return -1
        return ((data[at].toInt() and 0x7F) shl 21) or
            ((data[at + 1].toInt() and 0x7F) shl 14) or
            ((data[at + 2].toInt() and 0x7F) shl 7) or
            (data[at + 3].toInt() and 0x7F)
    }

    private fun indexOf(data: ByteArray, needle: String): Int? {
        val bytes = needle.toByteArray(Charsets.ISO_8859_1)
        outer@ for (i in 0..data.size - bytes.size) {
            for (j in bytes.indices) if (data[i + j] != bytes[j]) continue@outer
            return i
        }
        return null
    }

    private fun indexOfNull(data: ByteArray, from: Int, to: Int): Int? {
        for (i in from until to) if (data[i].toInt() == 0) return i
        return null
    }

    private fun indexOfDoubleNull(data: ByteArray, from: Int, to: Int): Int? {
        var i = from
        while (i + 1 < to) {
            if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) return i
            i += 2
        }
        return null
    }

    private const val TRACK_GAIN = "REPLAYGAIN_TRACK_GAIN"
    private const val ALBUM_GAIN = "REPLAYGAIN_ALBUM_GAIN"
    private const val R128_TRACK_GAIN = "R128_TRACK_GAIN"
    private const val R128_ALBUM_GAIN = "R128_ALBUM_GAIN"

    /** ReplayGain references -18 LUFS, R128 -23; the difference is the shift. */
    private const val R128_TO_RG_DB = 5f

    /** No real measurement lands outside this, so anything that does is a bug. */
    private const val MIN_DB = -60f
    private const val MAX_DB = 30f

    private const val BOM = '\uFEFF'
    private const val FLAC_VORBIS_COMMENT = 4
    private const val MAX_BLOCKS = 32
    private const val MAX_BLOCK_BYTES = 8 * 1024 * 1024
    private const val MAX_COMMENTS = 512
    private const val MAX_OGG_PAGES = 8
    private const val MAX_OGG_BYTES = 256 * 1024
    private const val OGG_HEADER_BYTES = 27
    private const val MAX_ID3_BYTES = 8 * 1024 * 1024
    private const val ID3_FRAME_HEADER = 10
    private const val ID3V22_FRAME_HEADER = 6
    private const val ID3_TAG_UNSYNCHRONISED = 0x80
    private const val ID3_ISO_8859_1 = 0
    private const val ID3_UTF16_BOM = 1
    private const val ID3_UTF16_BE = 2
    private const val ID3_UTF8 = 3
    private const val ATOM_HEADER = 8L
    private const val MAX_ATOM_BYTES = 64 * 1024
    private const val MP4_DATA_HEADER = 8
    private const val MP4_UTF8 = 1
    private const val MAX_RIFF_CHUNKS = 64
    private const val MAX_RIFF_INFO_BYTES = 64L * 1024

    /** Where a release type is written, by tool and container — see [releaseType]. */
    private val RELEASE_TYPE_KEYS = listOf("RELEASETYPE", "MUSICBRAINZ_ALBUMTYPE", "MUSICBRAINZ ALBUM TYPE")
    private val YEAR_KEYS = listOf("ORIGINALDATE", "ORIGINALYEAR", "DATE", "YEAR")
    private val LYRICS_KEYS = listOf("LYRICS", "UNSYNCEDLYRICS")

    /** v2.2's three-letter frames, by the names v2.3 gave them. */
    private val ID3V22_FRAMES = mapOf(
        "TT2" to "TIT2",
        "TAL" to "TALB",
        "TP1" to "TPE1",
        "TP2" to "TPE2",
        "TCM" to "TCOM",
        "TRK" to "TRCK",
        "TPA" to "TPOS",
        "TCO" to "TCON",
        "TYE" to "TYER",
        "TXX" to "TXXX",
    )

    /** ID3 frames kept under the Vorbis names, where [PlainTag] and [year] look. */
    private val ID3_PLAIN_FRAMES = mapOf(
        "TRCK" to PlainTag.TRACK.key,
        "TPOS" to PlainTag.DISC.key,
        "TCON" to PlainTag.GENRE.key,
        "TDRC" to "DATE",
        "TYER" to "DATE",
    )

    /** RIFF INFO fields as Mp3tag, foobar2000 and kin write them, by the same names. */
    private val RIFF_INFO_KEYS = mapOf(
        "INAM" to TEXT_KEY + TextTag.TITLE.name,
        "IART" to TEXT_KEY + TextTag.ARTIST.name,
        "IPRD" to TEXT_KEY + TextTag.ALBUM.name,
        "ITRK" to PlainTag.TRACK.key,
        "IPRT" to PlainTag.TRACK.key,
        "ICRD" to "DATE",
        "IGNR" to PlainTag.GENRE.key,
    )

    /** Prefix of the [TextTag] values in [read]'s map, from whichever container. */
    private const val TEXT_KEY = "STANDARD TEXT "
}
