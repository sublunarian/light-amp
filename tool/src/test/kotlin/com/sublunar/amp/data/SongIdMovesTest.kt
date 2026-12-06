package com.sublunar.amp.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Telling a song given a new id from a song changed — see movedSongIds. */
class SongIdMovesTest {

    private fun row(id: String, track: Int?, title: String = "Song $track", disc: Int? = null) = Track(
        id = id, title = title, artist = "", album = "", albumArtist = "", albumId = "al",
        coverArtId = null, durationMs = 0, trackNumber = track, discNumber = disc, year = null,
        playCount = 0, lastPlayedMs = 0L, liked = false,
    )

    @Test
    fun `the same songs under new ids are moves`() {
        val cached = listOf(row("a", 1), row("b", 2), row("c", 3))
        val fetched = listOf(row("A", 1), row("b", 2), row("C", 3))
        assertEquals(mapOf("a" to "A", "c" to "C"), movedSongIds(cached, fetched))
    }

    @Test
    fun `nothing moved when the ids held`() {
        val cached = listOf(row("a", 1), row("b", 2))
        assertTrue(movedSongIds(cached, cached).isEmpty())
    }

    @Test
    fun `a song replaced by a different one is no move`() {
        assertTrue(movedSongIds(listOf(row("a", 1, "Old")), listOf(row("A", 1, "New"))).isEmpty())
    }

    @Test
    fun `an unspoken disc is disc one, and case and spaces don't count`() {
        val cached = listOf(row("a", 1, "Intro "))
        val fetched = listOf(row("A", 1, "intro", disc = 1))
        assertEquals(mapOf("a" to "A"), movedSongIds(cached, fetched))
    }

    @Test
    fun `a place and title held twice pairs nothing`() {
        val cached = listOf(row("a", null, "Untitled"), row("b", null, "Untitled"))
        val fetched = listOf(row("A", null, "Untitled"), row("B", null, "Untitled"))
        assertTrue(movedSongIds(cached, fetched).isEmpty())
    }
}
