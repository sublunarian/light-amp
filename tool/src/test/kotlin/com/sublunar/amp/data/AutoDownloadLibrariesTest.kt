package com.sublunar.amp.data

import kotlin.test.Test
import kotlin.test.assertEquals

class AutoDownloadLibrariesTest {

    private val three = MusicSource(
        id = "s",
        kind = SourceKind.SUBSONIC,
        name = "Navidrome",
        libraries = listOf(SourceLibrary("1", "Music"), SourceLibrary("3", "Kids"), SourceLibrary("5", "Live")),
    )

    @Test
    fun `every shown library downloads until one is switched off`() {
        assertEquals(emptySet(), three.autoDownloadSkips)
    }

    @Test
    fun `a library switched off is skipped, and so is one hidden on the Sources page`() {
        val source = three.copy(hiddenLibraryIds = listOf("5", null), autoSkippedLibraryIds = listOf("3"))
        assertEquals(setOf("3", "5"), source.autoDownloadSkips)
    }

    @Test
    fun `a library switched off stays browsable`() {
        val source = three.copy(autoSkippedLibraryIds = listOf("3"))
        assertEquals(listOf("1", "3", "5"), source.visibleLibraries.map { it.id })
    }
}
