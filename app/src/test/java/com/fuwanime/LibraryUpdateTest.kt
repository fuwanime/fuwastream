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
import com.fuwanime.data.local.LibraryUpdateEntity
import com.fuwanime.data.local.groupUpdatesByDay
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LibraryUpdateTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun row(id: String, at: Long, seen: Boolean = false) =
        LibraryUpdateEntity(id, "MANGA", "m", "T", "", "1", 1.0, at, seen)

    private fun memory() = Room.inMemoryDatabaseBuilder(context, FuwaDatabase::class.java).allowMainThreadQueries().build()

    @Test fun groupsNewestDayFirstInTheGivenZone() {
        val utc = TimeZone.getTimeZone("UTC")
        val day = 86_400_000L
        val rows = listOf(row("a", 2 * day + 5), row("b", 2 * day + 1), row("c", day + 9))
        val groups = groupUpdatesByDay(rows, utc)
        assertEquals(listOf(listOf("a", "b"), listOf("c")), groups.map { g -> g.second.map { it.id } })
        assertEquals(2, groups[0].first)
        // Jakarta is UTC+7: 20:00 UTC and 02:00 UTC next day are the same local day.
        val jakarta = TimeZone.getTimeZone("Asia/Jakarta")
        assertEquals(1, groupUpdatesByDay(listOf(row("x", 20 * 3_600_000L), row("y", day + 2 * 3_600_000L)), jakarta).size)
    }

    @Test fun insertKeepsTheSeenFlagOfAnExistingRow() = runBlocking {
        val db = memory(); val repo = LibraryRepository(db)
        repo.recordUpdates(listOf(row("a", 1)))
        repo.markUpdatesSeen()
        repo.recordUpdates(listOf(row("a", 2)))
        assertEquals(0, repo.unseenUpdateCount.first())
        assertEquals(1, repo.updates.first().size)
        db.close()
    }

    @Test fun trimKeepsTheNewestAndMarkAndClearWork() = runBlocking {
        val db = memory(); val repo = LibraryRepository(db)
        repo.recordUpdates((1..5).map { row("r$it", it.toLong()) }, keep = 3)
        assertEquals(listOf("r5", "r4", "r3"), repo.updates.first().map { it.id })
        assertEquals(3, repo.unseenUpdateCount.first())
        repo.markUpdatesSeen()
        assertEquals(0, repo.unseenUpdateCount.first())
        repo.clearUpdates()
        assertEquals(0, repo.updates.first().size)
        db.close()
    }

    @Test fun deleteAllDataClearsTheFeed() = runBlocking {
        val db = memory(); val repo = LibraryRepository(db)
        repo.recordUpdates(listOf(row("a", 1)))
        repo.clearAll()
        assertEquals(0, repo.updates.first().size)
        db.close()
    }

    @Test fun migration16to17CreatesTheTableWithTheEntityColumns() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(16) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE `favorites` (`animeId` TEXT NOT NULL, PRIMARY KEY(`animeId`))")
                    db.execSQL("INSERT INTO favorites VALUES ('a1')")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            }).build()
        val db = FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
        FuwaDatabase.MIGRATION_16_17.migrate(db)
        FuwaDatabase.MIGRATION_16_17.migrate(db) // idempotent
        db.query("SELECT COUNT(*) FROM favorites").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        val cols = HashMap<String, Pair<Int, Int>>()
        db.query("PRAGMA table_info(`library_update`)").use { c -> while (c.moveToNext()) cols[c.getString(1)] = c.getInt(3) to c.getInt(5) }
        assertEquals(
            mapOf(
                "id" to (1 to 1), "mediaType" to (1 to 0), "contentId" to (1 to 0), "title" to (1 to 0), "poster" to (1 to 0),
                "label" to (1 to 0), "number" to (1 to 0), "foundAt" to (1 to 0), "seen" to (1 to 0),
            ),
            cols,
        )
    }
}
