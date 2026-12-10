package com.fuwanime.data.backup

import com.fuwanime.data.local.FavoriteEntity
import com.fuwanime.data.local.MangaFavoriteEntity
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.SearchHistoryEntity
import com.fuwanime.data.local.WatchDailyEntity
import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.data.local.CollectionItemEntity
import com.fuwanime.data.local.CollectionListEntity
import com.fuwanime.data.local.ContentPreferenceEntity
import com.fuwanime.data.local.PlaybackBookmarkEntity
import com.fuwanime.data.local.SavedSearchFilterEntity
import com.fuwanime.data.local.BorderEntity
import com.fuwanime.data.local.CountedEntity
import com.fuwanime.data.local.NovelProgressEntity
import com.fuwanime.data.local.ProfileEntity
import com.fuwanime.data.local.QuestEntity
import com.fuwanime.data.core.HeaderStatus
import com.fuwanime.data.core.NativeCore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi

/** One DataStore preference; [value] is the string form of a "string", "boolean", "int", "long" or "double". */
@JsonClass(generateAdapter = true)
data class SettingEntry(val key: String, val type: String, val value: String)

@JsonClass(generateAdapter = true)
data class BackupFile(
    val format: Int = BackupCodec.FORMAT,
    val app: String = BackupCodec.APP,
    val createdAt: Long,
    val favorites: List<FavoriteEntity>,
    val history: List<WatchHistoryEntity>,
    val watchDaily: List<WatchDailyEntity>,
    val searches: List<SearchHistoryEntity>,
    val settings: List<SettingEntry>,
    val mangaFavorites: List<MangaFavoriteEntity> = emptyList(),
    val mangaHistory: List<MangaHistoryEntity> = emptyList(),
    val contentPreferences: List<ContentPreferenceEntity> = emptyList(),
    /** v4: custom collection lists and their members (ids are remapped on restore). */
    val collectionLists: List<CollectionListEntity> = emptyList(),
    val collectionItems: List<CollectionItemEntity> = emptyList(),
    /** v4: named search filters and player bookmark moments. */
    val savedSearchFilters: List<SavedSearchFilterEntity> = emptyList(),
    val playbackBookmarks: List<PlaybackBookmarkEntity> = emptyList(),
    /** v5: light novel progress, XP profile, quests, counted items and unlocked borders. */
    val novelProgress: List<NovelProgressEntity> = emptyList(),
    val profile: ProfileEntity? = null,
    val quests: List<QuestEntity> = emptyList(),
    val countedItems: List<CountedEntity> = emptyList(),
    val borders: List<BorderEntity> = emptyList(),
)

sealed interface BackupResult {
    data class Ok(val file: BackupFile) : BackupResult
    /** Written by a newer app version whose format this one can't be sure to read. */
    data object TooNew : BackupResult
    data object Corrupt : BackupResult
}

@JsonClass(generateAdapter = true)
internal data class BackupHeader(val format: Int?, val app: String?)

object BackupCodec {
    const val FORMAT = 5
    const val APP = "fuwanime"
    const val FILE_NAME = "fuwanime-backup.json"

    /** Room tables the backup file carries; BackupCoverageTest fails when a table is in neither list. */
    val COVERED_TABLES = setOf(
        "favorites", "watch_history", "search_history", "watch_daily", "manga_favorite", "manga_history",
        "content_preferences", "collection_lists", "collection_items", "saved_search_filters", "playback_bookmarks",
        "novel_progress", "user_profile", "quest_progress", "counted_items", "unlocked_borders",
    )

    /** Tables left out on purpose, with the reason. */
    val NOT_BACKED_UP = mapOf(
        "downloads" to "files live on this device only",
        "manga_downloads" to "files live on this device only",
        "anime_link" to "derived cache, not exported (AniList lookup, refetched on demand)",
        "source_stats" to "device-local source reliability, not exported",
        "manga_source_link" to "derived cache, not exported (rebuilt by the manga source matcher)",
        "library_update" to "derived from update checks, not exported (rebuilt by the next check)",
        "manga_chapter_cache" to "derived cache, not exported (refetched from the source)",
    )

    private val moshi = Moshi.Builder().build()
    private val fileAdapter = moshi.adapter(BackupFile::class.java)

    fun encode(file: BackupFile): String = fileAdapter.toJson(file)

    fun decode(json: String): BackupResult {
        // Check the header first so a newer format is reported as such rather than as a parse failure.
        when (NativeCore.bridge.backupHeaderStatus(json)) {
            HeaderStatus.TOO_NEW -> return BackupResult.TooNew
            HeaderStatus.READABLE -> Unit
            else -> return BackupResult.Corrupt
        }
        val file = runCatching { fileAdapter.fromJson(json) }.getOrNull() ?: return BackupResult.Corrupt
        return BackupResult.Ok(file)
    }
}

/** Bookkeeping keys that describe this install, not the user's choices, stay out of the backup. */
fun isBackedUpSetting(key: String): Boolean = NativeCore.bridge.isBackedUpSetting(key)

/**
 * A backup already in the folder is only replaced once this install has adopted the folder (restored from it, or
 * written the first file there); otherwise a reinstall with one new favourite would wipe hundreds of rows.
 * An empty phone never replaces an existing file.
 */
fun shouldWriteBackup(localEmpty: Boolean, fileExists: Boolean, folderAdopted: Boolean): Boolean =
    NativeCore.bridge.shouldWriteBackup(localEmpty, fileExists, folderAdopted)

/** False for unknown types and for known keys stored under the wrong type; keys the app doesn't know are harmless. */
fun settingTypeAccepted(key: String, type: String): Boolean = NativeCore.bridge.settingTypeAccepted(key, type)
