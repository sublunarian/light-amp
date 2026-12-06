package com.sublunar.amp.data

/**
 * The songs of one album that the server now names by a new id: old id to new.
 *
 * The same song is the same place on the album under the same title. Only a
 * pairing that is certain counts: a place and title held by two songs on
 * either side, an old id the server still sends, or a new one already cached,
 * pairs nothing. A song deleted, added or re-tagged is a change of the album,
 * not a move, and is left to the ordinary re-read.
 *
 * Navidrome 0.64 re-encoded every id it had and kept albums and their counts
 * as they were, so a library's songs all moved at once with nothing else to
 * say so.
 */
internal fun movedSongIds(cached: List<Track>, fetched: List<Track>): Map<String, String> {
    val fetchedIds = fetched.mapTo(HashSet()) { it.id }
    val cachedIds = cached.mapTo(HashSet()) { it.id }
    val before = cached.filter { it.id !in fetchedIds }.uniqueBy(::placeOf)
    val after = fetched.filter { it.id !in cachedIds }.uniqueBy(::placeOf)
    return before.mapNotNull { (place, old) -> after[place]?.let { old.id to it.id } }.toMap()
}

private data class Place(val disc: Int, val track: Int?, val title: String)

private fun placeOf(track: Track) = Place(track.discNumber ?: 1, track.trackNumber, track.title.trim().lowercase())

private fun List<Track>.uniqueBy(key: (Track) -> Place): Map<Place, Track> =
    groupBy(key).filterValues { it.size == 1 }.mapValues { it.value.single() }
