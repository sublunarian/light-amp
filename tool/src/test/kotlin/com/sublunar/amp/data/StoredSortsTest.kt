package com.sublunar.amp.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlin.test.Test
import kotlin.test.assertEquals

class StoredSortsTest {

    private fun launchedWith(list: String, stored: String) = MemoryDataStore(
        mutablePreferencesOf(
            stringPreferencesKey("pref.${list}Sort") to stored,
            booleanPreferencesKey("pref.${list}SortReversed") to true,
        ),
    ).settings()

    @Test
    fun `an order no longer offered reads as the default`() {
        assertEquals(AlbumSort.TITLE, launchedWith("album", "MOST_PLAYED").albumSort.value)
    }

    @Test
    fun `a chosen order stays as it was chosen`() {
        val settings = launchedWith("album", "YEAR")
        assertEquals(AlbumSort.YEAR, settings.albumSort.value)
        assertEquals(true, settings.albumSortReversed.value)
    }

    @Test
    fun `playlists start on title, and a chosen order stays`() {
        assertEquals(PlaylistSort.NAME, MemoryDataStore().settings().playlistSort.value)
        assertEquals(PlaylistSort.RECENTLY_UPDATED, launchedWith("playlist", "RECENTLY_UPDATED").playlistSort.value)
    }
}
