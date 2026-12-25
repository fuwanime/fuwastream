package com.fuwanime

import android.app.Application
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.EpisodeStream
import com.fuwanime.data.LinkCheck
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.data.StreamSource
import com.fuwanime.data.remote.AnimeDto
import com.fuwanime.data.remote.AnimekompiSource
import com.fuwanime.data.remote.ApiResponse
import com.fuwanime.data.remote.EpisodeDto
import com.fuwanime.data.remote.EpisodeListData
import com.fuwanime.data.remote.MovieListData
import com.fuwanime.data.remote.OtakudesuSource
import com.fuwanime.data.remote.ServerDto
import com.fuwanime.data.remote.StreamData
import com.fuwanime.data.withFallback
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Re:Zero as the live catalogues answered on 2026-12-24: Otakudesu alone writes the first season "Re: Zero", site search
 * compares text literally, and the main catalogue has every season. Pages and links here are invented miniatures.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StreamLookupTest {
    private val server = MockWebServer()
    private lateinit var base: String
    private var respond: (String) -> MockResponse = { MockResponse().setResponseCode(404) }

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = respond(request.requestUrl!!.let { it.encodedPath + "?" + it.query.orEmpty() })
        }
        server.start()
        base = server.url("/").toString().trimEnd('/')
    }

    @After fun tearDown() = server.shutdown()

    private val otakudesuTitle = "Re: Zero kara Hajimeru Isekai Seikatsu (Episode 1 &#8211; 25) Subtitle Indonesia"
    private val storage = "https://storages.animein.net/rezero-1.mp4"

    /** Otakudesu with one show whose search only answers the site's own spelling. */
    private fun otakudesu(query: String): MockResponse = when {
        query.startsWith("/?s=") -> MockResponse().setBody(
            if ("Re: Zero" !in query) "" else
                """<ul class="chivsrc"><li style="list-style:none;"><img src="https://img.example.test/a.jpg" /><div class="detpost">""" +
                    """<h2><a href="$base/anime/rezero/">$otakudesuTitle</a></h2><div class="set"><b>Genres</b> : </div>""" +
                    """<div class="set"><b>Status</b> : Completed</div></div></li></ul>""",
        )
        query.startsWith("/anime/rezero/") -> MockResponse().setBody(
            """<div class="episodelist"><div class="monktit"><span class="monktit">Episode List</span></div><ul><li><span>""" +
                """<a href="$base/episode/rezero-episode-1/">Re Zero Episode 1 Subtitle Indonesia</a></span><span class="zeebr">1 Mei,2016</span></li></ul></div>""",
        )
        query.startsWith("/episode/") -> MockResponse().setBody(
            """<h1 class="posttl">Re Zero Episode 1</h1><div class="download"><ul><li><strong>Mp4 720p</strong><a href="$base/dl/1">Pdrain</a></li></ul></div>""",
        )
        query.startsWith("/dl/") -> MockResponse().setResponseCode(302).setHeader("Location", "https://pixeldrain.com/u/rezero1")
        else -> MockResponse().setResponseCode(404)
    }

    /** The main catalogue with [title]; episode 1 plays from the storage host. */
    private fun mainCatalogue(title: String) = object : FakeAnimeApi() {
        override suspend fun explore(page: Int, sort: String, keyword: String): ApiResponse<MovieListData> {
            super.explore(page, sort, keyword)
            return ApiResponse(data = MovieListData(if (title.contains(keyword)) listOf(AnimeDto(id = "573", title = title)) else emptyList()))
        }

        override suspend fun episodes(animeId: String, page: Int, search: String, idUser: String, keyClient: String): ApiResponse<EpisodeListData> =
            ApiResponse(data = EpisodeListData(listOf(EpisodeDto(id = "e10", index = "10"), EpisodeDto(id = "e1", index = "1"))))

        override suspend fun stream(episodeId: String): ApiResponse<StreamData> = ApiResponse(
            data = StreamData(server = if (episodeId == "e1") listOf(ServerDto(link = storage, quality = "1080p", type = "direct")) else emptyList()),
        )
    }

    private val nothing = Result.failure<EpisodeStream>(SourceException(SourceError.StreamUnavailable, "ak"))

    private fun url(result: Result<EpisodeStream>) = result.getOrThrow().sources.single().url

    @Test fun theMainCatalogueIsAskedWhenAScrapedSiteFails() = runBlocking {
        val repo = AnimeRepository(mainCatalogue("Re:Zero kara Hajimeru Isekai Seikatsu 3rd Season"), linkOpens = { true })
        assertEquals(storage, url(repo.withFallback(nothing, "ak:rezero-s3:episode-1", "1") { "Re:Zero kara Hajimeru Isekai Seikatsu Season 3" }))
    }

    @Test fun theOtakudesuSpellingFindsTheMainCatalogue() = runBlocking {
        val repo = AnimeRepository(mainCatalogue("Re:Zero kara Hajimeru Isekai Seikatsu"), linkOpens = { true })
        assertEquals(storage, url(repo.withFallback(nothing, "od:rezero:rezero-episode-1", "1") { otakudesuTitle }))
    }

    @Test fun otherCataloguesFindTheOtakudesuSpelling() = runBlocking {
        respond = ::otakudesu
        val repo = AnimeRepository(FakeAnimeApi(), otakudesu = OtakudesuSource(OkHttpClient(), base = { base }), linkOpens = { true })
        assertEquals("https://pixeldrain.com/api/file/rezero1", url(repo.alternateStream("Re:Zero kara Hajimeru Isekai Seikatsu", "1")))
    }

    @Test fun aCatalogueWhoseLinksAreDeadIsPassedOver() = runBlocking {
        respond = ::otakudesu
        val repo = AnimeRepository(
            mainCatalogue("Re:Zero kara Hajimeru Isekai Seikatsu"),
            otakudesu = OtakudesuSource(OkHttpClient(), base = { base }),
            linkOpens = { "pixeldrain" !in it },
        )
        assertEquals(storage, url(repo.alternateStream("Re:Zero kara Hajimeru Isekai Seikatsu", "1")))
    }

    @Test fun aStreamWhoseLinksAreAllDeadMovesOn() = runBlocking {
        val dead = Result.success(EpisodeStream(null, listOf("a", "b").map { StreamSource("https://dead.example.test/$it.mp4", "720p", "AK") }))
        val repo = AnimeRepository(mainCatalogue("Re:Zero kara Hajimeru Isekai Seikatsu"), linkOpens = { "dead" !in it })
        assertEquals(storage, url(repo.withFallback(dead, "ak:rezero:episode-1", "1") { "Re:Zero kara Hajimeru Isekai Seikatsu" }))
        val half = Result.success(EpisodeStream(null, dead.getOrThrow().sources + StreamSource("https://cdn.example.test/c.mp4", "360p", "AK")))
        assertEquals(half, repo.withFallback(half, "ak:rezero:episode-1", "1") { error("title is not needed") })
    }

    @Test fun storageThatOpensPlaysWithoutALookup() = runBlocking {
        val api = mainCatalogue("Re:Zero kara Hajimeru Isekai Seikatsu")
        val repo = AnimeRepository(api, linkOpens = { true })
        assertEquals(storage, url(repo.withFallback(repo.stream("e1"), "e1", "1") { error("title is not needed") }))
        assertTrue(api.calls.isEmpty())
    }

    @Test fun nothingPlayableKeepsTheFirstError() = runBlocking {
        val repo = AnimeRepository(mainCatalogue("Re:Zero kara Hajimeru Isekai Seikatsu"), linkOpens = { false })
        assertEquals(nothing, repo.withFallback(nothing, "ak:rezero:episode-1", "1") { "Re:Zero kara Hajimeru Isekai Seikatsu" })
    }

    private val filmTitle = "Toki wo Kakeru Shoujo [The Girl Who Leapt Through Time]"
    private val batchRow = """{"slug":"film-batch-sub-indo","number":0,"title":"Download Batch $filmTitle"}"""

    /** Animekompi as it answered on 2026-12-25: old films keep a dead player, a download-only batch row, or just the batch row. */
    private fun animekompi(type: String, rows: String): AnimekompiSource {
        respond = { path ->
            when {
                path.startsWith("/api/anime/") -> MockResponse().setBody("""{"anime":{"title":"$filmTitle","type":"$type"},"episodes":[$rows]}""")
                path.startsWith("/api/episodes/") -> MockResponse().setBody("""{"episode":{"number":1},"sources":[]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        return AnimekompiSource(OkHttpClient(), base = { base })
    }

    @Test fun aFilmWithASecondNamePlaysFromTheMainCatalogue() = runBlocking {
        val ak = animekompi("Movie", """{"slug":"nonton-film","number":1,"title":"Nonton Film"},$batchRow""")
        val repo = AnimeRepository(mainCatalogue("Toki wo Kakeru Shoujo"), animekompi = ak, linkOpens = { true })
        val episode = repo.episodePage("ak:film", 0).getOrThrow().single()
        assertEquals("ak:film:nonton-film", episode.id)
        assertEquals(storage, url(repo.withFallback(repo.stream(episode.id), episode.id, episode.number) { filmTitle }))
    }

    @Test fun aFilmListedOnlyAsABatchPlaysFromTheMainCatalogue() = runBlocking {
        val repo = AnimeRepository(mainCatalogue("Toki wo Kakeru Shoujo"), animekompi = animekompi("Movie", batchRow), linkOpens = { true })
        val episode = repo.episodePage("ak:film", 0).getOrThrow().single()
        assertEquals("1", episode.number)
        assertEquals(filmTitle, episode.title)
        assertEquals(storage, url(repo.withFallback(repo.stream(episode.id), episode.id, episode.number) { filmTitle }))
    }

    /** The main catalogue numbers some films -1, and knows some by their English name only. */
    @Test fun aFilmPlaysWhateverItsNumberOrNameOnTheMainCatalogue() = runBlocking {
        val api = object : FakeAnimeApi() {
            override suspend fun explore(page: Int, sort: String, keyword: String): ApiResponse<MovieListData> =
                ApiResponse(data = MovieListData(listOf(AnimeDto(id = "1", title = "The Girl Who Leapt Through Time", type = "MOVIE"))))

            override suspend fun episodes(animeId: String, page: Int, search: String, idUser: String, keyClient: String): ApiResponse<EpisodeListData> =
                ApiResponse(data = EpisodeListData(if (search.isEmpty()) listOf(EpisodeDto(id = "film", index = "-1")) else emptyList()))

            override suspend fun stream(episodeId: String): ApiResponse<StreamData> =
                ApiResponse(data = StreamData(server = listOf(ServerDto(link = storage, quality = "720p", type = "direct"))))
        }
        assertEquals(storage, url(AnimeRepository(api, linkOpens = { true }).withFallback(nothing, "ak:film:nonton-film", "1") { filmTitle }))
    }

    @Test fun onlyTheBatchRowOfASeriesIsLeftOut() = runBlocking {
        val prologue = """{"slug":"show-episode-0","number":0,"title":"Prologue"}"""
        assertEquals(listOf("ak:show:show-episode-0"), animekompi("TV", "$batchRow,$prologue").episodes("ak:show").map { it.id })
        assertTrue(animekompi("TV", batchRow).episodes("ak:show").isEmpty())
    }

    @Test fun otakudesuTitlesHaveNoHtmlEntities() = runBlocking {
        respond = ::otakudesu
        assertEquals(
            "Re: Zero kara Hajimeru Isekai Seikatsu (Episode 1 – 25)",
            OtakudesuSource(OkHttpClient(), base = { base }).search("Re: Zero").single().title.removeSuffix(" Subtitle Indonesia"),
        )
    }

    /** Each embed answers only once all three were asked, so asking them in turn would find nothing. */
    @Test fun animekompiAsksItsHostsTogether() = runBlocking {
        val asked = CountDownLatch(3)
        respond = { path ->
            if (path.startsWith("/api/episodes/")) {
                val sources = (1..3).joinToString(",") { """{"kind":"embed","label":"S$it","url":"$base/krakenfiles.com/$it"}""" }
                MockResponse().setBody("""{"episode":{"number":1},"sources":[$sources]}""")
            } else {
                asked.countDown()
                if (!asked.await(4, TimeUnit.SECONDS)) MockResponse().setResponseCode(504)
                else MockResponse().setBody("""<source src="https://cdn.example.test/${path.substringAfterLast('/').substringBefore('?')}.mp4">""")
            }
        }
        val stream = AnimekompiSource(OkHttpClient(), base = { base }).stream("ak:show:episode-1")
        assertEquals(listOf(1, 2, 3).map { "https://cdn.example.test/$it.mp4" }, stream.sources.map { it.url })
    }

    @Test fun aLinkOpensOnlyWhenItsHostSendsMedia() = runBlocking {
        respond = { path ->
            when {
                path.startsWith("/ok") -> MockResponse().setResponseCode(206).setHeader("Content-Type", "video/mp4").setBody("ab")
                path.startsWith("/page") -> MockResponse().setHeader("Content-Type", "text/html; charset=UTF-8").setBody("<html></html>")
                else -> MockResponse().setResponseCode(403)
            }
        }
        val check = LinkCheck(OkHttpClient()) { null }
        assertTrue(check.opens("$base/ok.mp4"))
        assertEquals("bytes=0-1", server.takeRequest().getHeader("Range"))
        assertFalse(check.opens("$base/page.mp4"))
        assertFalse(check.opens("$base/gone.mp4"))
        assertFalse(check.opens("not a link"))
    }
}
