package com.fuwanime

import androidx.work.NetworkType
import com.fuwanime.data.manga.MangaChapter
import com.fuwanime.data.notify.autoDownloadNetwork
import com.fuwanime.data.notify.chapterNumber
import com.fuwanime.data.notify.newestAbove
import com.fuwanime.data.notify.nextBaseline
import com.fuwanime.data.notify.newChaptersSince
import com.fuwanime.data.notify.rotateCandidates
import com.fuwanime.data.notify.shouldCheckFavourite
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MangaUpdateRulesTest {
    private fun ch(id: String, number: String?) = MangaChapter(id, number, null, "en", null, 10, null, 0)

    @Test fun nullBaselineOnlySeeds() {
        assertEquals(emptyList<MangaChapter>(), newChaptersSince(listOf(ch("a:1", "5")), null))
    }

    @Test fun onlyNewerNumbersAscendingDedupedBySourceRank() {
        val list = listOf(ch("zzz:9", "7"), ch("km:9", "7"), ch("zzz:8", "6"), ch("zzz:7", "5"), ch("zzz:x", null))
        val fresh = newChaptersSince(list, 5.0)
        assertEquals(listOf("6", "7"), fresh.map { it.number })
        assertEquals("km:9", fresh.last().id)
    }

    @Test fun chapterNumberParsesPlainAndPrefixed() {
        assertEquals(12.5, chapterNumber(ch("a", "12.5"))!!, 0.0)
        assertEquals(3.0, chapterNumber(ch("a", "Chapter 3"))!!, 0.0)
        assertNull(chapterNumber(ch("a", null)))
    }

    @Test fun newestAboveKeepsNewestLimitAscending() {
        assertEquals(listOf(4.0, 5.0), newestAbove(listOf(1.0, 2.0, 3.0, 4.0, 5.0), 2.0, 2) { it })
        assertEquals(emptyList<Double>(), newestAbove(listOf(1.0, 2.0), null, 3) { it })
        assertEquals(listOf(3.0), newestAbove(listOf(1.0, 3.0), 2.0, 0) { it })
    }

    @Test fun autoDownloadsAreAlwaysUnmetered() {
        assertEquals(NetworkType.UNMETERED, autoDownloadNetwork(true, false))
        assertEquals(NetworkType.UNMETERED, autoDownloadNetwork(true, true))
        assertEquals(NetworkType.UNMETERED, autoDownloadNetwork(false, true))
        assertEquals(NetworkType.CONNECTED, autoDownloadNetwork(false, false))
    }

    @Test fun rotateOldestCheckedFirstAndCapped() {
        val ids = listOf("a", "b", "c", "d")
        val checked = mapOf("a" to 50L, "c" to 10L, "d" to 30L)
        assertEquals(listOf("b", "c", "d"), rotateCandidates(ids, checked, 3))
    }

    @Test fun baselineNeverMovesBackwards() {
        assertEquals(10.0, nextBaseline(10.0, 8.0), 0.0)
        assertEquals(12.0, nextBaseline(10.0, 12.0), 0.0)
        assertEquals(8.0, nextBaseline(null, 8.0), 0.0)
    }

    @Test fun favouriteIsOnlyCheckedWhenSomethingUsesIt() {
        assertFalse(shouldCheckFavourite(notifyEnabled = false, autoDownload = false))
        assertTrue(shouldCheckFavourite(notifyEnabled = true, autoDownload = false))
        assertTrue(shouldCheckFavourite(notifyEnabled = false, autoDownload = true))
    }
}
