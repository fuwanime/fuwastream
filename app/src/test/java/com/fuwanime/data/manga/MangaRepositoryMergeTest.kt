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
import org.junit.Assert.assertTrue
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

    @Test fun aDisabledSourceIsNeverContactedForDetailChaptersOrPages() {
        val api = FakeApi({ ch("c1") })
        val sh = ShinigamiSource(api)
        val repo = MangaRepository(appLanguage = { "id" }, sources = MangaSources(listOf(sh), enabled = { false }))
        assertThrows(com.fuwanime.util.UiTextException::class.java) { runBlocking { repo.detail("sh:1") } }
        assertThrows(com.fuwanime.util.UiTextException::class.java) { runBlocking { repo.chapters("sh:1", fresh = true) } }
        assertThrows(com.fuwanime.util.UiTextException::class.java) { runBlocking { repo.pages("sh:c1") } }
        assertEquals(0, api.chapterCalls)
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

    private fun res(name: String) = javaClass.classLoader!!.getResource("mangapark/$name")!!.readText()

    /** MangaPark served from the trimmed captures: "One Missed Call" with chapters 1 and 2. */
    private fun mangaPark() = MangaParkSource(OkHttpClient.Builder().addInterceptor { chain ->
        val path = chain.request().url.encodedPath
        val body = when {
            path == "/search" -> res("search.html")
            path.endsWith("/chapters") -> res("chapters.html")
            else -> ""
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody()).build()
    }.build())

    private val onePage = ShMangaDto(mangaId = "1", title = "One Missed Call").toManga()

    @Test fun anAlternativeAnswersWhenThePrimaryThrows() = runBlocking {
        val api = FakeApi(
            { id -> if (id == "1") throw IOException("down") else ch("alt") },
            match = listOf(ShMangaDto(mangaId = "2", title = "Some Title")),
        )
        val repo = repo(api, komikuDown = false)
        assertEquals(listOf("sh:alt"), repo.mergedChaptersFlow(title).last().chapters.map { it.id })
    }

    @Test fun aSlowNonPrimarySourceLeavesAPartialListThatIsNotCached() = runBlocking {
        // Komiku answers after the 8 s lookup timeout; MangaPark answers at once.
        val slow = KomikuSource(OkHttpClient.Builder().addInterceptor { chain ->
            Thread.sleep(8_500)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("".toResponseBody()).build()
        }.build())
        val repo = MangaRepository(appLanguage = { "id" }, shinigami = ShinigamiSource(FakeApi({ ch("c1") })), komiku = slow, mangaPark = mangaPark())
        val ids = repo.mergedChaptersFlow(onePage).last().chapters.map { it.id }
        assertEquals(
            listOf("sh:c1", "mp:one-missed-call|/read/one-missed-call/en/chapter-1", "mp:one-missed-call|/read/one-missed-call/en/chapter-2"),
            ids,
        )
        assertNull(repo.cachedMerged(onePage.id))
    }

    @Test fun whenEveryOtherSourceIsEmptyTheResultIsThePrimaryOnly() = runBlocking {
        // "Some Title" is not on the MangaPark capture and Komiku answers an empty page.
        val repo = MangaRepository(
            appLanguage = { "id" }, shinigami = ShinigamiSource(FakeApi({ ch("c1") })),
            komiku = komiku(down = false), mangaPark = mangaPark(),
        )
        assertEquals(listOf("sh:c1"), repo.mergedChaptersFlow(title).last().chapters.map { it.id })
        assertNotNull(repo.cachedMerged(title.id))
    }

    // --- registry routing and merge with fake sources ---

    private class FakeSource(
        override val id: String,
        private val chapterIds: List<String> = emptyList(),
        private val hit: Manga? = null,
        private val accepted: Boolean = true,
    ) : MangaSource {
        override val hosts = emptyList<String>()
        val asked = mutableListOf<String>()
        override suspend fun find(names: List<String>): Manga? { asked += "find"; return hit }
        override suspend fun detail(id: String) = Manga(id, "T $id", null, "", emptyList(), MangaStatus.ONGOING, null, null)
        override suspend fun chapters(id: String): List<MangaChapter> {
            asked += "chapters:$id"
            return chapterIds.map { MangaChapter("$id|$it", it, null, "en", null, 5, null, 0L) }
        }
        override suspend fun pages(chapterId: String) = listOf("p:$chapterId")
        override fun accepts(manga: Manga) = accepted
    }

    private fun fakeRepo(vararg sources: FakeSource) = MangaRepository(appLanguage = { "id" }, sources = MangaSources(sources.toList()))
    private fun mangaOf(id: String) = Manga(id, "Some Title", null, "", emptyList(), MangaStatus.ONGOING, null, null)

    @Test fun twoFakeSourcesAreMerged() = runBlocking {
        val a = FakeSource("aa", listOf("1"))
        val b = FakeSource("bb", listOf("2"), hit = mangaOf("bb:x"))
        val merged = fakeRepo(a, b).mergedChaptersFlow(mangaOf("aa:x")).last().chapters
        assertEquals(setOf("aa:x|1", "bb:x|2"), merged.map { it.id }.toSet())
    }

    @Test fun aSourceThatDoesNotAcceptTheMangaIsNotAsked() = runBlocking {
        val a = FakeSource("aa", listOf("1"))
        val b = FakeSource("bb", listOf("2"), hit = mangaOf("bb:x"), accepted = false)
        val merged = fakeRepo(a, b).mergedChaptersFlow(mangaOf("aa:x")).last().chapters
        assertEquals(listOf("aa:x|1"), merged.map { it.id })
        assertTrue(b.asked.isEmpty())
    }

    @Test fun detailChaptersAndPagesRouteByPrefix() = runBlocking {
        val a = FakeSource("aa", listOf("1"))
        val b = FakeSource("bb", listOf("2"))
        val repo = fakeRepo(a, b)
        assertEquals("bb:7", repo.detail("bb:7").id)
        assertEquals(listOf("bb:7|2"), repo.chapters("bb:7").map { it.id })
        assertTrue(a.asked.isEmpty())
        assertEquals(listOf("p:aa:7|1"), repo.pages("aa:7|1"))
    }

    @Test fun anUnknownPrefixIsNotFoundForDetailAndEmptyElsewhere() = runBlocking {
        val repo = fakeRepo(FakeSource("aa"))
        assertThrows(com.fuwanime.util.UiTextException::class.java) { runBlocking { repo.detail("zz:1") } }
        assertEquals(emptyList<MangaChapter>(), repo.chapters("zz:1"))
        assertEquals(emptyList<String>(), repo.pages("zz:1"))
    }
}
