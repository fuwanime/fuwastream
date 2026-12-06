package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.fuwanime.data.local.FuwaDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RoomSchemaTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), FuwaDatabase::class.java)

    /** Creates v16 from the committed JSON, then lets Room open it with the real chain and identity-check it. */
    @Test fun committedV16SchemaOpensThroughRoomAndKeepsRows() {
        val name = "schema16.db"
        context.deleteDatabase(name)
        helper.createDatabase(name, 16).apply {
            execSQL("INSERT INTO search_history (`query`, searchedAt) VALUES ('frieren', 1)")
            close()
        }
        val db = Room.databaseBuilder(context, FuwaDatabase::class.java, name)
            .allowMainThreadQueries().addMigrations(*FuwaDatabase.ALL_MIGRATIONS.toTypedArray()).build()
        db.openHelper.writableDatabase.query("SELECT searchedAt FROM search_history WHERE `query` = 'frieren'").use { c ->
            assertEquals(true, c.moveToFirst())
            assertEquals(1L, c.getLong(0))
        }
        db.close()
        context.deleteDatabase(name)
    }

    /** Same for v17 (the Updates feed): the committed JSON must carry Room's real identity hash. */
    @Test fun committedV17SchemaOpensThroughRoom() {
        val name = "schema17.db"
        context.deleteDatabase(name)
        helper.createDatabase(name, 17).apply {
            execSQL("INSERT INTO library_update VALUES ('MANGA:c1', 'MANGA', 'm1', 'T', '', '1', 1.0, 1, 0)")
            close()
        }
        val db = Room.databaseBuilder(context, FuwaDatabase::class.java, name)
            .allowMainThreadQueries().addMigrations(*FuwaDatabase.ALL_MIGRATIONS.toTypedArray()).build()
        db.openHelper.writableDatabase.query("SELECT label FROM library_update").use { c ->
            assertEquals(true, c.moveToFirst())
            assertEquals("1", c.getString(0))
        }
        db.close()
        context.deleteDatabase(name)
    }

    /** Bumping `version` without committing the new schema JSON fails here. */
    @Test fun schemaFileExistsForTheCurrentVersion() {
        val db = Room.inMemoryDatabaseBuilder(context, FuwaDatabase::class.java).build()
        val latest = db.openHelper.writableDatabase.version
        db.close()
        val path = "com.fuwanime.data.local.FuwaDatabase/$latest.json"
        assertNotNull("missing schema $path", InstrumentationRegistry.getInstrumentation().context.assets.open(path))
    }
}
