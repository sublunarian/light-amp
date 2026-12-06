package com.sublunar.amp.ui.screens

import com.sublunar.amp.ui.screens.Trail.Step
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which pages are behind this one, and how a link gets where it goes — see [Trail]. */
class BackTrailTest {

    /** A page, or a menu or the player, which no link leads to (no [place]). */
    private class Page(val place: String? = null)

    private val trail = Trail<Page> { it.place }

    private fun show(vararg pages: Page) = pages.forEach(trail::shown)

    @Test
    fun `a link opens over the page it is on`() {
        show(Page("album:x"))
        assertEquals(Step.OPEN, trail.stepTo("artist:b"))
    }

    @Test
    fun `a link to the page behind goes back to it, and one to this page stays`() {
        show(Page("artist:b"), Page("album:x"))
        assertEquals(Step.BACK, trail.stepTo("artist:b"))
        assertEquals(Step.STAY, trail.stepTo("album:x"))
    }

    @Test
    fun `only the page right behind counts, so back still returns here from the others`() {
        show(Page("album:x"), Page("artist:b"), Page("album:y"))
        assertEquals(Step.OPEN, trail.stepTo("album:x"))
    }

    @Test
    fun `the player and everything over it count from its lowest copy, and nothing without one`() {
        val player = Page()
        show(Page("album:x"), player, Page())
        assertEquals(2, trail.fromFirst { it === player })
        assertEquals(0, trail.fromFirst { it.place == "artist:b" })
    }

    @Test
    fun `a page under Downloaded is not the same place as the whole one`() {
        show(Page(artistPlace("b", downloaded = true)), Page(albumPlace("x", downloaded = true)))
        assertEquals(Step.BACK, trail.stepTo(artistPlace("b", downloaded = true)))
        assertEquals(Step.OPEN, trail.stepTo(artistPlace("b")))
        assertEquals(Step.OPEN, trail.stepTo(albumPlace("x")))
    }

    @Test
    fun `a menu that has closed is not behind anything`() {
        val album = Page("album:x")
        show(Page("artist:b"), album, Page())
        trail.shown(album)
        assertEquals(2, trail.size)
        assertEquals(Step.BACK, trail.stepTo("artist:b"))
    }

    @Test
    fun `going back some pages drops all of them`() {
        val first = Page("artist:b")
        show(first, Page("album:x"), Page(), Page("album:y"))
        trail.shown(first)
        assertEquals(1, trail.size)
        assertEquals(Step.STAY, trail.stepTo("artist:b"))
        assertEquals(Step.OPEN, trail.stepTo("album:x"))
    }

    @Test
    fun `the root has nothing over it`() {
        show(Page("artist:b"), Page("album:x"))
        trail.clear()
        assertEquals(0, trail.size)
        assertEquals(Step.OPEN, trail.stepTo("album:x"))
    }

    @Test
    fun `pages no link leads to never match`() {
        show(Page(), Page())
        assertEquals(Step.OPEN, trail.stepTo("artist:b"))
    }
}
