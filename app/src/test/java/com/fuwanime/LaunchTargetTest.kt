package com.fuwanime

import android.content.Intent
import com.fuwanime.ui.navigation.LaunchTarget
import com.fuwanime.ui.navigation.isFreshLaunch
import com.fuwanime.ui.navigation.isPicksHostUrl
import com.fuwanime.ui.navigation.parseLaunchTarget
import com.fuwanime.ui.navigation.parsePicksLink
import com.fuwanime.ui.navigation.pickBrowserPackage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.fuwanime.ui.navigation.resumeRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaunchTargetTest {
    @Test fun resumeWins() = assertEquals(LaunchTarget.Resume("e1"), parseLaunchTarget("a1", "schedule", "e1"))
    @Test fun animeWhenNoResume() = assertEquals(LaunchTarget.Anime("a1"), parseLaunchTarget("a1", "schedule", null))
    @Test fun mangaWhenNoAnime() = assertEquals(LaunchTarget.Manga("m1"), parseLaunchTarget(null, null, null, "m1"))
    @Test fun episodeDeepLink() =
        assertEquals(LaunchTarget.Episode("a1", "e1", "3"), parseLaunchTarget("a1", null, null, null, "e1", "3"))
    @Test fun episodeDeepLinkWithoutNumber() =
        assertEquals(LaunchTarget.Episode("a1", "e1", ""), parseLaunchTarget("a1", null, null, null, "e1", null))
    @Test fun mangaChapterDeepLink() =
        assertEquals(LaunchTarget.MangaChapter("m1", "c1"), parseLaunchTarget(null, null, null, "m1", null, null, "c1"))
    @Test fun resumeStillBeatsEpisodeDeepLink() =
        assertEquals(LaunchTarget.Resume("old"), parseLaunchTarget("a1", null, "old", null, "e1", "3"))
    @Test fun chapterWithoutMangaFallsBackToTab() =
        assertEquals(LaunchTarget.Schedule, parseLaunchTarget(null, "schedule", null, null, null, null, "c1"))
    @Test fun tabSearch() = assertEquals(LaunchTarget.Search, parseLaunchTarget(null, "explore_search", null))
    @Test fun tabSchedule() = assertEquals(LaunchTarget.Schedule, parseLaunchTarget(null, "schedule", null))
    @Test fun unknownTabNull() = assertNull(parseLaunchTarget(null, "settings", null))
    @Test fun blanksNull() = assertNull(parseLaunchTarget(" ", "", " "))
    @Test fun resumeWithoutHistoryFallsBackHome() = assertNull(resumeRoute(null))

    @Test fun freshLaunch_appliesTarget() = assertTrue(isFreshLaunch(restored = false, flags = 0))
    @Test fun restoredState_skipsTarget() = assertFalse(isFreshLaunch(restored = true, flags = 0))
    @Test fun fromRecents_skipsTarget() = assertFalse(isFreshLaunch(restored = false, flags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))

    @Test fun picksLinkParsesSlug() {
        assertEquals("best-fantasy-ab12", parsePicksLink("https://stream.fuwanime.cyou/picks/best-fantasy-ab12"))
        assertEquals("best-fantasy-ab12", parsePicksLink("https://stream.fuwanime.cyou/picks/best-fantasy-ab12/"))
        assertEquals("best-fantasy-ab12", parsePicksLink("https://stream.fuwanime.cyou/picks/best-fantasy-ab12?utm=x"))
        assertEquals("best-fantasy-ab12", parsePicksLink("https://stream.fuwanime.cyou/picks/best-fantasy-ab12/#top"))
        assertEquals("s-list-1234", parsePicksLink("  https://STREAM.fuwanime.cyou/picks/s-list-1234  "))
    }

    @Test fun browserFallbackNeverPicksTheAppItself() {
        assertEquals(
            "com.heytap.browser",
            pickBrowserPackage("com.fuwanime.app.debug", listOf("com.fuwanime.app.debug", "com.heytap.browser")),
        )
        assertEquals(
            "com.android.chrome",
            pickBrowserPackage("com.fuwanime.app", listOf("com.android.chrome", "com.heytap.browser")),
        )
        assertNull(pickBrowserPackage("com.fuwanime.app.debug", listOf("com.fuwanime.app.debug")))
    }

    @Test fun picksLinkRejectsMalformedOrForeignUrls() {
        assertNull(parsePicksLink(null))
        assertNull(parsePicksLink(""))
        assertNull(parsePicksLink("http://stream.fuwanime.cyou/picks/best-fantasy-ab12"))
        assertNull(parsePicksLink("https://evil.example/picks/best-fantasy-ab12"))
        assertNull(parsePicksLink("https://stream.fuwanime.cyou/picks/"))
        assertNull(parsePicksLink("https://stream.fuwanime.cyou/picks/Best-Fantasy-ab12"))
        assertNull(parsePicksLink("https://stream.fuwanime.cyou/picks/a/b"))
        assertNull(parsePicksLink("https://stream.fuwanime.cyou/picks/-abc-1234"))
        assertNull(parsePicksLink("https://stream.fuwanime.cyou/picks/" + "a".repeat(81)))
        assertTrue(isPicksHostUrl("https://stream.fuwanime.cyou/picks/"))
        assertFalse(isPicksHostUrl("https://stream.fuwanime.cyou/anime/x"))
        assertFalse(isPicksHostUrl(null))
    }
}
