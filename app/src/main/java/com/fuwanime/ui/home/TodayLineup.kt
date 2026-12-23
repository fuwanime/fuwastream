package com.fuwanime.ui.home

import com.fuwanime.data.Anime
import com.fuwanime.util.airTime
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Where a title of today's schedule stands against the clock. */
enum class AirPhase { NEXT, LATER, AIRED, UNKNOWN }

/** One title of today with its air time as "HH:mm"; blank when the schedule gives none. */
data class TodaySlot(val anime: Anime, val time: String, val phase: AirPhase)

private val Clock = Regex("""\b([01]\d|2[0-3]):[0-5]\d""")

/** The schedule's clock: it lists air times in Jakarta time, so the comparison uses the same one. */
fun scheduleClock(nowMs: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Jakarta") }.format(Date(nowMs))

/** Today's titles, soonest first from [clock] ("HH:mm") on, then the ones without a time, then those already aired, newest first. */
fun todayLineup(items: List<Anime>, clock: String): List<TodaySlot> {
    val timed = items.distinctBy { it.id }.map { it to Clock.find(airTime(it.nextAirTime))?.value.orEmpty() }
    val ahead = timed.filter { it.second > clock }.sortedBy { it.second }
    val unknown = timed.filter { it.second.isEmpty() }
    val aired = timed.filter { it.second.isNotEmpty() && it.second <= clock }.sortedByDescending { it.second }
    return ahead.map { (anime, time) -> TodaySlot(anime, time, if (time == ahead.first().second) AirPhase.NEXT else AirPhase.LATER) } +
        unknown.map { (anime, _) -> TodaySlot(anime, "", AirPhase.UNKNOWN) } +
        aired.map { (anime, time) -> TodaySlot(anime, time, AirPhase.AIRED) }
}
