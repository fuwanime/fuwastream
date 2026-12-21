package com.fuwanime

import android.app.Application
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.PROFILE_OWNER_GUEST
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileMigrationTest {
    private val tables = listOf("user_profile", "counted_items", "unlocked_borders")

    private fun columns(db: SupportSQLiteDatabase, table: String): Map<String, Triple<String, Int, Int>> {
        // name -> (type, notnull, pk)
        val out = HashMap<String, Triple<String, Int, Int>>()
        db.query("PRAGMA table_info($table)").use { c ->
            while (c.moveToNext()) out[c.getString(1)] = Triple(c.getString(2), c.getInt(3), c.getInt(5))
        }
        return out
    }

    private fun tableCount(db: SupportSQLiteDatabase, table: String): Int =
        db.query("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='$table'").use { c ->
            c.moveToFirst()
            c.getInt(0)
        }

    private fun emptyDb(version: Int): SupportSQLiteDatabase {
        val config = SupportSQLiteOpenHelper.Configuration.builder(ApplicationProvider.getApplicationContext())
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {}
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
    }

    @Test fun migrationsUpTo19CreateTablesMatchingTheEntities() {
        val migrated = emptyDb(7)
        FuwaDatabase.MIGRATION_7_8.migrate(migrated)
        FuwaDatabase.MIGRATION_17_18.migrate(migrated)
        FuwaDatabase.MIGRATION_18_19.migrate(migrated)

        // The schema Room builds from the entities is the ground truth; a mismatch would crash on open.
        val room = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), FuwaDatabase::class.java).build()
        try {
            val expected = room.openHelper.writableDatabase
            tables.forEach { assertEquals(it, columns(expected, it), columns(migrated, it)) }
            assertEquals(0, tableCount(expected, "quest_progress"))
            assertEquals(0, tableCount(migrated, "quest_progress"))
        } finally {
            room.close()
        }
    }

    @Test fun migration17to18MovesTheSingleProfileIntoTheGuestScope() {
        val db = emptyDb(17)
        db.execSQL("CREATE TABLE `user_profile` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `xp` INTEGER NOT NULL, `equippedBorder` TEXT, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE `quest_progress` (`id` TEXT NOT NULL, `progress` INTEGER NOT NULL, `claimed` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("CREATE TABLE `counted_items` (`key` TEXT NOT NULL, PRIMARY KEY(`key`))")
        db.execSQL("CREATE TABLE `unlocked_borders` (`id` TEXT NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("INSERT INTO `user_profile` VALUES (1, 'Pino', 1234, 'gold')")
        db.execSQL("INSERT INTO `quest_progress` VALUES ('watch_seconds', 300, 1)")
        db.execSQL("INSERT INTO `counted_items` VALUES ('ep:1')")
        db.execSQL("INSERT INTO `unlocked_borders` VALUES ('gold')")

        FuwaDatabase.MIGRATION_17_18.migrate(db)

        db.query("SELECT owner, name, xp, equippedBorder FROM user_profile").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals(PROFILE_OWNER_GUEST, c.getString(0))
            assertEquals("Pino", c.getString(1))
            assertEquals(1234L, c.getLong(2))
            assertEquals("gold", c.getString(3))
        }
        db.query("SELECT owner FROM quest_progress").use { c ->
            assertEquals(1, c.count); c.moveToFirst(); assertEquals(PROFILE_OWNER_GUEST, c.getString(0))
        }
        db.query("SELECT owner FROM counted_items").use { c ->
            assertEquals(1, c.count); c.moveToFirst(); assertEquals(PROFILE_OWNER_GUEST, c.getString(0))
        }
        db.query("SELECT owner FROM unlocked_borders").use { c ->
            assertEquals(1, c.count); c.moveToFirst(); assertEquals(PROFILE_OWNER_GUEST, c.getString(0))
        }

        // v19 then retires the quest table; the levelling rows it lived next to stay untouched.
        FuwaDatabase.MIGRATION_18_19.migrate(db)
        assertEquals(0, tableCount(db, "quest_progress"))
        db.query("SELECT owner, name, xp, equippedBorder FROM user_profile").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("Pino", c.getString(1))
            assertEquals(1234L, c.getLong(2))
            assertEquals("gold", c.getString(3))
        }
        db.query("SELECT key, owner FROM counted_items").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("ep:1", c.getString(0))
            assertEquals(PROFILE_OWNER_GUEST, c.getString(1))
        }
        db.query("SELECT id, owner FROM unlocked_borders").use { c ->
            assertEquals(1, c.count)
            c.moveToFirst()
            assertEquals("gold", c.getString(0))
            assertEquals(PROFILE_OWNER_GUEST, c.getString(1))
        }
    }

    @Test fun profileTableKeepsNoQuestCounterColumns() {
        val db = emptyDb(7)
        FuwaDatabase.MIGRATION_7_8.migrate(db)
        FuwaDatabase.MIGRATION_17_18.migrate(db)
        FuwaDatabase.MIGRATION_18_19.migrate(db)
        assertEquals(setOf("name", "xp", "equippedBorder", "owner"), columns(db, "user_profile").keys)
    }

    @Test fun migratedDbAcceptsPerOwnerRows() {
        val db = emptyDb(7)
        FuwaDatabase.MIGRATION_7_8.migrate(db)
        FuwaDatabase.MIGRATION_17_18.migrate(db)
        FuwaDatabase.MIGRATION_18_19.migrate(db)
        db.execSQL("INSERT INTO `user_profile` (`name`, `xp`, `equippedBorder`, `owner`) VALUES ('Pino', 50, NULL, 'guest')")
        db.execSQL("INSERT INTO `user_profile` (`name`, `xp`, `equippedBorder`, `owner`) VALUES ('Akun', 900, 'gold', 'acc:u1')")
        db.query("SELECT xp FROM user_profile WHERE owner = 'acc:u1'").use { c ->
            c.moveToFirst(); assertEquals(900L, c.getLong(0))
        }
        db.query("SELECT xp FROM user_profile WHERE owner = 'guest'").use { c ->
            c.moveToFirst(); assertEquals(50L, c.getLong(0))
        }
        db.query("SELECT COUNT(*) FROM user_profile WHERE owner = 'nobody'").use { c ->
            c.moveToFirst(); assertEquals(0, c.getInt(0))
        }
    }
}
