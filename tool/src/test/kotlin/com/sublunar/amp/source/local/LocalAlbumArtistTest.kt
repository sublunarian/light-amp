package com.sublunar.amp.source.local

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
}
