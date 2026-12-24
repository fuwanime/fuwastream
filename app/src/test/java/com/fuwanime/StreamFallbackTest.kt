package com.fuwanime

import android.app.Application
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.EpisodeStream
import com.fuwanime.data.SourceError
import com.fuwanime.data.SourceException
import com.fuwanime.data.withFallback
import com.fuwanime.data.remote.ApiResponse
import com.fuwanime.data.remote.OtakudesuSource
import com.fuwanime.data.remote.ServerDto
import com.fuwanime.data.remote.StreamData
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * An episode whose own catalogue has nothing playable moves to another catalogue. The pages are invented miniatures;
 * the titles are real so the season and punctuation matching is exercised as users hit it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StreamFallbackTest {
    private val server = MockWebServer()
    private lateinit var base: String

    /** Slug to title, all listed by every search; each show has only episode 3. */
    private val shows = mapOf(
        "rezeros1" to "Re:Zero kara Hajimeru Isekai Seikatsu (Episode 1 &#8211; 25) Subtitle Indonesia",
        "rezeros2" to "Re:Zero kara Hajimeru Isekai Seikatsu Season 2 Subtitle Indonesia",
        "rezeros3" to "Re:Zero kara Hajimeru Isekai Seikatsu Season 3 Subtitle Indonesia",
        "rezeros4" to "Re:Zero kara Hajimeru Isekai Seikatsu Season 4 Subtitle Indonesia",
        "frieren" to "Sousou no Frieren Subtitle Indonesia",
    )

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val slug = shows.keys.firstOrNull { "/$it" in path }
                return when {
                    path.startsWith("/?s=") -> MockResponse().setBody(search())
                    path.startsWith("/anime/") && slug != null -> MockResponse().setBody(detail(slug))
                    path.startsWith("/episode/") && slug != null -> MockResponse().setBody(
                        """<h1 class="posttl">$slug Episode 3 Subtitle Indonesia</h1><div class="download"><ul>""" +
                            """<li><strong>Mp4 720p</strong><a href="$base/dl/$slug">Pdrain</a></li></ul></div>""",
                    )
                    path.startsWith("/dl/") ->
                        MockResponse().setResponseCode(302).setHeader("Location", "https://pixeldrain.com/u/${path.substringAfterLast('/')}")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        base = server.url("/").toString().trimEnd('/')
    }

    @After fun tearDown() = server.shutdown()

    private fun search() = shows.entries.joinToString("\n", """<ul class="chivsrc">""", "</ul>") { (slug, title) ->
        """<li style="list-style:none;"><img src="https://img.example.test/a.jpg" /><div class="detpost"><h2><a href="$base/anime/$slug/">$title</a></h2>""" +
            """<div class="set"><b>Genres</b> : <a href="$base/genres/drama/" rel="tag">Drama</a></div><div class="set"><b>Status</b> : Completed</div></div></li>"""
    }

    private fun detail(slug: String) =
        """<div class="episodelist"><div class="monktit"><span class="monktit">$slug Episode List</span></div><ul>""" +
            """<li><span><a href="$base/episode/$slug-episode-3-sub-indo/">$slug Episode 3 Subtitle Indonesia</a></span><span class="zeebr">3 Oktober,2026</span></li></ul></div>"""

    /** The legacy API answers every stream request with [data]. */
    private fun repo(data: StreamData?) = AnimeRepository(
        api = object : FakeAnimeApi() {
            override suspend fun stream(episodeId: String): ApiResponse<StreamData> = ApiResponse(data = data)
        },
        otakudesu = OtakudesuSource(OkHttpClient(), base = { base }),
    )

    private fun play(data: StreamData?, title: String, number: String = "3") = runBlocking {
        val repo = repo(data)
        repo.withFallback(repo.stream("legacy-episode"), "legacy-episode", number) { title }
    }

    private fun url(result: Result<EpisodeStream>) = result.getOrThrow().sources.single().url

    private fun file(slug: String) = "https://pixeldrain.com/api/file/$slug"

    @Test fun missingStreamMovesToAnotherCatalogue() {
        assertEquals(file("rezeros1"), url(play(null, "Re:Zero kara Hajimeru Isekai Seikatsu")))
        assertEquals(file("frieren"), url(play(null, "Sousou no Frieren")))
    }

    @Test fun everySeasonKeepsItsOwnSeason() {
        assertEquals(file("rezeros2"), url(play(null, "Re:Zero kara Hajimeru Isekai Seikatsu 2nd Season")))
        assertEquals(file("rezeros3"), url(play(null, "Re:Zero kara Hajimeru Isekai Seikatsu 3rd Season")))
        assertEquals(file("rezeros4"), url(play(null, "Re:Zero kara Hajimeru Isekai Seikatsu Season 4")))
    }

    @Test fun emptyServerListMovesToAnotherCatalogue() {
        assertEquals(file("rezeros1"), url(play(StreamData(server = emptyList()), "Re:Zero kara Hajimeru Isekai Seikatsu")))
    }

    @Test fun blockedStorageStillMovesToAnotherCatalogue() {
        val blocked = StreamData(server = listOf(ServerDto(link = "https://storages.animein.net/a.mp4", quality = "720p", type = "direct")))
        assertEquals(file("rezeros1"), url(play(blocked, "Re:Zero kara Hajimeru Isekai Seikatsu")))
    }

    @Test fun playableStreamIsKeptWithoutAskingOthers() {
        val good = StreamData(server = listOf(ServerDto(link = "https://cdn.example.test/a.mp4", quality = "720p", type = "direct")))
        assertEquals("https://cdn.example.test/a.mp4", url(play(good, "Re:Zero kara Hajimeru Isekai Seikatsu")))
        assertEquals(0, server.requestCount)
    }

    @Test fun originalErrorSurvivesWhenNobodyHasTheEpisode() {
        for (result in listOf(play(null, "Re:Zero kara Hajimeru Isekai Seikatsu 5th Season"), play(null, "Sousou no Frieren", number = "99"))) {
            assertEquals(SourceError.StreamUnavailable, (result.exceptionOrNull() as SourceException).error)
        }
    }

    @Test fun theCatalogueThatFailedIsNotAskedAgain() = runBlocking {
        val failed = Result.failure<EpisodeStream>(SourceException(SourceError.StreamUnavailable, "od"))
        val result = repo(null).withFallback(failed, "od:rezeros1:rezeros1-episode-3-sub-indo", "3") { "Re:Zero kara Hajimeru Isekai Seikatsu" }
        assertTrue(result.isFailure)
        assertEquals(0, server.requestCount)
    }
}
