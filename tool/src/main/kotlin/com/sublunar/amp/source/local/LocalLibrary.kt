package com.sublunar.amp.source.local

import com.sublunar.amp.data.ToolManagerFolders
import android.media.MediaMetadataRetriever
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.source.PhoneFavorites
import com.sublunar.amp.source.PhoneLibrary
import com.sublunar.amp.source.PhonePlaylists
import com.sublunar.amp.source.PhoneScan
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import com.sublunar.amp.data.Album
import com.sublunar.amp.data.ReleaseType
import com.sublunar.amp.data.PhoneFiles
import com.sublunar.amp.data.Track

/**
 * The phone's own music: the Music folder a computer fills through Light's
 * Tool Manager (see [ToolManagerFolders]), read straight off the filesystem.
 * It is Amp's own storage, so no permission is needed to read it.
 *
 * There is no MediaStore here: `android.content` is a blocked import for a
 * tool, and the phone's media index never looks at a tool's own files. Tags
 * are read with [MediaMetadataRetriever], which takes a plain path.
 *
 * Ids are the file's own path: see [PhoneFiles].
 */
object LocalLibrary : PhoneLibrary {

    override val label: String get() = "On This Phone"

    override val playlists: PhonePlaylists get() = LocalPlaylists

    override val favorites: PhoneFavorites by lazy { FavoritesFile(LocalPlaylists.folder()) }

    /**
     * What the phone can actually play, by extension. Not everything with
     * audio in it: `ape`, `wv` and `dsf` have no decoder here, and listing them
     * would put tracks in the library that fail the moment they are pressed.
     * `oga`, `mka` and `m4b` are ordinary Ogg, Matroska and MP4 audio under
     * other names.
     */
    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "flac", "m4a", "m4b", "aac", "ogg", "oga", "opus",
        "wav", "wma", "mp4", "mka", "aiff", "aif",
    )

    /**
     * How deep to walk: past any real layout (a classical Composer/Work/
     * Performer/Album/Disc is five) and a wrapper folder or two from a copy,
     * yet sure to end if a folder link loops back on itself.
     */
    private const val MAX_DEPTH = 12

    private fun roots(): List<File> = listOfNotNull(ToolManagerFolders.musicDir).filter { it.isDirectory }

    /** What the music folder takes up on the phone, everything in it; null where it can't be read. */
    override suspend fun bytesUsed(): Long? = withContext(Dispatchers.IO) {
        runCatching { roots().sumOf { root -> root.walkTopDown().filter { it.isFile }.sumOf { it.length() } } }.getOrNull()
    }

    override fun changedSince(ms: Long): Boolean = ToolManagerFolders.changedSince(ms)

    /** Set by [attach]: what the last scan read, so the next reads only what changed. */
    @Volatile
    private var scanIndex: ScanIndexFile? = null

    override fun attach(filesDir: File) {
        scanIndex = ScanIndexFile(File(filesDir, "phone-scan.json"))
    }

    /**
     * Walk the folders, listing every file, and read the tags of those that
     * are new or changed since the last scan (see [ScanIndex]); on IO and
     * cancellable between files: a few thousand tracks is a few thousand
     * retriever opens when they all have to be read.
     */
    override suspend fun scan(onProgress: (Int) -> Unit): PhoneScan = withContext(Dispatchers.IO) {
        val startedMs = System.currentTimeMillis()
        val roots = roots()
        val files = mutableListOf<File>()
        roots.forEach { root -> collect(root, 0, files) }
        Log.i(TAG, "scan: ${roots.size} music folder(s), ${files.size} audio files")

        val store = scanIndex
        val previous = store?.load()
        val readAll = previous == null || previous.fullReadDue(startedMs)
        val known = previous.takeUnless { readAll }
        val entries = mutableMapOf<String, ScanIndex.Entry>()
        var opened = 0

        val retriever = MediaMetadataRetriever()
        val tracks = mutableListOf<Track>()
        val modifiedMs = mutableMapOf<String, Long>()
        val releaseTypes = mutableMapOf<String, ReleaseType>()
        val unreadable = mutableMapOf<String, Int>()
        try {
            files.forEachIndexed { index, file ->
                coroutineContext.ensureActive()
                val path = file.absolutePath
                val size = file.length()
                val modified = file.lastModified()
                val read = known?.unchanged(path, size, modified)?.toTrack(path)
                    ?: readTrack(retriever, file, unreadable).also { opened++ }
                read?.let { (track, releaseType) ->
                    tracks += track
                    modifiedMs[track.id] = modified
                    releaseTypes[track.id] = releaseType
                    entries[path] = ScanIndex.Entry.of(track, releaseType, size, modified)
                }
                if (index % PROGRESS_EVERY == 0) onProgress(index)
            }
        } finally {
            runCatching { retriever.release() }
        }
        store?.save(ScanIndex(fullReadAtMs = known?.fullReadAtMs ?: startedMs, files = entries))
        val albums = albumsFrom(tracks, modifiedMs, releaseTypes)
        Log.i(
            TAG,
            "scan done: ${tracks.size} tracks, ${albums.size} albums in ${System.currentTimeMillis() - startedMs} ms, " +
                "$opened file(s) read${if (readAll) " (all)" else ""}" +
                if (unreadable.isEmpty()) "" else "; unreadable: " + unreadable.entries.joinToString { "${it.value} ${it.key}" },
        )
        PhoneScan(tracks, albums)
    }

    private fun collect(dir: File, depth: Int, into: MutableList<File>) {
        if (depth > MAX_DEPTH) return
        val entries = dir.listFiles() ?: return
        for (entry in entries) {
            when {
                // Hidden folders are caches and thumbnails, never someone's music.
                entry.name.startsWith(".") -> Unit
                entry.isDirectory -> collect(entry, depth + 1, into)
                entry.extension.lowercase() in AUDIO_EXTENSIONS -> into += entry
            }
        }
    }

    /**
     * The file's track, with the release type its tags give its album. A file
     * that can't be read is counted in [unreadable] by its kind and failure:
     * its name is a song's.
     */
    private fun readTrack(
        retriever: MediaMetadataRetriever,
        file: File,
        unreadable: MutableMap<String, Int>,
    ): Pair<Track, ReleaseType>? = runCatching {
        retriever.setDataSource(file.absolutePath)
        fun tag(key: Int): String = retriever.extractMetadata(key)?.trim().orEmpty()
        // A file with no tags at all is still music: the name is what the Light
        // app shows for it, and the folder is as good an album as any.
        val title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank { file.nameWithoutExtension }
        val album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM).ifBlank { file.parentFile?.name.orEmpty() }
        val artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST).ifBlank { UNKNOWN_ARTIST }
        // ReplayGain and the release type are custom tags, which the retriever can't see.
        val custom = CustomTags.read(file)
        val compilation = CustomTags.isCompilation(custom, tag(MediaMetadataRetriever.METADATA_KEY_COMPILATION) == "1")
        val albumArtist = albumArtistOf(tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST), artist, compilation)
        val releaseType = CustomTags.releaseType(custom, compilation)
        Track(
            id = PhoneFiles.idFor(file),
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            albumId = albumId(albumArtist, album),
            // The file is its own cover: ArtworkLoader reads the embedded
            // picture for any id that points at a path.
            coverArtId = PhoneFiles.idFor(file),
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L,
            trackNumber = tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                .substringBefore('/').trim().toIntOrNull(),
            discNumber = tag(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                .substringBefore('/').trim().toIntOrNull(),
            year = CustomTags.year(custom)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.take(4)?.toIntOrNull(),
            // No server keeps a tally here, and a local one would make Most
            // Played mean something different from every other source.
            playCount = 0,
            lastPlayedMs = 0L,
            genre = tag(MediaMetadataRetriever.METADATA_KEY_GENRE),
            composer = tag(MediaMetadataRetriever.METADATA_KEY_COMPOSER),
            gainDb = CustomTags.gainDb(custom),
        ) to releaseType
    }.getOrElse {
        unreadable.merge("${file.extension.lowercase()} (${it.logName()})", 1, Int::plus)
        null
    }

    /**
     * Albums are derived from the tags, the way the Artists list already is.
     * [modifiedMs] is each track's file date, [releaseTypes] what its tags say
     * its album is: the most specific any of the album's songs says.
     */
    private fun albumsFrom(
        tracks: List<Track>,
        modifiedMs: Map<String, Long>,
        releaseTypes: Map<String, ReleaseType>,
    ): List<Album> =
        tracks.groupBy { it.albumId }
            .mapNotNull { (id, group) ->
                if (id == null) return@mapNotNull null
                val first = group.first()
                Album(
                    id = id,
                    title = first.album,
                    artist = first.albumArtist,
                    coverArtId = group.firstNotNullOfOrNull { it.coverArtId },
                    durationMs = group.sumOf { it.durationMs },
                    songCount = group.size,
                    year = group.firstNotNullOfOrNull { it.year },
                    releaseDate = 0L,
                    // Newest file in the album, so "Recently Added" means what it
                    // does everywhere else.
                    createdMs = group.mapNotNull { modifiedMs[it.id] }.maxOrNull() ?: 0L,
                    releaseType = group.mapNotNull { releaseTypes[it.id] }
                        .filter { it != ReleaseType.ALBUM }
                        .minByOrNull { it.specificity } ?: ReleaseType.ALBUM,
                )
            }

    override suspend fun taggedLyrics(trackId: String): String? = withContext(Dispatchers.IO) {
        PhoneFiles.fileOf(trackId)?.let { CustomTags.lyrics(CustomTags.read(it)) }
    }

    /**
     * The tagged album artist, else Various Artists for a compilation, else the
     * song's own artist. Apple Music marks a compilation with its checkbox alone
     * and leaves Album Artist blank: read as the song's artist, a soundtrack
     * would split into a one-song album under every performer on it.
     */
    internal fun albumArtistOf(tagged: String, artist: String, compilation: Boolean): String =
        tagged.ifBlank { if (compilation) VARIOUS_ARTISTS else artist }

    internal fun albumId(albumArtist: String, album: String): String =
        PhoneFiles.ID_PREFIX + "album/" + albumArtist.lowercase() + "/" + album.lowercase()

    private const val UNKNOWN_ARTIST = "Unknown Artist"
    internal const val VARIOUS_ARTISTS = "Various Artists"
    private const val PROGRESS_EVERY = 25
    private const val TAG = "AmpLocal"
}
