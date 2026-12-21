package com.fuwanime

import com.fuwanime.data.backup.BackupCodec
import com.fuwanime.data.backup.BackupFile
import com.fuwanime.data.backup.BackupResult
import com.fuwanime.data.backup.SettingEntry
import com.fuwanime.data.backup.isBackedUpSetting
import com.fuwanime.data.backup.settingTypeAccepted
import com.fuwanime.data.backup.shouldWriteBackup
import com.fuwanime.data.local.BorderEntity
import com.fuwanime.data.local.CountedEntity
import com.fuwanime.data.local.NovelProgressEntity
import com.fuwanime.data.local.ProfileEntity
import com.fuwanime.data.local.ContentPreferenceEntity
import com.fuwanime.data.local.CollectionItemEntity
import com.fuwanime.data.local.CollectionListEntity
import com.fuwanime.data.local.FavoriteEntity
import com.fuwanime.data.local.MangaFavoriteEntity
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.PlaybackBookmarkEntity
import com.fuwanime.data.local.SearchHistoryEntity
import com.fuwanime.data.local.SavedSearchFilterEntity
import com.fuwanime.data.local.WatchDailyEntity
import com.fuwanime.data.local.WatchHistoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    private val file = BackupFile(
        createdAt = 1_762_500_000_000,
        favorites = listOf(FavoriteEntity("a", "Frieren", "p", "c", "TV", "ONGOING", "2026", "Action, Drama", 5)),
        history = listOf(WatchHistoryEntity("a-1", "a", "Frieren", "p", "c", "1", "Ep 1", "t", 900, 1000, 7)),
        watchDaily = listOf(WatchDailyEntity(20399, 1_200_000)),
        searches = listOf(SearchHistoryEntity("frieren", 9)),
        settings = listOf(SettingEntry("theme_mode", "string", "DARK"), SettingEntry("auto_pip", "boolean", "true")),
        mangaFavorites = listOf(MangaFavoriteEntity("m1", "Chainsaw", null, 3)),
        mangaHistory = listOf(MangaHistoryEntity("c1", "m1", "Chainsaw", "u", "Ch 1", 4, 20, 8)),
        contentPreferences = listOf(ContentPreferenceEntity("ANIME:a", "ANIME", "a", notifyMode = "ALL", updatedAt = 10)),
        collectionLists = listOf(CollectionListEntity(id = 7, name = "Favoritku", emoji = "🌸", sortOrder = 0, createdAt = 11)),
        collectionItems = listOf(CollectionItemEntity(listId = 7, mediaType = "ANIME", contentId = "a", title = "Frieren", poster = "p", addedAt = 12)),
        savedSearchFilters = listOf(SavedSearchFilterEntity(id = 3, name = "Isekai", query = "isekai", filterJson = "{}", createdAt = 13)),
        playbackBookmarks = listOf(PlaybackBookmarkEntity(id = 5, mediaType = "ANIME", contentId = "a", episodeId = "a-1", positionMs = 900, label = "Momen 00:00", coverUrl = "t", createdAt = 14)),
        novelProgress = listOf(NovelProgressEntity("n1", "Novel", "c", 4, "Ch 4", 15)),
        profile = ProfileEntity("Pino", 900, "gold"),
        countedItems = listOf(CountedEntity("ep-1")),
        borders = listOf(BorderEntity("gold")),
    )

    @Test fun roundTripKeepsEverything() = assertEquals(BackupResult.Ok(file), BackupCodec.decode(BackupCodec.encode(file)))

    @Test fun newerFormatIsTooNew() =
        assertEquals(
            BackupResult.TooNew,
            BackupCodec.decode(BackupCodec.encode(file).replace("\"format\":${BackupCodec.FORMAT}", "\"format\":${BackupCodec.FORMAT + 1}")),
        )

    @Test fun formatOneStillDecodes() {
        val v1 = """{"format":1,"app":"fuwanime","createdAt":1,"favorites":[],"history":[],"watchDaily":[],"searches":[],"settings":[]}"""
        val r = BackupCodec.decode(v1) as BackupResult.Ok
        assertEquals(emptyList<MangaFavoriteEntity>(), r.file.mangaFavorites)
        assertEquals(emptyList<MangaHistoryEntity>(), r.file.mangaHistory)
        assertEquals(emptyList<ContentPreferenceEntity>(), r.file.contentPreferences)
    }

    @Test fun formatTwoWithoutPreferencesStillDecodes() {
        val v2 = """{"format":2,"app":"fuwanime","createdAt":1,"favorites":[],"history":[],"watchDaily":[],"searches":[],"settings":[],"mangaFavorites":[],"mangaHistory":[]}"""
        val r = BackupCodec.decode(v2) as BackupResult.Ok
        assertEquals(emptyList<ContentPreferenceEntity>(), r.file.contentPreferences)
    }

    @Test fun formatTwoMangaFavoriteWithoutCollectionStatusUsesDefault() {
        val v2 = """{"format":2,"app":"fuwanime","createdAt":1,"favorites":[],"history":[],"watchDaily":[],"searches":[],"settings":[],"mangaFavorites":[{"mangaId":"m1","title":"Old","coverUrl":null,"addedAt":3}],"mangaHistory":[]}"""
        val r = BackupCodec.decode(v2) as BackupResult.Ok
        assertEquals("PLANNED", r.file.mangaFavorites.single().collectionStatus)
    }

    @Test fun formatTwoFavoriteWithoutCollectionStatusUsesDefault() {
        val v2 = """{"format":2,"app":"fuwanime","createdAt":1,"favorites":[{"animeId":"a1","title":"Old","poster":"p","cover":"c","type":"TV","status":"ONGOING","year":"2020","genres":"","addedAt":3}],"history":[],"watchDaily":[],"searches":[],"settings":[],"mangaFavorites":[],"mangaHistory":[]}"""
        val r = BackupCodec.decode(v2) as BackupResult.Ok
        assertEquals("PLANNED", r.file.favorites.single().collectionStatus)
    }

    @Test fun roundTripCurrentFormat() {
        val json = BackupCodec.encode(file)
        assertTrue(json.contains("\"format\":${BackupCodec.FORMAT}"))
        assertEquals(BackupResult.Ok(file), BackupCodec.decode(json))
    }

    @Test fun formatThreeWithoutListsFiltersBookmarksStillDecodes() {
        val v3 = """{"format":3,"app":"fuwanime","createdAt":1,"favorites":[],"history":[],"watchDaily":[],"searches":[],"settings":[],"mangaFavorites":[],"mangaHistory":[],"contentPreferences":[]}"""
        val r = BackupCodec.decode(v3) as BackupResult.Ok
        assertEquals(emptyList<CollectionListEntity>(), r.file.collectionLists)
        assertEquals(emptyList<CollectionItemEntity>(), r.file.collectionItems)
        assertEquals(emptyList<SavedSearchFilterEntity>(), r.file.savedSearchFilters)
        assertEquals(emptyList<PlaybackBookmarkEntity>(), r.file.playbackBookmarks)
    }

    @Test fun truncatedIsCorrupt() = assertEquals(BackupResult.Corrupt, BackupCodec.decode(BackupCodec.encode(file).dropLast(10)))

    @Test fun otherAppIsCorrupt() =
        assertEquals(BackupResult.Corrupt, BackupCodec.decode(BackupCodec.encode(file).replace("\"app\":\"fuwanime\"", "\"app\":\"lain\"")))

    @Test fun emptyStringIsCorrupt() = assertEquals(BackupResult.Corrupt, BackupCodec.decode(""))

    @Test fun settingFilter() {
        assertTrue(isBackedUpSetting("theme_mode"))
        assertTrue(isBackedUpSetting("op_start_123"))
        assertTrue(isBackedUpSetting("favorite_sort"))
        assertFalse(isBackedUpSetting("update_last_check_ms"))
        assertFalse(isBackedUpSetting("update_dismissed_tag"))
        assertFalse(isBackedUpSetting("home_last_open_ms"))
        assertFalse(isBackedUpSetting("pin_airing"))
        assertFalse(isBackedUpSetting("notify_baseline_9"))
        assertFalse(isBackedUpSetting("notify_release_9"))
        assertFalse(isBackedUpSetting("notify_manga_9"))
        assertFalse(isBackedUpSetting("manga_checked_9"))
        assertFalse(isBackedUpSetting("download_baseline_9"))
        assertFalse(isBackedUpSetting("backup_tree_uri"))
        assertFalse(isBackedUpSetting("bookmark_hint_shown"))
        assertFalse(isBackedUpSetting("first_run_done"))
        assertFalse(isBackedUpSetting("last_seen_version_code"))
    }

    @Test fun existingBackupIsOnlyOverwrittenAfterThisInstallAdoptedTheFolder() {
        // Folder without a backup: always write.
        assertTrue(shouldWriteBackup(localEmpty = true, fileExists = false, folderAdopted = false))
        assertTrue(shouldWriteBackup(localEmpty = false, fileExists = false, folderAdopted = false))
        // Folder with someone's backup, not yet restored/written by this install: never overwrite, even with local data.
        assertFalse(shouldWriteBackup(localEmpty = false, fileExists = true, folderAdopted = false))
        assertFalse(shouldWriteBackup(localEmpty = true, fileExists = true, folderAdopted = false))
        // Adopted folder: keep it current, but an empty phone still never replaces it.
        assertTrue(shouldWriteBackup(localEmpty = false, fileExists = true, folderAdopted = true))
        assertFalse(shouldWriteBackup(localEmpty = true, fileExists = true, folderAdopted = true))
    }

    @Test fun importRejectsKnownKeyWithWrongType() {
        assertTrue(settingTypeAccepted("preferred_quality", "int"))
        assertFalse(settingTypeAccepted("preferred_quality", "string"))
        assertTrue(settingTypeAccepted("theme_mode", "string"))
        assertFalse(settingTypeAccepted("auto_pip", "int"))
        assertTrue(settingTypeAccepted("op_start_42", "long"))
        assertFalse(settingTypeAccepted("op_end_42", "string"))
        assertTrue(settingTypeAccepted("notify_ongoing_anime", "boolean"))
        assertFalse(settingTypeAccepted("notify_new_chapters", "int"))
        assertTrue(settingTypeAccepted("manga_auto_scroll", "boolean"))
        assertFalse(settingTypeAccepted("manga_auto_scroll", "int"))
        assertTrue(settingTypeAccepted("some_future_key", "string"))
        assertFalse(settingTypeAccepted("theme_mode", "blob"))
    }

    @Test fun formatFourFileRestoresWithDefaults() {
        val v4 = """{"format":4,"app":"fuwanime","createdAt":1,"favorites":[],"history":[],"watchDaily":[],"searches":[],"settings":[],"mangaFavorites":[],"mangaHistory":[]}"""
        val f = (BackupCodec.decode(v4) as BackupResult.Ok).file
        assertEquals(emptyList<NovelProgressEntity>(), f.novelProgress)
        assertEquals(null, f.profile)
        assertEquals(emptyList<CountedEntity>(), f.countedItems)
        assertEquals(emptyList<BorderEntity>(), f.borders)
    }

    /** Backups written while quests existed still carry a "quests" array; Moshi skips it and the rest restores. */
    @Test fun olderBackupWithQuestsFieldStillDecodes() {
        val v5 = """{"format":5,"app":"fuwanime","createdAt":1,"favorites":[],"history":[],"watchDaily":[],"searches":[],"settings":[],"quests":[{"id":"watch_episodes","progress":5,"claimed":1}],"countedItems":[{"key":"ep:1","owner":"guest"}],"profile":{"name":"Pino","xp":700,"equippedBorder":"gold","owner":"guest"}}"""
        val f = (BackupCodec.decode(v5) as BackupResult.Ok).file
        assertEquals(700L, f.profile!!.xp)
        assertEquals(listOf(CountedEntity("ep:1")), f.countedItems)
    }

    @Test fun formatSixIsTooNew() =
        assertEquals(BackupResult.TooNew, BackupCodec.decode(BackupCodec.encode(file).replace("\"format\":5", "\"format\":6")))
}
