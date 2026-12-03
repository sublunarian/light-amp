package com.sublunar.amp.source.plex

import com.sublunar.amp.source.serverJson
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

/** Each song's gain from Plex's loudness analysis — see loudnessGain. */
class PlexLoudnessTest {

    private fun song(streams: String): PlexMetadata =
        serverJson.decodeFromString<PlexResponse>(
            """{"MediaContainer":{"Metadata":[{"ratingKey":"1","title":"t","Media":[{"Part":[{"key":"/p","Stream":[$streams]}]}]}]}}""",
        ).container.metadata.single()

    @Test
    fun `the audio stream's gain, written as a string as Plex does`() {
        val s = song("""{"streamType":2,"gain":"-5.13","albumGain":"-6.00","loudness":"-14.21"},{"streamType":4,"key":"/library/streams/9"}""")
        assertEquals(-5.13f, s.loudnessGain)
    }

    @Test
    fun `the album's gain when the song has none, and a number is read too`() {
        assertEquals(-6f, song("""{"streamType":2,"albumGain":-6}""").loudnessGain)
    }

    @Test
    fun `nothing when Plex hasn't analysed the song`() {
        assertNull(song("""{"streamType":2,"codec":"flac"}""").loudnessGain)
        assertNull(song("""{"streamType":4,"gain":"-3"}""").loudnessGain)
        assertNull(song("").loudnessGain)
    }
}
