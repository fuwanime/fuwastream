package com.fuwanime.data.manga

import java.io.IOException
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which sources a search asks, and whose entry wins, with every source answering through a fake network. */
class MangaRepositorySearchTest {
    private class FakeApi(val hits: List<ShMangaDto>, val hasNext: Boolean = false) : ShinigamiApi {
        override suspend fun list(offset: Int, limit: Int, sort: String?, query: String?, format: String?) = ShListDto(hits, ShMetaDto(hasNext = hasNext))
        override suspend fun detail(id: String) = ShDetailDto()
        override suspend fun chapters(id: String, limit: Int, sortBy: String, sortOrder: String) = ShChapterListDto()
        override suspend fun pages(chapterId: String) = ShPagesDto()
    }

    private val asked = java.util.Collections.synchronizedSet(HashSet<String>())
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val host = chain.request().url.host
        asked += host
        val body = when {
            "komiku" in host -> """<div class="bge"><a href="/manga/gantz/"><img src="k"><h3>Gantz</h3></div>"""
            "mangapark" in host -> """{"@type":"ListItem","position":1,"url":"https://mangapark.cc/manga/bleach","name":"Bleach"}""" + " ".repeat(500)
            else -> throw IOException("down")
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
    }.build()

    private fun repo(api: FakeApi, enabled: (String) -> Boolean = { true }): MangaRepository {
        val sh = ShinigamiSource(api)
        val km = KomikuSource(client)
        val wt = WebtoonSource(client)
        val kk = KakaMangaSource(client)
        val mp = MangaParkSource(client)
        val rk = RawkumaSource(client)
        return MangaRepository({ "id" }, shinigami = sh, komiku = km, webtoon = wt, kakaManga = kk, mangaPark = mp, rawkuma = rk,
            sources = MangaSources(listOf(sh, km, wt, kk, mp, rk), enabled))
    }

    private val hits = listOf(ShMangaDto(mangaId = "1", title = "Bleach"), ShMangaDto(mangaId = "2", title = "Naruto"))

    @Test fun mergesEverySourceAndSurvivesTheOnesThatFail() = runBlocking {
        val out = repo(FakeApi(hits)).searchFlow("x").last()
        assertEquals(setOf("mp:bleach", "sh:2", "km:gantz"), out.items.map { it.id }.toSet())
        assertTrue(out.complete)
        assertFalse(out.hasMore)
        assertTrue(asked.any { "webtoons" in it } && asked.any { "rawkuma" in it } && asked.any { "katamanga" in it })
    }

    @Test fun theCallerPicksWhichSourceWinsAndWhichAreAsked() = runBlocking {
        val out = repo(FakeApi(hits)).searchFlow("x", ranked = listOf("sh", "km", "wt", "mp", "kk")).last()
        assertEquals(setOf("sh:1", "sh:2", "km:gantz"), out.items.map { it.id }.toSet())
        assertTrue(asked.none { "rawkuma" in it })
    }

    @Test fun aSwitchedOffSourceIsNotAsked() = runBlocking {
        val out = repo(FakeApi(hits)) { it != "mp" }.searchFlow("x").last()
        assertEquals(setOf("sh:1", "sh:2", "km:gantz"), out.items.map { it.id }.toSet())
        assertTrue(asked.none { "mangapark" in it })
    }

    @Test fun rawJapaneseIsNotAskedForManhwa() = runBlocking {
        repo(FakeApi(hits)).searchFlow("x", MangaType.MANHWA).last()
        assertTrue(asked.none { "rawkuma" in it })
    }

    @Test fun saysWhenAnotherPageFollows() = runBlocking {
        assertTrue(repo(FakeApi(hits, hasNext = true)).searchFlow("x").last().hasMore)
    }

    @Test fun explicitTitlesStayHidden() = runBlocking {
        val adult = ShMangaDto(mangaId = "3", title = "Adult one", taxonomy = ShTaxonomyDto(genre = listOf(ShTermDto("Hentai"))))
        assertTrue(repo(FakeApi(hits + adult)).searchFlow("x").last().items.none { it.id == "sh:3" })
    }
}
