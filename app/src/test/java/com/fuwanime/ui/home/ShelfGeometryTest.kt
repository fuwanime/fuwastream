package com.fuwanime.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfGeometryTest {
    private val size = ShelfSize(cover = 200f, spine = 48f, gap = 10f)

    @Test fun selectedCaseFacesTheViewerAndTheRestShowSpines() {
        assertEquals(0f, shelfAngle(2, 2f), 0f)
        assertEquals(90f, shelfAngle(1, 2f), 0f)
        assertEquals(90f, shelfAngle(5, 2f), 0f)
        assertEquals(200f, shelfCaseWidth(2, 2f, size), 0.01f)
        assertEquals(48f, shelfCaseWidth(0, 2f, size), 0.01f)
    }

    @Test fun selectedCoverSitsInTheMiddle() {
        for (count in 1..6) for (i in 0 until count) {
            assertEquals("$i of $count", -100f, shelfJoint(count, i, i.toFloat(), size), 0.01f)
        }
    }

    @Test fun spinesStandOneGapFromTheCover() {
        // A spine ends at its own joint, and the next one starts after the cover and a gap.
        assertEquals(-110f, shelfJoint(5, 1, 2f, size), 0.01f)
        assertEquals(100f + 10f + 48f, shelfJoint(5, 3, 2f, size), 0.01f)
        assertEquals(100f + 10f + 48f + 10f + 48f, shelfJoint(5, 4, 2f, size), 0.01f)
    }

    @Test fun casesNeverOverlapWhileTurning() {
        var position = 0f
        while (position <= 4f) {
            for (i in 0 until 4) {
                val end = shelfJoint(5, i, position, size) + 200f * shelfCos(i, position)
                val nextStart = shelfJoint(5, i + 1, position, size) - 48f * shelfSin(i + 1, position)
                assertEquals("case $i at $position", 10f, nextStart - end, 0.05f)
            }
            position += 0.05f
        }
    }

    @Test fun shelfMovesWithoutJumps() {
        var last = shelfJoint(6, 3, -0.12f, size)
        var position = -0.12f
        while (position < 5.12f) {
            position += 0.01f
            val now = shelfJoint(6, 3, position, size)
            assertTrue("jump at $position: $last to $now", kotlin.math.abs(now - last) < 6f)
            last = now
        }
    }

    @Test fun dragSettlesOnTheNearestCase() {
        assertEquals(2, shelfSettle(5, start = 2, position = 2.4f, velocity = 0f, flick = 400f))
        assertEquals(3, shelfSettle(5, start = 2, position = 2.6f, velocity = 0f, flick = 400f))
    }

    @Test fun flickMovesOneCaseAndStopsAtTheEnds() {
        assertEquals(3, shelfSettle(5, start = 2, position = 2.1f, velocity = -900f, flick = 400f))
        assertEquals(1, shelfSettle(5, start = 2, position = 1.9f, velocity = 900f, flick = 400f))
        assertEquals(0, shelfSettle(5, start = 0, position = 0f, velocity = 900f, flick = 400f))
        assertEquals(4, shelfSettle(5, start = 4, position = 4f, velocity = -900f, flick = 400f))
    }

    @Test fun emptyShelfIsHarmless() {
        assertEquals(0f, shelfJoint(0, 0, 0f, size), 0f)
        assertEquals(0, shelfSettle(0, 0, 0f, 0f, 400f))
    }

    @Test fun coverFitsSmallAndLargeScreens() {
        assertEquals(160f, shelfCoverWidthDp(320, 640), 0f)
        assertEquals(196f, shelfCoverWidthDp(392, 850), 0f)
        assertEquals(208f, shelfCoverWidthDp(900, 1200), 0f)
    }

    @Test fun spineTextFollowsTheBetterContrast() {
        assertTrue(spineTextIsDark(0.6f))
        assertFalse(spineTextIsDark(0.06f))
    }

    private fun rad(i: Int, p: Float) = Math.toRadians(shelfAngle(i, p).toDouble())
    private fun shelfCos(i: Int, p: Float) = Math.cos(rad(i, p)).toFloat()
    private fun shelfSin(i: Int, p: Float) = Math.sin(rad(i, p)).toFloat()
}
