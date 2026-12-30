package com.fuwanime

import android.app.Application
import com.fuwanime.data.novel.NovelSource
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
 * Trimmed captures of ranahnovel.com under resources/novel: list.html (3 cards), detail.html (header, genres,
 * summary, 2 of the chapter groups), chapters-1-25.json and chapters-26-50.json (a few rows each) and
 * chapter.html (one chapter with the real structure but a neutral paragraph text). org.json needs Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NovelSourceTest {
    private val server = MockWebServer()
    private lateinit var base: String
    private lateinit var source: NovelSource
    private val slug = "the-civil-servant-in-a-romance-fantasy-novel"
    private val seen = mutableListOf<String>()

    private fun res(name: String) = javaClass.classLoader!!.getResource("novel/$name")!!.readText()

    @Before fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                seen += path
                return when {
                    path.contains("stray") -> MockResponse().setBody(
                        res("list.html").replace("</body>", "<a href=\"/novel/loose-link\">x</a></body>"),
                    )
                    path.startsWith("/novels") || path.startsWith("/search") -> MockResponse().setBody(res("list.html"))
                    path == "/novel/$slug" -> MockResponse().setBody(res("detail.html"))
                    path == "/novel/$slug/chapters?from=1&to=25" -> MockResponse().setBody(res("chapters-1-25.json"))
                    path == "/novel/$slug/chapters?from=26&to=50" -> MockResponse().setBody(res("chapters-26-50.json"))
                    path == "/novel/$slug/chapter-1" -> MockResponse().setBody(res("chapter.html"))
                    else -> MockResponse().setResponseCode(500)
                }
            }
        }
        server.start()
        base = server.url("/").toString().trimEnd('/')
        source = NovelSource(OkHttpClient(), base = { base })
    }

    @After fun tearDown() = server.shutdown()

    @Test fun browseMapsCards() = runBlocking {
        val list = source.browse()
        assertEquals("/novels?sort=new", seen.single())
        assertEquals(listOf(slug, "i-was-mistaken-for-a-masked-op", "adopted-by-the-villainous-noble-family"), list.map { it.slug })
        val first = list.first()
        assertEquals("Aku Jadi PNS di Dunia Fantasi Romantis", first.title)
        assertEquals("$base/static/covers/thumbs/novel_238_c544a21c.webp", first.cover)
        assertEquals(listOf("Harem", "Light Novel", "Slice of Life"), first.genres)
        assertEquals("Ringkasan singkat contoh untuk uji coba.", first.synopsis)
        // Each card reads its own fields, not the neighbour's.
        assertEquals("Aku Dikira Jagoan OP Bertopeng", list[1].title)
        assertEquals(listOf("Harem", "Obsession", "Unreliable Narrator"), list[1].genres)
    }

    @Test fun searchUsesTheSameCards() = runBlocking {
        assertEquals(3, source.search("civil").size)
        assertEquals("/search?q=civil", seen.single())
        assertEquals(0, source.search("x").size) // too short: no request
        assertEquals(1, seen.size)
    }

    @Test fun aStrayLinkAfterTheLastCardDoesNotInheritItsFields() = runBlocking {
        val loose = source.search("stray").single { it.slug == "loose-link" }
        assertEquals("loose link", loose.title)
        assertEquals("", loose.cover)
    }

    @Test fun detailMapsTitleCoverSynopsisGenresAndStatus() = runBlocking {
        val n = source.detail(slug)
        assertEquals("Aku Jadi PNS di Dunia Fantasi Romantis", n.title)
        assertEquals("$base/static/covers/novel_238_c544a21c.webp", n.cover)
        assertEquals("Paragraf pertama ringkasan contoh. Paragraf kedua ringkasan contoh.", n.synopsis)
        assertEquals(listOf("Harem", "Light Novel", "Slice of Life", "Transmigration", "European Ambience"), n.genres)
        assertEquals("OnGoing", n.status)
    }

    @Test fun chaptersWalkEveryGroupAndComeNewestFirst() = runBlocking {
        val list = source.chapters(slug)
        assertEquals(listOf(27, 26, 3, 2, 1), list.map { it.number })
        assertEquals("Pegawai Negeri - 27", list.first().title)
        assertEquals(
            listOf("/novel/$slug", "/novel/$slug/chapters?from=1&to=25", "/novel/$slug/chapters?from=26&to=50"),
            seen,
        )
    }

    @Test fun chapterTextIsPlainWithParagraphBreaksAndDecodedEntities() = runBlocking {
        assertEquals(
            "Paragraf pertama contoh bab.\n\n\"Kalimat berkutip contoh,\" kata dia & pergi.\n\nParagraf ketiga contoh bab.",
            source.chapterText(slug, 1),
        )
    }

    @Test fun anHttpErrorThrows() {
        val e = assertThrows(IOException::class.java) { runBlocking { source.detail("missing") } }
        assertEquals("HTTP 500 untuk /novel/missing", e.message)
    }

    /**
     * The real site throttles after ~20 rapid chapter-list calls and answers 429. Two things must
     * hold: a 429 is retried rather than thrown, and a group that still fails does not discard the
     * chapters collected before it.
     */
    @Test fun aRateLimitedGroupIsRetriedInsteadOfKillingTheList() = runBlocking {
        val throttled = MockWebServer()
        var chapterCalls = 0
        throttled.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/novel/$slug" -> MockResponse().setBody(res("detail.html"))
                    path.contains("/chapters?") -> {
                        chapterCalls++
                        // First call for a group is throttled, the retry succeeds.
                        if (chapterCalls == 2) MockResponse().setResponseCode(429) else
                            if (path.contains("from=1&")) MockResponse().setBody(res("chapters-1-25.json"))
                            else MockResponse().setBody(res("chapters-26-50.json"))
                    }
                    else -> MockResponse().setResponseCode(500)
                }
            }
        }
        throttled.start()
        try {
            val local = NovelSource(OkHttpClient(), base = { throttled.url("/").toString().trimEnd('/') })
            val list = local.chapters(slug)
            // The throttled group was retried, so every chapter still arrives.
            assertEquals(listOf(27, 26, 3, 2, 1), list.map { it.number })
            assertTrue("the 429 was retried", chapterCalls >= 3)
        } finally {
            throttled.shutdown()
        }
    }

    @Test fun aGroupThatStaysRateLimitedKeepsTheEarlierChapters() = runBlocking {
        val throttled = MockWebServer()
        throttled.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/novel/$slug" -> MockResponse().setBody(res("detail.html"))
                    path.contains("from=1&") -> MockResponse().setBody(res("chapters-1-25.json"))
                    // Every retry of the second group is throttled.
                    path.contains("/chapters?") -> MockResponse().setResponseCode(429)
                    else -> MockResponse().setResponseCode(500)
                }
            }
        }
        throttled.start()
        try {
            val local = NovelSource(OkHttpClient(), base = { throttled.url("/").toString().trimEnd('/') })
            val list = local.chapters(slug)
            // Only the first group survives; the walk must not throw away what it already had.
            assertEquals(listOf(3, 2, 1), list.map { it.number })
        } finally {
            throttled.shutdown()
        }
    }
}
