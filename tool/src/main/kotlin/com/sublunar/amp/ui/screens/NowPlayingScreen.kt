package com.sublunar.amp.ui.screens

import com.sublunar.amp.data.primaryAlbumArtist
import com.sublunar.amp.ui.SDK_GREY
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.sublunar.amp.App
import com.sublunar.amp.ui.GREY_ALPHA
import com.sublunar.amp.ui.sdkGreyAlpha
import com.sublunar.amp.art.ArtworkNeed
import com.sublunar.amp.data.LastSection
import com.sublunar.amp.data.Track
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.rememberTapHaptics
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppProgressBar
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.HeaderAction
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.TitleCard
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.components.formatTime
import com.sublunar.amp.ui.components.horizontalScrub
import com.sublunar.amp.ui.components.rememberArtworkLoad
import com.sublunar.amp.ui.components.slowLongPress
import com.sublunar.amp.ui.currentScale
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * What Now Playing shows. Held outside the screen so it outlasts navigating away
 * and back. The screen resets [showQueue] and [coverChrome] on each open.
 */
private object NowPlayingNav {
    /** The queue pane rather than the player. */
    val showQueue = mutableStateOf(false)
    val lyricsOverlay = mutableStateOf(false)

    /**
     * Cover Only: the cover behind the controls.
     *
     * Not a screen of its own: the player draws itself exactly as always and only
     * what is behind it changes, so there is no second copy of the header, seek
     * line and transport to keep in step.
     */
    val coverOnly = mutableStateOf(false)

    /**
     * Whether the controls are up while the cover fills the screen.
     *
     * Not kept across opens, unlike [coverOnly]: hiding them is for a moment's
     * look at a sleeve, and a player that opens with no controls reads as a fault.
     */
    val coverChrome = mutableStateOf(true)

    /** Going full-screen means going to the picture, so the controls step out of its way. */
    fun setCoverOnly(on: Boolean) {
        coverOnly.value = on
        if (on) coverChrome.value = false
    }
}

class NowPlayingScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    /**
     * The player is one of the bar's three destinations, so it records itself
     * while up and hands the section back once it is gone, since only this
     * screen knows when that is — see [LastSection]. Not when a sheet covers it
     * (willHide): the player is still where Amp should reopen.
     */
    override fun willShow() {
        super.willShow()
        LibraryNav.record(LastSection.NOW_PLAYING)
    }

    override fun onScreenDestroy() {
        LibraryNav.record(LastSection.LIBRARY)
    }

    init {
        // A fresh open lands on the controls, not the queue: the pane outlasts a
        // trip into track options, but not leaving the player. Cover Only is kept,
        // as a preference about how the player looks. The controls start out of
        // the way however you got here, and a tap brings them back.
        NowPlayingNav.showQueue.value = false
        NowPlayingNav.coverChrome.value = false
    }

    @Composable
    override fun Content() {
        val track by App.playback.currentTrack.collectAsState()
        val queue by App.playback.queue.collectAsState()
        val index by App.playback.index.collectAsState()
        val showQueue = NowPlayingNav.showQueue.value

        PlayerTheme(library = true) {
            val current = track
            if (current == null) {
                NothingPlaying()
                return@PlayerTheme
            }
            if (showQueue) {
                QueuePlayer(queue, index, onBack = { NowPlayingNav.showQueue.value = false })
            } else {
                ArtPlayer(current)
            }
        }
    }

    /** Reached only by opening the player before anything has been played. */
    @Composable
    private fun NothingPlaying() {
        Column(modifier = Modifier.fillMaxSize()) {
            // Same header as the player, so the way out doesn't move.
            AppHeader(
                onBack = { goBack() },
                title = "Now Playing",
            )
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AppText("Nothing playing", pxSp(LightType.COPY_PX))
            }
        }
    }

    @Composable
    private fun ScrubButton(icon: ImageVector, direction: Int, boxPx: Int, onSkip: () -> Unit) {
        val scope = rememberCoroutineScope()
        val (tick, _) = rememberTapHaptics()
        Box(
            // Fills the cell so tap-to-skip and hold-to-scrub get the whole square.
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    // On the finger landing, as the SDK's buttons click.
                    tick()
                    var scrubbing = false
                    val hold = scope.launch {
                        delay(SCRUB_HOLD_MS)
                        scrubbing = true
                        while (isActive) {
                            val pos = App.playback.positionMs.value
                            val dur = App.playback.durationMs.value
                            if (dur > 0) App.playback.seekTo((pos + direction * SCRUB_STEP_MS).coerceIn(0L, dur))
                            delay(SCRUB_REPEAT_MS)
                        }
                    }
                    waitForUpOrCancellation()
                    hold.cancel()
                    if (!scrubbing) onSkip()
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(icon, size = px(boxPx))
        }
    }

    /**
     * The player: a header over the cover, with the controls below it.
     *
     * Below the header nothing is stacked: each control is anchored to the bottom
     * of the screen at the depth the design gives it (see [Band]), so a font-metric
     * change above can't move them.
     *
     * Cover Only is this same page with the sleeve moved out of its panel to fill
     * everything under the header. The controls dim, gain a wash to be read
     * against, and a tap can put them away.
     */
    @Composable
    private fun ArtPlayer(current: Track) {
        val artworkHidden by App.hideNowPlayingArtwork.collectAsState()
        // Parked (see PlaybackController.waitingFor) or buffering: a line says
        // so, or the screen looks like a paused player and gets tapped again.
        // Under a cover it's the credit's; with none, the album's at the bottom.
        val waiting by App.playback.waitingFor.collectAsState()
        val buffering by App.playback.buffering.collectAsState()
        val status = waiting ?: if (buffering) "Buffering…" else null
        val credit = status ?: current.artist
        // Decoded at the panel's own width, which a full-bleed cover fills, and
        // fetched wherever the music itself is — see ArtworkNeed.
        val cover = rememberArtworkLoad(
            current.coverArtId.takeUnless { artworkHidden },
            currentScale().windowWidthPx,
            ArtworkNeed.FOCUSED,
        )
        // Covers hidden, or a track without one: the same page either way.
        val noCover = artworkHidden || (cover.settled && cover.image == null)
        val lyrics = NowPlayingNav.lyricsOverlay.value
        // With no cover the track takes the panel. Lyrics want the whole panel,
        // so then the title stays in the header.
        val heroTitle = noCover && !lyrics
        // Either of these leaves nothing to put behind the controls: no cover at
        // all, or the lyrics in its place.
        val coverOnly = NowPlayingNav.coverOnly.value && !noCover && !lyrics
        val chrome = NowPlayingNav.coverChrome.value

        Column(modifier = Modifier.fillMaxSize()) {
            // The same header as every other page, with the track card in the
            // title's place. Kept on black explicitly: the stage below may be a
            // full-bleed cover.
            Box(modifier = Modifier.background(LightThemeTokens.colors.background)) {
                AppHeader(
                    onBack = { goBack() },
                    // Nothing in the card's place in hero mode, where the
                    // title lives on the stage instead — see heroTitle.
                    titleContent = if (heroTitle) null else ({ TitleCard(current.title, credit, bottomColour = SDK_GREY) }),
                    rightAction = HeaderAction(AppIcons.More) { openOptions(current.id, hasCover = !noCover, coverOnly) },
                )
            }
            Box(modifier = Modifier.fillMaxSize()) {
                Stage(
                    current,
                    cover.image,
                    fullBleed = coverOnly,
                    // A tap puts the controls away and brings them back. The long
                    // press that opened the cover closes it. A plain tap toggling
                    // the cover itself was too easy on a phone meant to be light.
                    onTap = { if (coverOnly) NowPlayingNav.coverChrome.value = !chrome },
                    onLongPress = { NowPlayingNav.setCoverOnly(!coverOnly) },
                )
                if (heroTitle) TitleBlock(current, status)
                if (!coverOnly || chrome) {
                    // On the cover everything steps back a little, but by less
                    // than the secondary row on black: over a picture it has to
                    // stay legible — see ON_COVER_ALPHA.
                    val dim = if (coverOnly) ON_COVER_ALPHA else DIM_ALPHA
                    if (coverOnly) ControlScrim()
                    // A new song starts the line afresh, its drag dropped.
                    key(current.id) { SeekBand(alpha = if (coverOnly) ON_COVER_ALPHA else 1f) }
                    TransportRow()
                    // The SDK's own grey, a step lighter than the page's text.
                    SecondaryRow(current, alpha = if (coverOnly) dim else sdkGreyAlpha())
                }
            }
        }
    }

    /**
     * The wash the controls sit on once the cover is behind them: there to stop
     * white-on-white, not to dim the picture, so it has faded out a little above
     * the seek line.
     */
    @Composable
    private fun BoxScope.ControlScrim() {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(px(SCRIM_H_PX))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            LightThemeTokens.colors.background.copy(alpha = SCRIM_ALPHA),
                        ),
                    ),
                ),
        )
    }

    /**
     * The cover, or the lyrics in its place.
     *
     * [fullBleed] is Cover Only: the sleeve leaves its panel for the whole area
     * under the header. On the LP3 that area is square, so the cover fills it
     * exactly, which is also why the header stays put in this mode.
     */
    @Composable
    private fun BoxScope.Stage(
        current: Track,
        image: ImageBitmap?,
        fullBleed: Boolean,
        onTap: () -> Unit,
        onLongPress: () -> Unit,
    ) {
        // Lyrics take the cover's place rather than sitting over it: a wash dark
        // enough to read against hides most of the sleeve anyway.
        val panel = if (fullBleed) {
            Modifier.matchParentSize()
        } else {
            // Everything above the controls rather than a height of its own, so
            // the seek line stays at its depth on any panel.
            Modifier
                .align(Alignment.TopStart)
                .fillMaxSize()
                .padding(bottom = px(COVER_PANEL_END_PX))
                .padding(horizontal = px(INSET_PX))
        }

        if (NowPlayingNav.lyricsOverlay.value) {
            LyricsOverlay(current, panel)
            return
        }
        if (image == null) return
        // The cover square inside the panel: cropping a sleeve to the panel's
        // shape would be worse than the margins. Long-pressing it opens the cover
        // full-screen, as on the album page, and the same press comes back.
        // Square either way, the full-width cover too.
        val corners = RoundedCornerShape(px(PLAYER_COVER_CORNER_PX))
        Box(
            modifier = panel.slowLongPress(onClick = onTap, onLongPress = onLongPress),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // Filling rather than squaring off the height: the same on the
                // LP3, and only this one holds where the area isn't square.
                modifier = if (fullBleed) {
                    Modifier.fillMaxSize().clip(corners)
                } else {
                    Modifier.fillMaxHeight().aspectRatio(1f).clip(corners)
                },
            )
        }
    }

    /**
     * The track, set where the cover would have been: with no artwork the header's
     * small title card reads as a caption for nothing.
     */
    @Composable
    private fun BoxScope.TitleBlock(current: Track, status: String?) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxSize()
                .padding(bottom = px(PANEL_END_PX)),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = px(INSET_PX)),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Artist above the song, album below it, each one line, cut
                // where too long: only the title takes a second. A status
                // ("Buffering…") stands in for the album. Each line goes where
                // the menu's rows would: the artist and album to their pages
                // (the artist as Go to Artist picks it), the title to Song Info,
                // which has every line whole.
                val artist = current.primaryAlbumArtist()
                HeroLine(
                    current.artist, HERO_SIDE_PX, HERO_SIDE_LINE_PX, dim = true,
                    onClick = { openArtist(artist, Parent.tab(LibraryTab.ARTISTS)) },
                )
                HeroTitle(current.title, onClick = { go { SongInfoScreen(it, current) } })
                HeroLine(
                    status ?: current.album, HERO_SIDE_PX, HERO_SIDE_LINE_PX, dim = true,
                    onClick = current.albumId?.let { id -> { openAlbum(id, Parent.artist(artist)) } },
                )
            }
        }
    }

    /**
     * The song at Heading, over two lines where it needs them and cut off past
     * them, never resized to fit. Its two lines sit as close as the block's
     * other lines do: see HERO_TITLE_WRAP_LINE_PX.
     */
    @Composable
    private fun HeroTitle(text: String, onClick: () -> Unit) {
        if (text.isBlank()) return
        AppText(
            text,
            pxSp(HERO_TITLE_PX),
            lineHeight = pxSp(HERO_TITLE_LINE_PX),
            role = TextRole.Subheading,
            maxLines = HERO_TITLE_LINES,
            align = TextAlign.Center,
            lineHeightOverride = pxSp(HERO_TITLE_WRAP_LINE_PX),
            modifier = Modifier.fillMaxWidth().appClickable(onClick = onClick).padding(vertical = px(HERO_TITLE_PAD_PX)),
        )
    }

    @Composable
    private fun HeroLine(
        text: String,
        sizePx: Int,
        linePx: Int,
        dim: Boolean,
        maxLines: Int = 1,
        onClick: (() -> Unit)? = null,
    ) {
        if (text.isBlank()) return
        AppText(
            text,
            pxSp(sizePx),
            lineHeight = pxSp(linePx),
            role = TextRole.Subheading,
            color = if (dim) SDK_GREY else LightThemeTokens.colors.content,
            // Cut, not scrolled, as the stock tools do; Song Info has it whole.
            maxLines = maxLines,
            align = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().let { if (onClick == null) it else it.appClickable(onClick = onClick) },
        )
    }

    /** Seek line and its clocks, both inset [INSET_PX] from either edge. */
    @Composable
    private fun BoxScope.SeekBand(alpha: Float) {
        val position by App.playback.positionMs.collectAsState()
        val duration by App.playback.durationMs.collectAsState()
        var dragRatio by remember { mutableStateOf<Float?>(null) }
        // The song a scrub began on. Tearing the line down for the next song
        // ends a scrub still held as if the finger lifted: that end must not
        // seek the new song.
        var dragSong by remember { mutableStateOf<String?>(null) }

        val effectiveDuration = if (duration > 0) duration else 1L
        val ratio = dragRatio ?: (position.toFloat() / effectiveDuration).coerceIn(0f, 1f)

        Band(BAR_UP_PX, BAR_HIT_PX) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = px(INSET_PX))
                    .alpha(alpha)
                    .horizontalScrub(
                        onMove = {
                            if (dragRatio == null) dragSong = App.playback.currentTrack.value?.id
                            dragRatio = it
                        },
                        onEnd = { r ->
                            val sameSong = dragSong == App.playback.currentTrack.value?.id
                            if (duration > 0 && sameSong) App.playback.seekTo((r * duration).toLong())
                            dragRatio = null
                            dragSong = null
                        },
                    ),
                contentAlignment = Alignment.CenterStart,
            ) {
                AppProgressBar(ratio)
            }
        }

        // Centred on the band at their own height.
        val clockFit = Modifier.wrapContentHeight(unbounded = true)
        Band(TIME_UP_PX, TIME_ROW_PX) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = px(INSET_PX))
                    .alpha(alpha),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText(
                    formatTime(if (dragRatio != null) (ratio * effectiveDuration).toLong() else position),
                    pxSp(TIME_PX),
                    lineHeight = pxSp(TIME_PX),
                    modifier = clockFit,
                    exact = true,
                    overflow = TextOverflow.Visible,
                )
                Spacer(Modifier.weight(1f))
                AppText(
                    formatTime(duration),
                    pxSp(TIME_PX),
                    lineHeight = pxSp(TIME_PX),
                    modifier = clockFit,
                    exact = true,
                    overflow = TextOverflow.Visible,
                )
            }
        }
    }

    /** Rewind, play/pause, forward: full white, the only undimmed controls. */
    @Composable
    private fun BoxScope.TransportRow() {
        val tapPauses by App.playback.tapPauses.collectAsState()
        Band(TRANSPORT_UP_PX, TRANSPORT_ROW_PX) {
            Slot(SlotAt.FromStart(SIDE_X_PX)) {
                ScrubButton(AppIcons.FastRewind, direction = -1, boxPx = SEEK_BOX_PX) {
                    App.playback.previous()
                }
            }
            Slot(SlotAt.Centre, onClick = { App.playback.togglePlayPause() }) {
                AppIcon(
                    if (tapPauses) AppIcons.Pause else AppIcons.PlayArrow,
                    size = px(PLAY_BOX_PX),
                    // Light's play is centred on its outline; Material's sits right
                    // of centre so the triangle looks centred. The same nudge here.
                    modifier = if (tapPauses) Modifier else Modifier.offset(x = px(PLAY_NUDGE_PX)),
                )
            }
            Slot(SlotAt.FromEnd(SIDE_X_PX)) {
                ScrubButton(AppIcons.FastForward, direction = 1, boxPx = SEEK_BOX_PX) {
                    App.playback.next()
                }
            }
        }
    }

    /** Add, cast and queue: one shared glyph size, all dimmed together. */
    @Composable
    private fun BoxScope.SecondaryRow(current: Track, alpha: Float) {
        val size = px(SECONDARY_BOX_PX)
        val libraryTracks by App.library.tracks.collectAsState()
        val favorite by App.library.favoriteRule.collectAsState()
        // Liked, or rated as high as Favorites asks: a favorite either way.
        val liked = remember(libraryTracks, current, favorite) {
            favorite.of(libraryTracks.firstOrNull { it.id == current.id } ?: current)
        }

        Band(SECONDARY_UP_PX, SECONDARY_ROW_PX) {
            // "+" rather than a heart: liking is one of several ways to file the
            // track. Ringed once it is a favorite, so the button keeps its meaning.
            Slot(SlotAt.FromStart(SIDE_X_PX), onClick = { go { AddActionsScreen(it, current.id) } }) {
                // The plain plus fills only three fifths of its box, so it takes a
                // larger one than the ringed plus, which fills its own.
                AppIcon(
                    if (liked) AppIcons.AddCircle else AppIcons.Add,
                    size = px(if (liked) SECONDARY_BOX_PX else ADD_BOX_PX),
                    modifier = Modifier.alpha(alpha),
                )
            }
            Slot(SlotAt.Centre, onClick = { openOutput() }) {
                AppIcon(AppIcons.Output, size = size, modifier = Modifier.alpha(alpha))
            }
            Slot(
                SlotAt.FromEnd(SIDE_X_PX),
                onClick = { NowPlayingNav.showQueue.value = !NowPlayingNav.showQueue.value },
            ) {
                // On the queue the glyph inverts into a white tile rather than
                // brightening, which would break the row's shared opacity. The
                // alpha wraps the pair, so tile and lines fade together.
                val onQueue = NowPlayingNav.showQueue.value
                Box(
                    modifier = Modifier
                        .alpha(alpha)
                        .size(px(QUEUE_TILE_PX))
                        .then(
                            if (onQueue) {
                                Modifier
                                    .clip(RoundedCornerShape(px(QUEUE_TILE_RADIUS_PX)))
                                    .background(LightThemeTokens.colors.content)
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(
                        AppIcons.FormatListBulleted,
                        size = size,
                        tint = if (onQueue) {
                            LightThemeTokens.colors.background
                        } else {
                            LightThemeTokens.colors.content
                        },
                    )
                }
            }
        }
    }

    /**
     * A full-width band whose *centre* lands [centreUpPx] above the bottom of the
     * screen. Bottom-anchored, so the depths in the design survive any change to
     * what is above them.
     */
    @Composable
    private fun BoxScope.Band(
        centreUpPx: Int,
        heightPx: Int,
        content: @Composable BoxScope.() -> Unit,
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(y = -px(centreUpPx - heightPx / 2))
                .fillMaxWidth()
                .height(px(heightPx)),
            content = content,
        )
    }

    /** Where a [Slot] sits across its band: a distance in from either edge, or the middle. */
    private sealed interface SlotAt {
        data class FromStart(val px: Int) : SlotAt
        data class FromEnd(val px: Int) : SlotAt
        data object Centre : SlotAt
    }

    /**
     * A control centred within a [Band] at [at].
     *
     * Anchored to an edge or to the centre rather than put at an x across the
     * screen, so the right-hand control mirrors the left on any width without
     * the screen's own width appearing anywhere in the arithmetic.
     */
    @Composable
    private fun BoxScope.Slot(
        at: SlotAt,
        onClick: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        val place = when (at) {
            is SlotAt.FromStart ->
                Modifier.align(Alignment.CenterStart).offset(x = px(at.px - SLOT_W_PX / 2))
            is SlotAt.FromEnd ->
                Modifier.align(Alignment.CenterEnd).offset(x = -px(at.px - SLOT_W_PX / 2))
            SlotAt.Centre -> Modifier.align(Alignment.Center)
        }
        Box(
            modifier = place
                .width(px(SLOT_W_PX))
                .fillMaxHeight()
                // The click belongs to the slot, not the glyph: hung off the icon
                // it would shrink the target to the drawn size.
                .let { if (onClick != null) it.appClickable(onClick = onClick) else it },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }

    private fun openOutput() {
        go { OutputScreen(it) }
    }

    private fun openOptions(
        trackId: String,
        hasCover: Boolean,
        /** Passed in rather than read again: the player has already decided it. */
        coverOnly: Boolean,
    ) {
        go {
            TrackActionsScreen(
                it,
                trackId,
                fromPlayer = true,
                // Only with a cover to enlarge. In Cover Only it is the way back
                // out too: the hold on the cover is invisible, the menu isn't.
                // The full cover and the lyrics take the same place, so asking for
                // one puts the other away.
                onShowArtwork = if (hasCover) {
                    {
                        goBack()
                        if (!coverOnly) NowPlayingNav.lyricsOverlay.value = false
                        NowPlayingNav.setCoverOnly(!coverOnly)
                    }
                } else {
                    null
                },
                artworkShowing = coverOnly,
                lyricsShowing = NowPlayingNav.lyricsOverlay.value,
                onToggleLyrics = {
                    val show = !NowPlayingNav.lyricsOverlay.value
                    NowPlayingNav.lyricsOverlay.value = show
                    if (show) {
                        NowPlayingNav.showQueue.value = false
                        NowPlayingNav.setCoverOnly(false)
                    }
                },
            )
        }
    }
}

// Geometry, in canvas pixels. Every depth is measured up from the bottom of the
// screen and every x in from the nearer edge, as the design states them, so a
// number can be checked against the design with a ruler. Nothing states the
// screen's own size: another panel gets the same controls at the same depths
// and a cover sized to the rest.

/** The clocks under the seek line: the title card's artist size (see TitleCard). */
private const val TIME_PX = 38


/** The block that stands in for the cover when artwork is off: see HeroTitle. */
private const val HERO_TITLE_PX = LightType.HEADING_PX
private const val HERO_TITLE_LINE_PX = LightType.HEADING_LINE_PX
private const val HERO_TITLE_LINES = 2

/** The player's cover's corner, small or full-width: square, as the sleeve is. */
private const val PLAYER_COVER_CORNER_PX = 0


/**
 * The SDK's Subheading line is 106px on the LP3, which left 50px between a
 * wrapped title's lines against about 30 between the block's other lines. The
 * title's line is set to 86 instead, and the 10px that takes from above and below
 * it is padded back, so it sits from the artist and album as before.
 */
private const val HERO_TITLE_WRAP_LINE_PX = 86
private const val HERO_TITLE_PAD_PX = 10
private const val HERO_SIDE_PX = LightType.FINE_PX
private const val HERO_SIDE_LINE_PX = LightType.FINE_LINE_PX

/**
 * What the controls take at the foot of the player; the panel the lyrics and a
 * small cover fill is everything above it. Clears the seek line's band, which
 * starts 400px up, by a little.
 */
private const val PANEL_END_PX = 420

/**
 * The cover's panel ends higher than the controls need, leaving the seek line
 * more air: the 1080px stage less 440 leaves the cover that fills it 640px on the
 * LP3, sixteen grid units, and it still scales with the panel on any other.
 */
private const val COVER_PANEL_END_PX = 440

/** Depths above the bottom of the screen. */
private const val BAR_UP_PX = 360
private const val TIME_UP_PX = 320
private const val TRANSPORT_UP_PX = 240

/** The secondary row in the middle of a bar the library's pages' height, 160px. */
private const val SECONDARY_UP_PX = 80

/**
 * Band heights, sized so the touchable ones tile without overlapping: the seek
 * line owns 320–400, the transport 170–310 and the secondary row 30–130.
 */
private const val BAR_HIT_PX = 80
private const val TIME_ROW_PX = 44
private const val TRANSPORT_ROW_PX = 140
private const val SECONDARY_ROW_PX = 100

/** Horizontal placement: outer controls 280px in, clocks and seek line 80px in. */
private const val SIDE_X_PX = 280
private const val INSET_PX = 80
private const val SLOT_W_PX = 200

/**
 * Icon boxes, every one a multiple of 3px so each is a whole number of dp too:
 * a fractional dp puts the glyph's edges between pixels and its strokes go soft.
 * The ink is smaller than its box (play and pause fill 14/24 of it, the double
 * arrows 12/24, the bottom row's glyphs 18/24). The comments give what a ruler
 * finds on screen.
 */
/**
 * LightOS's transport glyphs fill their box, so the boxes are the ink: play and
 * pause 80px tall, the skip arrows 87 by 52px, as much ink as the Material pair
 * they replaced (measured on the phone).
 */
private const val PLAY_BOX_PX = 80
private const val SEEK_BOX_PX = 87

/** How far right of centre play sits so the triangle looks centred, as Material's did. */
private const val PLAY_NUDGE_PX = 8

/**
 * Add, cast and queue at an album page's sizes: its shuffle's box, which the
 * ringed plus shares (a 56px ring), and its plain plus's, which the plus fills
 * three fifths of (44px). Measured on the phone.
 */
private const val SECONDARY_BOX_PX = 57
private const val ADD_BOX_PX = 74

/** The tile the queue glyph inverts into while that page is on screen. */
private const val QUEUE_TILE_PX = 70
private const val QUEUE_TILE_RADIUS_PX = 6

/** Transport is full white; everything else on black is knocked back to the grey. */
private const val DIM_ALPHA = GREY_ALPHA

/**
 * The same controls standing on a sleeve rather than on black: over a picture
 * they have to hold their own, and the wash only does half that job. The
 * transport stays the only thing at full strength.
 */
private const val ON_COVER_ALPHA = 0.75f

/**
 * The wash under the controls in Cover Only, and how solid it gets at the very
 * bottom. 520px clears the seek line's band (400px up), so the gradient has run
 * out before it reaches anything.
 */
private const val SCRIM_H_PX = 520
private const val SCRIM_ALPHA = 0.82f

/** Scrubbing: how long a hold takes to start it, how often it steps, and how far. */
private const val SCRUB_HOLD_MS = 300L
private const val SCRUB_REPEAT_MS = 250L
private const val SCRUB_STEP_MS = 5_000L
