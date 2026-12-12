package com.fuwanime

import android.app.Application
import com.fuwanime.data.remote.OtakudesuId
import com.fuwanime.data.remote.OtakudesuParse
import com.fuwanime.data.remote.OtakudesuSource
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
import java.util.Base64

/** Invented miniature pages under resources/otakudesu, shaped like the real site's markup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OtakudesuSourceTest {
    private val server = MockWebServer()
    private lateinit var base: String
    private lateinit var source: OtakudesuSource
    private val epSlug = "alpha-s2-episode-10-sub-indo"

    @Before fun setUp() {
        server.start()
        base = server.url("/").toString().trimEnd('/')
        source = OtakudesuSource(OkHttpClient(), base = { base })
    }

    @After fun tearDown() = server.shutdown()

    private fun res(name: String) = javaClass.classLoader!!.getResource("otakudesu/$name")!!.readText().replace("{{BASE}}", base)

    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())

    @Test fun listCardsKeepStatusAndPaging() = runBlocking {
        server.enqueue(MockResponse().setBody(res("ongoing.html")))
        val page = source.browse("ongoing", 2)
        assertEquals("/ongoing-anime/page/2/", server.takeRequest().path)
        assertTrue(page.hasMore)
        assertEquals(listOf("od:alpha-s2-sub-indo", "od:beta-sub-indo"), page.items.map { it.id })
        assertEquals("Beta & Gamma", page.items[1].title)
        assertEquals("https://img.example.test/alpha.jpg", page.items[0].poster)
        assertEquals("ONGOING", page.items[0].status)
    }

    @Test fun completeListingUsesItsOwnPath() = runBlocking {
        server.enqueue(MockResponse().setBody(res("ongoing.html")))
        val page = source.browse("complete", 1)
        assertEquals("/complete-anime/", server.takeRequest().path)
        assertEquals("COMPLETED", page.items[0].status)
    }

    @Test fun searchReadsGenresAndStatus() = runBlocking {
        server.enqueue(MockResponse().setBody(res("search.html")))
        val list = source.search("alpha beta")
        assertEquals("/?s=alpha+beta&post_type=anime", server.takeRequest().path)
        assertEquals(listOf("od:alpha-s2-sub-indo", "od:delta-sub-indo"), list.map { it.id })
        assertEquals(listOf("Action", "Fantasy"), list[0].genres)
        assertEquals("ONGOING", list[0].status)
        assertEquals("COMPLETED", list[1].status)
        assertEquals("Alpha S2", list[0].title)
    }

    @Test fun detailMapsInfoBlock() = runBlocking {
        server.enqueue(MockResponse().setBody(res("detail.html")))
        val a = source.detail("od:alpha-s2-sub-indo")
        assertEquals("/anime/alpha-s2-sub-indo/", server.takeRequest().path)
        assertEquals("Alpha S2", a.title)
        assertEquals("ONGOING", a.status)
        assertEquals("TV", a.type)
        assertEquals("2026", a.year)
        assertEquals("Studio Test", a.studio)
        assertEquals(listOf("Action", "Fantasy"), a.genres)
        assertEquals("A short invented synopsis.", a.synopsis)
        assertEquals("https://img.example.test/alpha.jpg", a.poster)
    }

    @Test fun episodesUseTheStreamingListNewestFirst() = runBlocking {
        server.enqueue(MockResponse().setBody(res("detail.html")))
        val eps = source.episodes("od:alpha-s2-sub-indo")
        assertEquals(listOf("10", "9.5", "1"), eps.map { it.number })
        assertEquals("od:alpha-s2-sub-indo:alpha-s2-episode-10-sub-indo", eps.first().id)
        assertEquals("10 Desember,2026", eps.first().releaseDate)
    }

    @Test fun idRoundTrips() {
        assertEquals("alpha" to "ep-1", OtakudesuId.parts(OtakudesuId.episode("alpha", "ep-1")))
        assertEquals("alpha" to null, OtakudesuId.parts("od:alpha"))
    }

    @Test fun mirrorDataContentIsDecodedAndLabelled() {
        val m = OtakudesuParse.mirrors(res("episode.html"))
        assertEquals(listOf("mega", "odcdn", "odstream", "blogs"), m.map { it.label })
        assertEquals(208497L, m[2].id)
        assertEquals(1, m[2].index)
        assertEquals("720p", m[2].quality)
    }

    @Test fun actionHashesAreReadFromTheInlineScript() {
        assertEquals(
            "11111111111111111111111111111111" to "22222222222222222222222222222222",
            OtakudesuParse.actions(res("episode.html")),
        )
        // Missing script: hard-coded fallback so a layout change degrades instead of throwing.
        val (n, e) = OtakudesuParse.actions("<html></html>")
        assertEquals(32, n.length)
        assertEquals(32, e.length)
    }

    @Test fun desustreamPagesYieldTheirMp4() {
        assertEquals("https://cdn.example.test/anime/alpha_720p.mp4", OtakudesuParse.desustreamVideo(res("odcdn.html")))
        assertEquals("https://archive.example.test/download/x/alpha.mp4", OtakudesuParse.desustreamVideo(res("odstream.html")))
        assertEquals(null, OtakudesuParse.desustreamVideo("<html></html>"))
    }

    @Test fun downloadRowsPreferMp4Pixeldrain() {
        val rows = OtakudesuParse.downloads(res("episode.html"))
        assertEquals(listOf("720p", "1080p"), rows.map { it.quality })
        assertEquals("$base/dl/1080", rows[1].href)
    }

    @Test fun mkvRowsFillQualitiesWithoutMp4() {
        // Some episodes offer 1080p only as MKV; an Mp4 row still wins where both exist.
        val rows = OtakudesuParse.downloads("""<div class="download"><ul><li><strong>Mp4 720p</strong><a href="https://x.test/mp4-720">Pdrain</a></li><li><strong>MKV 720p</strong><a href="https://x.test/mkv-720">Pdrain</a></li><li><strong>MKV 1080p</strong><a href="https://x.test/mkv-1080">Pdrain</a></li></ul></div>""")
        assertEquals(listOf("720p" to "https://x.test/mp4-720", "1080p" to "https://x.test/mkv-1080"), rows.map { it.quality to it.href })
    }

    @Test fun streamRunsTheAjaxFlowAndResolvesMirrorsAndDownloads() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/episode/$epSlug/" -> MockResponse().setBody(res("episode.html"))
                    path == "/wp-admin/admin-ajax.php" -> ajax(request.body.readUtf8())
                    path.startsWith("/dstream/odcdn/") -> MockResponse().setBody(res("odcdn.html"))
                    path.startsWith("/dstream/arcg/") -> MockResponse().setBody(res("odstream.html"))
                    path.startsWith("/dl/") ->
                        MockResponse().setResponseCode(302).setHeader("Location", "https://pixeldrain.com/u/F${path.substringAfterLast('/')}")
                    else -> MockResponse().setResponseCode(404)
                }
            }

            private fun ajax(body: String): MockResponse = when {
                "action=11111111111111111111111111111111" in body -> MockResponse().setBody("""{"data":"abc1234567"}""")
                "action=22222222222222222222222222222222" in body && "nonce=abc1234567" in body -> {
                    val path = if ("i=0" in body) "odcdn" else "arcg"
                    MockResponse().setBody("""{"data":"${b64("""<iframe src="$base/dstream/$path/?id=1"></iframe>""")}"}""")
                }
                else -> MockResponse().setResponseCode(400)
            }
        }
        val stream = source.stream("od:alpha-s2-sub-indo:$epSlug")
        val byServer = stream.sources.associate { it.server to it.quality }
        assertEquals("720p", byServer["OD odcdn"]) // mp4 file name wins over the 480p mirror label
        assertEquals("720p", byServer["OD odstream"])
        assertFalse(stream.sources.any { it.server.contains("mega") || it.server.contains("blogs") })
        assertEquals(
            listOf("https://pixeldrain.com/api/file/F1080", "https://pixeldrain.com/api/file/F720"),
            stream.sources.filter { it.server == "OD Pixeldrain" }.map { it.url },
        )
        assertEquals("10", stream.episode?.number)
        assertEquals(1080, stream.sources.first().height)
    }
}
