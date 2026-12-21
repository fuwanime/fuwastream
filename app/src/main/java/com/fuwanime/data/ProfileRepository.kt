package com.fuwanime.data

import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import com.fuwanime.data.local.BorderEntity
import com.fuwanime.data.local.CountedEntity
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.PROFILE_OWNER_GUEST
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

@Immutable
data class QuestUi(val def: QuestDef, val progress: Int, val claimed: Boolean) {
    val done: Boolean get() = progress >= def.target
}

@Immutable
data class ProfileUi(
    val name: String,
    val xp: Long,
    val level: Int,
    val levelStartXp: Long,
    /** XP needed for the next level, or null at the top level. */
    val nextLevelXp: Long?,
    val quests: List<QuestUi>,
    val unlockedBorders: Set<String>,
    val equippedBorder: String?,
    val customAvatarPath: String? = null,
    val customBorderPath: String? = null,
)

/** Outcome of a successful claim. */
data class Claimed(val xp: Long, val borderId: String)

/**
 * Profile, XP, quests and borders, scoped by [owner]: the guest profile lives on this device only,
 * while a signed-in account's rows are its own and sync through the account.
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

    private val _levelUps = MutableSharedFlow<Int>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits the new level whenever XP from any source crosses a level boundary. */
    val levelUps: SharedFlow<Int> = _levelUps

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<ProfileUi> = ownerFlow.flatMapLatest { scope ->
        combine(
            dao.observeProfile(scope),
            dao.observeQuests(scope),
            dao.observeBorders(scope),
            customAvatarPath,
            customBorderPath,
        ) { p, rows, borders, avatarPath, borderPath ->
            val xp = p?.xp ?: 0L
            val level = ProfileRules.levelFor(xp)
            val equipped = p?.equippedBorder?.takeIf {
                it in borders || (it == CUSTOM_BORDER_ID && !borderPath.isNullOrBlank())
            }
            ProfileUi(
                name = p?.name.orEmpty(),
                xp = xp,
                level = level,
                levelStartXp = ProfileRules.levels[level - 1].minXp,
                nextLevelXp = ProfileRules.levels.getOrNull(level)?.minXp,
                quests = ProfileRules.quests.map { d ->
                    val row = rows.firstOrNull { it.id == d.id }
                    QuestUi(d, row?.progress ?: 0, (row?.claimed ?: 0) == 1)
                },
                unlockedBorders = borders.toSet(),
                equippedBorder = equipped,
                customAvatarPath = avatarPath,
                customBorderPath = borderPath,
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

    /** Equips an unlocked border (or [CUSTOM_BORDER_ID]), or removes the border when [id] is null. False when still locked. */
    suspend fun setEquippedBorder(id: String?): Boolean {
        val scope = owner()
        return db.withTransaction {
            dao.ensureProfile(scope)
            if (id != null && id != CUSTOM_BORDER_ID && dao.hasBorder(scope, id) == 0) return@withTransaction false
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
     * The only path that turns playing time into XP and quest progress: one XP per
     * [ProfileRules.WATCH_XP_INTERVAL_MS], and the watch-time quest in whole seconds.
     */
    suspend fun recordWatch(ms: Long) {
        if (ms <= 0 || !shouldRecord(incognito())) return
        val scope = owner()
        val change = db.withTransaction {
            ensureRows(scope)
            val before = dao.xp(scope) ?: 0L
            val gained = ProfileRules.xpForWatch(ms)
            dao.addXp(scope, gained)
            val quest = checkNotNull(ProfileRules.quest(ProfileRules.QUEST_WATCH_SECONDS))
            dao.bumpQuest(scope, quest.id, (ms / 1000).toInt(), quest.target)
            before to before + gained
        }
        announceLevelUp(change.first, change.second)
    }

    /** Counts [episodeId] once, however many times playback passes the finish threshold. */
    suspend fun onEpisodeWatched(episodeId: String) = countOnce("ep:$episodeId", ProfileRules.QUEST_WATCH_EPISODES)

    /** Counts [chapterId] once, however many pages are turned past the finish threshold. */
    suspend fun onChapterRead(chapterId: String) = countOnce("ch:$chapterId", ProfileRules.QUEST_READ_CHAPTERS)

    private suspend fun countOnce(key: String, questId: String) {
        // counted_items would otherwise list every episode and chapter opened.
        if (shouldRecord(incognito())) countOnceNow(key, questId)
    }

    private suspend fun countOnceNow(key: String, questId: String) {
        val scope = owner()
        db.withTransaction {
            ensureRows(scope)
            if (dao.markCounted(CountedEntity(key, scope)) == -1L) return@withTransaction
            val quest = checkNotNull(ProfileRules.quest(questId))
            dao.bumpQuest(scope, quest.id, 1, quest.target)
        }
    }

    /**
     * Pays out a finished quest. The claim is a conditional UPDATE, so a double tap changes a row only once
     * and only that first call gets XP and the border. Null when the quest is unfinished, claimed, or unknown.
     */
    suspend fun claim(questId: String): Claimed? {
        val def = ProfileRules.quest(questId) ?: return null
        val scope = owner()
        val change = db.withTransaction {
            ensureRows(scope)
            if (dao.markClaimed(scope, def.id, def.target) == 0) return@withTransaction null
            val before = dao.xp(scope) ?: 0L
            dao.addXp(scope, def.rewardXp)
            dao.grantBorder(BorderEntity(def.borderId, scope))
            before
        } ?: return null
        announceLevelUp(change, change + def.rewardXp)
        return Claimed(def.rewardXp, def.borderId)
    }

    private suspend fun ensureRows(scope: String) {
        dao.ensureProfile(scope)
        ProfileRules.quests.forEach { dao.ensureQuest(scope, it.id) }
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
