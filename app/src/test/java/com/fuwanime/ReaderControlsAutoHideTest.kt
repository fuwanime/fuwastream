package com.fuwanime

import com.fuwanime.ui.manga.READER_CONTROLS_HIDE_DELAY_MS
import com.fuwanime.data.local.ReaderMode
import com.fuwanime.ui.manga.ReaderControlsState
import com.fuwanime.ui.manga.pageFromSlider
import com.fuwanime.ui.manga.sliderReversed
import com.fuwanime.ui.manga.sliderValueForPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderControlsAutoHideTest {
    @Test
    fun controlsHideExactlyAfterTheDelay() {
        val s = ReaderControlsState(visible = true, lastInteractionMs = 1_000)
        assertTrue(s.tick(1_000 + READER_CONTROLS_HIDE_DELAY_MS - 1).visible)
        assertFalse(s.tick(1_000 + READER_CONTROLS_HIDE_DELAY_MS).visible)
    }

    @Test
    fun anInteractionResetsTheHideTimer() {
        val s = ReaderControlsState(visible = true, lastInteractionMs = 0)
        val touched = s.touched(2_000)
        assertTrue(touched.visible)
        assertEquals(2_000, touched.lastInteractionMs)
        assertTrue(touched.tick(2_000 + READER_CONTROLS_HIDE_DELAY_MS - 1).visible)
        assertFalse(touched.tick(2_000 + READER_CONTROLS_HIDE_DELAY_MS).visible)
    }

    @Test
    fun tappingTogglesVisibilityAndKeepsTheTimerFresh() {
        val visible = ReaderControlsState(visible = true, lastInteractionMs = 10)
        val hidden = visible.toggled(5_000)
        assertFalse(hidden.visible)
        assertEquals(5_000, hidden.lastInteractionMs)

        val shown = hidden.toggled(6_000)
        assertTrue(shown.visible)
        assertEquals(6_000, shown.lastInteractionMs)
        assertFalse(shown.tick(6_000 + READER_CONTROLS_HIDE_DELAY_MS).visible)
    }

    @Test
    fun theAccessibilityShowActionRevealsHiddenControls() {
        val hidden = ReaderControlsState(visible = false, lastInteractionMs = 100)
        val shown = hidden.shown(7_000)
        assertTrue(shown.visible)
        assertEquals(7_000, shown.lastInteractionMs)
        assertFalse(shown.tick(7_000 + READER_CONTROLS_HIDE_DELAY_MS).visible)
    }

    @Test
    fun tickingHiddenControlsDoesNotBringThemBack() {
        val hidden = ReaderControlsState(visible = false, lastInteractionMs = 0)
        assertFalse(hidden.tick(999_999).visible)
    }

    @Test
    fun remainingMsCountsDownAndNeverGoesNegative() {
        val s = ReaderControlsState(visible = true, lastInteractionMs = 1_000)
        assertEquals(READER_CONTROLS_HIDE_DELAY_MS, s.remainingMs(1_000))
        assertEquals(READER_CONTROLS_HIDE_DELAY_MS - 1_000, s.remainingMs(2_000))
        assertEquals(0, s.remainingMs(1_000 + READER_CONTROLS_HIDE_DELAY_MS + 5_000))
        assertEquals(0, ReaderControlsState(visible = false, lastInteractionMs = 0).remainingMs(999_999))
    }

    @Test
    fun controlsAreVisibleOnOpenByDefault() {
        assertTrue(ReaderControlsState().visible)
    }

    @Test
    fun draggingTheSliderKeepsTheToolbarUpUntilTheDragStops() {
        var s = ReaderControlsState(visible = true, lastInteractionMs = 0)
        for (t in listOf(2_000L, 4_000L, 6_000L)) s = s.touched(t).tick(t)
        assertTrue(s.visible)
        assertFalse(s.tick(6_000 + READER_CONTROLS_HIDE_DELAY_MS).visible)
    }

    @Test
    fun sliderValueMapsToTheNearestPageAndClamps() {
        assertEquals(0, pageFromSlider(0f, 1))
        assertEquals(0, pageFromSlider(5f, 1))
        assertEquals(0, pageFromSlider(-3f, 10))
        assertEquals(9, pageFromSlider(9f, 10))
        assertEquals(9, pageFromSlider(42f, 10))
        assertEquals(4, pageFromSlider(3.6f, 10))
        assertEquals(0, pageFromSlider(2f, 0))
    }

    @Test
    fun pageMapsBackToSliderValueAndRoundTrips() {
        assertEquals(0f, sliderValueForPage(0, 1), 0f)
        assertEquals(0f, sliderValueForPage(-1, 10), 0f)
        assertEquals(9f, sliderValueForPage(99, 10), 0f)
        for (p in 0..11) assertEquals(p, pageFromSlider(sliderValueForPage(p, 12), 12))
    }

    @Test
    fun onlyRightToLeftMirrorsTheSlider() {
        assertTrue(sliderReversed(ReaderMode.RIGHT_TO_LEFT))
        assertFalse(sliderReversed(ReaderMode.SINGLE_PAGE))
        assertFalse(sliderReversed(ReaderMode.WEBTOON))
    }
}
