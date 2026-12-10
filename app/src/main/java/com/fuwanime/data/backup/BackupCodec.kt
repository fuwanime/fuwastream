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
    private val headerAdapter = moshi.adapter(BackupHeader::class.java)

    fun encode(file: BackupFile): String = fileAdapter.toJson(file)

    fun decode(json: String): BackupResult {
        // Check the header first so a newer format is reported as such rather than as a parse failure.
        val header = runCatching { headerAdapter.lenient().fromJson(json) }.getOrNull() ?: return BackupResult.Corrupt
        if (header.app != APP || header.format == null) return BackupResult.Corrupt
        if (header.format > FORMAT) return BackupResult.TooNew
        val file = runCatching { fileAdapter.fromJson(json) }.getOrNull() ?: return BackupResult.Corrupt
        return BackupResult.Ok(file)
    }
}

/** Bookkeeping keys that describe this install, not the user's choices, stay out of the backup. */
fun isBackedUpSetting(key: String): Boolean =
    key != "incognito" && !key.startsWith("app_lock_") && key != "update_last_check_ms" && key != "update_dismissed_tag" && key != "home_last_open_ms" &&
        key != "bookmark_hint_shown" && key != "first_run_done" && key != "last_seen_version_code" && key != "source_last_outcomes" &&
        !key.startsWith("notify_baseline_") && !key.startsWith("notify_release_") &&
        !key.startsWith("notify_manga_") && !key.startsWith("manga_checked_") && !key.startsWith("download_baseline_") && !key.startsWith("backup_") && key != "pin_airing" && !key.startsWith("webdav_") && key != "nobar_device_id"

/**
 * A backup already in the folder is only replaced once this install has adopted the folder (restored from it, or
 * written the first file there); otherwise a reinstall with one new favourite would wipe hundreds of rows.
 * An empty phone never replaces an existing file.
 */
fun shouldWriteBackup(localEmpty: Boolean, fileExists: Boolean, folderAdopted: Boolean): Boolean =
    !fileExists || (folderAdopted && !localEmpty)

/** Types the app reads each preference as; a backup entry with another type would crash the reader (ClassCastException). */
private val SETTING_TYPES = mapOf(
    "theme_mode" to "string", "video_resize" to "string", "favorite_sort" to "string",
    "dynamic_color" to "boolean", "amoled_black" to "boolean", "reduce_transparency" to "boolean", "auto_play_next" to "boolean", "auto_pip" to "boolean",
    "download_wifi_only" to "boolean", "notify_new_episodes" to "boolean", "auto_skip_op" to "boolean",
    "notify_ongoing_anime" to "boolean", "notify_new_chapters" to "boolean",
    "jump_ahead_button" to "boolean", "age_confirmed" to "boolean", "background_audio" to "boolean", "manga_data_saver" to "boolean", "manga_mature" to "boolean", "manga_translate" to "boolean", "manga_auto_scroll" to "boolean", "manga_keep_screen_on" to "boolean", "manga_tap_zones" to "string", "manga_filter" to "string", "manga_volume_keys" to "boolean", "manga_brightness" to "int", "manga_dual_cover_alone" to "boolean",
    "preferred_quality" to "int", "double_tap_seek_seconds" to "int", "download_quality" to "int", "mobile_data_quality" to "int",
)
private val SUPPORTED_TYPES = setOf("string", "boolean", "int", "long", "double")

/** False for unknown types and for known keys stored under the wrong type; keys the app doesn't know are harmless. */
fun settingTypeAccepted(key: String, type: String): Boolean {
    if (type !in SUPPORTED_TYPES) return false
    val expected = SETTING_TYPES[key] ?: if (key.startsWith("op_start_") || key.startsWith("op_end_")) "long" else null
    return expected == null || expected == type
}
