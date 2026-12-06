package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.MangaChapterCacheEntity
import com.fuwanime.data.local.MangaSourceLinkEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MangaCacheMigrationTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun everyVersionStepFrom1ToLatestHasExactlyOneMigration() {
        val steps = FuwaDatabase.ALL_MIGRATIONS.map { it.startVersion to it.endVersion }
        val db = Room.inMemoryDatabaseBuilder(context, FuwaDatabase::class.java).build()
        val latest = db.openHelper.writableDatabase.version
        db.close()
        assertEquals((1 until latest).map { it to it + 1 }, steps.sortedBy { it.first })
        assertEquals(steps.size, steps.toSet().size)
    }

    @Test fun migration15to16CreatesBothTablesWithTheEntityColumns() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `favorites` (`animeId` TEXT NOT NULL, PRIMARY KEY(`animeId`))")
                    db.execSQL("INSERT INTO favorites VALUES ('a1')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            }).build()
        val db = FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
        FuwaDatabase.MIGRATION_15_16.migrate(db)
        FuwaDatabase.MIGRATION_15_16.migrate(db) // idempotent

        db.query("SELECT COUNT(*) FROM favorites").use { c -> assertTrue(c.moveToFirst()); assertEquals(1, c.getInt(0)) }
        // name -> (notnull, pk)
        assertEquals(
            mapOf("mangaId" to (1 to 1), "source" to (1 to 2), "foundId" to (0 to 0), "foundAt" to (1 to 0)),
            table(db, "manga_source_link"),
        )
        assertEquals(
            mapOf("sourceMangaId" to (1 to 1), "json" to (1 to 0), "fetchedAt" to (1 to 0)),
            table(db, "manga_chapter_cache"),
        )
    }

    @Test fun roomOpensAV15FileThroughTheRegisteredMigrationsAndKeepsRows() = runBlocking {
        val name = "migrate15.db"
        context.deleteDatabase(name)
        fun room() = Room.databaseBuilder(context, FuwaDatabase::class.java, name)
            .allowMainThreadQueries().addMigrations(*FuwaDatabase.ALL_MIGRATIONS.toTypedArray()).build()
        // Create the current schema, then rewind it to v15 by dropping what v16 added.
        room().apply { openHelper.writableDatabase; close() }
        context.getDatabasePath(name).path.let { path ->
            android.database.sqlite.SQLiteDatabase.openDatabase(path, null, android.database.sqlite.SQLiteDatabase.OPEN_READWRITE).use {
                it.execSQL("DROP TABLE manga_source_link"); it.execSQL("DROP TABLE manga_chapter_cache"); it.version = 15
            }
        }
        val db = room()
        db.mangaCacheDao().putLink(MangaSourceLinkEntity("sh:a", "km:", null, 1))
        db.mangaCacheDao().putChapters(MangaChapterCacheEntity("km:x", "[]", 2))
        assertNotNull(db.mangaCacheDao().link("sh:a", "km:"))
        assertEquals(16, db.openHelper.writableDatabase.version)
        db.close()
        context.deleteDatabase(name)
        Unit // JUnit needs a void test method
    }

    @Test fun forgetDropsTheTitlesLinksAndTheListsOfItsMatches() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FuwaDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.mangaCacheDao()
        dao.putLink(MangaSourceLinkEntity("sh:a", "km:", "km:x", 1))
        dao.putLink(MangaSourceLinkEntity("sh:b", "km:", "km:y", 1))
        dao.putChapters(MangaChapterCacheEntity("km:x", "[]", 2))
        dao.putChapters(MangaChapterCacheEntity("sh:a", "[]", 2))
        dao.putChapters(MangaChapterCacheEntity("km:y", "[]", 2))

        dao.forget("sh:a")

        assertNull(dao.link("sh:a", "km:"))
        assertNull(dao.chapters("km:x"))
        assertNull(dao.chapters("sh:a"))
        assertNotNull(dao.link("sh:b", "km:"))
        assertNotNull(dao.chapters("km:y"))
        db.close()
    }

    @Test fun deleteAllDataClearsTheDerivedCaches() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, FuwaDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.mangaCacheDao()
        dao.putLink(MangaSourceLinkEntity("sh:a", "km:", "km:x", 1))
        dao.putChapters(MangaChapterCacheEntity("km:x", "[]", 2))

        LibraryRepository(db).clearAll()

        assertNull(dao.link("sh:a", "km:"))
        assertNull(dao.chapters("km:x"))
        db.close()
    }

    private fun table(db: SupportSQLiteDatabase, name: String): Map<String, Pair<Int, Int>> {
        val out = HashMap<String, Pair<Int, Int>>()
        db.query("PRAGMA table_info(`$name`)").use { c -> while (c.moveToNext()) out[c.getString(1)] = c.getInt(3) to c.getInt(5) }
        return out
    }
}
