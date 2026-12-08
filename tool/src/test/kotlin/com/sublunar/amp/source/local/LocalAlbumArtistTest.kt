package com.sublunar.amp.source.local

import com.sublunar.amp.data.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAlbumArtistTest {

    @Test
    fun `a tagged album artist wins, compilation or not`() {
        assertEquals("Ennio Morricone", LocalLibrary.albumArtistOf("Ennio Morricone", "Edda Dell'Orso", compilation = true))
        assertEquals("Various Artists", LocalLibrary.albumArtistOf("Various Artists", "Nina Simone", compilation = false))
    }

    @Test
    fun `a compilation with no album artist is Various Artists`() {
        assertEquals(LocalLibrary.VARIOUS_ARTISTS, LocalLibrary.albumArtistOf("", "Nina Simone", compilation = true))
        assertEquals(LocalLibrary.VARIOUS_ARTISTS, LocalLibrary.albumArtistOf("  ", "Nina Simone", compilation = true))
    }

    @Test
    fun `any other song with no album artist is its own artist's`() {
        assertEquals("Nina Simone", LocalLibrary.albumArtistOf("", "Nina Simone", compilation = false))
    }

    @Test
    fun `the flag counts from the platform or from a Vorbis comment`() {
        assertTrue(CustomTags.isCompilation(emptyMap(), platformFlag = true))
        assertTrue(CustomTags.isCompilation(mapOf("COMPILATION" to "1"), platformFlag = false))
        assertFalse(CustomTags.isCompilation(mapOf("COMPILATION" to "0"), platformFlag = false))
        assertFalse(CustomTags.isCompilation(emptyMap(), platformFlag = false))
    }

    private fun song(folder: String, title: String, artist: String, album: String) = Track(
        id = "file:/Music/$folder/$title.m4a",
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        albumId = LocalLibrary.albumId(artist, album),
        coverArtId = null,
        durationMs = 1L,
        trackNumber = null,
        discNumber = null,
        year = null,
        playCount = 0,
        lastPlayedMs = 0L,
    )

    @Test
    fun `untagged songs of one album are one album, under the artist they all share`() {
        val songs = listOf(
            song("Noel", "Silent Night", "Josh Groban", "Noël"),
            song("Noel", "The Christmas Song", "Josh Groban Feat. Faith Hill", "Noël"),
            song("Noel", "Little Drummer Boy", "Josh Groban Feat. Andy McKee", "Noël"),
        )
        val settled = LocalLibrary.withAlbumArtists(songs, songs.map { it.id }.toSet())
        assertEquals(setOf("Josh Groban"), settled.map { it.albumArtist }.toSet())
        assertEquals(1, settled.map { it.albumId }.distinct().size)
    }

    @Test
    fun `untagged songs by different artists are Various Artists, and tagged ones keep theirs`() {
        val songs = listOf(
            song("Top 100", "Hungarian Dance", "Johannes Brahms", "Top 100"),
            song("Top 100", "Aida", "Giuseppe Verdi", "Top 100"),
            song("Other", "Tagged", "Nina Simone", "Pastel Blues"),
        )
        val settled = LocalLibrary.withAlbumArtists(songs, setOf(songs[0].id, songs[1].id))
        assertEquals(listOf("Various Artists", "Various Artists", "Nina Simone"), settled.map { it.albumArtist })
    }

    @Test
    fun `one song marked a compilation makes its whole album Various Artists`() {
        val marked = song("Hits", "One", "Nina Simone", "Hits").let {
            it.copy(albumArtist = LocalLibrary.VARIOUS_ARTISTS, albumId = LocalLibrary.albumId(LocalLibrary.VARIOUS_ARTISTS, "Hits"))
        }
        val unmarked = song("Hits", "Two", "Nina Simone", "Hits")
        val settled = LocalLibrary.withAlbumArtists(listOf(marked, unmarked), setOf(marked.id, unmarked.id))
        assertEquals(listOf("Various Artists", "Various Artists"), settled.map { it.albumArtist })
        assertEquals(1, settled.map { it.albumId }.distinct().size)
    }

    @Test
    fun `a name is shared only whole`() {
        assertEquals("Various Artists", LocalLibrary.sharedArtist(listOf("Josh", "Joshua Redman")))
        assertEquals("Die Prinzen", LocalLibrary.sharedArtist(listOf("Die Prinzen", "die prinzen")))
    }

    @Test
    fun `UTF-8 read as Latin-1 is read again, and real Latin-1 text is left alone`() {
        assertEquals("Küssen Verboten", LocalLibrary.repaired("KÃ¼ssen Verboten"))
        assertEquals("Noël", LocalLibrary.repaired("NoÃ«l"))
        assertEquals("Café", LocalLibrary.repaired("Café"))
        assertEquals("Küssen Verboten", LocalLibrary.repaired("Küssen Verboten"))
        assertEquals("Plain", LocalLibrary.repaired("Plain"))
    }
}
