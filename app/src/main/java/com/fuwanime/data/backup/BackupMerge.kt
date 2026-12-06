package com.fuwanime.data.backup

import com.fuwanime.data.ProfileRules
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
import com.fuwanime.data.local.ProfileEntity
import com.fuwanime.data.local.QuestEntity

/** Sanity caps for imported values; a crafted backup must not carry absurd numbers. */
const val MAX_IMPORTED_XP = 10_000_000L
const val MAX_PROFILE_NAME = 64
private const val MAX_UNKNOWN_QUEST_PROGRESS = 1_000_000

// Restoring merges into what is on the phone: each function returns only the backup rows to upsert.

/** Per episode, the more recent progress wins. */
fun mergeHistory(local: List<WatchHistoryEntity>, backup: List<WatchHistoryEntity>): List<WatchHistoryEntity> {
    val mine = local.associateBy { it.episodeId }
    return backup.filter { b -> mine[b.episodeId].let { it == null || b.updatedAt > it.updatedAt } }
}

/** Per day, the larger total wins; taking the max (not the sum) makes restoring twice harmless. */
fun mergeDaily(local: List<WatchDailyEntity>, backup: List<WatchDailyEntity>): List<WatchDailyEntity> {
    val mine = local.associateBy { it.day }
    return backup.filter { b -> mine[b.day].let { it == null || b.watchedMs > it.watchedMs } }
}

fun mergeSearches(local: List<SearchHistoryEntity>, backup: List<SearchHistoryEntity>): List<SearchHistoryEntity> {
    val mine = local.associateBy { it.query }
    return backup.filter { b -> mine[b.query].let { it == null || b.searchedAt > it.searchedAt } }
}

/** Favourites already on the phone are left as they are. */
fun newFavorites(local: List<FavoriteEntity>, backup: List<FavoriteEntity>): List<FavoriteEntity> {
    val mine = local.mapTo(HashSet()) { it.animeId }
    return backup.filter { it.animeId !in mine }
}

/** Per chapter, the more recent progress wins. */
fun mergeMangaHistory(local: List<MangaHistoryEntity>, backup: List<MangaHistoryEntity>): List<MangaHistoryEntity> {
    val mine = local.associateBy { it.chapterId }
    return backup.filter { b -> mine[b.chapterId].let { it == null || b.updatedAt > it.updatedAt } }
}

fun newMangaFavorites(local: List<MangaFavoriteEntity>, backup: List<MangaFavoriteEntity>): List<MangaFavoriteEntity> {
    val mine = local.mapTo(HashSet()) { it.mangaId }
    return backup.filter { it.mangaId !in mine }
}

/** Per title, the more recently edited preference wins; local-only rows stay untouched. */
fun mergePreferences(local: List<ContentPreferenceEntity>, backup: List<ContentPreferenceEntity>): List<ContentPreferenceEntity> {
    val mine = local.associateBy { it.key }
    return backup.filter { b -> mine[b.key].let { it == null || b.updatedAt > it.updatedAt } }
}

/** Per novel, the more recent progress wins. */
fun mergeNovelProgress(local: List<NovelProgressEntity>, backup: List<NovelProgressEntity>): List<NovelProgressEntity> {
    val mine = local.associateBy { it.slug }
    return backup.filter { b -> mine[b.slug].let { it == null || b.updatedAt > it.updatedAt } }
        .map { it.copy(chapterNumber = it.chapterNumber.coerceAtLeast(0)) }
}

/**
 * XP is the max (not the sum, so restoring twice is harmless), capped at [MAX_IMPORTED_XP]; name and border stay local unless empty.
 * Backup values are clamped: name to [MAX_PROFILE_NAME] chars, border only if it is a known one.
 */
fun mergeProfile(local: ProfileEntity?, backup: ProfileEntity?): ProfileEntity? {
    if (backup == null) return local
    val xp = backup.xp.coerceIn(0, MAX_IMPORTED_XP)
    val name = backup.name.take(MAX_PROFILE_NAME)
    val border = backup.equippedBorder?.takeIf { ProfileRules.border(it) != null }
    if (local == null) return backup.copy(id = 1, xp = xp, name = name, equippedBorder = border)
    return local.copy(
        xp = maxOf(local.xp, xp),
        name = local.name.ifBlank { name },
        equippedBorder = local.equippedBorder ?: border,
    )
}

/** Per quest, progress is the max (capped at the quest target) and a claim is never undone. Returns the rows to upsert. */
fun mergeQuests(local: List<QuestEntity>, backup: List<QuestEntity>): List<QuestEntity> {
    val mine = local.associateBy { it.id }
    return backup.map { b ->
        val l = mine[b.id]
        val cap = ProfileRules.quest(b.id)?.target ?: MAX_UNKNOWN_QUEST_PROGRESS
        QuestEntity(b.id, maxOf(l?.progress ?: 0, b.progress.coerceIn(0, cap)), if (l?.claimed == 1 || b.claimed == 1) 1 else 0)
    }.filter { it != mine[it.id] }
}

/** Counted items and unlocked borders only ever grow: returns the backup rows the phone lacks. */
fun newCounted(local: List<CountedEntity>, backup: List<CountedEntity>): List<CountedEntity> {
    val mine = local.mapTo(HashSet()) { it.key }
    return backup.filter { it.key !in mine }
}

/** Only borders the app knows can be unlocked from a backup. */
fun newBorders(local: List<BorderEntity>, backup: List<BorderEntity>): List<BorderEntity> {
    val mine = local.mapTo(HashSet()) { it.id }
    return backup.filter { it.id !in mine && ProfileRules.border(it.id) != null }
}
