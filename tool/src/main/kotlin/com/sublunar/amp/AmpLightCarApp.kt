package com.sublunar.amp

import com.sublunar.amp.data.Track
import com.sublunar.amp.log.Log
import com.thelightphone.sdk.LightSdkApplication
import com.thelightphone.sdk.SealedLightContext
import com.thelightphone.sdk.audio.LightAudio
import com.thelightphone.sdk.audio.lightAudio
import com.thelightphone.sdk.car.LightCarAppHandler
import com.thelightphone.sdk.car.LightCarAppState
import com.thelightphone.sdk.car.LightCarProtocol

/**
 * Amp's endpoint of the Light Car app protocol: exposes now-playing state and
 * transport controls to Light Car's projected Android Auto screen.
 */
object AmpLightCarApp : LightCarAppHandler {
    private const val MAX_ITEMS = 8

    /** Kept so repeated service starts reuse the same headless audio owner. */
    private var headlessAudio: LightAudio? = null

    /** The last library list sent to Light Car, so play_item indexes what the car saw. */
    private var shownItems: List<Track> = emptyList()

    override fun onServiceCreated() {
        runCatching {
            val app = LightSdkApplication.appContext
            val audio = headlessAudio ?: app.lightAudio().also { headlessAudio = it }
            App.ensureHeadless(SealedLightContext(app), audio)
        }.onFailure { Log.w("AmpCar", "headless boot failed") }
        Log.i("AmpCar", "Light Car service ready=${App.isReady}")
    }

    override fun state(): LightCarAppState {
        if (!App.isReady) {
            return LightCarAppState(ready = false, status = "Starting")
        }
        val playback = App.playback
        val track = playback.currentTrack.value
        val playing = playback.isPlaying.value
        val buffering = playback.buffering.value
        val waiting = playback.waitingFor.value
        val status = when {
            waiting != null -> waiting
            buffering -> "Buffering"
            playing -> "Playing"
            track != null -> "Paused"
            else -> "Nothing playing"
        }
        val items = libraryItems()
        shownItems = items
        val activeItem = items.indexOfFirst { it.id == track?.id }
        return LightCarAppState(
            ready = true,
            status = status,
            title = track?.title.orEmpty(),
            subtitle = track?.artist.orEmpty(),
            album = track?.album.orEmpty(),
            playing = playing,
            buffering = buffering,
            hasQueue = track != null,
            positionMs = playback.positionMs.value,
            durationMs = playback.durationMs.value.takeIf { it > 0L } ?: track?.durationMs ?: 0L,
            itemIds = items.map { it.id },
            itemTitles = items.map { it.title },
            itemSubtitles = items.map { it.artist },
            activeItem = activeItem,
            shuffle = playback.shuffle.value,
        )
    }

    override fun onCommand(command: String, itemIndex: Int) {
        Log.i("AmpCar", "command $command index=$itemIndex ready=${App.isReady}")
        if (!App.isReady) return
        val playback = App.playback
        when (command) {
            LightCarProtocol.CMD_TOGGLE -> playback.togglePlayPause()
            LightCarProtocol.CMD_PLAY -> if (!playback.tapPauses.value) playback.togglePlayPause()
            LightCarProtocol.CMD_PAUSE -> if (playback.tapPauses.value) playback.togglePlayPause()
            LightCarProtocol.CMD_NEXT -> playback.next()
            LightCarProtocol.CMD_PREVIOUS -> playback.previous()
            LightCarProtocol.CMD_PLAY_ITEM -> {
                val items = shownItems.takeIf { itemIndex in it.indices } ?: libraryItems()
                if (itemIndex in items.indices) playback.playQueue(items, itemIndex, pickedRow = true)
            }
            LightCarProtocol.CMD_SHUFFLE -> playback.toggleShuffle()
        }
    }

    /** First few library tracks shown and playable directly from the projected app page. */
    private fun libraryItems(): List<Track> =
        runCatching { App.library.fullTracks.value.take(MAX_ITEMS) }.getOrDefault(emptyList())
}
