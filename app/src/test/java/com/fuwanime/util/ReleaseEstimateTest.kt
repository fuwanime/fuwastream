package com.fuwanime.util

import com.fuwanime.data.manga.MangaChapter
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseEstimateTest {
    private val jakarta = TimeZone.getTimeZone("Asia/Jakarta")
    private val dayMs = 86_400_000L
    private val hour = 3_600_000L

    // 2026-12-07 is a Monday; 00:00 UTC = 07:00 WIB. Epoch day 20794.
    private val now = 1_796_601_600_000L
    private val today = 20794

    /** Local noon (WIB) of epoch day [n]. */
    private fun d(n: Int) = n * dayMs + 5 * hour

    private fun est(vararg days: Int) = estimateRelease(days.map { d(it) }, now, jakarta)

    @Test fun weeklyThursdays() {
        assertEquals(ReleaseEstimate.Weekly(7, 20797, Day.THURSDAY), est(20769, 20776, 20783, 20790))
    }

    @Test fun biweekly() {
        assertEquals(ReleaseEstimate.Weekly(14, 20804, Day.THURSDAY), est(20762, 20776, 20790))
    }

    @Test fun daily() {
        assertEquals(ReleaseEstimate.Weekly(1, 20795, Day.TUESDAY), est(20791, 20792, 20793, 20794))
    }

    @Test fun twoDistinctDaysIsNotEnough() {
        assertEquals(ReleaseEstimate.NotEnoughData, est(20776, 20790))
    }

    @Test fun threeDistinctDaysIsEnough() {
        assertEquals(ReleaseEstimate.Weekly(7, 20797, Day.THURSDAY), est(20776, 20783, 20790))
    }

    @Test fun batchDropIsOneDistinctDay() {
        val burst = (0 until 20).map { d(20790) + it * hour / 4 }
        assertEquals(ReleaseEstimate.NotEnoughData, estimateRelease(burst, now, jakarta))
    }

    @Test fun datesAfterTomorrowAreIgnoredButTomorrowCounts() {
        assertEquals(ReleaseEstimate.NotEnoughData, est(20783, 20790, 20800))
        assertEquals(ReleaseEstimate.Weekly(7, 20802, Day.TUESDAY), est(20780, 20787, 20795))
    }

    @Test fun hiatusBoundaryIsExactlyFourTimesInterval() {
        // interval 7, last = today - 28: not hiatus, next rolls forward to today.
        assertEquals(ReleaseEstimate.Weekly(7, 20794, Day.MONDAY), est(20752, 20759, 20766))
        // one day more is a hiatus.
        assertEquals(ReleaseEstimate.Hiatus(20765), est(20751, 20758, 20765))
    }

    @Test fun intervalIsClampedTo28() {
        assertEquals(ReleaseEstimate.Weekly(28, 20806, Day.SATURDAY), est(20574, 20634, 20694))
    }

    @Test fun onlyNewestTenDistinctDaysCount() {
        // 10 daily days after a long-ago pair: the old gaps must not matter.
        val days = intArrayOf(20000, 20100) + IntArray(10) { 20785 + it }
        assertEquals(ReleaseEstimate.Weekly(1, 20795, Day.TUESDAY), est(*days))
    }

    @Test fun jakartaDayBoundaryUsesLocalDay() {
        // 18:00 UTC is 01:00 the next day in WIB.
        val dates = listOf(20769, 20776, 20783).map { it * dayMs + 18 * hour }
        assertEquals(ReleaseEstimate.Weekly(7, 20798, Day.FRIDAY), estimateRelease(dates, now, jakarta))
    }

    private fun ch(id: String, number: String?, publishAt: Long, readableAt: Long = 0) =
        MangaChapter(id, number, null, "en", null, 0, null, publishAt, readableAt)

    @Test fun duplicateNumbersKeepTheEarliestDate() {
        val dates = chapterDates(listOf(ch("a", "5", 300), ch("b", "5", 100), ch("c", "6", 200, readableAt = 50)))
        assertEquals(listOf(100L, 50L), dates)
    }

    @Test fun zeroDatesAreDropped() {
        assertEquals(listOf(100L), chapterDates(listOf(ch("a", "1", 0), ch("b", "2", 100), ch("c", "2", 0))))
    }

    @Test fun fiveAndFivePointZeroAreTheSameChapter() {
        assertEquals(listOf(100L), chapterDates(listOf(ch("a", "5", 300), ch("b", "5.0", 100))))
    }

    @Test fun storedListWinsAndFetchRunsOnlyWithoutOne() = kotlinx.coroutines.runBlocking {
        var fetched = 0
        val stored = listOf(ch("a", "1", 1))
        val fresh = listOf(ch("b", "2", 2))
        assertEquals(stored, chaptersForEstimate(stored) { fetched++; fresh })
        assertEquals(0, fetched)
        assertEquals(fresh, chaptersForEstimate(null) { fetched++; fresh })
        assertEquals(fresh, chaptersForEstimate(emptyList()) { fetched++; fresh })
        assertEquals(2, fetched)
    }
}
