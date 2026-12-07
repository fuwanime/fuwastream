package com.fuwanime.ui.schedule

import com.fuwanime.data.local.LibraryUpdateEntity
import com.fuwanime.util.Day
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingScheduleTest {
    private val jakarta = TimeZone.getTimeZone("Asia/Jakarta")
    private val hour = 3_600_000L
    private val day = 24 * hour

    // 2026-12-07 is a Monday. 00:00 UTC Monday = 07:00 WIB Monday.
    private val monday0Utc = 1_796_601_600_000L

    private fun row(id: String, content: String, at: Long, type: String = "MANGA", label: String = "1") =
        LibraryUpdateEntity("$type:$id", type, content, "T-$content", "p-$content", label, label.toDouble(), at, false)

    @Before fun setMain() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun resetMain() = Dispatchers.resetMain()

    @Test fun sundayEveningUtcIsMondayInJakarta() {
        assertEquals(Day.MONDAY, jakartaWeekday(monday0Utc - 4 * hour)) // Sun 20:00 UTC
    }

    @Test fun jakartaMidnightBoundary() {
        assertEquals(Day.SUNDAY, jakartaWeekday(monday0Utc - 7 * hour - 1)) // 23:59:59.999 WIB Sunday
        assertEquals(Day.MONDAY, jakartaWeekday(monday0Utc - 7 * hour)) // 00:00 WIB Monday
    }

    @Test fun ignoresAnimeRows() {
        val r = listOf(row("a", "x", monday0Utc, type = "ANIME"))
        assertTrue(detectedByDay(r, monday0Utc, jakarta).values.all { it.isEmpty() })
    }

    @Test fun dropsRowsOlderThanSevenLocalDays() {
        val now = monday0Utc + hour
        val old = row("old", "x", now - 7 * day)
        val edge = row("edge", "y", now - 6 * day)
        val byDay = detectedByDay(listOf(old, edge), now, jakarta)
        assertEquals(listOf("y"), byDay.values.flatten().map { it.contentId })
    }

    @Test fun sameTitleCollapsesToNewestChapterWithCount() {
        val now = monday0Utc + 5 * hour
        val rows = listOf(
            row("c1", "x", monday0Utc + hour, label = "1"),
            row("c3", "x", monday0Utc + 3 * hour, label = "3"),
            row("c2", "x", monday0Utc + 2 * hour, label = "2"),
        )
        val card = detectedByDay(rows, now, jakarta).getValue(Day.MONDAY).single()
        assertEquals("c3", card.chapterId)
        assertEquals("3", card.label)
        assertEquals(2, card.more)
    }

    @Test fun sameTitleOnTwoDaysShowsOnBoth() {
        val now = monday0Utc + 5 * hour
        val rows = listOf(row("a", "x", monday0Utc + hour), row("b", "x", monday0Utc - 12 * hour))
        val byDay = detectedByDay(rows, now, jakarta)
        assertEquals(1, byDay.getValue(Day.MONDAY).size)
        assertEquals(1, byDay.getValue(Day.SUNDAY).size)
    }

    @Test fun newestTitleFirstWithinADay() {
        val now = monday0Utc + 5 * hour
        val rows = listOf(row("a", "old", monday0Utc + hour), row("b", "new", monday0Utc + 3 * hour))
        assertEquals(listOf("new", "old"), detectedByDay(rows, now, jakarta).getValue(Day.MONDAY).map { it.contentId })
    }

    @Test fun landsOnTodayWhenSomethingDetectedElseLatest() {
        assertEquals(2, initialSchedulePage(hasDetected = true, todayIndex = 2))
        assertEquals(Day.entries.size, initialSchedulePage(hasDetected = false, todayIndex = 2))
    }

    @Test fun failedLatestWithEmptyListIsAnErrorNotEmpty() {
        val vm = ReadingScheduleViewModel({ error("boom") }, flowOf(emptyList()), flowOf(false))
        vm.load()
        val s = vm.latest.value
        assertNotNull(s.error)
        assertTrue(s.items.isEmpty())
        assertTrue(!s.loading)
    }

    @Test fun emptyLatestListIsAnErrorBecauseTheSourceSwallowedItsFailure() {
        val vm = ReadingScheduleViewModel({ emptyList() }, flowOf(emptyList()), flowOf(false))
        vm.load()
        val s = vm.latest.value
        assertNotNull(s.error)
        assertTrue(s.items.isEmpty())
        assertTrue(!s.loading)
    }

    @Test fun successfulLatestFillsItemsAndClearsError() {
        val vm = ReadingScheduleViewModel({ listOf(manga("1")) }, flowOf(emptyList()), flowOf(false))
        vm.load()
        val s = vm.latest.value
        assertNull(s.error)
        assertEquals(listOf("1"), s.items.map { it.id })
    }

    private fun series(id: String, e: com.fuwanime.util.ReleaseEstimate) = SeriesEstimate(id, "T-$id", "p-$id", e)
    private val thursday = com.fuwanime.util.ReleaseEstimate.Weekly(7, 0, Day.THURSDAY)

    @Test fun estimatedForDayMatchesWeekdayAndSkipsDetected() {
        val all = listOf(
            series("a", thursday),
            series("b", thursday),
            series("c", com.fuwanime.util.ReleaseEstimate.Weekly(7, 0, Day.FRIDAY)),
            series("d", com.fuwanime.util.ReleaseEstimate.NotEnoughData),
        )
        assertEquals(listOf("b"), estimatedForDay(Day.THURSDAY, all, detectedIds = setOf("a")).map { it.contentId })
    }

    @Test fun unknownSeriesAreNotEnoughDataAndHiatus() {
        val all = listOf(
            series("a", thursday),
            series("d", com.fuwanime.util.ReleaseEstimate.NotEnoughData),
            series("h", com.fuwanime.util.ReleaseEstimate.Hiatus(1)),
        )
        assertEquals(listOf("d", "h"), unknownSeries(all).map { it.contentId })
    }

    @Test fun failedTitleIsSkippedAndOthersEstimated() {
        val fav = flowOf(listOf(OngoingSeries("bad", "Bad", null), OngoingSeries("ok", "Ok", null)))
        val dates = listOf(20776, 20783, 20790).map { it * day + 5 * hour }
        val vm = ReadingScheduleViewModel(
            { emptyList() }, flowOf(emptyList()), flowOf(true),
            now = { monday0Utc }, ongoing = fav,
            loadDates = { id -> if (id == "bad") error("boom") else dates },
        )
        vm.loadEstimates()
        assertEquals(listOf("ok"), vm.estimates.value!!.map { it.contentId })
        assertEquals(Day.THURSDAY, (vm.estimates.value!!.single().estimate as com.fuwanime.util.ReleaseEstimate.Weekly).weekday)
    }

    @Test fun atMostTwentySeriesAreLoaded() {
        val fav = flowOf((1..30).map { OngoingSeries("m$it", "T$it", null) })
        var calls = 0
        val vm = ReadingScheduleViewModel({ emptyList() }, flowOf(emptyList()), flowOf(true), ongoing = fav, loadDates = { calls++; emptyList() })
        vm.loadEstimates()
        vm.loadEstimates()
        assertEquals(20, calls)
    }

    private fun manga(id: String) = com.fuwanime.data.manga.Manga(id, id, null, "", emptyList(), com.fuwanime.data.manga.MangaStatus.UNKNOWN, null, null)
}
