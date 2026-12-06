package com.fuwanime

import com.fuwanime.ui.manga.ReaderPreloader
import com.fuwanime.ui.manga.preloadAhead
import com.fuwanime.ui.manga.preloadIndices
import com.fuwanime.ui.manga.shouldPrefetchNext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPreloaderTest {
    private val pages = (0 until 30).map { "https://cdn/p$it.jpg" }
    private val enqueued = mutableListOf<String>()
    private val cancelled = mutableListOf<String>()
    private var on = true
    private fun preloader(ahead: Int = 3) = ReaderPreloader(ahead, { on }) { url -> enqueued += url; { cancelled += url } }

    @Test fun windowIsBoundedByPageCount() {
        assertEquals(listOf(3, 4, 5), preloadIndices(2, 30, 3))
        assertEquals(listOf(29), preloadIndices(28, 30, 3))
        assertEquals(emptyList<Int>(), preloadIndices(29, 30, 3))
        assertEquals(listOf(4, 5, 6), preloadIndices(2, 30, 3, first = 2))
    }

    @Test fun lowRamPreloadsLess() = assertTrue(preloadAhead(true) < preloadAhead(false))

    @Test fun prefetchNextNearEndOnly() {
        assertFalse(shouldPrefetchNext(10, 20, true))
        assertTrue(shouldPrefetchNext(17, 20, true))
        assertFalse(shouldPrefetchNext(19, 20, false))
        assertFalse(shouldPrefetchNext(0, 0, true))
    }

    @Test fun slidingWindowAddsOnlyNewPages() {
        val p = preloader()
        p.update(pages, 2)
        assertEquals(listOf(4, 5, 6).map { pages[it] }, enqueued)
        p.update(pages, 3)
        assertEquals(pages[7], enqueued.last())
        assertEquals(listOf(pages[4]), cancelled)
        assertEquals(4, enqueued.size)
    }

    @Test fun jumpCancelsOldWindow() {
        val p = preloader()
        p.update(pages, 2)
        p.update(pages, 20)
        assertEquals(listOf(4, 5, 6).map { pages[it] }.toSet(), cancelled.toSet())
        assertEquals(listOf(22, 23, 24).map { pages[it] }, enqueued.takeLast(3))
    }

    @Test fun disabledEnqueuesNothingAndCancelsActive() {
        val p = preloader()
        p.update(pages, 2)
        on = false
        p.update(pages, 3)
        assertEquals(3, cancelled.size)
        assertEquals(3, enqueued.size)
    }

    @Test fun localPagesAreSkippedAndWarmTakesFirstTwo() {
        val p = preloader()
        p.update(listOf("/data/a.jpg", "/data/b.jpg", "/data/c.jpg"), 0)
        assertTrue(enqueued.isEmpty())
        p.warm(pages)
        assertEquals(pages.take(2), enqueued)
    }
}
