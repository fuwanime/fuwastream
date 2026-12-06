package com.fuwanime.data.manga

import com.fuwanime.data.local.MangaSourceLinkEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaCacheStoreTest {
    private val hour = 60 * 60 * 1000L
    private val day = 24 * hour
    private fun link(foundId: String?, at: Long) = MangaSourceLinkEntity("sh:a", "km:", foundId, at)

    @Test fun noLinkMeansSearch() = assertEquals(LinkDecision.Search, linkDecision(null, 1000))

    @Test fun foundLinkIsUsedUpTo90DaysThenSearchedAgain() {
        assertEquals(LinkDecision.Use("km:x"), linkDecision(link("km:x", 0), 89 * day))
        assertEquals(LinkDecision.Use("km:x"), linkDecision(link("km:x", 0), 90 * day))
        assertEquals(LinkDecision.Search, linkDecision(link("km:x", 0), 90 * day + 1))
    }

    @Test fun missIsSkippedFor24HoursOnly() {
        assertEquals(LinkDecision.SkipMiss, linkDecision(link(null, 0), 24 * hour))
        assertEquals(LinkDecision.Search, linkDecision(link(null, 0), 24 * hour + 1))
    }

    @Test fun clockGoingBackwardsNeverTrustsTheCache() {
        assertEquals(LinkDecision.Search, linkDecision(link("km:x", 10), 5))
        assertFalse(chaptersFresh(10, 5))
        assertFalse(chaptersUsable(10, 5))
    }

    @Test fun chapterListFreshFor10MinutesUsableFor7Days() {
        assertTrue(chaptersFresh(0, 10 * 60 * 1000L))
        assertFalse(chaptersFresh(0, 10 * 60 * 1000L + 1))
        assertTrue(chaptersUsable(0, 7 * day))
        assertFalse(chaptersUsable(0, 7 * day + 1))
    }

    @Test fun chaptersSurviveJsonRoundTripIncludingOptionalFields() {
        val list = listOf(
            MangaChapter("c1", "1", "Start", "id", "grp", 12, null, 5L, readableAt = 9L),
            MangaChapter("c2", null, null, "en", null, 0, "https://x/y", 6L),
        )
        assertEquals(list, decodeChapters(encodeChapters(list)!!))
    }

    @Test fun oversizedListIsNotEncodedAndBrokenJsonIsIgnored() {
        val big = List(20_000) { MangaChapter("c$it", "$it", "T".repeat(50), "id", "g", 1, null, 0) }
        assertNull(encodeChapters(big))
        assertNull(decodeChapters("not json"))
    }

    @Test fun onlyAGoneAnswerCountsAsADeadLink() {
        assertTrue(java.io.IOException("Komiku HTTP 404").isGone())
        assertTrue(java.io.IOException("Webtoon HTTP 410").isGone())
        assertFalse(java.io.IOException("Komiku HTTP 429").isGone())
        assertFalse(java.net.SocketTimeoutException("timeout").isGone())
    }
}
