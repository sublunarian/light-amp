package com.sublunar.amp.source.jellyfin

import com.sublunar.amp.data.LyricLine
import com.sublunar.amp.data.Lyrics
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.sublunar.amp.source.serverJson
import org.junit.Test

/**
 * The parts of the Jellyfin mapping that are easy to get quietly wrong, pinned
 * against payloads shaped like the server's own.
 *
 * Every case here is a mistake that costs nothing at compile time and shows up
 * as a library that looks *nearly* right: durations out by a factor of ten
 * thousand, a compilation by nobody, covers that 404 one row at a time.
 */
class JellyfinParseTest {

    private val json = serverJson

    private fun item(body: String): JellyfinItem = json.decodeFromString(body)

    @Test
    fun `ticks are not milliseconds`() {
        val track = item(
            """{"Id":"a","Name":"Sixtyniner","RunTimeTicks":3170000000}""",
        ).toTrack()
        // 317 seconds, not 3,170,000 of them.
        assertEquals(317_000L, track.durationMs)
    }

    @Test
    fun `a track carries its own artist, not the record's`() {
        // The trap a compilation sets: every row's album artist is "Various
        // Artists", so a client reading that shows a shelf of songs by nobody.
        val track = item(
            """
            {
              "Id": "t1",
              "Name": "Kid for Today",
              "AlbumArtist": "Various Artists",
              "Artists": ["Boards of Canada"],
              "Album": "A Compilation"
            }
            """.trimIndent(),
        ).toTrack()
        assertEquals("Boards of Canada", track.artist)
        assertEquals("Various Artists", track.albumArtist)
    }

    @Test
    fun `a cover is claimed only where the item says it has one`() {
        // Jellyfin serves /Items/{anything}/Images/Primary and only 404s when
        // the bytes are asked for, so this cannot be assumed from the id alone.
        val withCover = item("""{"Id":"al","Name":"X","ImageTags":{"Primary":"abc"}}""")
        assertEquals("al:abc", withCover.imageId())

        val withNone = item("""{"Id":"al","Name":"X"}""")
        assertNull(withNone.imageId())
    }

    @Test
    fun `an MP4 song's format comes from its audio stream, not the container list`() {
        val alac = item(
            """{"Id":"t","Name":"X","Container":"mov,mp4,m4a,3gp,3g2,mj2",
               "MediaStreams":[{"Type":"Audio","Codec":"alac","BitRate":900000}]}""",
        ).toTrack()
        assertEquals("alac", alac.codec)
        assertEquals(900, alac.bitRateKbps)
        // No stream sent: the list read as m4a, decided by bitrate where there is one.
        assertEquals("m4a", item("""{"Id":"t","Name":"X","Container":"mov,mp4,m4a,3gp,3g2,mj2"}""").toTrack().codec)
        assertEquals("flac", item("""{"Id":"t","Name":"X","Container":"flac"}""").toTrack().codec)
    }

    @Test
    fun `a cover id splits back into its item and picture tag`() {
        assertEquals("al" to "abc", splitCoverId("al:abc"))
        // Cached from before tags were kept: the item alone, no tag.
        assertEquals("al" to null, splitCoverId("al"))
    }

    @Test
    fun `a track with no cover of its own falls back to the album's`() {
        val track = item(
            """{"Id":"t1","Name":"X","AlbumId":"al1","AlbumPrimaryImageTag":"tag"}""",
        )
        assertEquals("al1:tag", track.imageId())
    }

    @Test
    fun `favourites and play counts come off the user data`() {
        val track = item(
            """
            {
              "Id": "t1",
              "Name": "X",
              "UserData": { "PlayCount": 7, "IsFavorite": true, "LastPlayedDate": "2026-08-15T22:19:08.0000000Z" }
            }
            """.trimIndent(),
        ).toTrack()
        assertEquals(7, track.playCount)
        assertTrue(track.liked)
        assertTrue(track.lastPlayedMs > 0L)
    }

    @Test
    fun `a release date becomes a sortable number`() {
        assertEquals(20260815L, jellyfinDateNumber("2026-08-15T00:00:00.0000000Z"))
        assertEquals(0L, jellyfinDateNumber(null))
        assertEquals(0L, jellyfinDateNumber("nonsense"))
    }

    @Test
    fun `a missing date is zero rather than an exception`() {
        assertEquals(0L, jellyfinDateMs(null))
        assertEquals(0L, jellyfinDateMs(""))
        assertEquals(0L, jellyfinDateMs("2026"))
    }

    @Test
    fun `the item envelope carries the total, which is how paging ends`() {
        val page: JellyfinItems = json.decodeFromString(
            """{"Items":[{"Id":"a","Name":"A"}],"TotalRecordCount":1200}""",
        )
        assertEquals(1, page.items.size)
        assertEquals(1200, page.totalRecordCount)
    }

    @Test
    fun `only music views are offered as libraries`() {
        val views: JellyfinItems = json.decodeFromString(
            """
            {"Items":[
              {"Id":"1","Name":"Music","CollectionType":"music"},
              {"Id":"2","Name":"Films","CollectionType":"movies"},
              {"Id":"3","Name":"Songs","CollectionType":"MUSIC"}
            ]}
            """.trimIndent(),
        )
        assertEquals(listOf("1", "3"), views.musicLibraries().map { it.id })
    }

    @Test
    fun `the authorization header names the client and carries the token`() {
        val anonymous = JellyfinClient.authorization(deviceId = "amp-1")
        assertTrue(anonymous.startsWith("MediaBrowser "))
        assertTrue(anonymous.contains("""Client="Amp""""))
        // Sign-in happens before there is a token, and a Token="" would be sent
        // as a credential the server then rejects.
        assertTrue(!anonymous.contains("Token="))

        val named = JellyfinClient.authorization(product = "Kitchen", token = "abc123", deviceId = "amp-1")
        assertTrue(named.contains("""Client="Kitchen""""))
        assertTrue(named.contains("""Token="abc123""""))
        // The device stays the hardware — two sources are still one phone.
        assertTrue(named.contains("""Device="Light Phone III""""))
    }

    @Test
    fun `a song's own gain comes first, and its album's stands in where it has none`() {
        assertEquals(-7.2f, item("""{"Id":"t","NormalizationGain":-7.2,"AlbumNormalizationGain":-6.1}""").toTrack().gainDb)
        assertEquals(-6.1f, item("""{"Id":"t","AlbumNormalizationGain":-6.1}""").toTrack().gainDb)
        assertNull(item("""{"Id":"t"}""").toTrack().gainDb)
    }

    @Test
    fun `a playlist entry keeps its own id, which is not the song's`() {
        val entry = item("""{"Id":"song1","Name":"X","PlaylistItemId":"entry9"}""")
        assertEquals("song1", entry.id)
        assertEquals("entry9", entry.playlistItemId)
    }

    @Test
    fun `synced lyrics keep their timings and unsynced ones do not`() {
        val synced: JellyfinLyrics = json.decodeFromString(
            """{"Lyrics":[{"Start":10000000,"Text":"one"},{"Start":25000000,"Text":"two"}]}""",
        )
        val timed = synced.toLyrics()!!
        assertTrue(timed.synced)
        assertEquals(listOf(1000L, 2500L), timed.lines.map { it.timeMs })

        val plain: JellyfinLyrics = json.decodeFromString("""{"Lyrics":[{"Text":"one"},{"Text":" "}]}""")
        assertEquals(Lyrics(listOf(LyricLine(null, "one")), synced = false), plain.toLyrics())
        assertNull(json.decodeFromString<JellyfinLyrics>("""{"Lyrics":[]}""").toLyrics())
    }

    @Test
    fun `a lyrics offset in ticks shifts every line, positive showing the words sooner`() {
        val sooner: JellyfinLyrics = json.decodeFromString(
            """{"Metadata":{"Offset":5000000},""" +
                """"Lyrics":[{"Start":2000000,"Text":"one"},{"Start":25000000,"Text":"two"}]}""",
        )
        assertEquals(listOf(0L, 2000L), sooner.toLyrics()!!.lines.map { it.timeMs })

        val later: JellyfinLyrics = json.decodeFromString(
            """{"Metadata":{"Offset":-2500000},"Lyrics":[{"Start":10000000,"Text":"one"}]}""",
        )
        assertEquals(listOf(1250L), later.toLyrics()!!.lines.map { it.timeMs })

        val none: JellyfinLyrics = json.decodeFromString(
            """{"Metadata":null,"Lyrics":[{"Start":10000000,"Text":"one"}]}""",
        )
        assertEquals(listOf(1000L), none.toLyrics()!!.lines.map { it.timeMs })
    }
}
