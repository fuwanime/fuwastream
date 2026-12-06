package com.fuwanime.data.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateTest {
    @Test fun indeterminateWhenTotalUnknown() {
        val p = liveProgress(0, 0)
        assertNull(p.percent)
        assertNull(p.chipText)
        assertEquals(emptyList<Int>(), p.segments)
    }

    @Test fun percentAndChip() {
        assertEquals(33, liveProgress(1, 3).percent)
        assertEquals("33%", liveProgress(1, 3).chipText)
        assertEquals("100%", liveProgress(3, 3).chipText)
    }

    @Test fun clampsOutOfRange() {
        assertEquals(100, liveProgress(9, 3).percent)
        assertEquals(0, liveProgress(-2, 3).percent)
    }

    @Test fun oneSegmentPerStepCappedAtTen() {
        assertEquals(listOf(1, 1, 1), liveProgress(1, 3).segments)
        assertEquals(10, liveProgress(1, 50).segments.size)
    }

    @Test fun promotableTruthTable() {
        assertFalse(livePromotable(35, 2, true, true, false))
        assertTrue(livePromotable(36, 2, true, true, false))
        assertFalse(livePromotable(36, 1, true, true, false)) // IMPORTANCE_MIN
        assertFalse(livePromotable(36, 2, false, true, false))
        assertFalse(livePromotable(36, 2, true, false, false))
        assertFalse(livePromotable(36, 2, true, true, true))
    }
}
