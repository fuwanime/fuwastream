package com.fuwanime

import com.fuwanime.data.Anime
import com.fuwanime.ui.explore.exploreEnded
import com.fuwanime.ui.explore.pageExhausted
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorePagingTest {
    private fun anime(id: String) = Anime(id, id)

    @Test
    fun emptyOrRepeatedPageIsExhausted() {
        assertTrue(pageExhausted(emptyList(), setOf("a")))
        assertTrue(pageExhausted(listOf(anime("a")), setOf("a")))
        assertFalse(pageExhausted(listOf(anime("a"), anime("b")), setOf("a")))
    }

    @Test
    fun scrollEndsOnlyWhenEverySourceIsExhausted() {
        assertFalse(exploreEnded(true, listOf(true, false, true)))
        assertFalse(exploreEnded(false, listOf(true, true, true)))
        assertEquals(true, exploreEnded(true, listOf(true, true, true)))
    }
}
