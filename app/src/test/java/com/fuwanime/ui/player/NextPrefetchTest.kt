package com.fuwanime.ui.player

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextPrefetchTest {
    private val dur = 24 * 60_000L
    private fun should(pos: Long, d: Long = dur, next: String? = "n", done: String? = null, off: Boolean = false) =
        shouldPreResolve(pos, d, next, done, off)

    @Test fun noNextOfflineDoneOrUnknownDuration() {
        assertFalse(should(dur - 1_000, next = null))
        assertFalse(should(dur - 1_000, off = true))
        assertFalse(should(dur - 1_000, done = "n"))
        assertFalse(should(100, d = 0))
    }

    @Test fun ninetySecondWindow() {
        assertFalse(should(dur - 91_000))
        assertTrue(should(dur - 89_000))
    }

    @Test fun shortEpisodeUsesProgressOnly() {
        val d = 2 * 60_000L
        assertFalse(should(d * 80 / 100, d = d))
        assertTrue(should(d * 86 / 100, d = d))
    }

    @Test fun ttlWithFakeClock() {
        val p = PreResolved("n", "x", atMs = 1_000)
        assertTrue(p.fresh(1_000 + PRERESOLVE_TTL_MS - 1, "n"))
        assertFalse(p.fresh(1_000 + PRERESOLVE_TTL_MS, "n"))
        assertFalse(p.fresh(1_000, "other"))
    }

    // #135: the faster catalogue (ak) used to win and served video from a slow host; kr must keep priority.
    @Test fun higherPriorityWinsEvenWhenSlower() = runTest {
        assertEquals("kr", firstByPriority<String>(12_000, { delay(1_000); "kr" }, { delay(100); "ak" }))
        assertEquals(1_000, currentTime)
    }

    @Test fun lowerPriorityUsedWhenHigherFailsAndLoserIsCancelled() = runTest {
        var loserFinished = false
        assertEquals("ak", firstByPriority<String>(12_000, { delay(500); null }, { delay(1_000); "ak" }, { delay(5_000); loserFinished = true; "rj" }))
        assertEquals(1_000, currentTime)
        assertFalse(loserFinished)
        assertEquals("ak", firstByPriority<String>(12_000, { error("boom") }, { "ak" }))
    }

    @Test fun capReturnsFinishedLowerBranch() = runTest {
        assertEquals("ak", firstByPriority<String>(12_000, { delay(20_000); "kr" }, { delay(1_000); "ak" }))
        assertEquals(12_000, currentTime)
    }

    @Test fun aLoserStuckInBlockingIoDoesNotHoldTheWinner() = runTest {
        val start = System.nanoTime()
        val r = firstByPriority<String>(
            12_000,
            { "fast" },
            { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Thread.sleep(2_000) }; "slow" },
        )
        assertEquals("fast", r)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 1_000)
    }

    @Test fun allNullReturnsNull() = runTest {
        assertNull(firstByPriority<String>(12_000, { null }, { error("x") }))
    }

    @Test fun timeoutReturnsNull() = runTest {
        assertNull(firstByPriority<String>(12_000, { delay(20_000); "late" }))
        assertEquals(12_000, currentTime)
    }
}
