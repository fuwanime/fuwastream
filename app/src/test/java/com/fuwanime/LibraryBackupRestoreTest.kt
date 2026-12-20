package com.fuwanime

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.backup.BackupCodec
import com.fuwanime.data.backup.BackupFile
import com.fuwanime.data.backup.QrFrames
import com.fuwanime.data.local.BorderEntity
import com.fuwanime.data.local.CountedEntity
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.NovelProgressEntity
import com.fuwanime.data.local.QuestEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LibraryBackupRestoreTest {
    private lateinit var source: FuwaDatabase
    private lateinit var target: FuwaDatabase

    private fun newDb() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), FuwaDatabase::class.java).allowMainThreadQueries().build()

    @Before fun setUp() { source = newDb(); target = newDb() }
    @After fun tearDown() { source.close(); target.close() }

    private fun fileOf(snap: LibraryRepository.Snapshot) = BackupFile(
        createdAt = 1, favorites = snap.favorites, history = snap.history, watchDaily = snap.watchDaily, searches = snap.searches, settings = emptyList(),
        novelProgress = snap.novelProgress, profile = snap.profile, quests = snap.quests, countedItems = snap.countedItems, borders = snap.borders,
    )

    @Test fun snapshotThenRestoreReproducesProgressAndIsIdempotent() = runBlocking {
        source.novelProgressDao().upsert(NovelProgressEntity("n1", "Novel", chapterNumber = 4, updatedAt = 9))
        val p = source.profileDao()
        val guest = com.fuwanime.data.local.PROFILE_OWNER_GUEST
        p.ensureProfile(guest); p.setName(guest, "Pino"); p.addXp(guest, 300); p.setEquippedBorder(guest, "gold")
        p.ensureQuest(guest, "q1"); p.bumpQuest(guest, "q1", 3, 10)
        p.markCounted(CountedEntity("ep-1")); p.grantBorder(BorderEntity("gold"))

        // Through the JSON codec, as a real backup file travels.
        val file = (BackupCodec.decode(BackupCodec.encode(fileOf(LibraryRepository(source).snapshot()))) as com.fuwanime.data.backup.BackupResult.Ok).file
        val repo = LibraryRepository(target)
        repo.restore(file)
        repo.restore(file)

        val snap = repo.snapshot()
        assertEquals(listOf(NovelProgressEntity("n1", "Novel", chapterNumber = 4, updatedAt = 9)), snap.novelProgress)
        assertEquals(Triple("Pino", 300L, "gold"), snap.profile!!.let { Triple(it.name, it.xp, it.equippedBorder) })
        assertEquals(listOf(QuestEntity("q1", 3, 0)), snap.quests)
        assertEquals(listOf(CountedEntity("ep-1")), snap.countedItems)
        assertEquals(listOf(BorderEntity("gold")), snap.borders)
    }

    @Test fun accountScopeRestoreNeverTouchesTheGuestProfile() = runBlocking {
        val p = source.profileDao()
        val guest = com.fuwanime.data.local.PROFILE_OWNER_GUEST
        p.ensureProfile(guest); p.setName(guest, "Tamu"); p.addXp(guest, 300)
        val account = com.fuwanime.data.local.profileOwnerFor("u1")
        val repo = LibraryRepository(source)
        val file = fileOf(repo.snapshot()).copy(
            profile = com.fuwanime.data.local.ProfileEntity("Akun", 50, null),
            quests = listOf(QuestEntity("q1", 2, 0)),
        )

        repo.restore(file, account)

        // The account's rows were created from the file; the guest's own rows stayed exactly as they were.
        assertEquals(Triple("Tamu", 300L, null), repo.snapshot().profile!!.let { Triple(it.name, it.xp, it.equippedBorder) })
        assertTrue(repo.snapshot().quests.isEmpty())
        assertEquals(Triple("Akun", 50L, null), repo.snapshot(account).profile!!.let { Triple(it.name, it.xp, it.equippedBorder) })
        assertEquals(listOf(QuestEntity("q1", 2, 0, account)), repo.snapshot(account).quests)
    }

    @Test fun everyTableIsCoveredOrExcludedWithAReason() {
        val cursor = target.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'")
        val tables = generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }.toList().also { cursor.close() }
            .filterNot { it.startsWith("sqlite_") || it == "room_master_table" || it == "android_metadata" }
        val undecided = tables.filter { it !in BackupCodec.COVERED_TABLES && it !in BackupCodec.NOT_BACKED_UP }
        assertTrue("Tables with no backup decision: $undecided", undecided.isEmpty())
        assertTrue(BackupCodec.NOT_BACKED_UP.getValue("manga_source_link").contains("derived cache, not exported"))
        assertTrue(BackupCodec.NOT_BACKED_UP.getValue("manga_chapter_cache").contains("derived cache, not exported"))
        assertTrue((BackupCodec.COVERED_TABLES + BackupCodec.NOT_BACKED_UP.keys).all { it in tables })
    }

    @Test fun fiveThousandCountedKeysStayWithinFrameBudget() {
        val keys = List(5000) { CountedEntity("episode-${100000 + it}-${it * 7919 % 100003}") }
        val frames = QrFrames.encode(BackupCodec.encode(BackupFile(createdAt = 1, favorites = emptyList(), history = emptyList(), watchDaily = emptyList(), searches = emptyList(), settings = emptyList(), countedItems = keys)))
        assertTrue("frames = ${frames.size}", frames.size <= 400)
    }
}
