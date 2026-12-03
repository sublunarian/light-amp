package com.sublunar.amp.data

/**
 * What counts as a favorite on the source being browsed: a like, and with
 * Favorites set to count ratings, a rating of [stars] or more (0 when off, or where the source
 * doesn't rate). Plex has no likes, so there ratings are the only way in, as in
 * Plexamp's own ❤️ Tracks. Artists' ratings are kept by name — see
 * AppSettings.artistRatings.
 */
data class FavoriteRule(
    val stars: Int = 0,
    val artistRatings: Map<String, Int> = emptyMap(),
    /** Whether the source has favorites at all: likes, or ratings that count. */
    val offered: Boolean = false,
) {
    fun of(track: Track): Boolean = track.liked || rated(track.rating)

    fun of(album: Album): Boolean = album.liked || rated(album.rating)

    fun of(artist: Artist): Boolean = artist.liked || rated(artistRatings[artist.name] ?: 0)

    /** A rating that makes a favorite, liked or not. */
    fun rated(rating: Int): Boolean = stars > 0 && rating >= stars

    companion object {
        /** Likes alone. */
        val LIKES = FavoriteRule(offered = true)

        fun forSource(source: MusicSource?, rating: FavoriteRating, artistRatings: Map<String, Int>): FavoriteRule {
            val stars = if (source?.supportsRatings == true) rating.stars else 0
            return FavoriteRule(
                stars = stars,
                artistRatings = if (stars > 0 && source?.supportsArtistRatings == true) artistRatings else emptyMap(),
                offered = source?.supportsLikes == true || stars > 0,
            )
        }
    }
}
