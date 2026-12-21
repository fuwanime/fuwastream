package com.fuwanime.data

/** A border unlocked automatically once the profile reaches [level]. */
data class LevelBorder(val level: Int, val borderId: String)

/** A level title and the colour it is drawn in. The name itself lives in strings_profile.xml. */
data class LevelDef(val minXp: Long, val color: Long)

/** How a border is drawn: flat ring, two-tone sweep, or a two-tone sweep that slowly turns. */
enum class Rarity { COMMON, RARE, EPIC }

/** [color2] equals [color] for a flat ring. Only ids are stored, so new fields need no migration. */
data class BorderDef(val id: String, val color: Long, val color2: Long = color, val rarity: Rarity = Rarity.COMMON)

/** Pure rules for levels, borders and watch statistics; no Android types so they stay unit-testable. */
object ProfileRules {
    const val BORDER_SAKURA = "sakura"
    const val BORDER_OCEAN = "ocean"
    const val BORDER_GOLD = "gold"
    /** Unlocked by claiming a Trakteer supporter name (see ProfileRepository.unlockSupporterBorder). */
    const val BORDER_SUPPORTER = "supporter"

    /** One XP per this much real playing time: 1 XP per 10 seconds (6 XP a minute, ~360 XP an hour). */
    const val WATCH_XP_INTERVAL_MS = 10_000L

    /** Watched time on a local day needed for that day to count towards the watch streak. */
    const val STREAK_DAY_MIN_MS = 10 * 60 * 1000L

    /** An episode counts as watched past this share of its duration. */
    const val EPISODE_DONE_PERCENT = 92

    /** A chapter counts as read once the reader reaches this share of its pages. */
    const val CHAPTER_DONE_PERCENT = 90

    /** Deliberately slow: level 2 takes ~4 hours of watching, level 5 ~50 hours and level 10 ~400 hours. */
    val levels = listOf(
        LevelDef(0, 0xFF78909C),
        LevelDef(1_500, 0xFF66BB6A),
        LevelDef(4_500, 0xFF26A69A),
        LevelDef(10_000, 0xFF42A5F5),
        LevelDef(18_000, 0xFF7E57C2),
        LevelDef(30_000, 0xFFAB47BC),
        LevelDef(48_000, 0xFFEC407A),
        LevelDef(72_000, 0xFFFF7043),
        LevelDef(105_000, 0xFFFFCA28),
        LevelDef(150_000, 0xFFFF5252),
    )

    val borders = listOf(
        BorderDef(BORDER_SAKURA, 0xFFF48FB1),
        BorderDef(BORDER_OCEAN, 0xFF4FC3F7, 0xFF1E88E5, Rarity.RARE),
        BorderDef(BORDER_GOLD, 0xFFFFC107, 0xFFFF6F00, Rarity.EPIC),
        BorderDef(BORDER_SUPPORTER, 0xFFFF6B6B, 0xFFFFD93D, Rarity.EPIC),
    )

    /** Level rewards (the retired quests replaced by a plain "watch to earn XP" loop): reach the level, get the border. */
    val levelBorders = listOf(
        LevelBorder(2, BORDER_SAKURA),
        LevelBorder(4, BORDER_OCEAN),
        LevelBorder(7, BORDER_GOLD),
    )

    fun border(id: String): BorderDef? = borders.firstOrNull { it.id == id }

    /** Border unlocked at exactly [level], or null when that level carries no reward. */
    fun borderAtLevel(level: Int): String? = levelBorders.firstOrNull { it.level == level }?.borderId

    /** Every border earned through levels up to and including [level]. */
    fun bordersUpTo(level: Int): Set<String> =
        levelBorders.filter { it.level <= level }.mapTo(mutableSetOf()) { it.borderId }

    /** Sweep colours for a ring; the first colour is repeated last so the sweep has no seam. */
    fun ringColors(b: BorderDef): List<Long> = if (b.rarity == Rarity.COMMON) listOf(b.color, b.color) else listOf(b.color, b.color2, b.color)

    /** Only epic rings turn, and never when the user asked for less motion. */
    fun ringAnimates(b: BorderDef?, reduceMotion: Boolean): Boolean = b?.rarity == Rarity.EPIC && !reduceMotion

    /** 1-based level for [xp]. */
    fun levelFor(xp: Long): Int = levels.indexOfLast { xp >= it.minXp }.coerceAtLeast(0) + 1

    fun xpForWatch(ms: Long): Long = ms.coerceAtLeast(0) / WATCH_XP_INTERVAL_MS

    fun episodeWatched(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs * 100 >= durationMs * EPISODE_DONE_PERCENT

    /** [page] is the 0-based index of the page on screen. */
    fun chapterRead(page: Int, pageCount: Int): Boolean =
        pageCount > 0 && (page + 1) * 100 >= pageCount * CHAPTER_DONE_PERCENT

    /** Total watched milliseconds across all recorded days. */
    fun totalWatchMs(dailyMs: Map<Int, Long>): Long = dailyMs.values.sumOf { it.coerceAtLeast(0) }

    /**
     * Consecutive days with at least [minMs] watched, ending today; while today is not active yet, a streak ending
     * yesterday still counts so the user has the rest of the day to keep it alive.
     */
    fun watchStreak(dailyMs: Map<Int, Long>, today: Int, minMs: Long = STREAK_DAY_MIN_MS): Int {
        fun active(day: Int) = (dailyMs[day] ?: 0L) >= minMs
        var day = when {
            active(today) -> today
            active(today - 1) -> today - 1
            else -> return 0
        }
        var count = 0
        while (active(day)) {
            count++
            day--
        }
        return count
    }

    /** Watched milliseconds for the last [n] local days ending [today], oldest first. */
    fun recentDaysMs(dailyMs: Map<Int, Long>, today: Int, n: Int = 7): List<Long> =
        (today - n + 1..today).map { (dailyMs[it] ?: 0L).coerceAtLeast(0L) }
}
