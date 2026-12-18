package com.sublunar.amp.source.subsonic

import com.sublunar.amp.source.serverJson
import kotlin.test.Test
import kotlin.test.assertEquals

/** A record's songs belong to the record they were fetched for, so its artist's page can list it. */
class AlbumSongsTest {
    private fun album(json: String) = serverJson.decodeFromString<AlbumDto>(json)

    @Test
    fun `songs with no record id, or another one, are filed under the record asked for`() {
        val single = album(
            """{"id":"al-9","name":"So Far Away","artist":"Martin Garrix","song":[
                {"id":"t-1","title":"So Far Away","artist":"Martin Garrix"},
                {"id":"t-2","title":"So Far Away (Extended)","artist":"Martin Garrix","albumId":"track-t-2"}
            ]}""",
        )
        assertEquals(listOf("al-9", "al-9"), single.songsAsTracks("al-9").map { it.albumId })
    }

    @Test
    fun `the record's own name and artist go on its songs`() {
        val tracks = album(
            """{"id":"al-1","name":"Homogenic","artist":"Björk","song":[{"id":"t-1","title":"Jóga","artist":"Björk feat. Someone","albumId":"al-1"}]}""",
        ).songsAsTracks("al-1")
        assertEquals("Homogenic", tracks.single().album)
        assertEquals("Björk", tracks.single().albumArtist)
        assertEquals("al-1", tracks.single().albumId)
    }
}
