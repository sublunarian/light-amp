package com.sublunar.amp.source.local

import com.sublunar.amp.data.ReleaseType
import com.sublunar.amp.data.Track
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanIndexTest {

    private val path = "/storage/emulated/0/Music/Amp/Artist/01 Song.flac"

    private val track = Track(
        id = "file:$path",
        title = "Song",
        artist = "Artist",
        album = "Album",
        albumArtist = "Artist",
        albumId = "file:album/artist/album",
        coverArtId = "file:$path",
        durationMs = 200_000L,
        trackNumber = 1,
        discNumber = null,
        year = 2020,
        playCount = 0,
        lastPlayedMs = 0L,
        genre = "Ambient",
        composer = "",
        gainDb = -6.5f,
    )

    private val index = ScanIndex(
        ScanIndex.VERSION,
        fullReadAtMs = 1_000L,
        files = mapOf(path to ScanIndex.Entry.of(track, ReleaseType.EP, size = 500L, modifiedMs = 42L)),
    )

    @Test
    fun `a file with the same size and date gives back what was read`() {
        val (back, type) = index.unchanged(path, 500L, 42L)!!.toTrack(path)!!
        assertEquals(track, back)
        assertEquals(ReleaseType.EP, type)
    }

    @Test
    fun `a changed size or date, or a new path, is read again`() {
        assertNull(index.unchanged(path, 501L, 42L))
        assertNull(index.unchanged(path, 500L, 43L))
        assertNull(index.unchanged("$path.moved", 500L, 42L))
    }

    @Test
    fun `a file whose date can't be read is read again`() {
        val undated = ScanIndex(ScanIndex.VERSION, files = mapOf(path to ScanIndex.Entry.of(track, ReleaseType.ALBUM, 500L, 0L)))
        assertNull(undated.unchanged(path, 500L, 0L))
    }

    @Test
    fun `everything is read again after a week, or when the clock went back`() {
        assertFalse(index.fullReadDue(1_000L + ScanIndex.FULL_READ_EVERY_MS - 1))
        assertTrue(index.fullReadDue(1_000L + ScanIndex.FULL_READ_EVERY_MS))
        assertTrue(index.fullReadDue(999L))
    }

    @Test
    fun `an entry naming an unknown release type is read again`() {
        val odd = index.files.getValue(path).copy(releaseType = "MIXTAPE")
        assertNull(odd.toTrack(path))
    }

    @Test
    fun `the file keeps the index, and a damaged or older one reads as none`() {
        val dir = Files.createTempDirectory("scan-index").toFile()
        try {
            val file = File(dir, "phone-scan.json")
            val store = ScanIndexFile(file)
            assertNull(store.load())
            store.save(index)
            assertEquals(index, store.load())
            assertFalse(File(dir, "phone-scan.json.partial").exists())

            file.writeText("{ not json")
            assertNull(store.load())

            store.save(index.copy(version = ScanIndex.VERSION + 1))
            assertNull(store.load())
            assertNotNull(file.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `the version is saved, and an index saved without one reads as none`() {
        val dir = Files.createTempDirectory("scan-index").toFile()
        try {
            val file = File(dir, "phone-scan.json")
            val store = ScanIndexFile(file)
            store.save(index)
            assertTrue("\"version\":${ScanIndex.VERSION}" in file.readText())
            // What every build before 1.0.9 wrote: its version matched the default, so it was left out.
            file.writeText("""{"fullReadAtMs":1000,"files":{}}""")
            assertNull(store.load())
        } finally {
            dir.deleteRecursively()
        }
    }
}
