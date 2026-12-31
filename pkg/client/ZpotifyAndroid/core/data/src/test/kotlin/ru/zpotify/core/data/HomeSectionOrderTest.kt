package ru.zpotify.core.data

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSectionOrderTest {
    @Test
    fun normalizeAppendsMissingSectionsInDefaultOrder() {
        assertEquals(listOf("albums", "likes", "playlists"), HomeSectionOrder.normalize("albums,likes"))
        assertEquals(HomeSectionOrder.DEFAULT, HomeSectionOrder.normalize(null))
        assertEquals(HomeSectionOrder.DEFAULT, HomeSectionOrder.normalize("likes,likes,unknown"))
    }

    @Test
    fun normalizePreservesCustomOrderAndDeduplicates() {
        assertEquals(
            listOf("playlists", "albums", "likes"),
            HomeSectionOrder.normalize(" playlists , albums , playlists "),
        )
    }
}
