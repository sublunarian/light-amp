package com.sublunar.amp.ui.screens

import com.thelightphone.sdk.SimpleLightScreen

/** A page a link can lead to, named by [place], so a link to the page behind can tell. */
interface LinkedPage {
    val place: String
}

/** A menu that can lead to a page: it closes on the way, as a menu is nowhere to come back to. */
interface LinkingMenu

/** Under Downloaded a page is a place of its own: it shows less than the same page elsewhere. */
internal fun albumPlace(albumId: String, downloaded: Boolean = false) = placeUnder("album", downloaded) + albumId

internal fun artistPlace(name: String, downloaded: Boolean = false) = placeUnder("artist", downloaded) + name

private fun placeUnder(kind: String, downloaded: Boolean) = if (downloaded) "downloaded-$kind:" else "$kind:"

/**
 * The pages open over the root, the one showing last. The SDK keeps the real
 * stack to itself, so this follows it: a page that shows is either new on top, or
 * was already here and everything over it has gone.
 */
internal class Trail<T : Any>(private val placeOf: (T) -> String?) {
    private val pages = ArrayList<T>()

    val size: Int get() = pages.size

    fun shown(page: T) {
        val at = pages.indexOfFirst { it === page }
        if (at < 0) pages += page else pages.subList(at + 1, pages.size).clear()
    }

    /** How many pages are [matching]'s lowest and everything over it: none without one. */
    fun fromFirst(matching: (T) -> Boolean): Int {
        val at = pages.indexOfFirst(matching)
        return if (at < 0) 0 else pages.size - at
    }

    /** The root shows: nothing is open over it. */
    fun clear() = pages.clear()

    /**
     * How a link to [place] gets there: it is the page showing, or the one behind
     * it, which back reaches, so bouncing between two pages doesn't pile up copies
     * of them. Anything else opens over this one.
     */
    fun stepTo(place: String): Step = when (place) {
        pages.lastOrNull()?.let(placeOf) -> Step.STAY
        pages.getOrNull(pages.size - 2)?.let(placeOf) -> Step.BACK
        else -> Step.OPEN
    }

    enum class Step { STAY, BACK, OPEN }
}

/** The app's own [Trail]: see [AmpScreen.willShow] and BootScreen. */
internal val BackTrail = Trail<SimpleLightScreen<*>> { (it as? LinkedPage)?.place }

/** Past this many pages a link starts again from the root: well short of [backToRoot]'s limit. */
internal const val MAX_TRAIL = 40
