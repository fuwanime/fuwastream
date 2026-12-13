package com.fuwanime.desktop

import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.common_error_connect
import com.fuwanime.desktop.res.common_error_stream_unavailable
import com.fuwanime.desktop.screens.ExploreState
import com.fuwanime.desktop.screens.ScheduleDay
import com.fuwanime.desktop.screens.daysFrom
import com.fuwanime.desktop.screens.nextEpisodeToWatch
import com.fuwanime.desktop.screens.plusPage
import com.fuwanime.desktop.store.appDataDir
import com.fuwanime.desktop.ui.coverScale
import com.fuwanime.desktop.ui.errorMessage
import java.io.File
import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseLogicTest {
    private fun eps(vararg n: String) = n.map { Episode(id = "e$it", number = it, title = "") }

    @Test fun detailPreselectsNextUnwatched() =
        assertEquals("e7", nextEpisodeToWatch(eps("8", "7", "6", "5"), setOf("e5", "e6"))?.id)

    @Test fun notStartedOffersTheFirstEpisode() =
        assertEquals("e1", nextEpisodeToWatch(eps("3", "2", "1"), emptySet())?.id)

    @Test fun allWatchedStaysOnTheNewest() =
        assertEquals("e3", nextEpisodeToWatch(eps("1", "2", "3"), setOf("e1", "e2", "e3"))?.id)

    @Test fun noEpisodesOffersNothing() = assertNull(nextEpisodeToWatch(emptyList(), setOf("e1")))

    @Test fun episodeNumbersSortAsNumbersNotText() =
        assertEquals("e10", nextEpisodeToWatch(eps("9", "10", "2"), setOf("e9"))?.id)

    @Test fun scheduleStartsToday() {
        val days = daysFrom(DayOfWeek.WEDNESDAY)
        assertEquals(ScheduleDay.WEDNESDAY, days.first())
        assertEquals(ScheduleDay.TUESDAY, days.last())
        assertEquals(7, days.toSet().size)
    }

    @Test fun coverNeverAbove1_5x() {
        assertEquals(1.5f, coverScale(600f, 900f, 200f, 300f))
        assertEquals(0.5f, coverScale(200f, 300f, 400f, 600f))
        // A wide picture in a tall slot is fitted by its width: shown whole, not cropped.
        assertEquals(0.25f, coverScale(200f, 300f, 800f, 450f))
        assertEquals(1f, coverScale(200f, 300f, 0f, 0f))
    }

    @Test fun pagesAppendWithoutRepeatsAndAnEmptyPageEndsTheList() {
        val a = Anime("1", "A"); val b = Anime("2", "B")
        val first = ExploreState().plusPage(listOf(a, b))
        assertEquals(listOf(a, b), first.items); assertFalse(first.endReached); assertFalse(first.loading)
        val again = first.plusPage(listOf(b))
        assertEquals(2, again.items.size); assertTrue(again.endReached)
    }

    @Test fun exploreEmptyOnlyAfterLoading() {
        assertFalse(ExploreState().isEmpty)
        assertTrue(ExploreState().plusPage(emptyList()).isEmpty)
        assertFalse(ExploreState(loading = false, error = RuntimeException()).isEmpty)
    }

    @Test fun errorNamesTheSource() {
        assertEquals(Res.string.common_error_stream_unavailable to "Kuramanime", errorMessage(SourceException(SourceError.StreamUnavailable, "kr")))
        assertEquals(Res.string.common_error_connect to null, errorMessage(java.io.IOException("x")))
        assertNull(errorMessage(SourceException(SourceError.NotFound)).second)
    }

    @Test fun dataDirPerOs() {
        assertEquals(File("/home/a/.local/share", "fuwastream"), appDataDir("Linux", emptyMap(), "/home/a"))
        assertEquals(File("/data", "fuwastream"), appDataDir("Linux", mapOf("XDG_DATA_HOME" to "/data"), "/home/a"))
        assertEquals(File("C:\\Users\\a\\AppData\\Roaming", "FuwaStream"), appDataDir("Windows 11", mapOf("APPDATA" to "C:\\Users\\a\\AppData\\Roaming"), "C:\\Users\\a"))
    }
}
