package com.sublunar.amp.ui.screens

import com.sublunar.amp.data.RowMark
import com.sublunar.amp.ui.SDK_GREY
import com.sublunar.amp.data.shuffled
import com.sublunar.amp.data.workTitles
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.App
import com.sublunar.amp.art.ArtworkNeed
import com.sublunar.amp.data.Album
import com.sublunar.amp.data.Track
import com.sublunar.amp.data.among
import com.sublunar.amp.data.primaryAlbumArtist
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ArtworkTile
import com.sublunar.amp.ui.components.CenteredNote
import com.sublunar.amp.ui.components.HeaderAction
import com.sublunar.amp.ui.components.HeaderOverPage
import com.sublunar.amp.ui.components.headerTakesOverPx
import com.sublunar.amp.ui.components.HEADER_BAR_PX
import com.sublunar.amp.ui.components.NumberedRow
import com.sublunar.amp.ui.components.GlyphPlayRow
import com.sublunar.amp.ui.components.GLYPH_PLAY_ROW_PX
import com.sublunar.amp.ui.components.LIST_EDGE_PX
import com.sublunar.amp.ui.components.SCROLLBAR_LANE_PX
import com.sublunar.amp.ui.components.ROW_TITLE_LINE_PX
import com.sublunar.amp.ui.components.ROW_TITLE_PX
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.SelectionHeader
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.components.formatRunTime
import com.sublunar.amp.ui.components.formatTime
import com.sublunar.amp.ui.components.rememberArtworkLoad
import com.sublunar.amp.ui.components.rememberListAnchor
import com.sublunar.amp.ui.components.rememberNumberColumn
import com.sublunar.amp.ui.components.rememberSelection
import com.sublunar.amp.ui.components.rowClickable
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity

class AlbumDetailScreen(
    sealed: SealedLightActivity,
    private val albumId: String,
    /** Opened under Downloaded: its downloaded songs only — see [downloadedIdsIf]. */
    private val downloaded: Boolean = false,
) : AmpScreen<Unit>(sealed), LinkedPage {

    override val place = albumPlace(albumId, downloaded)

    /** On the screen, which outlives its composition (the SDK disposes it under a pushed page). */
    private var refreshed = false

    @Composable
    override fun Content() {
        val albums by App.library.albums.collectAsState()
        val album = remember(albums, albumId) { albums.firstOrNull { it.id == albumId } }
        val current by App.playback.currentTrack.collectAsState()
        val artworkHidden by App.hideAlbumPageArtwork.collectAsState()
        // The lists' mark beside each song, in their margin; with none chosen, the songs keep the room.
        val trackMarks = App.settings.rowMark.state.collectAsState().value != RowMark.NONE
        val downloadedIds by App.library.downloadedTrackIds.collectAsState()
        // Likes changed since the songs were read: see LibraryRepository.songLikes.
        val songLikes by App.library.songLikes.collectAsState()
        val favoriteRule by App.library.favoriteRule.collectAsState()

        var whole by remember(albumId) { mutableStateOf<List<Track>?>(null) }
        val onPhone = downloadedIdsIf(downloaded)
        val tracks = remember(whole, onPhone) { whole?.among(onPhone) }
        LaunchedEffect(albumId) {
            whole = App.library.getAlbumTracks(albumId)
            // Once per visit, not on every return from a page opened over it.
            if (!refreshed) {
                refreshed = true
                App.library.refreshAlbumTracks(albumId)?.let { whole = it }
            }
        }

        val selection = rememberSelection(place)
        // A row above the tracks only where there is a card: an album opened
        // from a playlist or a radio track can be missing from the album list.
        val card = album?.takeIf { !selection.active }
        val listState = rememberListAnchor(place, headerCount = if (card != null) 1 else 0)
        // Loaded here for the page, the card and its actions: a record with no
        // cover has nothing behind the header, and its card is words alone.
        val cardArtPx = with(LocalDensity.current) { px(COVER_PX).roundToPx() }
        val cover = rememberArtworkLoad(card?.coverArtId.takeUnless { artworkHidden }, cardArtPx, ArtworkNeed.FOCUSED)
        val coverless = artworkHidden || (cover.settled && cover.image == null)
        val bleeds = card != null && !coverless

        // The card names the album, and the header takes the name only once the
        // card's title has scrolled up under it. Unmeasured counts as never
        // reached, so the header doesn't flash the name first.
        var cardTitleBottomPx by remember(albumId) { mutableStateOf(Int.MAX_VALUE) }
        val takesOverPx = headerTakesOverPx(cardTitleBottomPx, bleeds)
        val headerTitleShown by remember(card, takesOverPx) {
            derivedStateOf {
                card == null || listState.firstVisibleItemIndex > 0 ||
                    listState.firstVisibleItemScrollOffset >= takesOverPx
            }
        }

        val albumTitle = album?.title ?: "Album"
        val selectionBar = @Composable {
            SelectionBar(selection) {
                openSelectionActions(selection.pick(tracks.orEmpty()) { it.id }, selection)
            }
        }
        LibrarySubPage(bar = selectionBar.takeIf { selection.active }) {
            HeaderOverPage(
                bleeds = bleeds,
                solid = headerTitleShown,
                header = {
                    if (selection.active) {
                        SelectionHeader(selection)
                    } else {
                        AppHeader(
                            onBack = { goBack() },
                            // The album's name alone: the artist is in the card below.
                            title = albumTitle.takeUnless { downloaded },
                            titleContent = downloadedTitle(albumTitle, downloaded),
                            // The card's actions do for a menu. With no card, the album's
                            // own: the same as a long-press on its row.
                            rightAction = if (card != null) {
                                null
                            } else {
                                HeaderAction(
                                    AppIcons.Sort,
                                    onLongClick = { go { SettingsScreen(it) } },
                                ) {
                                    go { AlbumActionsScreen(it, albumId, fromAlbumPage = true, downloaded = downloaded) }
                                }
                            },
                            titleShown = headerTitleShown,
                        )
                    }
                },
            ) {
                val list = tracks
                if (list == null) {
                    CenteredNote("Loading…")
                } else {
                    // Credits show only where the tracks' own artists vary, and then only
                    // on the tracks that aren't the album artist's, as a printed tracklist
                    // credits its guests. Varied is judged among the tracks, not against
                    // the album: a classical record's tracks can all carry the composer
                    // while the album credits the performer, and then every track shows it.
                    val varied = remember(list) {
                        list.map { it.artist.trim().lowercase() }.distinct().size > 1
                    }
                    val albumArtist = album?.artist?.trim()?.lowercase()
                    val numbers = remember(list) { list.mapIndexed { i, t -> t.trackNumber ?: (i + 1) } }
                    // A classical album's shared work said once over its tracks.
                    val works = remember(list) { workTitles(list.map { it.title }) }
                    val numberColumn = rememberNumberColumn(numbers)
                    // A record on more than one disc lists each under its own heading.
                    val discs = remember(list) { list.mapNotNull { it.discNumber }.distinct() }
                    // The bar only while the page moves, as the album grid's.
                    ScrollableList(
                        state = listState,
                        fadingBar = true,
                        barTopPx = if (bleeds) HEADER_BAR_PX else 0,
                    ) {
                        if (card != null) {
                            // The card and its actions as one item, which the list's
                            // anchor counts as its header.
                            item {
                                // Whoever the record is filed under, as a song's Go to Artist.
                                val onArtist = {
                                    openArtist(
                                        list.firstOrNull()?.primaryAlbumArtist() ?: card.artist,
                                        Parent.tab(LibraryTab.ARTISTS),
                                        downloaded = downloaded,
                                    )
                                }
                                Column {
                                    if (coverless) {
                                        TextCard(card, onArtist) { cardTitleBottomPx = it }
                                    } else {
                                        CoverCard(card, cover.image, onArtist) { cardTitleBottomPx = it }
                                    }
                                    if (list.isNotEmpty()) {
                                        GlyphPlayRow(
                                            liked = App.library.favoriteRule.collectAsState().value.of(card),
                                            onAdd = { go { AlbumAddScreen(it, card.id, list, whole.orEmpty()) } },
                                            onPlay = { playWhole(list) },
                                            onShuffle = { playWhole(shuffled(list)) },
                                            heightPx = if (coverless) GLYPH_PLAY_ROW_PX else COVER_GLYPH_ROW_PX,
                                        )
                                        if (coverless) Spacer(Modifier.height(px(GLYPHS_TO_TRACKS_PX)))
                                    }
                                }
                            }
                        }
                        itemsIndexed(list, key = { _, t -> t.id }) { index, track ->
                            val disc = track.discNumber
                            val newDisc = discs.size > 1 && disc != null && (index == 0 || list[index - 1].discNumber != disc)
                            if (newDisc) {
                                // On the numbers' edge, the list's own, as the totals line closing the list is.
                                SectionLabel("Disc $disc", dim = false, startPx = 0)
                            }
                            val work = works[index]
                            // Again on a new disc, so a work that runs across both is named on each.
                            if (work.work != null && (index == 0 || newDisc || works[index - 1].work != work.work)) {
                                SectionLabel(work.work, dim = false, startPx = 0)
                            } else if (work.work == null && index > 0 && !newDisc && works[index - 1].work != null) {
                                // Out of the work above it: a heading's room with no words.
                                SectionLabel(" ", dim = false, startPx = 0)
                            }
                            NumberedRow(
                                number = numbers[index],
                                title = work.title,
                                subtitle = when {
                                    !varied -> ""
                                    albumArtist != null && track.artist.trim().lowercase() == albumArtist -> ""
                                    else -> track.artist
                                },
                                detail = formatTime(track.durationMs),
                                current = current?.id == track.id,
                                selected = if (selection.active) track.id in selection.selected else null,
                                coverArtId = track.coverArtId,
                                numberColumn = numberColumn,
                                markLead = trackMarks,
                                downloaded = track.id in downloadedIds,
                                liked = (songLikes[track.id] ?: track.liked) || favoriteRule.rated(track.rating),
                                onClick = {
                                    if (selection.active) {
                                        selection.toggle(track.id)
                                    } else {
                                        playFromRow(list, index)
                                    }
                                },
                                onLongClick = {
                                    if (!selection.active) {
                                        openTrackActions(
                                            track.id,
                                            selection,
                                            onAlbumPage = albumId,
                                            downloaded = downloaded,
                                        )
                                    }
                                },
                            )
                        }
                        // The song count and running time close the list; the card keeps the year.
                        if (list.isNotEmpty() && !selection.active) {
                            item {
                                AppText(
                                    albumTotals(album, list, of = whole.orEmpty().size),
                                    pxSp(CARD_SUB_PX),
                                    lineHeight = pxSp(CARD_SUB_LINE_PX),
                                    // The SDK's grey, as the card's artist and year at the page's top.
                                    color = SDK_GREY,
                                    maxLines = 1,
                                    exact = true,
                                    modifier = Modifier.padding(
                                        top = px(TOTALS_TOP_PX),
                                        bottom = px(TOTALS_BOTTOM_PX),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * The album's name over [maxLines], cut off past them: at the header's size
     * under a cover, a step up from it without one ([large]), where the name has
     * the page's top to itself. Its bottom edge is where the header
     * takes over; [onLines] reports how many lines it took.
     */
    @Composable
    private fun CardTitle(
        title: String,
        maxLines: Int,
        onTitleBottom: (Int) -> Unit,
        large: Boolean = false,
        onLines: (Int) -> Unit = {},
    ) {
        AppText(
            title,
            pxSp(if (large) LightType.COPY_PX else ROW_TITLE_PX),
            lineHeight = pxSp(if (large) LightType.COPY_LINE_PX else ROW_TITLE_LINE_PX),
            role = if (large) TextRole.Copy else TextRole.Fine,
            maxLines = maxLines,
            align = TextAlign.Center,
            exact = true,
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { onTitleBottom(it.boundsInParent().bottom.toInt()) },
            onTextLayout = { onLines(it.lineCount) },
        )
    }

    /**
     * The record at the head of its track list: its cover over its title, artist
     * and year, centred on the screen as [TextCard] is, which a record with no
     * cover has instead. Its actions are under it: see [GlyphPlayRow].
     */
    @Composable
    private fun CoverCard(album: Album, cover: ImageBitmap?, onArtist: () -> Unit, onTitleBottom: (Int) -> Unit) {
        // The title has first claim on the room: a title on its last line
        // leaves the artist one.
        var titleLines by remember(album.id) { mutableStateOf(1) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = px(SCROLLBAR_LANE_PX - LIST_EDGE_PX),
                    bottom = px(COVER_TEXT_TO_GLYPHS_PX),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ArtworkTile(
                cover,
                size = px(COVER_PX),
                fallback = AppIcons.Album,
                // Held, not tapped, like every artwork in the app: a tap at the
                // top of a list scrolled past constantly would open it by accident.
                modifier = Modifier.rowClickable(
                    onClick = {},
                    onLongClick = { go { AlbumArtworkScreen(it, album.id) } },
                ),
            )
            Spacer(Modifier.height(px(COVER_TO_TEXT_PX)))
            CardTitle(
                album.title,
                maxLines = CARD_TITLE_LINES,
                onTitleBottom = onTitleBottom,
            ) { titleLines = it }
            Spacer(Modifier.height(px(CARD_LINE_GAP_PX)))
            ArtistLink(onArtist) {
                AppText(
                    album.artist,
                    pxSp(CARD_SUB_PX),
                    lineHeight = pxSp(CARD_SUB_LINE_PX),
                    role = TextRole.Copy,
                    color = SDK_GREY,
                    align = TextAlign.Center,
                    maxLines = if (titleLines >= CARD_TITLE_LINES) 1 else CARD_ARTIST_LINES,
                    exact = true,
                )
                CardYear(album, CARD_LINE_GAP_PX)
            }
        }
    }

    @Composable
    private fun CardYear(album: Album, gapPx: Int) {
        val year = album.year ?: return
        Spacer(Modifier.height(px(gapPx)))
        AppText(
            year.toString(),
            pxSp(CARD_SUB_PX),
            lineHeight = pxSp(CARD_SUB_LINE_PX),
            color = SDK_GREY,
            align = TextAlign.Center,
            maxLines = 1,
            exact = true,
        )
    }

    /**
     * The card with artwork turned off, or for a record with no cover: the title
     * and credit wrap as far as they need, both a step up from those under a cover. Centred on the screen, under the
     * header's title: the list's right edge keeps the scroll bar's lane, so the
     * card keeps the same on its left.
     */
    @Composable
    private fun TextCard(album: Album, onArtist: () -> Unit, onTitleBottom: (Int) -> Unit) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = px(SCROLLBAR_LANE_PX - LIST_EDGE_PX), bottom = px(CARD_TO_GLYPHS_PX)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CardTitle(album.title, maxLines = Int.MAX_VALUE, onTitleBottom = onTitleBottom, large = true)
            Spacer(Modifier.height(px(TEXT_CARD_LINE_GAP_PX)))
            ArtistLink(onArtist) {
                AppText(
                    album.artist,
                    pxSp(LightType.FINE_PX),
                    lineHeight = pxSp(LightType.FINE_LINE_PX),
                    role = TextRole.Fine,
                    color = SDK_GREY,
                    align = TextAlign.Center,
                    exact = true,
                )
                CardYear(album, TEXT_CARD_LINE_GAP_PX)
            }
        }
    }

    /** The card's credit and year, which open the artist: the year only widens what a finger can hit. */
    @Composable
    private fun ArtistLink(onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
        Column(
            modifier = Modifier.appClickable(onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }

    /** From the top, even where its first song is playing, which a tap on its row would only open. */
    private fun playWhole(songs: List<Track>) {
        App.playback.playQueue(songs, 0)
        go { NowPlayingScreen(it) }
    }

    /** N songs · total running time, skipping a length that isn't known. */
    private fun albumTotals(album: Album?, tracks: List<Track>, of: Int): String {
        val songs = if (tracks.isNotEmpty() || album == null) tracks.size else album.songCount
        val lengthMs = if (tracks.isNotEmpty() || album == null) tracks.sumOf { it.durationMs } else album.durationMs
        return listOfNotNull(
            if (songs < of) "$songs of $of songs" else "$songs ${if (songs == 1) "song" else "songs"}",
            formatRunTime(lengthMs).takeIf { lengthMs > 0 },
        ).joinToString(" · ")
    }
}

/** The song count and running time's line, under the last track. */
private const val TOTALS_TOP_PX = 32
private const val TOTALS_BOTTOM_PX = 48

/**
 * Without a cover, above and below an album's actions: within a few pixels of the air an
 * artist's have, and so that with a one-line title and artist
 * exactly three tracks' rows are left under them.
 */
private const val CARD_TO_GLYPHS_PX = 30
private const val GLYPHS_TO_TRACKS_PX = 31

/**
 * An album's cover, as large as an artist's photo and like it from the top of the
 * screen, behind the header, with its text and actions under it. The actions are
 * about as far from what is above and below them as an artist's, 94px. With a
 * one-line title and artist one track shows whole under them and then 86px of the
 * next one's row, a sign there is more: its title's tails end at 79, and its
 * length starts at 92, so neither is cut through.
 */
private const val COVER_PX = 400
private const val COVER_TO_TEXT_PX = 32
private const val COVER_TEXT_TO_GLYPHS_PX = 23
private const val COVER_GLYPH_ROW_PX = 202

/**
 * Under a cover, the title wraps this far and the credit this far before each
 * is cut off, the credit to one line under a title that takes all of its.
 * Without one, neither is cut off.
 */
private const val CARD_TITLE_LINES = 3
private const val CARD_ARTIST_LINES = 2

/** The card's credit and year: the SDK's detail size on its natural line. */
private const val CARD_SUB_PX = LightType.DETAIL_PX
private const val CARD_SUB_LINE_PX = 50

/**
 * The same air between title, credit and year: the leading of the title's own
 * SDK type (its line less its size), fine's under a cover and copy's without one.
 */
private const val CARD_LINE_GAP_PX = LightType.FINE_LINE_PX - LightType.FINE_PX
private const val TEXT_CARD_LINE_GAP_PX = LightType.COPY_LINE_PX - LightType.COPY_PX

