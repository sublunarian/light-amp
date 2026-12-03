package com.sublunar.amp.source

import com.sublunar.amp.data.MusicServer
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.ServerFeatures
import com.sublunar.amp.data.SourceKind
import com.sublunar.amp.data.StreamFormat
import com.sublunar.amp.playback.output.OutputFamily

/**
 * Everything shared code needs from one kind of source.
 *
 * One object per [SourceKind], listed in [Providers]. Shared code asks a
 * source's provider rather than testing its kind, so what a kind can do is
 * said once, in its own file, instead of in a branch in every file that cares.
 *
 * A provider holds nothing of its own. What one source is lives on its
 * MusicSource record, and the provider is looked up by that record's kind.
 */
interface SourceProvider {
    val kind: SourceKind

    /**
     * The formats a stream from this kind may be asked for, declared beside the
     * code that builds its URLs. A server asked for something it cannot produce
     * doesn't say so — it sends what it has — so a format missing here is one
     * the app must never request. Empty means played as stored, with nothing to choose.
     */
    val streamFormats: List<StreamFormat>

    /**
     * The bitrate this kind is asked for [format] at, in kbps, and so the one
     * its label states: the format's own unless the server caps it lower.
     */
    fun kbps(format: StreamFormat): Int? = format.maxBitRate

    /**
     * The LibrarySync.TRACK_PARSER_GENERATION a source of this kind must have
     * been filled by. A kind whose songs are read differently raises its own,
     * so the other kinds' songs aren't all fetched again for nothing.
     */
    val trackParserGeneration: Int get() = 5

    /**
     * What one source of this kind can be asked for: [streamFormats], unless
     * this server is known to send something narrower.
     */
    fun streamFormatsFor(source: MusicSource): List<StreamFormat> = streamFormats

    /** How [format] is named for [source], where its server sends something its usual name doesn't say. */
    fun qualityLabel(source: MusicSource, format: StreamFormat): String? = null

    /** What this kind can do, less whatever [features] says its server answered for as missing. */
    fun capabilities(features: ServerFeatures?): SourceCapabilities

    /**
     * The client that talks to [source], or null where there is none: no
     * server behind this kind at all, or a source missing what its server
     * needs to be asked anything — better no client than one that fails on
     * every call.
     */
    fun createClient(source: MusicSource): MusicServer?

    /** What screens show of this kind — see [SourceUi]. */
    val ui: SourceUi

    /**
     * Log Out's word to the server, for a kind whose server keeps a sign-in
     * of its own to end. Best effort and brief: the source is forgotten
     * whatever happens here, and nothing waits on a server that may be gone.
     */
    suspend fun signOut(source: MusicSource) {}

    /** Music that is files on this phone — see [PhoneLibrary]. Null for every kind with a server. */
    val phoneLibrary: PhoneLibrary? get() = null


    /**
     * Somewhere else a source of this kind can play to, besides what the
     * phone offers itself: players its server steers. Empty for most kinds.
     */
    val outputFamilies: List<OutputFamily> get() = emptyList()

    /**
     * Whether [incoming], a sign-in under a new id, is the server and account
     * [existing] already is — so it updates that source in place rather than
     * becoming a second one — see mergeSource. Both are of this kind. False
     * unless the kind has an id that names its server and account for
     * certain: without one, a second sign-in is a second source.
     */
    fun isSameServer(existing: MusicSource, incoming: MusicSource): Boolean = false

    /**
     * After a failed sync: [source] at another address of the same server
     * that answers, or null where there is none to try — and for every kind
     * that keeps only the one address it was given.
     */
    suspend fun relocate(source: MusicSource): MusicSource? = null

    /**
     * [source]'s addresses as its server's directory lists them now, best first — null where there
     * is no directory, or it couldn't be asked or doesn't list this server. See SourceRoute.
     */
    suspend fun advertisedAddresses(source: MusicSource): List<String>? = null

    /**
     * The first of [uris], in their order, at which [source]'s server answers —
     * null where none does, and for every kind that keeps only the one address.
     * [quickOnly]: a few seconds' look, with no patient pass for a slow link.
     */
    suspend fun firstAnswering(uris: List<String>, source: MusicSource, quickOnly: Boolean): String? = null
}

/** What a kind of source can do — read through the matching `supports…` on MusicSource, which is what the screens ask. */
data class SourceCapabilities(
    val likes: Boolean,
    val ratings: Boolean,
    val radio: Boolean,
    val downloads: Boolean,
    val originalDownload: Boolean,
    val serverScan: Boolean,
    val libraries: Boolean,
    /** Whether its records say what kind they are (album, EP, live…) — see MusicSource.supportsReleaseTypes. */
    val releaseTypes: Boolean,
    /** Whether it can name an artist's popular songs — see MusicSource.supportsPopularSongs. */
    val popularSongs: Boolean,
    /** Whether an artist can be rated as a song or album can — see MusicSource.supportsArtistRatings. */
    val artistRatings: Boolean = false,
    /** Whether its artists come with photos — see MusicSource.supportsArtistPhotos. */
    val artistPhotos: Boolean = true,
)
