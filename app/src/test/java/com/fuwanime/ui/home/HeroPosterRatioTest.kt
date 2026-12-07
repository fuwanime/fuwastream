package com.fuwanime.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HeroPosterRatioTest {
    @Test fun followsThePictureSoNoBandsShow() {
        assertEquals(0.7f, heroPosterRatio(0.7f), 0f)
        assertEquals(2f / 3f, heroPosterRatio(2f / 3f), 0f)
    }

    @Test fun clampsExtremesAndFallsBackOnJunk() {
        assertEquals(0.9f, heroPosterRatio(16f / 9f), 0f)
        assertEquals(0.55f, heroPosterRatio(0.3f), 0f)
        assertEquals(2f / 3f, heroPosterRatio(Float.NaN), 0f)
        assertEquals(2f / 3f, heroPosterRatio(0f), 0f)
    }
}
