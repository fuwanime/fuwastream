package com.fuwanime

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.ProfileRepository
import com.fuwanime.data.ProfileRules
import com.fuwanime.data.ProfileUi
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.PROFILE_OWNER_GUEST
import com.fuwanime.data.local.profileOwnerFor
import com.fuwanime.util.epochDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Watch-only XP, the slower level curve, level borders and the profile statistics. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProfileLogicTest {
    private lateinit var db: FuwaDatabase
    private lateinit var repo: ProfileRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), FuwaDatabase::class.java).build()
        repo = ProfileRepository(db)
    }

    @After fun tearDown() = db.close()

    private suspend fun ui(): ProfileUi = repo.observe().first()

    @Test fun finishThresholdsAreInclusive() {
        assertFalse(ProfileRules.episodeWatched(919, 1000))
        assertTrue(ProfileRules.episodeWatched(920, 1000))
        assertFalse(ProfileRules.episodeWatched(1000, 0))
        assertFalse(ProfileRules.chapterRead(7, 10)) // page 8 of 10 = 80%
        assertTrue(ProfileRules.chapterRead(8, 10)) // page 9 of 10 = 90%
        assertFalse(ProfileRules.chapterRead(0, 0))
    }

    @Test fun levelsNeedMuchMoreXpThanBefore() {
        assertEquals(1, ProfileRules.levelFor(1_499))
        assertEquals(2, ProfileRules.levelFor(1_500))
        assertEquals(3, ProfileRules.levelFor(4_500))
        assertEquals(4, ProfileRules.levelFor(10_000))
        assertEquals(7, ProfileRules.levelFor(48_000))
        assertEquals(10, ProfileRules.levelFor(Long.MAX_VALUE))
        // The old curve gave level 2 at 1201 XP; under the slow curve that is still level 1.
        assertEquals(1, ProfileRules.levelFor(1_201))
    }

    @Test fun levelBordersFollowTheLevel() {
        assertEquals(ProfileRules.BORDER_SAKURA, ProfileRules.borderAtLevel(2))
        assertEquals(ProfileRules.BORDER_OCEAN, ProfileRules.borderAtLevel(4))
        assertEquals(ProfileRules.BORDER_GOLD, ProfileRules.borderAtLevel(7))
        assertNull(ProfileRules.borderAtLevel(3))
        assertEquals(setOf(ProfileRules.BORDER_SAKURA), ProfileRules.bordersUpTo(3))
        assertEquals(
            setOf(ProfileRules.BORDER_SAKURA, ProfileRules.BORDER_OCEAN, ProfileRules.BORDER_GOLD),
            ProfileRules.bordersUpTo(10),
        )
        assertTrue(ProfileRules.bordersUpTo(1).isEmpty())
    }

    @Test fun tenSecondsOfWatchingIsOneXp() = runBlocking {
        repo.recordWatch(10_000)
        assertEquals(1L, ui().xp)
        repo.recordWatch(9_999)
        assertEquals(1L, ui().xp)
        repo.recordWatch(1)
        assertEquals(2L, ui().xp)
    }

    // The player ticks every 5 s: leftover milliseconds carry over instead of being thrown away.
    @Test fun halfStepsAccumulate() = runBlocking {
        repo.recordWatch(5_000)
        assertEquals(0L, ui().xp)
        repo.recordWatch(5_000)
        assertEquals(1L, ui().xp)
        repeat(3) { repo.recordWatch(5_000) } // 15 s more: 1 XP, 5 s left over
        assertEquals(2L, ui().xp)
        repo.recordWatch(5_000)
        assertEquals(3L, ui().xp)
    }

    @Test fun concurrentTicksAddUpExactly() = runBlocking {
        (1..8).map { async(Dispatchers.Default) { repo.recordWatch(5_000) } }.awaitAll() // 40 s -> 4 XP
        assertEquals(4L, ui().xp)
    }

    @Test fun levelUpIsAnnouncedOnce() = runBlocking {
        val ups = mutableListOf<Int>()
        val job = async(Dispatchers.Unconfined) { repo.levelUps.collect { ups += it } }
        repo.recordWatch(1_500 * 10_000L)
        job.cancel()
        assertEquals(listOf(2), ups)
    }

    @Test fun levelTwoUnlocksTheSakuraBorder() = runBlocking {
        assertFalse(repo.setEquippedBorder(ProfileRules.BORDER_SAKURA))
        repo.recordWatch(1_500 * 10_000L)
        assertTrue(ProfileRules.BORDER_SAKURA in ui().unlockedBorders)
        assertFalse(ProfileRules.BORDER_OCEAN in ui().unlockedBorders)
        assertTrue(repo.setEquippedBorder(ProfileRules.BORDER_SAKURA))
        assertEquals(ProfileRules.BORDER_SAKURA, ui().equippedBorder)
        assertFalse(repo.setEquippedBorder(ProfileRules.BORDER_GOLD)) // level 7, far away
    }

    // saveProgress runs every 5 s and every page turn past 90% fires again; each episode/chapter counts once.
    @Test fun episodesAndChaptersCountOnceForStats() = runBlocking {
        repeat(20) { repo.onEpisodeWatched("e1") }
        assertEquals(1, ui().stats.episodesWatched)
        repo.onEpisodeWatched("e2")
        assertEquals(2, ui().stats.episodesWatched)
        repeat(5) { repo.onChapterRead("c1") }
        assertEquals(1, ui().stats.chaptersRead)
        assertEquals(2, ui().stats.episodesWatched)
    }

    @Test fun statsComeFromWatchDaysAndCounts() = runBlocking {
        val today = epochDay(System.currentTimeMillis())
        val daily = db.watchDailyDao()
        daily.addWatchTime(today, 15 * 60_000L)
        daily.addWatchTime(today - 1, 20 * 60_000L)
        daily.addWatchTime(today - 2, 5 * 60_000L) // under the 10-minute streak minimum
        repo.onEpisodeWatched("e1")
        repo.onChapterRead("c1")
        val s = ui().stats
        assertEquals(40 * 60_000L, s.watchedMs)
        assertEquals(15 * 60_000L, s.todayWatchedMs)
        assertEquals(2, s.streak)
        assertEquals(1, s.episodesWatched)
        assertEquals(1, s.chaptersRead)
        assertEquals(7, s.weekMs.size)
        assertEquals(15 * 60_000L, s.weekMs[6])
        assertEquals(20 * 60_000L, s.weekMs[5])
        assertEquals(5 * 60_000L, s.weekMs[4])
        assertEquals(today, s.today)
    }

    @Test fun streakRules() {
        val t = 20_000
        val tenMin = ProfileRules.STREAK_DAY_MIN_MS
        assertEquals(3, ProfileRules.watchStreak(mapOf(t to tenMin, t - 1 to tenMin, t - 2 to tenMin), t))
        // Nothing watched today yet: yesterday's streak is still alive.
        assertEquals(2, ProfileRules.watchStreak(mapOf(t - 1 to tenMin, t - 2 to tenMin), t))
        // A gap breaks the streak.
        assertEquals(1, ProfileRules.watchStreak(mapOf(t to tenMin, t - 2 to tenMin), t))
        // Under the daily minimum does not count, and missing yesterday ends the run even if t-2 was active.
        assertEquals(0, ProfileRules.watchStreak(mapOf(t to tenMin - 1), t))
        assertEquals(0, ProfileRules.watchStreak(mapOf(t - 1 to tenMin - 1, t - 2 to tenMin), t))
        assertEquals(0, ProfileRules.watchStreak(emptyMap(), t))
        assertEquals(5L, ProfileRules.totalWatchMs(mapOf(1 to 5L, 2 to -3L)))
    }

    @Test fun deleteAllDataWipesProfileData() = runBlocking {
        val today = epochDay(System.currentTimeMillis())
        db.watchDailyDao().addWatchTime(today, 60 * 60_000L)
        repo.setName("Ciel")
        repo.recordWatch(1_500 * 10_000L)
        repo.onEpisodeWatched("e1")
        repo.onChapterRead("c1")
        repo.setEquippedBorder(ProfileRules.BORDER_SAKURA)
        LibraryRepository(db).clearAll()
        val after = ui()
        assertEquals("", after.name)
        assertEquals(0L, after.xp)
        assertTrue(after.unlockedBorders.isEmpty())
        assertNull(after.equippedBorder)
        assertEquals(0L, after.stats.watchedMs)
        assertEquals(0, after.stats.episodesWatched)
        assertEquals(0, after.stats.chaptersRead)
        // The once-only counters are gone as well, so the same episode counts again after a wipe.
        repo.onEpisodeWatched("e1")
        assertEquals(1, ui().stats.episodesWatched)
    }

    @Test fun levelingFollowsWhoIsSignedIn() = runBlocking {
        val owner = MutableStateFlow(PROFILE_OWNER_GUEST)
        val scoped = ProfileRepository(db, owner = { owner.value }, ownerFlow = owner)

        // Guest plays: XP, name and counted episodes land in the guest rows.
        scoped.recordWatch(10_000)
        scoped.setName("Tamu")
        scoped.onEpisodeWatched("e1")
        assertEquals(Triple("Tamu", 1L, 1), scoped.observe().first().let { p ->
            Triple(p.name, p.xp, p.stats.episodesWatched)
        })

        // Log in: the account's own rows are shown, empty and never merged with the guest's progress.
        owner.value = profileOwnerFor("u1")
        val account = scoped.observe().first()
        assertEquals("", account.name)
        assertEquals(0L, account.xp)
        assertEquals(0, account.stats.episodesWatched)

        scoped.recordWatch(20_000)
        scoped.setName("Akun")
        scoped.onEpisodeWatched("e2")
        assertEquals(Triple("Akun", 2L, 1), scoped.observe().first().let { p ->
            Triple(p.name, p.xp, p.stats.episodesWatched)
        })

        // Another account on the same phone is its own profile too.
        owner.value = profileOwnerFor("u2")
        assertEquals(0L, scoped.observe().first().xp)

        // Log out: the guest profile is exactly as it was before the login.
        owner.value = PROFILE_OWNER_GUEST
        val guest = scoped.observe().first()
        assertEquals(Triple("Tamu", 1L, 1), guest.let { p ->
            Triple(p.name, p.xp, p.stats.episodesWatched)
        })
    }

    @Test fun supporterBorderUnlocksForTheCurrentOwnerOnly() = runBlocking {
        val owner = MutableStateFlow(PROFILE_OWNER_GUEST)
        val scoped = ProfileRepository(db, owner = { owner.value }, ownerFlow = owner)
        assertFalse(scoped.setEquippedBorder(ProfileRules.BORDER_SUPPORTER))

        owner.value = profileOwnerFor("u1")
        scoped.unlockSupporterBorder()
        assertTrue(ProfileRules.BORDER_SUPPORTER in scoped.observe().first().unlockedBorders)
        assertTrue(scoped.setEquippedBorder(ProfileRules.BORDER_SUPPORTER))
        assertEquals(ProfileRules.BORDER_SUPPORTER, scoped.observe().first().equippedBorder)

        owner.value = PROFILE_OWNER_GUEST
        assertTrue(scoped.observe().first().unlockedBorders.isEmpty())
        assertFalse(scoped.setEquippedBorder(ProfileRules.BORDER_SUPPORTER))
    }

    @Test fun levelBordersAreEarnedPerAccount() = runBlocking {
        val owner = MutableStateFlow(profileOwnerFor("u1"))
        val scoped = ProfileRepository(db, owner = { owner.value }, ownerFlow = owner)
        scoped.recordWatch(1_500 * 10_000L)
        assertTrue(ProfileRules.BORDER_SAKURA in scoped.observe().first().unlockedBorders)

        owner.value = PROFILE_OWNER_GUEST
        assertTrue(scoped.observe().first().unlockedBorders.isEmpty())
        assertFalse(scoped.setEquippedBorder(ProfileRules.BORDER_SAKURA))

        owner.value = profileOwnerFor("u1")
        assertTrue(scoped.setEquippedBorder(ProfileRules.BORDER_SAKURA))
        assertEquals(ProfileRules.BORDER_SAKURA, scoped.observe().first().equippedBorder)
    }
}
