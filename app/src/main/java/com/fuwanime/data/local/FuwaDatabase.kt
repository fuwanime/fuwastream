package com.fuwanime.data.local

import com.squareup.moshi.JsonClass
import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@JsonClass(generateAdapter = true)
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val animeId: String,
    val title: String,
    val poster: String,
    val cover: String,
    val type: String,
    val status: String,
    val year: String,
    val genres: String,
    val addedAt: Long,
    @ColumnInfo(defaultValue = "'PLANNED'") val collectionStatus: String = CollectionStatus.PLANNED.name,
)

/** One row per episode the user has started; the newest row per anime drives "Lanjutkan Nonton". */
@JsonClass(generateAdapter = true)
@Entity(tableName = "watch_history", indices = [Index("animeId"), Index("updatedAt")])
data class WatchHistoryEntity(
    @PrimaryKey val episodeId: String,
    val animeId: String,
    val animeTitle: String,
    val animePoster: String,
    val animeCover: String,
    val episodeNumber: String,
    val episodeTitle: String,
    val episodeThumbnail: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
) {
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    val isFinished: Boolean get() = durationMs > 0 && positionMs >= durationMs * FINISHED_THRESHOLD

    companion object {
        const val FINISHED_THRESHOLD = 0.92
    }
}

@JsonClass(generateAdapter = true)
@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long,
)

/** An episode saved for offline viewing via the system DownloadManager. */
@Entity(tableName = "downloads", indices = [Index("animeId")])
data class DownloadEntity(
    @PrimaryKey val episodeId: String,
    val animeId: String,
    val animeTitle: String,
    val animePoster: String,
    val episodeNumber: String,
    val episodeTitle: String,
    val episodeThumbnail: String,
    val quality: String,
    val systemId: Long,
    val filePath: String,
    val createdAt: Long,
)

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    suspend fun allFavorites(): List<FavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE animeId = :animeId)")
    fun observeIsFavorite(animeId: String): Flow<Boolean>

    @Upsert
    suspend fun upsert(entity: FavoriteEntity)

    @Upsert
    suspend fun upsertAll(entities: List<FavoriteEntity>)

    @Query("DELETE FROM favorites WHERE animeId = :animeId")
    suspend fun delete(animeId: String)

    @Query("DELETE FROM favorites")
    suspend fun clear()
}

@Dao
interface WatchHistoryDao {
    @Query(
        """
        SELECT * FROM watch_history h
        WHERE updatedAt = (SELECT MAX(updatedAt) FROM watch_history WHERE animeId = h.animeId)
        ORDER BY updatedAt DESC
        LIMIT :limit
        """,
    )
    fun observeLatestPerAnime(limit: Int): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history")
    fun observeAll(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE animeId = :animeId")
    fun observeForAnime(animeId: String): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE episodeId = :episodeId")
    suspend fun get(episodeId: String): WatchHistoryEntity?

    @Query("DELETE FROM watch_history WHERE episodeId = :episodeId")
    suspend fun deleteEpisode(episodeId: String)

    @Upsert
    suspend fun upsert(entity: WatchHistoryEntity)

    @Upsert
    suspend fun upsertAll(entities: List<WatchHistoryEntity>)

    @Query("SELECT * FROM watch_history")
    suspend fun all(): List<WatchHistoryEntity>

    @Query("DELETE FROM watch_history WHERE animeId = :animeId")
    suspend fun deleteAnime(animeId: String)

    @Query("DELETE FROM watch_history")
    suspend fun clear()
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 12")
    fun observeRecent(): Flow<List<SearchHistoryEntity>>

    @Upsert
    suspend fun upsert(entity: SearchHistoryEntity)

    @Upsert
    suspend fun upsertAll(entities: List<SearchHistoryEntity>)

    @Query("SELECT * FROM search_history")
    suspend fun all(): List<SearchHistoryEntity>

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clear()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE episodeId = :episodeId")
    suspend fun get(episodeId: String): DownloadEntity?

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE episodeId = :episodeId")
    suspend fun delete(episodeId: String)

    @Query("SELECT * FROM downloads")
    suspend fun all(): List<DownloadEntity>

    @Query("DELETE FROM downloads")
    suspend fun clear()
}

@Database(
    entities = [FavoriteEntity::class, WatchHistoryEntity::class, SearchHistoryEntity::class, DownloadEntity::class, WatchDailyEntity::class, AnimeLinkEntity::class, MangaFavoriteEntity::class, MangaHistoryEntity::class, MangaDownloadEntity::class, ContentPreferenceEntity::class, SourceStatEntity::class, ProfileEntity::class, CountedEntity::class, BorderEntity::class, CollectionListEntity::class, CollectionItemEntity::class, SavedSearchFilterEntity::class, PlaybackBookmarkEntity::class, NovelProgressEntity::class, MangaSourceLinkEntity::class, MangaChapterCacheEntity::class, LibraryUpdateEntity::class],
    version = 19,
    exportSchema = true,
)
abstract class FuwaDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun watchDailyDao(): WatchDailyDao
    abstract fun animeLinkDao(): AnimeLinkDao
    abstract fun mangaFavoriteDao(): MangaFavoriteDao
    abstract fun mangaHistoryDao(): MangaHistoryDao
    abstract fun mangaDownloadDao(): MangaDownloadDao
    abstract fun contentPreferenceDao(): ContentPreferenceDao
    abstract fun sourceStatDao(): SourceStatDao
    abstract fun profileDao(): ProfileDao
    abstract fun collectionListDao(): CollectionListDao
    abstract fun savedSearchFilterDao(): SavedSearchFilterDao
    abstract fun playbackBookmarkDao(): PlaybackBookmarkDao
    abstract fun novelProgressDao(): NovelProgressDao
    abstract fun mangaCacheDao(): MangaCacheDao
    abstract fun libraryUpdateDao(): LibraryUpdateDao

    companion object {
        fun create(context: Context): FuwaDatabase =
            Room.databaseBuilder(context, FuwaDatabase::class.java, "fuwanime.db")
                .addMigrations(*ALL_MIGRATIONS.toTypedArray())
                .build()

        /** Every step from 1 to the current version; a getter because the steps are declared below. */
        internal val ALL_MIGRATIONS: List<Migration>
            get() = listOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19)

        /** v19 retires the quest table: levelling now comes from watch time and the level borders, so quest rows go. */
        internal val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `quest_progress`")
            }
        }

        /** v18 scopes levelling rows by owner (guest on this device, or a signed-in account); old rows become the guest profile. */
        internal val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `user_profile_new` (`name` TEXT NOT NULL, `xp` INTEGER NOT NULL, `equippedBorder` TEXT, " +
                        "`owner` TEXT NOT NULL, PRIMARY KEY(`owner`))",
                )
                db.execSQL("INSERT OR REPLACE INTO `user_profile_new` (`owner`, `name`, `xp`, `equippedBorder`) SELECT 'guest', `name`, `xp`, `equippedBorder` FROM `user_profile`")
                db.execSQL("DROP TABLE `user_profile`")
                db.execSQL("ALTER TABLE `user_profile_new` RENAME TO `user_profile`")

                // quest_progress was dropped again in v19; guard the block so replaying from a newer schema stays valid.
                if (tableExists(db, "quest_progress")) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `quest_progress_new` (`id` TEXT NOT NULL, `progress` INTEGER NOT NULL, `claimed` INTEGER NOT NULL, " +
                            "`owner` TEXT NOT NULL, PRIMARY KEY(`owner`, `id`))",
                    )
                    db.execSQL("INSERT OR REPLACE INTO `quest_progress_new` (`owner`, `id`, `progress`, `claimed`) SELECT 'guest', `id`, `progress`, `claimed` FROM `quest_progress`")
                    db.execSQL("DROP TABLE `quest_progress`")
                    db.execSQL("ALTER TABLE `quest_progress_new` RENAME TO `quest_progress`")
                }

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `counted_items_new` (`key` TEXT NOT NULL, `owner` TEXT NOT NULL, PRIMARY KEY(`owner`, `key`))",
                )
                db.execSQL("INSERT OR REPLACE INTO `counted_items_new` (`owner`, `key`) SELECT 'guest', `key` FROM `counted_items`")
                db.execSQL("DROP TABLE `counted_items`")
                db.execSQL("ALTER TABLE `counted_items_new` RENAME TO `counted_items`")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `unlocked_borders_new` (`id` TEXT NOT NULL, `owner` TEXT NOT NULL, PRIMARY KEY(`owner`, `id`))",
                )
                db.execSQL("INSERT OR REPLACE INTO `unlocked_borders_new` (`owner`, `id`) SELECT 'guest', `id` FROM `unlocked_borders`")
                db.execSQL("DROP TABLE `unlocked_borders`")
                db.execSQL("ALTER TABLE `unlocked_borders_new` RENAME TO `unlocked_borders`")
            }
        }

        /** v17 adds the Updates feed (new episodes and chapters found by the update workers); nothing existing changes. */
        internal val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `library_update` (`id` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `contentId` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `poster` TEXT NOT NULL, `label` TEXT NOT NULL, `number` REAL NOT NULL, `foundAt` INTEGER NOT NULL, " +
                        "`seen` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        /** v16 adds the derived manga source-link and chapter-list caches; nothing existing changes. */
        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `manga_source_link` (`mangaId` TEXT NOT NULL, `source` TEXT NOT NULL, `foundId` TEXT, `foundAt` INTEGER NOT NULL, PRIMARY KEY(`mangaId`, `source`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `manga_chapter_cache` (`sourceMangaId` TEXT NOT NULL, `json` TEXT NOT NULL, `fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`sourceMangaId`))")
            }
        }

        /** v15 adds light-novel reading progress; nothing existing changes. */
        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `novel_progress` (`slug` TEXT PRIMARY KEY NOT NULL, `title` TEXT NOT NULL, " +
                        "`cover` TEXT NOT NULL, `chapterNumber` INTEGER NOT NULL, `chapterTitle` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)",
                )
            }
        }

        /** v14 adds player bookmark moments ("momen menarik"); nothing existing changes. */
        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `playback_bookmarks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `mediaType` TEXT NOT NULL, " +
                        "`contentId` TEXT NOT NULL, `episodeId` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `label` TEXT NOT NULL, " +
                        "`coverUrl` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_bookmarks_contentId` ON `playback_bookmarks` (`contentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_bookmarks_episodeId` ON `playback_bookmarks` (`episodeId`)")
            }
        }

        /**
         * v13 adds custom collection lists, per-title personal rating/note and saved search filters.
         * Existing rows keep their data: the preference columns default to unrated/empty.
         */
        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (tableExists(db, "content_preferences")) {
                    if (!columnExists(db, "content_preferences", "personalRating")) {
                        db.execSQL("ALTER TABLE `content_preferences` ADD COLUMN `personalRating` INTEGER NOT NULL DEFAULT 0")
                    }
                    if (!columnExists(db, "content_preferences", "personalNote")) {
                        db.execSQL("ALTER TABLE `content_preferences` ADD COLUMN `personalNote` TEXT NOT NULL DEFAULT ''")
                    }
                }
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `collection_lists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`emoji` TEXT, `sortOrder` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `collection_items` (`listId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, `contentId` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, `poster` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`listId`, `mediaType`, `contentId`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_items_listId` ON `collection_items` (`listId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_items_mediaType_contentId` ON `collection_items` (`mediaType`, `contentId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_search_filters` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                        "`query` TEXT NOT NULL, `filterJson` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
            }
        }

        /** v2 adds offline downloads; existing favourites and history are kept. */
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `downloads` (`episodeId` TEXT NOT NULL, `animeId` TEXT NOT NULL, " +
                        "`animeTitle` TEXT NOT NULL, `animePoster` TEXT NOT NULL, `episodeNumber` TEXT NOT NULL, " +
                        "`episodeTitle` TEXT NOT NULL, `episodeThumbnail` TEXT NOT NULL, `quality` TEXT NOT NULL, " +
                        "`systemId` INTEGER NOT NULL, `filePath` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`episodeId`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_animeId` ON `downloads` (`animeId`)")
            }
        }

        /** v3 adds daily watch time for statistics; nothing existing changes. */
        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `watch_daily` (`day` INTEGER NOT NULL, `watchedMs` INTEGER NOT NULL, PRIMARY KEY(`day`))",
                )
            }
        }

        /** v4 adds the AniList/MAL link cache; nothing existing changes. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `anime_link` (`animeId` TEXT NOT NULL, `state` TEXT NOT NULL, `anilistId` INTEGER, " +
                        "`malId` INTEGER, `score` INTEGER, `tags` TEXT NOT NULL, `nextEpisode` INTEGER, `nextAiringAt` INTEGER, " +
                        "`fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`animeId`))",
                )
            }
        }

        /** v6 adds downloaded manga chapters; nothing existing changes. */
        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `manga_downloads` (`chapterId` TEXT NOT NULL, `mangaId` TEXT NOT NULL, `mangaTitle` TEXT NOT NULL, `coverUrl` TEXT, " +
                        "`chapterNumber` TEXT, `chapterLabel` TEXT NOT NULL, `language` TEXT NOT NULL, `pageCount` INTEGER NOT NULL, `pagesDone` INTEGER NOT NULL, " +
                        "`bytes` INTEGER NOT NULL, `state` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`chapterId`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_downloads_mangaId` ON `manga_downloads` (`mangaId`)")
            }
        }

        /** v7: external CBZ storage for downloads, collection status/preferences, and source stats. */
        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (tableExists(db, "manga_downloads") && !columnExists(db, "manga_downloads", "fileUri")) {
                    db.execSQL("ALTER TABLE `manga_downloads` ADD COLUMN `fileUri` TEXT")
                }
                if (tableExists(db, "favorites") && !columnExists(db, "favorites", "collectionStatus")) {
                    db.execSQL("ALTER TABLE `favorites` ADD COLUMN `collectionStatus` TEXT NOT NULL DEFAULT 'PLANNED'")
                    if (tableExists(db, "watch_history")) {
                        db.execSQL("UPDATE `favorites` SET `collectionStatus` = 'IN_PROGRESS' WHERE animeId IN (SELECT DISTINCT animeId FROM watch_history)")
                    }
                }
                if (tableExists(db, "manga_favorite") && !columnExists(db, "manga_favorite", "collectionStatus")) {
                    db.execSQL("ALTER TABLE `manga_favorite` ADD COLUMN `collectionStatus` TEXT NOT NULL DEFAULT 'PLANNED'")
                    if (tableExists(db, "manga_history")) {
                        db.execSQL("UPDATE `manga_favorite` SET `collectionStatus` = 'IN_PROGRESS' WHERE mangaId IN (SELECT DISTINCT mangaId FROM manga_history)")
                    }
                }
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `content_preferences` (`key` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `contentId` TEXT NOT NULL, " +
                        "`notifyMode` TEXT NOT NULL, `notifyLanguage` TEXT NOT NULL, `autoDownload` INTEGER NOT NULL, `autoDownloadLimit` INTEGER NOT NULL, " +
                        "`readerMode` TEXT, `hiddenFromContinue` INTEGER NOT NULL, `reminderMinutes` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `source_stats` (`sourceKey` TEXT NOT NULL, `successes` INTEGER NOT NULL, `failures` INTEGER NOT NULL, " +
                        "`startupTotalMs` INTEGER NOT NULL, `lastUsedAt` INTEGER NOT NULL, PRIMARY KEY(`sourceKey`))",
                )
            }
        }

        /**
         * v9 caches the manga an anime adapts (AniList SOURCE relation). It also re-runs the v7 steps, which are
         * idempotent: the fork's v2.2.0 reached v8 through a v7 that only added `fileUri`, so those installs lack
         * the collection columns and tables that upstream's v7 creates.
         */
        /** v10 caches the cast (characters and voice actors) with the AniList link; old rows get it on their next refresh. */
        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!columnExists(db, "anime_link", "cast")) {
                    db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `cast` TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        /** v12 caches the AniList trailer URL and poster frame; old rows fill in on their next refresh. */
        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!columnExists(db, "anime_link", "trailerUrl")) db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `trailerUrl` TEXT NOT NULL DEFAULT ''")
                if (!columnExists(db, "anime_link", "trailerThumbnail")) db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `trailerThumbnail` TEXT NOT NULL DEFAULT ''")
                // Old rows have no trailer yet; mark them stale so the first detail visit refreshes.
                db.execSQL("UPDATE `anime_link` SET `fetchedAt` = 0 WHERE `state` = 'LINKED'")
            }
        }

        /** v11 adds the public AniList stats and per-episode thumbnails; old rows fill in on their next refresh. */
        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!columnExists(db, "anime_link", "popularity")) db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `popularity` INTEGER")
                if (!columnExists(db, "anime_link", "favourites")) db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `favourites` INTEGER")
                if (!columnExists(db, "anime_link", "totalEpisodes")) db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `totalEpisodes` INTEGER")
                if (!columnExists(db, "anime_link", "durationMinutes")) db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `durationMinutes` INTEGER")
                if (!columnExists(db, "anime_link", "studio")) db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `studio` TEXT")
                if (!columnExists(db, "anime_link", "year")) db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `year` INTEGER")
                if (!columnExists(db, "anime_link", "episodeThumbnails")) {
                    db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `episodeThumbnails` TEXT NOT NULL DEFAULT ''")
                }
                // Old rows have no stats/thumbnails yet; mark them stale so the first detail visit refreshes.
                db.execSQL("UPDATE `anime_link` SET `fetchedAt` = 0 WHERE `state` = 'LINKED'")
            }
        }

        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_6_7.migrate(db)
                if (!columnExists(db, "anime_link", "sourceTitles")) {
                    db.execSQL("ALTER TABLE `anime_link` ADD COLUMN `sourceTitles` TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        /** v8 adds the local profile, quest progress, once-only counters and unlocked borders; nothing existing changes. */
        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `user_profile` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `xp` INTEGER NOT NULL, `equippedBorder` TEXT, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `quest_progress` (`id` TEXT NOT NULL, `progress` INTEGER NOT NULL, `claimed` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `counted_items` (`key` TEXT NOT NULL, PRIMARY KEY(`key`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `unlocked_borders` (`id` TEXT NOT NULL, PRIMARY KEY(`id`))")
            }
        }

        private fun tableExists(db: SupportSQLiteDatabase, table: String): Boolean =
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use { it.moveToFirst() }

        private fun columnExists(db: SupportSQLiteDatabase, table: String, column: String): Boolean =
            db.query("PRAGMA table_info(`$table`)").use { c ->
                while (c.moveToNext()) if (c.getString(1) == column) return true
                false
            }

        /** v5 adds manga favourites and reading history; nothing existing changes. */
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `manga_favorite` (`mangaId` TEXT NOT NULL, `title` TEXT NOT NULL, `coverUrl` TEXT, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`mangaId`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `manga_history` (`chapterId` TEXT NOT NULL, `mangaId` TEXT NOT NULL, `mangaTitle` TEXT NOT NULL, `coverUrl` TEXT, " +
                        "`chapterLabel` TEXT NOT NULL, `page` INTEGER NOT NULL, `pageCount` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`chapterId`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_history_mangaId` ON `manga_history` (`mangaId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_manga_history_updatedAt` ON `manga_history` (`updatedAt`)")
            }
        }
    }
}
