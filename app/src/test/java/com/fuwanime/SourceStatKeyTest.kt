package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.local.FuwaDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SourceStatKeyTest {
    @Test fun mangaKeysDoNotCollideWithVideoKeys() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FuwaDatabase::class.java).allowMainThreadQueries().build()
        val repo = LibraryRepository(db)
        repo.recordSourceOutcome("sh", true)
        repo.recordSourceOutcome("manga:sh", false)
        val byKey = repo.sourceStats().associateBy { it.sourceKey }
        assertEquals(1, byKey.getValue("sh").successes)
        assertEquals(0, byKey.getValue("sh").failures)
        assertEquals(1, byKey.getValue("manga:sh").failures)
        db.close()
    }

    @Test fun concurrentOutcomesAllCount() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FuwaDatabase::class.java).allowMainThreadQueries().build()
        val repo = LibraryRepository(db)
        (1..20).map { async(Dispatchers.IO) { repo.recordSourceOutcome("manga:sh", it % 2 == 0) } }.awaitAll()
        val e = repo.sourceStats().single()
        assertEquals(10, e.successes)
        assertEquals(10, e.failures)
        db.close()
    }
}
