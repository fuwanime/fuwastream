package com.fuwanime

import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.hasMatureGenre
import com.fuwanime.data.remote.AnimeDto
import com.fuwanime.data.remote.AnimekompiSource
import com.fuwanime.data.remote.ApiResponse
import com.fuwanime.data.remote.MovieListData
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AdultAnimeFilterTest {

    @Test fun onlyExplicitMatureGenresAreClassified() {
        assertTrue(Anime("1", "Ecchi", genres = listOf("Romance", "Ecchi")).hasMatureGenre())
        assertTrue(Anime("2", "Hentai", genres = listOf("Hentai")).hasMatureGenre())
        assertTrue(Anime("3", "R18", genres = listOf("R-18")).hasMatureGenre())
        assertFalse(Anime("4", "Harem", genres = listOf("Harem", "Seinen")).hasMatureGenre())
        assertFalse(Anime("5", "Yuri", genres = listOf("Yuri", "Girls Love")).hasMatureGenre())
    }

    @Test fun repositoryHidesMatureAnimeByDefault() = runBlocking {
        val api = catalogApi()
        val visible = AnimeRepository(api).explore(0).getOrThrow()

        assertEquals(listOf("safe", "harem"), visible.map { it.id })
    }

    @Test fun repositoryKeepsMatureAnimeWhenEnabled() = runBlocking {
        val visible = AnimeRepository(catalogApi(), mature = { true }).explore(0).getOrThrow()

        assertEquals(listOf("safe", "ecchi", "hentai", "harem"), visible.map { it.id })
    }

    @Test fun animekompiScheduleChecksDetailsBeforeShowingThem() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/schedule" -> MockResponse().setBody(
                    """{"days":[{"day":"Senin","items":[
                        {"animeSlug":"adult","title":"Yukionna","cover":"/a.jpg","episode":8,"time":"2026-12-06T11:44:30Z"},
                        {"animeSlug":"safe","title":"Safe Show","cover":"/s.jpg","episode":1,"time":"2026-12-06T12:00:00Z"}
                    ]}]}""",
                )
                "/api/anime/adult" -> MockResponse().setBody("""{"anime":{"slug":"adult","title":"Yukionna"},"genres":[{"slug":"hentong","name":"Hentong"}]}""")
                "/api/anime/safe" -> MockResponse().setBody("""{"anime":{"slug":"safe","title":"Safe Show"},"genres":[{"slug":"action","name":"Action"}]}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        try {
            val source = AnimekompiSource(
                OkHttpClient(),
                base = { server.url("/").toString().trimEnd('/') },
            )
            val repo = AnimeRepository(FakeAnimeApi(), animekompi = source, mature = { false })
            val visible = repo.animekompiSchedule("Senin").getOrThrow()

            assertEquals(listOf("ak:safe"), visible.map { it.id })
        } finally {
            server.shutdown()
        }
    }

    private fun catalogApi() = object : FakeAnimeApi() {
        override suspend fun explore(page: Int, sort: String, keyword: String) = ApiResponse(
            data = MovieListData(
                listOf(
                    AnimeDto(id = "safe", title = "Safe", genre = "Action,Fantasy"),
                    AnimeDto(id = "ecchi", title = "Ecchi", genre = "Comedy,Ecchi"),
                    AnimeDto(id = "hentai", title = "Hentai", genre = "Hentai"),
                    AnimeDto(id = "harem", title = "Harem", genre = "Harem,Seinen"),
                ),
            ),
        )
    }
}
