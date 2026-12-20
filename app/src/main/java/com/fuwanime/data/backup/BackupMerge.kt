package com.fuwanime.data.backup

import com.fuwanime.data.ProfileRules
import com.fuwanime.data.core.KeyStamp
import com.fuwanime.data.core.NativeCore
import com.fuwanime.data.core.ProfileRow
import com.fuwanime.data.core.QuestRow
import com.fuwanime.data.local.FavoriteEntity
import com.fuwanime.data.local.MangaFavoriteEntity
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.SearchHistoryEntity
import com.fuwanime.data.local.WatchDailyEntity
import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.data.local.BorderEntity
import com.fuwanime.data.local.ContentPreferenceEntity
import com.fuwanime.data.local.CountedEntity
import com.fuwanime.data.local.NovelProgressEntity
import com.fuwanime.data.local.PROFILE_OWNER_GUEST
import com.fuwanime.data.local.ProfileEntity
import com.fuwanime.data.local.QuestEntity

/** Sanity caps for imported values; a crafted backup must not carry absurd numbers. */
const val MAX_IMPORTED_XP = 10_000_000L
const val MAX_PROFILE_NAME = 64
private const val MAX_UNKNOWN_QUEST_PROGRESS = 1_000_000

// Restoring merges into what is on the phone: each function returns only the backup rows to upsert.
// The rules live in the core (Rust when it loaded, else Kotlin); here rows are mapped to keys and picked back by index.

private fun <T> newer(local: List<T>, backup: List<T>, key: (T) -> Any, stamp: (T) -> Long): List<T> {
    val keyed = { r: T -> KeyStamp(key(r).toString(), stamp(r)) }
    return NativeCore.bridge.newerIndices(local.map(keyed), backup.map(keyed)).map { backup[it] }
}

private fun <T> missing(local: List<T>, backup: List<T>, key: (T) -> String): List<T> =
    NativeCore.bridge.missingIndices(local.map(key), backup.map(key)).map { backup[it] }

/** Per episode, the more recent progress wins. */
fun mergeHistory(local: List<WatchHistoryEntity>, backup: List<WatchHistoryEntity>): List<WatchHistoryEntity> =
    newer(local, backup, { it.episodeId }, { it.updatedAt })

/** Per day, the larger total wins; taking the max (not the sum) makes restoring twice harmless. */
fun mergeDaily(local: List<WatchDailyEntity>, backup: List<WatchDailyEntity>): List<WatchDailyEntity> =
    newer(local, backup, { it.day }, { it.watchedMs })

fun mergeSearches(local: List<SearchHistoryEntity>, backup: List<SearchHistoryEntity>): List<SearchHistoryEntity> =
    newer(local, backup, { it.query }, { it.searchedAt })

/** Favourites already on the phone are left as they are. */
fun newFavorites(local: List<FavoriteEntity>, backup: List<FavoriteEntity>): List<FavoriteEntity> = missing(local, backup) { it.animeId }

/** Per chapter, the more recent progress wins. */
fun mergeMangaHistory(local: List<MangaHistoryEntity>, backup: List<MangaHistoryEntity>): List<MangaHistoryEntity> =
    newer(local, backup, { it.chapterId }, { it.updatedAt })

fun newMangaFavorites(local: List<MangaFavoriteEntity>, backup: List<MangaFavoriteEntity>): List<MangaFavoriteEntity> =
    missing(local, backup) { it.mangaId }

/** Per title, the more recently edited preference wins; local-only rows stay untouched. */
fun mergePreferences(local: List<ContentPreferenceEntity>, backup: List<ContentPreferenceEntity>): List<ContentPreferenceEntity> =
    newer(local, backup, { it.key }, { it.updatedAt })

/** Per novel, the more recent progress wins. */
fun mergeNovelProgress(local: List<NovelProgressEntity>, backup: List<NovelProgressEntity>): List<NovelProgressEntity> =
    newer(local, backup, { it.slug }, { it.updatedAt }).map { it.copy(chapterNumber = it.chapterNumber.coerceAtLeast(0)) }

/**
 * XP is the max (not the sum, so restoring twice is harmless), capped at [MAX_IMPORTED_XP]; name and border stay local unless empty.
 * Backup values are clamped: name to [MAX_PROFILE_NAME] chars, border only if it is a known one. The result row belongs to [owner].
 */
fun mergeProfile(local: ProfileEntity?, backup: ProfileEntity?, owner: String = PROFILE_OWNER_GUEST): ProfileEntity? {
    if (backup == null) return local
    val border = backup.equippedBorder?.takeIf { ProfileRules.border(it) != null }
    val row = NativeCore.bridge.mergeProfile(
        local?.let { ProfileRow(it.name, it.xp, it.equippedBorder) },
        ProfileRow(backup.name, backup.xp, border),
    )!!
    return (local ?: backup).copy(owner = owner, name = row.name, xp = row.xp, equippedBorder = row.equippedBorder)
}

/** Per quest, progress is the max (capped at the quest target) and a claim is never undone. Returns the rows to upsert for [owner]. */
fun mergeQuests(local: List<QuestEntity>, backup: List<QuestEntity>, owner: String = PROFILE_OWNER_GUEST): List<QuestEntity> =
    NativeCore.bridge.mergeQuests(
        local.map { QuestRow(it.id, it.progress, it.claimed) },
        backup.map { QuestRow(it.id, it.progress, it.claimed) },
        backup.map { ProfileRules.quest(it.id)?.target ?: MAX_UNKNOWN_QUEST_PROGRESS },
    ).map { QuestEntity(it.id, it.progress, it.claimed, owner) }

/** Counted items and unlocked borders only ever grow: returns the backup rows the phone lacks. */
fun newCounted(local: List<CountedEntity>, backup: List<CountedEntity>): List<CountedEntity> = missing(local, backup) { it.key }

/** Only borders the app knows can be unlocked from a backup. */
fun newBorders(local: List<BorderEntity>, backup: List<BorderEntity>): List<BorderEntity> =
    missing(local, backup) { it.id }.filter { ProfileRules.border(it.id) != null }
