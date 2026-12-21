package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.ProfileRepository
import com.fuwanime.data.backup.isBackedUpSetting
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.MangaChapter
import com.fuwanime.data.manga.MangaLibrary
import com.fuwanime.data.manga.MangaStatus
import com.fuwanime.data.novel.Novel
import com.fuwanime.data.novel.NovelChapter
import com.fuwanime.data.novel.NovelRepository
import com.fuwanime.data.shouldRecord
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Incognito keeps every history, progress, XP and quest write out of the database; turning it off records again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class IncognitoGateTest {
    private lateinit var db: FuwaDatabase
    private var on = true
    private val gate: suspend () -> Boolean = { on }

    private val anime = Anime("a1", "Anime")
    private val episode = Episode("e1", "1", "Ep 1")
    private val manga = Manga("m1", "Manga", null, "", emptyList(), MangaStatus.ONGOING, null, null)
    private val chapter = MangaChapter("c1", "1", null, "en", null, 10, null, 0)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), FuwaDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    @Test fun rule() {
        assertFalse(shouldRecord(true))
        assertTrue(shouldRecord(false))
    }

    @Test fun libraryWritesNothingWhileIncognito() = runBlocking {
        val repo = LibraryRepository(db, gate)
        repo.saveProgress(anime, episode, 1000, 2000)
        repo.addWatchTime(5000)
        repo.addSearch("naruto")
        assertTrue(db.watchHistoryDao().all().isEmpty())
        assertTrue(repo.watchDaily.first().isEmpty())
        assertTrue(repo.recentSearches.first().isEmpty())
    }

    @Test fun libraryRecordsWhenOff() = runBlocking {
        on = false
        val repo = LibraryRepository(db, gate)
        repo.saveProgress(anime, episode, 1000, 2000)
        repo.addWatchTime(5000)
        repo.addSearch("naruto")
        assertEquals(1, db.watchHistoryDao().all().size)
        assertEquals(1, repo.watchDaily.first().size)
        assertEquals(listOf("naruto"), repo.recentSearches.first())
    }

    @Test fun switchIsReadAtWriteTime() = runBlocking {
        val repo = LibraryRepository(db, gate)
        repo.saveProgress(anime, episode, 1, 2)
        on = false
        repo.saveProgress(anime, episode, 1, 2)
        assertEquals(1, db.watchHistoryDao().all().size)
    }

    @Test fun explicitEpisodeMarkSavesWhileIncognito() = runBlocking {
        val repo = LibraryRepository(db, gate)
        repo.markEpisode(anime, episode, watched = true)
        assertEquals(1, db.watchHistoryDao().all().size)
    }

    @Test fun mangaProgressGatedButExplicitMarkKept() = runBlocking {
        val lib = MangaLibrary(db, gate)
        lib.saveProgress(manga, chapter, "1", 2, 10)
        assertTrue(db.mangaHistoryDao().all().isEmpty())
        lib.markChapter(manga, chapter, "1", read = true)
        assertEquals(1, db.mangaHistoryDao().all().size)
    }

    @Test fun novelProgressGated() = runBlocking {
        val repo = NovelRepository(OkHttpClient(), db.novelProgressDao(), incognito = gate)
        repo.saveProgress(Novel("n", "Novel"), NovelChapter(1))
        assertTrue(db.novelProgressDao().all().isEmpty())
        on = false
        repo.saveProgress(Novel("n", "Novel"), NovelChapter(1))
        assertEquals(1, db.novelProgressDao().all().size)
    }

    @Test fun xpAndStatsGated() = runBlocking {
        val repo = ProfileRepository(db, gate)
        repo.recordWatch(60_000)
        repo.onEpisodeWatched("e1")
        repo.onChapterRead("c1")
        val ui = repo.observe().first()
        assertEquals(0L, ui.xp)
        assertEquals(0, ui.stats.episodesWatched + ui.stats.chaptersRead)
        on = false
        repo.recordWatch(10_000)
        repo.onEpisodeWatched("e1")
        val after = repo.observe().first()
        assertEquals(1L, after.xp)
        assertEquals(1, after.stats.episodesWatched)
    }

    @Test fun incognitoKeyIsNotBackedUp() {
        assertFalse(isBackedUpSetting("incognito"))
        assertFalse(isBackedUpSetting("app_lock_enabled"))
        assertTrue(isBackedUpSetting("hide_mature"))
    }
}
