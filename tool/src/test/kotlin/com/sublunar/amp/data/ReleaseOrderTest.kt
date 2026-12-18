package com.sublunar.amp.data

import kotlin.test.Test
import kotlin.test.assertEquals

/** An artist's records in date order, where some sources know only the year (Local Music always). */
class ReleaseOrderTest {
    private fun album(title: String, year: Int?, releaseDate: Long = 0L) =
        Album(id = title, title = title, artist = "A", coverArtId = null, durationMs = 0, songCount = 1, year = year, releaseDate = releaseDate)

    @Test
    fun `records with only a year are ordered by it, not by title`() {
        val albums = listOf(album("Zebra", 1999), album("Apple", 2010), album("Mango", 2004))
        assertEquals(listOf("Zebra", "Mango", "Apple"), albums.sortedWith(LibraryRepository.RELEASE_ORDER).map { it.title })
    }

    @Test
    fun `a full date and a bare year share one timeline, records with neither last`() {
        val albums = listOf(album("Undated", null), album("Late 2004", 2004, 20041201), album("Year 2004", 2004), album("2003", 2003, 20030501))
        assertEquals(
            listOf("2003", "Year 2004", "Late 2004", "Undated"),
            albums.sortedWith(LibraryRepository.RELEASE_ORDER).map { it.title },
        )
    }
}
