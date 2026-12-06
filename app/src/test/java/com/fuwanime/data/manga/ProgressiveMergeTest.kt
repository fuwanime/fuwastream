package com.fuwanime.data.manga

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressiveMergeTest {
    private fun ch(id: String) = MangaChapter(id = id, number = id, title = null, language = "id", group = null, pages = 0, externalUrl = null, publishAt = 0)
    private fun src(ms: Long, vararg ids: String): suspend () -> List<MangaChapter> = { delay(ms); ids.map(::ch) }
    private fun List<MangaChapter>.ids() = map { it.id }

    @Test fun emitsInAnswerOrderAndEndsWithSourceOrderMerge() = runTest {
        val out = progressiveMerge(src(100, "a"), listOf(src(300, "b"), src(200, "c"))).toList()
        assertEquals(listOf(listOf("a"), listOf("a", "c"), listOf("a", "b", "c")), out.map { it.chapters.ids() })
        assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), out.map { it.answered to it.total })
        assertTrue(out.last().complete)
    }

    @Test fun holdsPartialListsUntilTheOpenedSourceAnswers() = runTest {
        val out = progressiveMerge(src(300, "a"), listOf(src(100, "b"), src(200, "c"))).toList()
        assertEquals(listOf(listOf("a", "b", "c")), out.map { it.chapters.ids() })
        assertEquals(3, out.single().answered)
    }

    @Test fun firstEmissionDoesNotWaitForSlowSources() = runTest {
        val first = progressiveMerge(src(50, "a"), listOf(src(20_000, "b"))).first()
        assertEquals(listOf("a"), first.chapters.ids())
        assertEquals(50, currentTime)
    }

    @Test fun failingSourceDoesNotStopTheFlow() = runTest {
        val bad: suspend () -> List<MangaChapter> = { delay(10); throw IOException("down") }
        val out = progressiveMerge(src(100, "a"), listOf(bad, src(200, "c"))).toList()
        assertEquals(2, out.size) // the failed source answered before the opened one, so it was held
        assertEquals(listOf("a", "c"), out.last().chapters.ids())
        assertNull(out.last().primaryError)
    }

    @Test fun primaryFailureIsReported() = runTest {
        val bad: suspend () -> List<MangaChapter> = { throw IOException("down") }
        val last = progressiveMerge(bad, listOf(src(10, "b"))).last()
        assertNotNull(last.primaryError)
        assertEquals(listOf("b"), last.chapters.ids())
    }

    @Test fun cancellingTheCollectorCancelsPendingSources() = runTest {
        val cancelled = CompletableDeferred<Boolean>()
        val slow: suspend () -> List<MangaChapter> = {
            try { delay(60_000); emptyList() } catch (e: kotlinx.coroutines.CancellationException) { cancelled.complete(true); throw e }
        }
        progressiveMerge(src(10, "a"), listOf(slow)).first()
        yield()
        assertTrue(cancelled.await())
        assertTrue(currentTime < 60_000)
    }
}
