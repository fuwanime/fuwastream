package com.fuwanime.util

import com.fuwanime.data.manga.MangaChapter
import java.util.TimeZone

sealed interface ReleaseEstimate {
    data object NotEnoughData : ReleaseEstimate
    data class Hiatus(val lastDay: Int) : ReleaseEstimate
    data class Weekly(val intervalDays: Int, val nextDay: Int, val weekday: Day) : ReleaseEstimate
}

/** One date per chapter number (merged sources): the earliest of readableAt or publishAt; unknown (0) dates are dropped. */
fun chapterDates(chapters: List<MangaChapter>): List<Long> =
    chapters.groupBy { it.number?.let { n -> n.toDoubleOrNull() ?: n } ?: it.id }.values.mapNotNull { dups ->
        dups.map { c -> c.readableAt.takeIf { it > 0 } ?: c.publishAt }.filter { it > 0 }.minOrNull()
    }

/** Estimates need no freshness: any stored list wins, and the network is used only when nothing is stored. */
suspend fun chaptersForEstimate(cached: List<MangaChapter>?, fetch: suspend () -> List<MangaChapter>): List<MangaChapter> =
    cached?.takeIf { it.isNotEmpty() } ?: fetch()

/** Simplified Mihon interval: lower-median gap of the newest 3..10 distinct local days, 1..28 days each. */
fun estimateRelease(dates: List<Long>, now: Long, tz: TimeZone): ReleaseEstimate {
    val today = epochDay(now, tz)
    val days = dates.map { epochDay(it, tz) }.filter { it <= today + 1 }.distinct().sortedDescending().take(10).reversed()
    if (days.size < 3) return ReleaseEstimate.NotEnoughData
    val gaps = days.zipWithNext { a, b -> (b - a).coerceIn(1, 28) }.sorted()
    val interval = gaps[(gaps.size - 1) / 2]
    val last = days.last()
    if (today - last > 4 * interval) return ReleaseEstimate.Hiatus(last)
    var next = last + interval
    while (next < today) next += interval
    // Epoch day 0 was a Thursday.
    return ReleaseEstimate.Weekly(interval, next, Day.entries[Math.floorMod(next + 3, 7)])
}
