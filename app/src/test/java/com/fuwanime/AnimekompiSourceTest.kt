package com.fuwanime

import android.app.Application
import com.fuwanime.data.remote.AnimekompiSource
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * Trimmed captures of the Animekompi JSON API under resources/animekompi: browse.json (3 of 24 titles),
 * search.json (2 titles), detail.json (3 of 14 episodes), episode.json (hand-trimmed sources: org.json needs
 * Robolectric). The stream sources are rebuilt by hand because the live ones carry per-request tokens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AnimekompiSourceTest {
    private val server = MockWebServer()
    private lateinit var base: String
    private lateinit var source: AnimekompiSource
    private val slug = "ore-dake-level-up-na-ken-season-2-arise-from-the-shadow"

    @Before fun setUp() {
        server.start()
        base = server.url("/").toString().trimEnd('/')
        source = AnimekompiSource(OkHttpClient(), base = { base })
    }

    @After fun tearDown() = server.shutdown()

    private fun res(name: String) = javaClass.classLoader!!.getResource("animekompi/$name")!!.readText()

    @Test fun browseMapsCardsAndPaging() = runBlocking {
        server.enqueue(MockResponse().setBody(res("browse.json")))
        val page = source.browse("popular", 1)
        assertEquals("/api/anime?order=popular&page=1", server.takeRequest().path)
        assertEquals(3, page.items.size)
        assertTrue(page.hasMore)
        val first = page.items.first()
        assertEquals("ak:$slug", first.id)
        assertEquals("Ore dake Level Up na Ken Season 2: Arise from the Shadow", first.title)
        assertEquals("COMPLETED", first.status)
        assertEquals("2025", first.year)
        assertEquals("$base/api/img/covers/$slug.jpg", first.poster)
        assertEquals(listOf("Fantasy", "Action", "Adventure", "Adult Cast", "Urban Fantasy"), first.genres)
    }

    @Test fun searchMapsTheAnimeShelfAndSendsTheQuery() = runBlocking {
        server.enqueue(MockResponse().setBody(res("search.json")))
        val list = source.search("naruto")
        assertEquals("/api/search?q=naruto", server.takeRequest().path)
        assertEquals(listOf("ak:boruto-naruto-the-movie-sub-indo", "ak:naruto-shippuuden-movie-5-blood-prison-sub-indo"), list.map { it.id })
    }

    @Test fun detailMapsTheAnimeObject() = runBlocking {
        server.enqueue(MockResponse().setBody(res("detail.json")))
        val a = source.detail("ak:$slug")
        assertEquals("/api/anime/$slug", server.takeRequest().path)
        assertEquals("ak:$slug", a.id)
        assertEquals("COMPLETED", a.status)
        assertEquals("A-1 Pictures", a.studio)
        assertEquals("TV", a.type)
        assertEquals("", a.alternativeTitles) // JSON null must not leak as the text "null"
        assertEquals(listOf("Fantasy", "Action", "Adventure", "Adult Cast", "Urban Fantasy"), a.genres)
    }

    @Test fun episodesComeNewestFirstWithArtworkFallback() = runBlocking {
        server.enqueue(MockResponse().setBody(res("detail.json")))
        val eps = source.episodes("ak:$slug")
        assertEquals(listOf("13", "12"), eps.map { it.number }) // the "Download Batch" row numbered 0 is no episode
        assertEquals("ak:$slug:$slug-episode-13-end-subtitle-indonesia", eps.first().id)
        assertEquals("2025-03-29T17:01:35.000Z", eps.first().releaseDate)
        assertEquals("$base/api/img/covers/$slug.jpg", eps.first().thumbnail)
    }

    @Test fun streamKeepsDirectAndPixeldrainAndDropsJsEmbeds() = runBlocking {
        server.enqueue(MockResponse().setBody(res("episode.json")))
        val stream = source.stream("ak:$slug:$slug-episode-13-end-subtitle-indonesia")
        assertEquals("/api/episodes/$slug-episode-13-end-subtitle-indonesia", server.takeRequest().path)
        assertEquals(
            listOf("https://cdn.example.test/ep13-720.mp4", "https://pixeldrain.com/api/file/AbCd1234"),
            stream.sources.map { it.url },
        )
        assertEquals("720p", stream.sources.first().quality)
        assertEquals("AK Server Direct", stream.sources.first().server)
        assertEquals("13", stream.episode?.number)
    }

    @Test fun aRefusedRequestThrowsWithTheStatus() {
        server.enqueue(MockResponse().setResponseCode(403))
        val e = assertThrows(IOException::class.java) { runBlocking { source.browse() } }
        assertEquals("Animekompi HTTP 403", e.message)
    }
}
