package com.fuwanime

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.local.FuwaDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Closes the gaps in the per-step migration tests: 1 to 2, 2 to 3, 4 to 5 and 14 to 15. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OldMigrationStepsTest {
    /** A database at [version] holding one kept row in `favorites`. */
    private fun open(version: Int): SupportSQLiteDatabase {
        val config = SupportSQLiteOpenHelper.Configuration.builder(ApplicationProvider.getApplicationContext())
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `favorites` (`animeId` TEXT NOT NULL, PRIMARY KEY(`animeId`))")
                    db.execSQL("INSERT INTO favorites VALUES ('a1')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            }).build()
        return FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
    }

    private fun columns(db: SupportSQLiteDatabase, table: String): Set<String> {
        val out = HashSet<String>()
        db.query("PRAGMA table_info(`$table`)").use { c -> while (c.moveToNext()) out += c.getString(1) }
        return out
    }

    private fun indices(db: SupportSQLiteDatabase, table: String): Set<String> {
        val out = HashSet<String>()
        db.query("SELECT name FROM sqlite_master WHERE type='index' AND tbl_name='$table' AND name LIKE 'index_%'").use { c ->
            while (c.moveToNext()) out += c.getString(0)
        }
        return out
    }

    private fun run(from: Int, step: androidx.room.migration.Migration, check: (SupportSQLiteDatabase) -> Unit) {
        val db = open(from)
        step.migrate(db)
        step.migrate(db) // idempotent
        db.query("SELECT COUNT(*) FROM favorites").use { c -> assertTrue(c.moveToFirst()); assertEquals(1, c.getInt(0)) }
        check(db)
    }

    @Test fun migration1to2AddsDownloadsWithItsIndex() = run(1, FuwaDatabase.MIGRATION_1_2) { db ->
        assertEquals(
            setOf("episodeId", "animeId", "animeTitle", "animePoster", "episodeNumber", "episodeTitle", "episodeThumbnail", "quality", "systemId", "filePath", "createdAt"),
            columns(db, "downloads"),
        )
        assertEquals(setOf("index_downloads_animeId"), indices(db, "downloads"))
    }

    @Test fun migration2to3AddsWatchDaily() = run(2, FuwaDatabase.MIGRATION_2_3) { db ->
        assertEquals(setOf("day", "watchedMs"), columns(db, "watch_daily"))
    }

    @Test fun migration4to5AddsMangaFavoriteAndHistoryWithIndices() = run(4, FuwaDatabase.MIGRATION_4_5) { db ->
        assertEquals(setOf("mangaId", "title", "coverUrl", "addedAt"), columns(db, "manga_favorite"))
        assertEquals(
            setOf("chapterId", "mangaId", "mangaTitle", "coverUrl", "chapterLabel", "page", "pageCount", "updatedAt"),
            columns(db, "manga_history"),
        )
        assertEquals(setOf("index_manga_history_mangaId", "index_manga_history_updatedAt"), indices(db, "manga_history"))
    }

    @Test fun migration14to15AddsNovelProgress() = run(14, FuwaDatabase.MIGRATION_14_15) { db ->
        assertEquals(setOf("slug", "title", "cover", "chapterNumber", "chapterTitle", "updatedAt"), columns(db, "novel_progress"))
    }
}
