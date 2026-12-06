package com.fuwanime.data.manga

import java.util.concurrent.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MangaOutcomeRecordingTest {
    private class Src(override val id: String, private val fail: Throwable? = null) : MangaSource {
        override val hosts = emptyList<String>()
        override suspend fun find(names: List<String>): Manga? = fail?.let { throw it }
        override suspend fun detail(id: String): Manga = throw UnsupportedOperationException()
        override suspend fun chapters(id: String): List<MangaChapter> = fail?.let { throw it } ?: emptyList()
        override suspend fun pages(chapterId: String): List<String> = fail?.let { throw it } ?: emptyList()
    }

    private fun repo(src: Src, log: MutableList<Pair<String, Boolean>>) =
        MangaRepository(appLanguage = { "id" }, sources = MangaSources(listOf(src)), onOutcome = { id, ok -> log += id to ok })

    @Test fun successIsRecordedOncePerCall() = runBlocking {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa"), log)
        r.chapters("aa:1"); r.pages("aa:1|2")
        assertEquals(listOf("aa" to true, "aa" to true), log)
    }

    @Test fun failureIsRecordedAndStillThrown() = runBlocking {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa", java.io.IOException("down")), log)
        assertThrows(java.io.IOException::class.java) { runBlocking { r.chapters("aa:1") } }
        assertEquals(listOf("aa" to false), log)
    }

    @Test fun cancellationIsNotRecorded() = runBlocking {
        val log = mutableListOf<Pair<String, Boolean>>()
        val r = repo(Src("aa", CancellationException()), log)
        runCatching { r.pages("aa:1|2", forceRefresh = true) }
        assertEquals(emptyList<Pair<String, Boolean>>(), log)
    }

    @Test fun unknownPrefixRecordsNothing() = runBlocking {
        val log = mutableListOf<Pair<String, Boolean>>()
        repo(Src("aa"), log).chapters("zz:1")
        assertEquals(emptyList<Pair<String, Boolean>>(), log)
    }
}
