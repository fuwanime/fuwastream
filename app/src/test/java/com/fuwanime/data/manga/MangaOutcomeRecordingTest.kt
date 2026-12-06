package com.fuwanime.data.manga

import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MangaOutcomeRecordingTest {
    private class Src(
        override val id: String,
        private val fail: Throwable? = null,
        private val found: Manga? = null,
        private val chapterList: List<MangaChapter> = listOf(MangaChapter("aa:1", "1", null, "id", null, 0, null, 0L)),
        private val pageList: List<String> = listOf("p"),
        private val hang: Boolean = false,
    ) : MangaSource {
        override val hosts = emptyList<String>()
        override suspend fun find(names: List<String>): Manga? = fail?.let { throw it } ?: found
        override suspend fun detail(id: String): Manga = throw UnsupportedOperationException()
        override suspend fun chapters(id: String): List<MangaChapter> = if (hang) awaitCancellation() else fail?.let { throw it } ?: chapterList
        override suspend fun pages(chapterId: String): List<String> = fail?.let { throw it } ?: pageList
    }

    private fun TestScope.repo(src: Src, log: MutableList<Pair<String, Boolean>>, online: Boolean = true) =
        MangaRepository(
            appLanguage = { "id" }, sources = MangaSources(listOf(src)),
            scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)),
            isOnline = { online },
            onOutcome = { id, ok -> log += id to ok },
        )

    @Test fun successIsRecordedOncePerCall() = runTest {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa"), log)
        r.chapters("aa:1"); r.pages("aa:1|2")
        assertEquals(listOf("aa" to true, "aa" to true), log)
    }

    @Test fun failureIsRecordedAndStillThrown() = runTest {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa", java.io.IOException("down")), log)
        assertThrows(java.io.IOException::class.java) { kotlinx.coroutines.runBlocking { r.chapters("aa:1") } }
        assertEquals(listOf("aa" to false), log)
    }

    @Test fun cancellationIsNotRecorded() = runTest {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa", CancellationException()), log)
        runCatching { r.pages("aa:1|2", forceRefresh = true) }
        assertEquals(emptyList<Pair<String, Boolean>>(), log)
    }

    @Test fun unknownPrefixRecordsNothing() = runTest {
        val log = mutableListOf<Pair<String, Boolean>>()
        repo(Src("aa"), log).chapters("zz:1")
        assertEquals(emptyList<Pair<String, Boolean>>(), log)
    }

    @Test fun unknownHostIsNotASourceFailure() = runTest {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa", java.net.UnknownHostException("x")), log)
        assertThrows(java.net.UnknownHostException::class.java) { kotlinx.coroutines.runBlocking { r.chapters("aa:1") } }
        assertEquals(emptyList<Pair<String, Boolean>>(), log)
    }

    @Test fun nothingIsRecordedWhileOffline() = runTest {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa", java.io.IOException("timeout")), log, online = false)
        runCatching { r.pages("aa:1|2", forceRefresh = true) }
        assertEquals(emptyList<Pair<String, Boolean>>(), log)
    }

    @Test fun timeoutCountsAsFailure() = runTest {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa", hang = true), log)
        assertThrows(java.io.IOException::class.java) { kotlinx.coroutines.runBlocking { r.chapters("aa:1") } }
        assertEquals(listOf("aa" to false), log)
    }

    @Test fun emptyChapterAndPageListsCountAsFailure() = runTest {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa", chapterList = emptyList(), pageList = emptyList()), log)
        r.chapters("aa:1"); r.pages("aa:1|2")
        assertEquals(listOf("aa" to false, "aa" to false), log)
    }

    @Test fun emptySearchResultStaysNeutral() {
        assertEquals(null, sourceOutcome(Result.success(null), online = true))
        assertEquals(true, sourceOutcome(Result.success("hit"), online = true))
    }
}
