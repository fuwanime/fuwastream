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
        for (slot in -7..7) assertEquals("$slot", -100f, shelfJoint(slot, slot.toFloat(), size), 0.01f)
    }

    @Test fun spinesStandOneGapFromTheCover() {
        // A spine ends at its own joint, and the next one starts after the cover and a gap.
        assertEquals(-110f, shelfJoint(1, 2f, size), 0.01f)
        assertEquals(-110f - 58f, shelfJoint(0, 2f, size), 0.01f)
        assertEquals(100f + 10f + 48f, shelfJoint(3, 2f, size), 0.01f)
        assertEquals(100f + 10f + 48f + 10f + 48f, shelfJoint(4, 2f, size), 0.01f)
    }

    @Test fun casesNeverOverlapWhileTurning() {
        var position = -2f
        while (position <= 4f) {
            for (i in -4 until 6) {
                val end = shelfJoint(i, position, size) + 200f * shelfCos(i, position)
                val nextStart = shelfJoint(i + 1, position, size) - 48f * shelfSin(i + 1, position)
                assertEquals("case $i at $position", 10f, nextStart - end, 0.05f)
            }
            position += 0.05f
        }
    }

    @Test fun shelfMovesWithoutJumps() {
        var position = -3.12f
        var last = shelfJoint(1, position, size)
        while (position < 5.12f) {
            position += 0.01f
            val now = shelfJoint(1, position, size)
            assertTrue("jump at $position: $last to $now", kotlin.math.abs(now - last) < 6f)
            last = now
        }
    }

    @Test fun loopingShelfFillsBothSidesOfEveryCase() {
        for (count in 5..8) for (front in -9..9) {
            val shown = (0 until count).map { shelfSlot(count, it, front.toFloat()) }.filter { shelfEdge(count, it, front.toFloat()) == 1f }
            assertTrue("$count at $front: $shown", shown.containsAll((front - 2..front + 2).toList()))
            shown.forEach { assertEquals(it, shelfSlot(count, shelfIndex(count, it), front.toFloat())) }
        }
    }

    @Test fun casesChangeSidesUnseen() {
        for (count in 5..8) for (index in 0 until count) {
            var position = -6f
            var slot = shelfSlot(count, index, position)
            while (position < 6f) {
                position += 0.01f
                val now = shelfSlot(count, index, position)
                if (now != slot) assertTrue("$index of $count at $position", shelfEdge(count, now, position) < 0.05f)
                slot = now
            }
        }
    }

    @Test fun shortShelfKeepsItsEnds() {
        assertFalse(shelfLoops(4))
        assertEquals(3, shelfSlot(4, 3, 0f))
        assertEquals(1f, shelfEdge(4, 3, 0f), 0f)
        assertEquals(3, shelfIndex(4, 9))
    }

    @Test fun loopingShelfCountsOnPastItsEnds() {
        assertEquals(0, shelfIndex(5, 5))
        assertEquals(4, shelfIndex(5, -1))
        assertEquals(5, shelfSettle(5, start = 4, position = 4f, velocity = -900f, flick = 400f))
        assertEquals(-1, shelfSettle(5, start = 0, position = 0f, velocity = 900f, flick = 400f))
    }

    @Test fun dragSettlesOnTheNearestCase() {
        assertEquals(2, shelfSettle(5, start = 2, position = 2.4f, velocity = 0f, flick = 400f))
        assertEquals(3, shelfSettle(5, start = 2, position = 2.6f, velocity = 0f, flick = 400f))
    }

    @Test fun flickMovesOneCaseAndStopsAtTheEnds() {
        assertEquals(3, shelfSettle(5, start = 2, position = 2.1f, velocity = -900f, flick = 400f))
        assertEquals(1, shelfSettle(5, start = 2, position = 1.9f, velocity = 900f, flick = 400f))
        assertEquals(0, shelfSettle(4, start = 0, position = 0f, velocity = 900f, flick = 400f))
        assertEquals(3, shelfSettle(4, start = 3, position = 3f, velocity = -900f, flick = 400f))
    }

    @Test fun emptyShelfIsHarmless() {
        assertEquals(0, shelfIndex(0, 3))
        assertEquals(0, shelfSettle(0, 0, 0f, 0f, 400f))
    }

    @Test fun coverFitsSmallAndLargeScreens() {
        assertEquals(147.2f, shelfCoverWidthDp(320, 640), 0.01f)
        assertEquals(165.6f, shelfCoverWidthDp(360, 800), 0.01f)
        assertEquals(200f, shelfCoverWidthDp(900, 1200), 0f)
    }

    @Test fun spineTextFollowsTheBetterContrast() {
        assertTrue(spineTextIsDark(0.6f))
        assertFalse(spineTextIsDark(0.06f))
    }

    private fun rad(i: Int, p: Float) = Math.toRadians(shelfAngle(i, p).toDouble())
    private fun shelfCos(i: Int, p: Float) = Math.cos(rad(i, p)).toFloat()
    private fun shelfSin(i: Int, p: Float) = Math.sin(rad(i, p)).toFloat()
}
