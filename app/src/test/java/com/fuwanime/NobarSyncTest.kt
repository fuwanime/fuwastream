package com.fuwanime

import com.fuwanime.data.nobar.NobarClock
import com.fuwanime.data.nobar.NobarSync
import com.fuwanime.data.nobar.RoomCode
import com.fuwanime.data.nobar.SyncAction
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NobarSyncTest {
    // Host was at 10_000 ms at server time 1_000 and is playing; server now is 1_000, so the target is 10_000.
    private fun decide(local: Long, hostPlaying: Boolean = true, localPlaying: Boolean = true, since: Long = 10_000, rate: Float = 1f, now: Long = 1_000) =
        NobarSync.decide(hostPlaying, 10_000, 1_000, now, local, localPlaying, since, rate)

    @Test fun smallDriftResetsSpeedOnlyWhenNotAtOne() {
        assertEquals(SyncAction.Hold, decide(10_050))
        assertEquals(SyncAction.Speed(1f), decide(10_050, rate = 1.03f))
    }

    @Test fun behindSpeedsUpAheadSlowsDown() {
        val behind = decide(9_000) as SyncAction.Speed // drift -1s: 1 + 0.15
        assertEquals(1.05f, behind.rate, 0.0001f) // clamped
        val slightlyBehind = decide(9_750) as SyncAction.Speed // drift -0.25s: 1 + 0.5 * 0.15
        assertEquals(1.075f.coerceAtMost(1.05f), slightlyBehind.rate, 0.0001f)
        val ahead = decide(10_400) as SyncAction.Speed // 0.4s: sqrt(.4)*.15 = 0.0949 -> clamped 0.95
        assertEquals(0.95f, ahead.rate, 0.0001f)
        val mild = decide(10_120) as SyncAction.Speed // 0.12s: sqrt(.12)*.15 = 0.052 -> clamped
        assertEquals(0.95f, mild.rate, 0.0001f)
    }

    @Test fun rateIsClampedAndSignFollowsDrift() {
        for (d in listOf(100L, 500L, 1_999L)) {
            assertTrue((decide(10_000 - d) as SyncAction.Speed).rate in 1f..1.05f)
            assertTrue((decide(10_000 + d) as SyncAction.Speed).rate in 0.95f..1f)
        }
    }

    @Test fun largeDriftSeeksToExtrapolatedTarget() {
        assertEquals(SyncAction.Seek(10_500), decide(7_000, now = 1_500))
        assertEquals(SyncAction.Seek(10_000), decide(13_000))
    }

    @Test fun cooldownBlocksSecondSeek() {
        assertEquals(SyncAction.Hold, decide(7_000, since = 1_999))
        assertEquals(SyncAction.Seek(10_000), decide(7_000, since = 2_000))
    }

    @Test fun pausedHostDoesNotAdvanceTarget() {
        assertEquals(SyncAction.Seek(10_000), NobarSync.decide(false, 10_000, 1_000, 9_000, 0, false, 5_000))
    }

    @Test fun playPauseMismatch() {
        assertEquals(SyncAction.Play, decide(10_000, hostPlaying = true, localPlaying = false))
        assertEquals(SyncAction.Pause, decide(10_000, hostPlaying = false, localPlaying = true))
    }

    @Test fun clockUsesMinRttOfLastEight() {
        val c = NobarClock()
        assertEquals(0L, c.offsetMs)
        // server is 500 ms ahead; symmetric 20 ms rtt
        c.addSample(t1 = 1_000, serverMs = 1_510, t3 = 1_020)
        assertEquals(500L, c.offsetMs)
        // a slow, skewed sample must not win
        c.addSample(t1 = 2_000, serverMs = 2_900, t3 = 2_400)
        assertEquals(500L, c.offsetMs)
        assertEquals(2, c.count)
        assertEquals(1_500L + 500, c.serverNow(1_500))
    }

    @Test fun clockForgetsOldSamplesAndRejectsNegativeRtt() {
        val c = NobarClock()
        c.addSample(0, 100, 10) // rtt 10, offset 95
        repeat(8) { c.addSample(1_000L * (it + 1), 1_000L * (it + 1) + 300, 1_000L * (it + 1) + 100) } // rtt 100, offset 250
        assertEquals(250L, c.offsetMs)
        assertEquals(8, c.count)
        c.addSample(10, 5, 1)
        assertEquals(8, c.count)
    }

    @Test fun roomCodeShapeAndValidation() {
        val code = RoomCode.generate()
        assertEquals(6, code.length)
        assertTrue(RoomCode.isValid(code))
        assertEquals("ABC234", RoomCode.normalize(" abc234 "))
        assertNull(RoomCode.normalize("ABC23")) // short
        assertNull(RoomCode.normalize("ABC230")) // 0 not in alphabet
        assertNull(RoomCode.normalize("ABCI23")) // I not in alphabet
        assertFalse(RoomCode.isValid("abc234"))
        val a = RoomCode.generate(Random(1)); val b = RoomCode.generate(Random(1))
        assertEquals(a, b)
    }

    @Test fun pausedGapSeeksInsteadOfNudging() {
        val a = NobarSync.decide(false, 10_000, 0, 5_000, 11_000, false, 10_000)
        assertEquals(SyncAction.Seek(10_000), a)
        assertEquals(SyncAction.Hold, NobarSync.decide(false, 10_000, 0, 5_000, 11_000, false, 500))
        assertEquals(SyncAction.Hold, NobarSync.decide(false, 10_000, 0, 5_000, 10_200, false, 10_000))
    }
}
