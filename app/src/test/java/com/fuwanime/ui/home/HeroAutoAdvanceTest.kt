package com.fuwanime.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroAutoAdvanceTest {
    @Test fun normalAdvances() = assertTrue(heroAutoAdvance(3, userScrolling = false, talkBackOn = false, reduceMotion = false))
    @Test fun singleItemNeverAdvances() = assertFalse(heroAutoAdvance(1, false, false, false))
    @Test fun talkBackPauses() = assertFalse(heroAutoAdvance(3, false, true, false))
    @Test fun reduceMotionPauses() = assertFalse(heroAutoAdvance(3, false, false, true))
    @Test fun userScrollingPauses() = assertFalse(heroAutoAdvance(3, true, false, false))
}
