package com.sublunar.amp.source.local

import com.sublunar.amp.data.Album
import com.sublunar.amp.data.PhoneFiles
import com.sublunar.amp.data.Track
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Light's Music tool as Local Music's second library: which songs are its, and when it is offered. */
class LightMusicFolderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var light: File
    private lateinit var amp: File

    @Before
    fun folders() {
        light = tmp.newFolder("Persisted", "Music")
        amp = tmp.newFolder("shared", "Music")
    }

    private fun song(file: File, albumArtist: String, album: String) = Track(
        id = PhoneFiles.idFor(file),
        title = file.nameWithoutExtension,
        artist = albumArtist,
        album = album,
        albumArtist = albumArtist,
        albumId = LocalLibrary.albumId(albumArtist, album),
        coverArtId = null,
        durationMs = 0,
        trackNumber = null,
        discNumber = null,
        year = null,
        playCount = 0,
        lastPlayedMs = 0,
    )

    private fun album(id: String) = Album(id = id, title = "", artist = "", coverArtId = null, durationMs = 0, songCount = 1, year = null)

    @Test
    fun `the same album in both folders stays two albums`() {
        val ours = song(File(amp, "Nirvana/Bleach/01 Blew.mp3"), "Nirvana", "Bleach")
        val theirs = song(File(light, "0b6e41d2.mp3"), "Nirvana", "Bleach")
        val (keptOurs, movedTheirs) = LightMusicFolder.separated(listOf(ours, theirs), light)
        assertEquals(ours, keptOurs)
        assertNotEquals(ours.albumId, movedTheirs.albumId)
        assertEquals(theirs.id, movedTheirs.id)
    }

    @Test
    fun `a folder whose name only begins like the Music tool's is not it`() {
        val beside = song(File(light.parentFile, "Music2/x.mp3"), "A", "B")
        assertEquals(beside, LightMusicFolder.separated(listOf(beside), light).single())
    }

    @Test
    fun `each album lands in its own folder's library`() {
        val tracks = LightMusicFolder.separated(
            listOf(song(File(amp, "a.mp3"), "A", "B"), song(File(light, "c.mp3"), "A", "B")),
            light,
        )
        val libraryOf = LightMusicFolder.libraryOf(tracks.map { album(it.albumId!!) })
        assertEquals(listOf("amp", "light-music"), tracks.map { libraryOf[it.albumId] })
    }

    @Test
    fun `Local Music always has both libraries, without a scan`() {
        assertEquals(listOf(LightMusicFolder.AMP, LightMusicFolder.LIGHT_MUSIC), LocalLibrary.libraries)
        val ours = LocalLibrary.albumId("A", "B")
        assertEquals(mapOf(ours to "amp"), LightMusicFolder.libraryOf(listOf(album(ours))))
    }

    @Test
    fun `a new source carries both libraries and hides what was not chosen`() {
        val source = LocalProvider.newSource(setOf("light-music"))
        assertEquals(listOf("amp", "light-music"), source.libraries.map { it.id })
        assertEquals(setOf("light-music"), source.phoneHidden)
        assertEquals(emptySet(), LocalProvider.newSource(emptySet()).phoneHidden)
        assertEquals(setOf("amp"), LocalProvider.newSource(setOf("amp")).phoneHidden)
    }

    @Test
    fun `a source from before libraries gains them with Light Music hidden, and reads Amp's folder alone meanwhile`() {
        val old = LocalProvider.newSource().copy(libraries = emptyList(), hiddenLibraryIds = emptyList())
        assertEquals(setOf("light-music"), old.phoneHidden)
        val updated = old.withPhoneLibraries()
        assertEquals(listOf("amp", "light-music"), updated.libraries.map { it.id })
        assertEquals(listOf("light-music"), updated.hiddenLibraryIds)
        assertEquals(1, updated.visibleLibraries.size)
    }

    @Test
    fun `a source that has its libraries keeps what was ticked`() {
        val both = LocalProvider.newSource(emptySet())
        assertEquals(both, both.withPhoneLibraries())
        val lightOnly = LocalProvider.newSource(setOf("amp"))
        assertEquals(lightOnly, lightOnly.withPhoneLibraries())
    }

    @Test
    fun `a library gained later starts hidden only if it is opt-in`() {
        val before = LocalProvider.newSource(emptySet()).copy(libraries = listOf(LightMusicFolder.AMP))
        assertEquals(listOf("light-music"), before.withPhoneLibraries().hiddenLibraryIds)
        val lightOnly = LocalProvider.newSource(emptySet()).copy(libraries = listOf(LightMusicFolder.LIGHT_MUSIC))
        assertEquals(emptyList(), lightOnly.withPhoneLibraries().hiddenLibraryIds)
    }

    @Test
    fun `a server source is not touched`() {
        val server = com.sublunar.amp.data.MusicSource(id = "s", kind = com.sublunar.amp.data.SourceKind.SUBSONIC, name = "S")
        assertEquals(server, server.withPhoneLibraries())
    }

    @Test
    fun `only audio counts as songs to see`() {
        assertFalse(LightMusicFolder.songsVisible(light))
        File(light, "cover.jpg").writeText("x")
        assertFalse(LightMusicFolder.songsVisible(light))
        File(light, "0b6e41d2.mp3").writeText("x")
        assertTrue(LightMusicFolder.songsVisible(light))
        assertFalse(LightMusicFolder.songsVisible(File(tmp.root, "missing")))
    }

    @Test
    fun `a song added or changed there is a change`() {
        val song = File(light, "a.mp3").apply { writeText("x") }
        light.setLastModified(1_000)
        song.setLastModified(1_000)
        assertFalse(LightMusicFolder.changedSince(2_000, light))
        song.setLastModified(3_000)
        assertTrue(LightMusicFolder.changedSince(2_000, light))
        song.setLastModified(1_000)
        light.setLastModified(3_000)
        assertTrue(LightMusicFolder.changedSince(2_000, light))
    }

    @Test
    fun `Light Music alone and empty points to the Music tool`() {
        val both = LocalProvider.newSource(hidden = emptySet())
        assertEquals(setOf("amp", "light-music"), both.shownLibraries)
        assertNull(LocalLibrary.emptyText(both.shownLibraries))
        val lightOnly = LocalProvider.newSource(hidden = setOf("amp"))
        assertEquals(LightMusicFolder.EMPTY_TEXT, LocalLibrary.emptyText(lightOnly.shownLibraries))
        val chosen = both.copy(libraryIds = listOf("light-music"))
        assertEquals(LightMusicFolder.EMPTY_TEXT, LocalLibrary.emptyText(chosen.shownLibraries))
        assertNull(LocalLibrary.emptyText(LocalProvider.newSource().shownLibraries))
    }
}
