package com.fuwanime.data

import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import com.fuwanime.data.local.BorderEntity
import com.fuwanime.data.local.CountedEntity
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.PROFILE_OWNER_GUEST
import com.fuwanime.util.epochDay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Watch statistics shown on the profile; watch time is per device (like history), counts are per [owner]. */
@Immutable
data class ProfileStats(
    val watchedMs: Long = 0L,
    val todayWatchedMs: Long = 0L,
    val streak: Int = 0,
    val episodesWatched: Int = 0,
    val chaptersRead: Int = 0,
    /** Watched milliseconds for the last 7 local days, oldest first. */
    val weekMs: List<Long> = List(7) { 0L },
    /** Epoch day the last entry of [weekMs] belongs to. */
    val today: Int = 0,
)

@Immutable
data class ProfileUi(
    val name: String,
    val xp: Long,
    val level: Int,
    val levelStartXp: Long,
    /** XP needed for the next level, or null at the top level. */
    val nextLevelXp: Long?,
    val unlockedBorders: Set<String>,
    val equippedBorder: String?,
    val customAvatarPath: String? = null,
    val customBorderPath: String? = null,
    val stats: ProfileStats = ProfileStats(),
)

/** Level-derived part of the profile, before the two custom-image flows are combined in. */
private data class LevelCore(
    val name: String,
    val xp: Long,
    val level: Int,
    val unlockedBorders: Set<String>,
    val equippedRaw: String?,
    val stats: ProfileStats,
)

/**
 * Profile, XP, level borders and watch stats, scoped by [owner]: the guest profile lives on this device only,
 * while a signed-in account's rows are its own and sync through the account. XP comes only from watch time
 * (1 XP per 10 seconds of playback); the border rewards follow the level automatically.
 */
class ProfileRepository(
    private val db: FuwaDatabase,
    private val incognito: IncognitoGate = NeverIncognito,
    private val customAvatarPath: Flow<String?> = flowOf(null),
    private val customBorderPath: Flow<String?> = flowOf(null),
    /** Current scope: [PROFILE_OWNER_GUEST] when signed out, or "acc:<userId>" for the signed-in account. */
    private val owner: () -> String = { PROFILE_OWNER_GUEST },
    /** The same scope as a flow, so the observed profile switches when the user logs in or out. */
    private val ownerFlow: Flow<String> = flowOf(PROFILE_OWNER_GUEST),
) {
    private val dao = db.profileDao()
    private val daily = db.watchDailyDao()

    private val xpRemainder = HashMap<String, Long>()
    private val watchMutex = Mutex()

    private val _levelUps = MutableSharedFlow<Int>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits the new level whenever XP from watching crosses a level boundary. */
    val levelUps: SharedFlow<Int> = _levelUps

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<ProfileUi> = ownerFlow.flatMapLatest { scope ->
        val core = combine(
            dao.observeProfile(scope),
            dao.observeBorders(scope),
            dao.observeEpisodeCount(scope),
            dao.observeChapterCount(scope),
            daily.observeAll(),
        ) { p, borders, episodes, chapters, days ->
            val xp = p?.xp ?: 0L
            val level = ProfileRules.levelFor(xp)
            val dailyMs = days.associate { it.day to it.watchedMs }
            val today = epochDay(System.currentTimeMillis())
            LevelCore(
                name = p?.name.orEmpty(),
                xp = xp,
                level = level,
                unlockedBorders = ProfileRules.bordersUpTo(level) + borders,
                equippedRaw = p?.equippedBorder,
                stats = ProfileStats(
                    watchedMs = ProfileRules.totalWatchMs(dailyMs),
                    todayWatchedMs = (dailyMs[today] ?: 0L).coerceAtLeast(0L),
                    streak = ProfileRules.watchStreak(dailyMs, today),
                    episodesWatched = episodes,
                    chaptersRead = chapters,
                    weekMs = ProfileRules.recentDaysMs(dailyMs, today),
                    today = today,
                ),
            )
        }
        combine(core, customAvatarPath, customBorderPath) { c, avatarPath, borderPath ->
            val equipped = c.equippedRaw?.takeIf {
                it in c.unlockedBorders || (it == CUSTOM_BORDER_ID && !borderPath.isNullOrBlank())
            }
            ProfileUi(
                name = c.name,
                xp = c.xp,
                level = c.level,
                levelStartXp = ProfileRules.levels[c.level - 1].minXp,
                nextLevelXp = ProfileRules.levels.getOrNull(c.level)?.minXp,
                unlockedBorders = c.unlockedBorders,
                equippedBorder = equipped,
                customAvatarPath = avatarPath,
                customBorderPath = borderPath,
                stats = c.stats,
            )
        }
    }

    suspend fun setName(name: String) {
        val scope = owner()
        db.withTransaction {
            dao.ensureProfile(scope)
            dao.setName(scope, name.trim().take(MAX_NAME))
        }
    }

    /**
     * Equips an unlocked border (or [CUSTOM_BORDER_ID]), or removes the border when [id] is null. A border earned at
     * the current level counts as unlocked even though no row was ever written for it. False when still locked.
     */
    suspend fun setEquippedBorder(id: String?): Boolean {
        val scope = owner()
        return db.withTransaction {
            dao.ensureProfile(scope)
            if (id != null && id != CUSTOM_BORDER_ID) {
                val level = ProfileRules.levelFor(dao.xp(scope) ?: 0L)
                if (id !in ProfileRules.bordersUpTo(level) && dao.hasBorder(scope, id) == 0) return@withTransaction false
            }
            dao.setEquippedBorder(scope, id)
            true
        }
    }

    /**
     * Unlocks the Trakteer supporter border for the current owner once the server confirms the name is on the public
     * support history. Idempotent: a repeated claim only touches the existing row.
     */
    suspend fun unlockSupporterBorder() {
        dao.grantBorder(BorderEntity(ProfileRules.BORDER_SUPPORTER, owner()))
    }

    /**
     * The only path that turns playing time into XP: one XP per [ProfileRules.WATCH_XP_INTERVAL_MS]. The player ticks
     * every 5 s, so leftover milliseconds carry over in memory until they add up to another whole step.
     */
    suspend fun recordWatch(ms: Long) {
        if (ms <= 0 || !shouldRecord(incognito())) return
        val scope = owner()
        var change: Pair<Long, Long>? = null
        watchMutex.withLock {
            val pending = (xpRemainder[scope] ?: 0L) + ms
            val gained = ProfileRules.xpForWatch(pending)
            xpRemainder[scope] = pending - gained * ProfileRules.WATCH_XP_INTERVAL_MS
            if (gained > 0) {
                change = db.withTransaction {
                    dao.ensureProfile(scope)
                    val before = dao.xp(scope) ?: 0L
                    dao.addXp(scope, gained)
                    before to before + gained
                }
            }
        }
        change?.let { announceLevelUp(it.first, it.second) }
    }

    /** Counts [episodeId] once for the statistics, however many times playback passes the finish threshold. */
    suspend fun onEpisodeWatched(episodeId: String) = countOnce("ep:$episodeId")

    /** Counts [chapterId] once for the statistics, however many times the reader reaches the finish threshold. */
    suspend fun onChapterRead(chapterId: String) = countOnce("ch:$chapterId")

    private suspend fun countOnce(key: String) {
        if (!shouldRecord(incognito())) return
        dao.markCounted(CountedEntity(key, owner()))
    }

    private fun announceLevelUp(before: Long, after: Long) {
        val level = ProfileRules.levelFor(after)
        if (level > ProfileRules.levelFor(before)) _levelUps.tryEmit(level)
    }

    companion object {
        const val MAX_NAME = 24
        const val CUSTOM_BORDER_ID = "custom"
    }
}
