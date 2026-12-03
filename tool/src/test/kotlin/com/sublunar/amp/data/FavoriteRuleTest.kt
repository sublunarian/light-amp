package com.sublunar.amp.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Favorites: likes, and where a source rates, ratings at or over the chosen stars. */
class FavoriteRuleTest {

    private fun album(rating: Int = 0, liked: Boolean = false) = Album("a", "A", "Ana", null, 0, 1, null, liked = liked, rating = rating)

    @Test
    fun `three stars and up counts as a favorite`() {
        val rule = FavoriteRule(stars = 3)
        assertFalse(rule.of(album(rating = 2)))
        assertTrue(rule.of(album(rating = 3)))
        assertTrue(rule.of(album(rating = 5)))
        assertTrue(rule.of(album(liked = true)))
    }

    @Test
    fun `off leaves likes alone`() {
        assertFalse(FavoriteRule.LIKES.of(album(rating = 5)))
        assertTrue(FavoriteRule.LIKES.of(album(liked = true)))
    }

    @Test
    fun `artists go by their rating, kept by name`() {
        val rule = FavoriteRule(stars = 4, artistRatings = mapOf("Ana" to 4, "Bo" to 3))
        assertTrue(rule.of(Artist("Ana", albumCount = 1, trackCount = 1)))
        assertFalse(rule.of(Artist("Bo", albumCount = 1, trackCount = 1)))
    }

    @Test
    fun `holdings count rated albums as favorites`() {
        val held = Holdings.of(emptyList(), listOf(album(rating = 4)), emptyList(), emptySet(), FavoriteRule(stars = 3))
        assertEquals(true, held.likedAlbums)
    }
}
