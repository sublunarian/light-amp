package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Spacer
import com.sublunar.amp.ui.components.LIST_LEAD_PX
import com.sublunar.amp.ui.components.rememberListAnchor
import com.sublunar.amp.ui.components.LIST_EDGE_PX
import com.sublunar.amp.ui.components.SCROLLBAR_LANE_PX
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.LightType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.derivedStateOf
import com.sublunar.amp.data.ArtistCredit
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sublunar.amp.App
import com.sublunar.amp.data.Album
import com.sublunar.amp.data.ArtistAlbumOrder
import com.sublunar.amp.data.ReleaseType
import com.sublunar.amp.data.Track
import com.sublunar.amp.data.among
import com.sublunar.amp.data.nameKey
import com.sublunar.amp.data.shuffled
import com.sublunar.amp.ui.components.ActionList
import com.sublunar.amp.ui.components.AlbumGrid
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcon
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.EmptyState
import com.sublunar.amp.ui.components.GlyphPlayRow
import androidx.compose.foundation.layout.Column
import com.sublunar.amp.ui.components.rowClickable
import com.sublunar.amp.ui.components.ROW_H_PX
import com.sublunar.amp.ui.components.ROW_TITLE_LINE_PX
import com.sublunar.amp.ui.components.rowTitleStartPx
import com.sublunar.amp.ui.pxSp
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ROW_TYPE
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import com.sublunar.amp.ui.px
import androidx.compose.foundation.layout.padding
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SelectionHeader
import com.sublunar.amp.ui.components.ShuffleRow
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.components.TrackRow
import com.sublunar.amp.ui.components.rememberGridAnchor
import com.sublunar.amp.art.ArtworkNeed
import com.sublunar.amp.ui.components.ArtworkTile
import com.sublunar.amp.ui.components.TabGlyphs
import com.sublunar.amp.ui.components.rememberArtworkLoad
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.ImageBitmap
import com.sublunar.amp.ui.components.BLEED_SPARE_PX
import com.sublunar.amp.ui.components.HEADER_BAR_PX
import com.sublunar.amp.ui.components.HeaderOverPage
import com.sublunar.amp.ui.components.headerTakesOverPx
import com.sublunar.amp.ui.components.GLYPH_PLAY_ROW_PX
import com.sublunar.amp.ui.components.rememberSelection
import com.thelightphone.sdk.SealedLightActivity
import kotlinx.coroutines.launch

/** An artist's page: their discography, with the ways into their songs on top. */
class ArtistDetailScreen(
    sealed: SealedLightActivity,
    private val name: String,
    /** SONG from the Artists list's Artist order: the records their songs are on. */
    private val credit: ArtistCredit = ArtistCredit.ALBUM,
    /** Opened under Downloaded: their downloaded songs and the records those are on — see [downloadedIdsIf]. */
    private val downloaded: Boolean = false,
) : AmpScreen<Unit>(sealed), LinkedPage {

    override val place = artistPlace(name, downloaded)

    /**
     * Popular, a heading that opens them all; under it its first
     * [POPULAR_PREVIEW] songs to play from, each ranked on the list's 72px line
     * with the song set in after it, one line each and no cover: a short list
     * to start from, not a page of its own. The heading
     * stands on that line too, or with the release-type headings where those
     * show ([grouped]). Nothing where the server has no such list, or before it
     * has answered.
     */
    @Composable
    private fun PopularPreview(popular: List<Track>, grouped: Boolean, inGrid: Boolean = false) {
        if (popular.isEmpty()) return
        // Tight over its songs, with as much air under its words as each song has
        // above its own, so heading and songs read at one even spacing.
        val line = ROW_TYPE.titleLinePx
        val headingPx = (ROW_H_PX - line) / 2 + line + (POPULAR_ROW_PX - line) / 2
        val openPopular = { go { ArtistPopularScreen(it, name, downloaded) } }
        if (grouped && App.settings.searchStyleHeadings.state.collectAsState().value) {
            GroupHeading("Popular Songs", first = false, inGrid = inGrid, onClick = openPopular)
        } else {
            HeadingRow(
                "Popular Songs",
                leadPx = if (grouped) 0 else LIST_LEAD_PX,
                tight = true,
                tightHeightPx = headingPx,
                onClick = openPopular,
            )
        }
        popular.take(POPULAR_PREVIEW).forEachIndexed { index, track ->
            TrackRow(
                title = track.title,
                subtitle = "",
                coverArtId = track.coverArtId,
                // Under a heading on the list's line, set in further so they read as its own.
                modifier = Modifier.padding(start = px(if (grouped) 0 else POPULAR_SONG_INDENT_PX)),
                // A preview of what the artist is known for, not a list to keep: no download marks.
                downloaded = false,
                artworkHidden = true,
                onClick = { playFromRow(popular, index) },
                onLongClick = { openTrackActions(track.id, null, onArtistPage = name, downloaded = downloaded) },
                number = index + 1,
                numberOnLine = true,
                oneLinePx = POPULAR_ROW_PX,
            )
        }
    }

    /**
     * At the head of the records, grouped or not: all their songs, to add or play.
     * Where a heading is next ([headed]) its own room is the gap under them.
     * [sparePx] is more air around them, half above and half below.
     * Popular is at the page's end — see [PopularPreview].
     */
    @Composable
    private fun PlayShortcuts(
        songs: List<Track>,
        /** Everything of theirs, downloaded or not: what the "+" sheet downloads. */
        theirs: List<Track>,
        records: List<Album>,
        headed: Boolean,
        sparePx: Int,
    ) {
        // One block, the gap under it included: a grid cell lays its parts over
        // each other, where a list's item stacks them.
        // A favorite either way: liked, or rated at Favorite Ratings or over.
        val favorite by App.library.favoriteRule.collectAsState()
        val liked = name in App.library.likedArtistNames.collectAsState().value ||
            favorite.rated(favorite.artistRatings[name] ?: 0)
        Column {
            GlyphPlayRow(
                liked = liked,
                onAdd = {
                    go { ArtistAddScreen(it, name, inOrderOf(records, songs), inOrderOf(records, theirs), credit) }
                },
                onPlay = { playAll(inOrderOf(records, songs)) },
                onShuffle = { playAll(shuffled(inOrderOf(records, songs))) },
                heightPx = GLYPH_PLAY_ROW_PX + sparePx,
            )
            if (!headed) Spacer(Modifier.height(px(PLAY_ROW_GAP_PX)))
        }
    }

    /** Their [songs] record by record, as the page lists [records], each in disc and track order. */
    private fun inOrderOf(records: List<Album>, songs: List<Track>): List<Track> {
        val place = records.withIndex().associate { it.value.id to it.index }
        return songs.sortedWith(
            compareBy({ place[it.albumId] ?: records.size }, { it.discNumber ?: 0 }, { it.trackNumber ?: 0 }),
        )
    }

    /**
     * Their photo, or null for none: artwork off, the phone's own music, or an artist the server has no picture of. One still loading is not null, so its
     * circle holds the page's place.
     */
    @Composable
    private fun rememberPhoto(): ArtistPhoto? {
        val artworkHidden by App.hideArtistPhoto.collectAsState()
        val wanted = App.source.collectAsState().value.hasServer && !artworkHidden
        // The lists ask for the pictures only where they show them.
        LaunchedEffect(wanted) { if (wanted) App.library.primeArtistImages() }
        val artists by App.library.artists(credit).collectAsState()
        val imageId = remember(artists) { artists.firstOrNull { it.name == name }?.imageId }
        val sizePx = with(LocalDensity.current) { px(ARTIST_PHOTO_PX).roundToPx() }
        val photo = rememberArtworkLoad(imageId.takeIf { wanted }, sizePx, ArtworkNeed.FOCUSED)
        if (!wanted || imageId == null || (photo.image == null && photo.settled)) return null
        // Held, not tapped, as an album's cover is.
        return ArtistPhoto(photo.image) { go { ArtistPhotoScreen(it, name, imageId) } }
    }

    private fun playAll(songs: List<Track>) {
        if (songs.isEmpty()) return
        App.playback.playQueue(songs, 0, name = name)
        go { NowPlayingScreen(it) }
    }

    @Composable
    override fun Content() {
        val tracks by App.library.tracks.collectAsState()
        val albums by App.library.albums.collectAsState()
        // Apart from the narrowing, so a finished download isn't a pass over the library.
        val theirs = remember(tracks, name) { App.library.tracksForArtist(name, credit) }
        val onPhone = downloadedIdsIf(downloaded)
        val songs = remember(theirs, onPhone) { theirs.among(onPhone) }
        val artistAlbums = remember(songs, albums) { App.library.albumsOf(songs) }
        val downloadedAlbums by App.library.downloadedAlbumIds.collectAsState()

        // Empty where the server has none (Navidrome needs Last.fm set up).
        // Not asked for where the source has no such list.
        val offered = App.source.collectAsState().value.supportsPopularSongs
        var topSongs by remember(name) { mutableStateOf<List<Track>>(emptyList()) }
        val showPopular by App.settings.showPopularSongs.state.collectAsState()
        LaunchedEffect(name, offered, showPopular) {
            if (offered && showPopular) topSongs = App.library.topSongsForArtist(name)
        }
        val popular = if (showPopular) topSongs.among(onPhone) else emptyList()

        val grid = App.artistAlbumGrid.collectAsState().value
        val order by App.settings.artistAlbumOrder.state.collectAsState()
        val reversed by App.settings.artistAlbumOrderReversed.state.collectAsState()
        val ordered = remember(artistAlbums, order, reversed) { artistOrder(artistAlbums, order, reversed) }
        // Grouped only where the source knows release types (see
        // MusicSource.supportsReleaseTypes). Singles and EPs as one, the page's
        // order in each group. Every group headed, one alone included, so the
        // page is the same shape before and after the popular tracks come.
        val typed = App.source.collectAsState().value.supportsReleaseTypes
        val grouping = App.settings.groupReleaseTypes.state.collectAsState().value && typed
        val groups = remember(ordered, grouping) { if (grouping) recordGroups(ordered) else null }
        val shown = remember(groups, ordered) { groups?.flatMap { it.albums } ?: ordered }
        // The name at the page's top, the header taking it once it has scrolled
        // up under it, as an album's page does with its card.
        val gridState = rememberGridAnchor("$place/grid")
        val listState = rememberListAnchor(place, headerCount = 0)
        var nameBottomPx by remember(name) { mutableStateOf(Int.MAX_VALUE) }
        val photo = rememberPhoto()
        val bleeds = photo != null
        val takesOverPx = headerTakesOverPx(nameBottomPx, bleeds)
        val nameScrolledAway by remember(grid, takesOverPx) {
            derivedStateOf {
                if (grid) {
                    gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset >= takesOverPx
                } else {
                    listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset >= takesOverPx
                }
            }
        }

        val barTopPx = if (bleeds) HEADER_BAR_PX else 0
        val sparePx = if (bleeds) BLEED_SPARE_PX else 0

        LibrarySubPage {
            HeaderOverPage(
                bleeds = bleeds,
                solid = nameScrolledAway,
                header = {
                    AppHeader(
                        onBack = { goBack() },
                        title = name.takeUnless { downloaded },
                        titleContent = downloadedTitle(name, downloaded),
                        titleShown = nameScrolledAway,
                        rightAction = libraryCornerAction(LibraryPage.ARTIST, name),
                    )
                },
            ) {
                if (grid) {
                    // Each group's heading, and its Play row, before its first sleeve.
                    val headings = remember(groups) {
                        var at = 0
                        groups.orEmpty().associate { group ->
                            val start = at
                            at += group.albums.size
                            start to @Composable {
                                GroupHeading(group.heading.orEmpty(), first = start == 0, inGrid = true) {
                                    go { GroupPlayScreen(it, name, group.heading.orEmpty(), group.albums, downloaded) }
                                }
                            }
                        }
                    }
                    AlbumGrid(
                        albums = shown,
                        headings = headings,
                        onOpen = { album -> openAlbum(album.id, Parent.Here, downloaded) },
                        onLongPress = { album -> go { AlbumActionsScreen(it, album.id, onArtistPage = name, downloaded = downloaded) } },
                        // One anchor per artist. The ways into the songs come after the
                        // records, spanning the row.
                        state = gridState,
                        footer = {
                            // Nor here, where it adds the grid's gap.
                            if (popular.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Column { PopularPreview(popular, grouped = groups != null, inGrid = true) }
                                }
                            }
                        },
                        barTopPx = barTopPx,
                    ) {
                        // The name and Play row as one cell, with none of the grid's gap
                        // between them: where the list has them.
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                ArtistNameCard(name, photo, inList = false) { nameBottomPx = it }
                                PlayShortcuts(songs, theirs, shown, headed = !groups.isNullOrEmpty(), sparePx)
                            }
                        }
                    }
                    return@HeaderOverPage
                }
                // The bar only while the page moves, as the album grid's.
                ScrollableList(state = listState, fadingBar = true, barTopPx = barTopPx) {
                    item(key = "name") { ArtistNameCard(name, photo, inList = true) { nameBottomPx = it } }
                    // A discography, the ways into the songs around it: liking is on
                    // the artist's long-press.
                    item(key = "song-shortcuts") { PlayShortcuts(songs, theirs, shown, headed = !groups.isNullOrEmpty(), sparePx) }
                    val sections = groups ?: listOf(RecordGroup(null, ordered))
                    sections.forEachIndexed { index, group ->
                        if (group.heading != null) {
                            item(key = "group-${group.heading}") {
                                GroupHeading(group.heading, first = index == 0) {
                                    go { GroupPlayScreen(it, name, group.heading, group.albums, downloaded) }
                                }
                            }
                        }
                        items(group.albums, key = { it.id }) { album ->
                            TrackRow(
                                title = album.title,
                                subtitle = album.year?.toString() ?: "",
                                // A record without a year as tall as one with, its title where theirs
                                // are: the titles keep one rhythm down the page.
                                keepSubtitleLine = true,
                                coverArtId = album.coverArtId,
                                fallback = AppIcons.Album,
                                downloaded = album.id in downloadedAlbums,
                                liked = App.library.favoriteRule.collectAsState().value.of(album),
                                onClick = { openAlbum(album.id, Parent.Here, downloaded) },
                                onLongClick = { go { AlbumActionsScreen(it, album.id, onArtistPage = name, downloaded = downloaded) } },
                                tall = true,
                            )
                        }
                    }
                    // Not an empty item: past the end of a page that just fits, it reads as more below.
                    if (popular.isNotEmpty()) {
                        item(key = "songs-at-end") { Column { PopularPreview(popular, grouped = groups != null) } }
                    }
                }
            }
        }
    }

}

/** An artist's photo, null while it loads, and what holding it does. */
private class ArtistPhoto(val image: ImageBitmap?, val onHold: () -> Unit)

/**
 * The artist's name at the top of their page, centred, a size up from
 * an album's name on its page (Copy, where that is Fine). [inList]: a list keeps the scroll
 * bar's lane on the right, so the name is moved over to centre on the screen.
 * [photo], where there is one, stands over it. [onBottom] reports where the
 * name's text ends.
 */
@Composable
private fun ArtistNameCard(name: String, photo: ArtistPhoto?, inList: Boolean, onBottom: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = px(if (inList) SCROLLBAR_LANE_PX - LIST_EDGE_PX else 0), bottom = px(ARTIST_NAME_GAP_PX)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (photo != null) {
            // Round, as in the lists, where an album is square.
            ArtworkTile(
                photo.image,
                size = px(ARTIST_PHOTO_PX),
                corner = px(ARTIST_PHOTO_PX) / 2,
                fallback = TabGlyphs.Microphone,
                modifier = Modifier.rowClickable(onClick = {}, onLongClick = photo.onHold),
            )
            Spacer(Modifier.height(px(ARTIST_PHOTO_GAP_PX)))
        }
        AppText(
            name,
            pxSp(LightType.COPY_PX),
            lineHeight = pxSp(LightType.COPY_LINE_PX),
            role = TextRole.Copy,
            align = TextAlign.Center,
            exact = true,
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { onBottom(it.boundsInParent().bottom.toInt()) },
        )
    }
}

/**
 * An artist's photo, as large as an album's cover, and the gap
 * under it: three rows between them, so a list ends partway through a row, or at
 * the end of one, just where it does without a photo.
 */
private const val ARTIST_PHOTO_PX = 400
private const val ARTIST_PHOTO_GAP_PX = 3 * ROW_H_PX - ARTIST_PHOTO_PX

/**
 * Under the name. Its one line takes 74px, not the 72 its style asks for (measured
 * on the phone), and the two with this come to 90: what it takes for a list to end
 * exactly with a row, where 2px more gave a page that fits a scroll bar.
 */
private const val ARTIST_NAME_GAP_PX = 16

/** Under Play All, so the row reads as the name's and the records start a step below: 103px to the first title, 73px above. Measured on the phone. */
private const val PLAY_ROW_GAP_PX = 24

/** Long-press sheet for an artist, and the one place an artist is liked. */
class ArtistActionsScreen(
    sealed: SealedLightActivity,
    private val name: String,
    private val credit: ArtistCredit = ArtistCredit.ALBUM,
    /** Opened under Downloaded: their downloaded songs only, but for the download row — see [downloadedIdsIf]. */
    private val downloaded: Boolean = false,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val liked = name in App.library.likedArtistNames.collectAsState().value
        val source by App.source.collectAsState()
        val tracks by App.library.tracks.collectAsState()
        val theirs = remember(tracks, name) { App.library.tracksForArtist(name, credit) }
        val artistTracks = theirs.among(downloadedIdsIf(downloaded))
        val downloadedArtists by App.library.downloadedArtistNames(credit).collectAsState()

        ListScreen(onBack = { goBack() }, title = name, headingRows = true) {
            ActionList {
                if (source.supportsArtistRatings) ArtistRatingRow(name)
                if (source.supportsLikes) {
                    TextRow(title = if (liked) "Unlike Artist" else "Like Artist") {
                        App.scope.launch { App.library.setArtistLiked(name, !liked) }
                        goBack()
                    }
                }
                PlayRows(artistTracks, queueName = name)
                QueueRows(artistTracks)
                if (artistTracks.isNotEmpty()) AddToPlaylistRow(artistTracks.map { it.id }) { goBack() }
                DownloadRow(source, theirs, name in downloadedArtists, "Download All Albums")
            }
        }
    }
}

/**
 * The artist page's "+" sheet, everywhere the artist can be added: to the
 * likes, their [songs] to the queue or a playlist, and [theirs] to the phone. In
 * the order of their long-press sheet, less the plays, which the page has.
 */
class ArtistAddScreen(
    sealed: SealedLightActivity,
    private val name: String,
    /** What the page plays, in its order: under Downloaded, only some of [theirs]. */
    private val songs: List<Track>,
    private val theirs: List<Track>,
    private val credit: ArtistCredit,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val liked = name in App.library.likedArtistNames.collectAsState().value
        val source by App.source.collectAsState()
        val downloadedArtists by App.library.downloadedArtistNames(credit).collectAsState()

        ListScreen(onBack = { goBack() }, title = name, headingRows = true) {
            ActionList {
                if (source.supportsArtistRatings) ArtistRatingRow(name)
                if (source.supportsLikes) {
                    TextRow(title = if (liked) "Unlike Artist" else "Like Artist") {
                        App.scope.launch { App.library.setArtistLiked(name, !liked) }
                        goBack()
                    }
                }
                if (songs.isNotEmpty()) QueueRows(songs)
                if (songs.isNotEmpty()) AddToPlaylistRow(songs.map { it.id }) { goBack() }
                DownloadRow(source, theirs, name in downloadedArtists, "Download All Albums")
            }
        }
    }
}

/**
 * An artist's popular songs: the server's top tracks, in popularity order. Just
 * those: shuffling them shouldn't drop the whole discography into the queue.
 */
class ArtistPopularScreen(
    sealed: SealedLightActivity,
    private val name: String,
    /** Opened under Downloaded: only those on the phone — see [downloadedIdsIf]. */
    private val downloaded: Boolean,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val songs = rememberPopular()?.among(downloadedIdsIf(downloaded))
        val downloadedIds by App.library.downloadedTrackIds.collectAsState()
        // Likes changed since the songs were read: see LibraryRepository.songLikes.
        val songLikes by App.library.songLikes.collectAsState()
        // The menu holds only what this hides, so trimmed there is none to open.
        val hasMenu = !moreMenuTrimmed()
        // Anchor and selection owner both.
        val owner = "${artistPlace(name, downloaded)}/top"
        val selection = rememberSelection(owner)

        val selectionBar = @Composable {
            SelectionBar(selection) {
                openSelectionActions(selection.pick(songs.orEmpty()) { it.id }, selection)
            }
        }
        LibrarySubPage(bar = selectionBar.takeIf { selection.active }) {
            if (selection.active) {
                SelectionHeader(selection)
            } else {
                // The artist alone, as on its other pages: the Popular row that
                // led here already said which songs these are.
                AppHeader(
                    onBack = { goBack() },
                    title = name.takeUnless { downloaded },
                    titleContent = downloadedTitle(name, downloaded),
                    rightAction = if (hasMenu) libraryCornerAction(LibraryPage.ARTIST_POPULAR, name) else null,
                    fitTitle = true,
                )
            }
            when {
                songs == null -> EmptyState("Loading…")
                songs.isEmpty() -> EmptyState("No popular songs")
                else -> IndexedList(
                    anchor = owner,
                    // In popularity order, so no A–Z strip.
                    letters = emptyList(),
                    headerCount = if (selection.active) 0 else 1,
                ) {
                    if (!selection.active) {
                        item {
                            ShuffleRow {
                                App.playback.playQueue(shuffled(songs), 0)
                                go { NowPlayingScreen(it) }
                            }
                        }
                    }
                    itemsIndexed(songs, key = { _, t -> t.id }) { index, track ->
                        TrackRow(
                            title = track.title,
                            subtitle = track.album,
                            coverArtId = track.coverArtId,
                            downloaded = track.id in downloadedIds,
                            liked = (songLikes[track.id] ?: track.liked) || App.library.favoriteRule.collectAsState().value.rated(track.rating),
                            selected = if (selection.active) track.id in selection.selected else null,
                            onClick = {
                                if (selection.active) {
                                    selection.toggle(track.id)
                                } else {
                                    playFromRow(songs, index)
                                }
                            },
                            onLongClick = {
                                if (!selection.active) {
                                    openTrackActions(
                                        track.id,
                                        selection,
                                        onArtistPage = name,
                                        downloaded = downloaded,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    /** The server's top tracks, asked for once per visit: null until they come. */
    @Composable
    private fun rememberPopular(): List<Track>? {
        var songs by remember(name) { mutableStateOf<List<Track>?>(null) }
        LaunchedEffect(name) { songs = App.library.topSongsForArtist(name) }
        return songs
    }
}

/** One group of an artist's records under its heading, or with none for a page that isn't grouped. */
internal data class RecordGroup(val heading: String?, val albums: List<Album>)

/** [albums] by release type, Singles and EPs as one group, each keeping the order it came in. */
internal fun recordGroups(albums: List<Album>): List<RecordGroup> =
    RECORD_GROUPS.mapNotNull { (heading, types) ->
        albums.filter { it.releaseType in types }.takeIf { it.isNotEmpty() }?.let { RecordGroup(heading, it) }
    }

private val RECORD_GROUPS = listOf(
    "Albums" to setOf(ReleaseType.ALBUM),
    "Singles & EPs" to setOf(ReleaseType.SINGLE, ReleaseType.EP),
    "Soundtracks" to setOf(ReleaseType.SOUNDTRACK),
    "Compilations" to setOf(ReleaseType.COMPILATION),
    "Live Albums" to setOf(ReleaseType.LIVE),
)

/**
 * A heading as a row of its own, a song row's height (lighter than the records
 * under it), the words at the list titles' type, white, at the list's own edge,
 * on the stars' line and as Disc labels are, where the records under it start at
 * 72px from the screen's. A tap opens what it heads.
 */
@Composable
private fun HeadingRow(
    text: String,
    /** How far into the list the words start: its own edge, or its titles' 72px line. */
    leadPx: Int = 0,
    /**
     * A one-line row's height with the words where they were, so the air below
     * is about half the air above: for a heading over one-line rows.
     */
    tight: Boolean = false,
    /** A tight heading's height where its rows set their own, else a one-line row's. */
    tightHeightPx: Int? = null,
    /** The page's first, right under its actions: the words at its top — see [FIRST_HEADING_PX]. */
    first: Boolean = false,
    onClick: () -> Unit,
) {
    val type = ROW_TYPE
    val heightPx = when {
        first -> FIRST_HEADING_PX
        tight -> tightHeightPx ?: type.oneLinePx
        else -> ROW_H_PX
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(px(heightPx))
            .rowClickable(onClick = onClick)
            .padding(start = px(leadPx), top = px(if (tight) (ROW_H_PX - type.titleLinePx) / 2 else 0)),
        contentAlignment = if (tight || first) Alignment.TopStart else Alignment.CenterStart,
    ) {
        AppText(
            text,
            pxSp(type.titlePx),
            lineHeight = pxSp(type.titleLinePx),
            role = type.titleRole,
            maxLines = 1,
        )
    }
}

/**
 * A release-type heading: as [HeadingRow], or under the Search Headings test as
 * Search's are — small and white at the list's edge, nothing above its words,
 * the air between groups ([GROUP_GAP_PX]) left under the group before. A tap opens what it heads.
 */
@Composable
private fun GroupHeading(text: String, first: Boolean, inGrid: Boolean = false, onClick: () -> Unit) {
    if (!App.settings.searchStyleHeadings.state.collectAsState().value) {
        HeadingRow(text, first = first, onClick = onClick)
        return
    }
    Column {
        if (!first) Spacer(Modifier.height(px(GROUP_GAP_PX)))
        // In the list, under the Heading Indent test, on the album titles' line; a grid's titles are at its edge already.
        val indent = !inGrid && App.settings.headingIndent.state.collectAsState().value
        val startPx = if (indent) rowTitleStartPx(tall = true, artworkHidden = App.hideListArtwork.collectAsState().value) else 0
        SectionLabel(text, dim = false, onClick = onClick, startPx = startPx, topPx = 0)
    }
}

/** Under each group, for [GroupHeading]: the air a [HeadingRow] has above its words. */
private const val GROUP_GAP_PX = (ROW_H_PX - ROW_TITLE_LINE_PX) / 2

/**
 * The first heading's height, with no gap above it: its words stand nearer its
 * records than the actions, and with a one-line name the list's last row is cut
 * in half, a sign there is more. Half a row less than a heading and that gap.
 */
private const val FIRST_HEADING_PX = 100

/** How many of the popular songs the artist page shows. */
private const val POPULAR_PREVIEW = 5


/** Popular's songs set in from its heading where that heading is on the list's 72px line. */
private const val POPULAR_SONG_INDENT_PX = 20

/** Popular's songs this far apart: 61px between titles, where the lists' one-line rows leave 76. */
private const val POPULAR_ROW_PX = 100

/** One of an artist's release groups, to Play or Shuffle: its songs record by record in the page's order, disc and track. */
class GroupPlayScreen(
    sealed: SealedLightActivity,
    private val artist: String,
    private val heading: String,
    private val albums: List<Album>,
    /** Opened under Downloaded: its downloaded songs only — see [downloadedIdsIf]. */
    private val downloaded: Boolean,
) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val tracks by App.library.tracks.collectAsState()
        val onPhone = downloadedIdsIf(downloaded)
        val songs = remember(tracks, albums, onPhone) {
            val place = albums.withIndex().associate { it.value.id to it.index }
            tracks
                .filter { it.albumId in place }
                .among(onPhone)
                .sortedWith(compareBy({ place[it.albumId] }, { it.discNumber ?: 0 }, { it.trackNumber ?: 0 }))
        }
        ListScreen(onBack = { goBack() }, title = heading, subtitle = artist, headingRows = true) {
            ActionList { PlayRows(songs, queueName = "$artist · $heading") }
        }
    }
}


/** An artist's page's order: by date or by name. */
/**
 * By name as the Albums tab sorts by title, otherwise the dates' order, oldest
 * first; [reversed] turns either around, records with no date still last.
 */
private fun artistOrder(albums: List<Album>, order: ArtistAlbumOrder, reversed: Boolean): List<Album> {
    val sorted = if (order == ArtistAlbumOrder.NAME) albums.sortedBy { nameKey(it.title) } else albums
    if (!reversed) return sorted
    val (placed, undated) = sorted.partition { order == ArtistAlbumOrder.NAME || it.releaseDate != 0L }
    return placed.reversed() + undated
}

/**
 * "Sort by" for an artist's records, as the tabs' are: picking one applies it and
 * closes, tapping the current one again reverses it, and the arrow shows which way.
 */
class ArtistAlbumOrderScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {
    @Composable
    override fun Content() {
        val order by App.settings.artistAlbumOrder.state.collectAsState()
        val reversed by App.settings.artistAlbumOrderReversed.state.collectAsState()
        ListScreen(onBack = { goBack() }, title = "Sort by", subtitle = "Records", headingRows = true) {
            ScrollableList {
                item { SectionLabel("Tap the current sort again to reverse it") }
                items(ArtistAlbumOrder.entries) { option ->
                    val selected = option == order
                    TextRow(
                        title = option.label,
                        onClick = {
                            App.scope.launch {
                                if (selected) {
                                    App.settings.artistAlbumOrderReversed.set(!reversed)
                                } else {
                                    App.settings.artistAlbumOrder.set(option)
                                    App.settings.artistAlbumOrderReversed.set(false)
                                }
                            }
                            goBack(Unit)
                        },
                        trailing = {
                            if (selected) {
                                AppIcon(
                                    if (reversed) AppIcons.ArrowDownward else AppIcons.ArrowUpward,
                                    size = px(SORT_ARROW_PX),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

