package com.fuwanime

import com.fuwanime.ui.navigation.WidthClass
import com.fuwanime.ui.navigation.contentMaxWidthDp
import com.fuwanime.ui.navigation.twoPaneDetail
import com.fuwanime.ui.navigation.widthClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowClassTest {
    @Test fun breakpointsAt600And840() {
        assertEquals(WidthClass.COMPACT, widthClass(599))
        assertEquals(WidthClass.MEDIUM, widthClass(600))
        assertEquals(WidthClass.MEDIUM, widthClass(839))
        assertEquals(WidthClass.EXPANDED, widthClass(840))
    }

    @Test fun phonesAreNeverCappedWiderScreensAre() {
        assertEquals(Int.MAX_VALUE, contentMaxWidthDp(WidthClass.COMPACT))
        assertEquals(840, contentMaxWidthDp(WidthClass.MEDIUM))
        assertEquals(840, contentMaxWidthDp(WidthClass.EXPANDED))
    }

    @Test fun twoPaneNeedsExpandedWidthAndRoomInHeight() {
        assertTrue(twoPaneDetail(840, 480))
        assertTrue(twoPaneDetail(1280, 800))
        assertFalse(twoPaneDetail(839, 800))
        assertFalse(twoPaneDetail(900, 479))
        assertFalse(twoPaneDetail(412, 915))
    }
}
