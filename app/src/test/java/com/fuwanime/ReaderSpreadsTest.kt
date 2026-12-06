package com.fuwanime

import com.fuwanime.data.local.ReaderMode
import com.fuwanime.ui.manga.dualPageActive
import com.fuwanime.ui.manga.effectiveReaderMode
import com.fuwanime.ui.manga.isRtl
import com.fuwanime.ui.manga.pageReadAtUnit
import com.fuwanime.ui.manga.spreadOfPage
import com.fuwanime.ui.manga.spreadOrder
import com.fuwanime.ui.manga.spreads
import com.fuwanime.ui.manga.tapAction
import com.fuwanime.ui.manga.TapAction
import com.fuwanime.ui.manga.TapLayout
import com.fuwanime.ui.manga.volumeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSpreadsTest {
    @Test fun coverAloneThenPairsWithOddLast() {
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4), listOf(5)), spreads(6, true))
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4)), spreads(5, true))
    }

    @Test fun withoutCoverPairsFromTheStart() {
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), spreads(5, false))
    }

    @Test fun tinyChapters() {
        assertEquals(emptyList<List<Int>>(), spreads(0, true))
        assertEquals(listOf(listOf(0)), spreads(1, true))
        assertEquals(listOf(listOf(0), listOf(1)), spreads(2, true))
    }

    @Test fun everyPageAppearsOnceInOrder() {
        for (n in 0..9) for (cover in listOf(true, false)) {
            assertEquals((0 until n).toList(), spreads(n, cover).flatten())
        }
    }

    @Test fun spreadOfPageRoundTrip() {
        val s = spreads(7, true)
        for (p in 0 until 7) assertTrue(p in s[spreadOfPage(p, s)])
        assertEquals(0, spreadOfPage(0, s))
        assertEquals(1, spreadOfPage(2, s))
        assertEquals(s.lastIndex, spreadOfPage(99, s))
        assertEquals(0, spreadOfPage(3, emptyList()))
    }

    @Test fun rtlShowsFirstPageOnTheRight() {
        assertEquals(listOf(2, 1), spreadOrder(true, listOf(1, 2)))
        assertEquals(listOf(1, 2), spreadOrder(false, listOf(1, 2)))
        assertEquals(listOf(0), spreadOrder(true, listOf(0)))
    }

    @Test fun dualOnlyOnWideLandscape() {
        assertTrue(dualPageActive(1280, 800))
        assertTrue(dualPageActive(900, 600))
        assertFalse(dualPageActive(800, 360)) // phone landscape stays single
        assertFalse(dualPageActive(800, 800))
        assertFalse(dualPageActive(700, 1200)) // portrait tablet
        assertFalse(dualPageActive(599, 300))
        assertTrue(dualPageActive(960, 480))
    }

    @Test fun inactiveDualFallsBackToSinglePageModes() {
        assertEquals(ReaderMode.SINGLE_PAGE, effectiveReaderMode(ReaderMode.DUAL_PAGE, false))
        assertEquals(ReaderMode.RIGHT_TO_LEFT, effectiveReaderMode(ReaderMode.DUAL_PAGE_RTL, false))
        assertEquals(ReaderMode.DUAL_PAGE, effectiveReaderMode(ReaderMode.DUAL_PAGE, true))
        assertEquals(ReaderMode.WEBTOON, effectiveReaderMode(ReaderMode.WEBTOON, true))
    }

    @Test fun dualRtlReversesTapsAndVolumeLikeRtl() {
        assertTrue(ReaderMode.DUAL_PAGE_RTL.isRtl())
        assertFalse(ReaderMode.DUAL_PAGE.isRtl())
        assertEquals(TapAction.NEXT, tapAction(5f, 100f, TapLayout.EDGES, ReaderMode.DUAL_PAGE_RTL))
        assertEquals(TapAction.NEXT, tapAction(95f, 100f, TapLayout.EDGES, ReaderMode.DUAL_PAGE))
        assertEquals(TapAction.NEXT, volumeAction(true, ReaderMode.DUAL_PAGE_RTL))
    }

    @Test fun lastSpreadReportsTheLastPage() {
        val units = spreads(7, true) // [0] [1,2] [3,4] [5,6]
        assertEquals(6, pageReadAtUnit(3, units, 7))
        assertEquals(2, pageReadAtUnit(1, units, 7))
        assertEquals(6, pageReadAtUnit(4, units, 7)) // end card
    }
}
