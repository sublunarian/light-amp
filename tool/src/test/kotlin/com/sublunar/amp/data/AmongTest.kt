package com.sublunar.amp.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** What a page under Downloaded keeps of its songs. */
class AmongTest {

    private fun track(id: String) = Track(
        id = id, title = id, artist = "Ana", album = "One", albumArtist = "Ana", albumId = "a1",
        coverArtId = null, durationMs = 0, trackNumber = null, discNumber = null, year = null,
        playCount = 0, lastPlayedMs = 0,
    )

    private val songs = listOf(track("3"), track("1"), track("2"))

    @Test
    fun `only the downloaded songs are kept, in their order`() {
        assertEquals(listOf("3", "2"), songs.among(setOf("2", "3", "elsewhere")).map { it.id })
    }

    @Test
    fun `nothing downloaded keeps nothing`() {
        assertEquals(emptyList(), songs.among(emptySet()))
    }

    @Test
    fun `any other page keeps them all`() {
        assertSame(songs, songs.among(null))
    }
}
