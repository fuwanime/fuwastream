package com.fuwanime.data.manga

import com.fuwanime.data.local.MangaChapterCacheEntity
import com.fuwanime.data.local.MangaSourceLinkEntity
import java.io.IOException
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** The repo-level merge with a fake Shinigami API as the opened source and a scriptable Komiku as the other. */
class MangaRepositoryMergeTest {
    private class FakeApi(
        val chapters: (String) -> List<ShChapterDto>,
        val match: List<ShMangaDto> = emptyList(),
    ) : ShinigamiApi {
        var chapterCalls = 0
        override suspend fun list(offset: Int, limit: Int, sort: String?, query: String?, format: String?) = ShListDto(match)
        override suspend fun detail(id: String) = ShDetailDto()
        override suspend fun chapters(id: String, limit: Int, sortBy: String, sortOrder: String): ShChapterListDto {
            chapterCalls++
            return ShChapterListDto(chapters(id))
        }
        override suspend fun pages(chapterId: String) = ShPagesDto()
    }

    private fun komiku(down: Boolean) = KomikuSource(OkHttpClient.Builder().addInterceptor { chain ->
        if (down) throw IOException("429")
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body("".toResponseBody()).build()
    }.build())

    private val title = ShMangaDto(mangaId = "1", title = "Some Title").toManga()
    private fun ch(id: String) = listOf(ShChapterDto(chapterId = id, chapterNumber = 1.0))
    private fun repo(api: FakeApi, komikuDown: Boolean) =
        MangaRepository(appLanguage = { "id" }, shinigami = ShinigamiSource(api), komiku = komiku(komikuDown))

    @Test fun cachesAMergeWhenEveryLookupAnswered() = runBlocking {
        val api = FakeApi({ ch("c1") })
        val repo = repo(api, komikuDown = false)
        assertEquals(1, repo.mergedChaptersFlow(title).last().chapters.size)
        assertNotNull(repo.cachedMerged(title.id))
        repo.mergedChaptersFlow(title).last()
        assertEquals(1, api.chapterCalls)
    }

    @Test fun doesNotCacheAMergeWhenALookupThrew() = runBlocking {
        val api = FakeApi({ ch("c1") })
        val repo = repo(api, komikuDown = true)
        assertEquals(1, repo.mergedChaptersFlow(title).last().chapters.size)
        assertNull(repo.cachedMerged(title.id))
    }

    @Test fun fallsBackToAlternativesWhenTheOpenedSourceIsEmpty() = runBlocking {
        val api = FakeApi({ id -> if (id == "1") emptyList() else ch("alt") }, match = listOf(ShMangaDto(mangaId = "2", title = "Some Title")))
        val repo = repo(api, komikuDown = false)
        assertEquals(listOf("sh:alt"), repo.mergedChaptersFlow(title).last().chapters.map { it.id })
        assertNotNull(repo.cachedMerged(title.id))
    }

    @Test fun throwsThePrimaryErrorWhenNothingWasFound() {
        val api = FakeApi({ throw IOException("down") })
        val repo = repo(api, komikuDown = true)
        assertThrows(IOException::class.java) { runBlocking { repo.mergedChaptersFlow(title).last() } }
        assertNull(repo.cachedMerged(title.id))
    }

    private class MemoryStore : MangaCacheStore {
        val lists = HashMap<String, MangaChapterCacheEntity>()
        override suspend fun link(mangaId: String, source: String) = null
        override suspend fun putLink(e: MangaSourceLinkEntity) {}
        override suspend fun deleteLink(mangaId: String, source: String) {}
        override suspend fun chapters(sourceMangaId: String) = lists[sourceMangaId]
        override suspend fun putChapters(e: MangaChapterCacheEntity) { lists[e.sourceMangaId] = e }
        override suspend fun forget(mangaId: String) { lists.remove(mangaId) }
        override suspend fun prune(now: Long) {}
    }

    @Test fun aFreshStoredListSkipsTheNetworkUnlessFreshIsAsked() = runBlocking {
        val api = FakeApi({ ch("c1") })
        val repo = MangaRepository(appLanguage = { "id" }, shinigami = ShinigamiSource(api), store = MemoryStore())
        repo.chapters("sh:1")
        repo.chapters("sh:1")
        assertEquals(1, api.chapterCalls)
        repo.chapters("sh:1", fresh = true)
        assertEquals(2, api.chapterCalls)
    }

    @Test fun clearMergedHasForgottenTheStoredCopyWhenItReturns() = runBlocking {
        val store = MemoryStore()
        val repo = MangaRepository(appLanguage = { "id" }, shinigami = ShinigamiSource(FakeApi({ ch("c1") })), store = store)
        repo.chapters("sh:1")
        assertNotNull(store.lists["sh:1"])
        repo.clearMerged("sh:1")
        assertNull(store.lists["sh:1"])
    }
}
