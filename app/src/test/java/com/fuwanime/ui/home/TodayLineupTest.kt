package com.fuwanime.ui.home

import com.fuwanime.data.Anime
import org.junit.Assert.assertEquals
import org.junit.Test

class TodayLineupTest {
    private fun a(id: String, time: String) = Anime(id = id, title = id, nextAirTime = time)

    @Test fun startsWithWhatComesNextAndEndsWithWhatAired() {
        val slots = todayLineup(
            listOf(a("early", "2026-12-23 01:00:00"), a("late", "2026-12-23 23:00:00"), a("none", ""), a("next", "18:30 WIB"), a("noon", "2026-12-23 12:00:00")),
            clock = "18:00",
        )
        assertEquals(listOf("next", "late", "none", "noon", "early"), slots.map { it.anime.id })
        assertEquals(listOf(AirPhase.NEXT, AirPhase.LATER, AirPhase.UNKNOWN, AirPhase.AIRED, AirPhase.AIRED), slots.map { it.phase })
        assertEquals("18:30", slots.first().time)
    }

    @Test fun titlesAiringTogetherAreAllNext() {
        val slots = todayLineup(listOf(a("x", "20:00"), a("y", "20:00"), a("z", "21:00")), clock = "19:00")
        assertEquals(listOf(AirPhase.NEXT, AirPhase.NEXT, AirPhase.LATER), slots.map { it.phase })
    }

    @Test fun repeatedTitleShowsOnce() {
        assertEquals(1, todayLineup(listOf(a("x", "20:00"), a("x", "20:00")), clock = "19:00").size)
    }

    @Test fun clockRunsOnJakartaTime() {
        assertEquals("07:00", scheduleClock(0L))
    }
}
