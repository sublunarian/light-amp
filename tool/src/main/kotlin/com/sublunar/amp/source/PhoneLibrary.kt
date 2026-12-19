package com.sublunar.amp.source

import com.sublunar.amp.data.Album
import com.sublunar.amp.data.Playlist
import com.sublunar.amp.data.SourceLibrary
import com.sublunar.amp.data.Track
import java.io.File

/**
 * Music that is files on this phone: nothing to sign in to, no client, and
 * read by a scan rather than a sync.
 *
 * Not a MusicServer, deliberately. Having no client is what the reachability
 * check, the queue restore, covers and downloads all read as nothing to ask
 * over the network, and the playlists differ in what failing means: a file
 * that wasn't written is a failed write, where a server's missing answer to a
 * create is a success. So the library keeps one branch for music on the
 * phone, keyed on there being one of these rather than on a kind.
 */
interface PhoneLibrary {
    /** Where the music is, as the screens name it: in place of a server's library name or address. */
    val label: String

    /** What the folder takes up on the phone, everything in it; null where it can't be read. */
    suspend fun bytesUsed(): Long?

    /** Its libraries, in the order the Library page lists them: known without a scan. */
    val libraries: List<SourceLibrary>

    /**
     * Libraries a source starts with hidden when it first has them, as one
     * saved before they existed: music nobody asked for stays out until ticked.
     */
    val optInLibraries: Set<String> get() = emptySet()

    /** The libraries that need a permission to read, each with how it is asked for. */
    val accessOffers: List<AccessOffer> get() = emptyList()

    /**
     * Whether files came, went or changed after [ms], so a scan would find
     * something new, in the libraries not [hidden] (see [scan]). Touches the disk.
     */
    fun changedSince(ms: Long, hidden: Set<String>): Boolean

    /**
     * Whether the next scan must read every file again: none has been saved yet,
     * or an update changed how tags are read. Such a scan is never put off.
     * Touches the disk.
     */
    fun rescanOwed(): Boolean = false

    /**
     * Every track and album in the folders of the libraries not [hidden], with
     * [onProgress] told the count as it goes.
     */
    suspend fun scan(hidden: Set<String>, onProgress: (Int) -> Unit): PhoneScan

    /** Where [scan] may keep what it remembers between scans, in the app's own storage. Called at boot. */
    fun attach(filesDir: File) {}

    /** The lyrics tagged into [trackId]'s file, as written there, or null. */
    suspend fun taggedLyrics(trackId: String): String?

    /** The phone's own playlists, kept as files beside the music. */
    val playlists: PhonePlaylists

    /** What is liked here, kept in a file that can leave the phone with the music. */
    val favorites: PhoneFavorites

    /** What an empty list says when only [shown] libraries are browsed, or null for the usual add-music steps. */
    fun emptyText(shown: Set<String>): String? = null
}

/**
 * A library of the phone's that needs a permission to read: Light Music,
 * for Local Music. Asked for when it is chosen, as the source is added or
 * later on the source's own page.
 */
interface AccessOffer {
    /** The library it lets in. */
    val libraryId: String

    /** The permission LightOS is asked for. */
    val permission: String

    /** What an empty library says of it while it is off: where to turn it on. */
    val invitation: String

    /** Whether to ask: the music can't be read yet and LightOS hasn't ruled it out. Touches the disk and LightOS. */
    suspend fun wanted(): Boolean

    /** Back from LightOS's prompt: what came of it. */
    suspend fun answered(): AccessAnswer
}

enum class AccessAnswer {
    /** The music can be read now. */
    READABLE,

    /** LightOS says no. */
    DENIED,

    /** Nothing to read, and no "no" either: an empty folder, or a LightOS that doesn't say. */
    UNSEEN,
}

/** The songs, albums and artists liked on this phone. */
data class PhoneLikes(
    val songIds: Set<String>,
    val albumIds: Set<String>,
    val artistNames: Set<String>,
)

/** Likes kept as a file on this phone. Each change answers whether it reached the file. */
interface PhoneFavorites {
    /**
     * [block] with what is saved, null if it can't be read. A like made
     * meanwhile waits for [block] to finish, so rows rebuilt inside it can't
     * miss one.
     */
    suspend fun <T> whileHeld(block: suspend (PhoneLikes?) -> T): T

    suspend fun setSong(track: Track, liked: Boolean): Boolean

    suspend fun setAlbum(album: Album, liked: Boolean): Boolean

    suspend fun setArtist(name: String, liked: Boolean): Boolean
}

/** What a scan of the phone's music folders found, and which library each album is in, by album id. */
data class PhoneScan(
    val tracks: List<Track>,
    val albums: List<Album>,
    val libraryOf: Map<String, String> = emptyMap(),
)

/**
 * Playlists that are files on this phone. Each change answers whether it
 * reached the file — the only way one of these fails.
 */
interface PhonePlaylists {
    suspend fun list(): List<Playlist>

    suspend fun trackIds(id: String): List<String>

    /** The new playlist's id, or null if it couldn't be written. */
    suspend fun create(name: String, trackIds: List<String>): String?

    suspend fun rename(id: String, name: String): Boolean

    suspend fun delete(id: String): Boolean

    suspend fun add(id: String, trackId: String): Boolean

    suspend fun removeAt(id: String, at: Map<Int, String>): Boolean

    suspend fun reorder(id: String, orderedIds: List<String>): Boolean
}
