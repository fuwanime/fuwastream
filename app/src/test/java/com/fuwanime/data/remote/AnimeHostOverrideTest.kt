package com.fuwanime.data.remote

import android.app.Application
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.novel.NovelRepository
import com.fuwanime.data.novel.NovelSource
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Anime and novel sources follow the remote base provider; the compiled host stays the fallback. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AnimeHostOverrideTest {
    private val old = MockWebServer().apply { start() }
    private val moved = MockWebServer().apply { start() }
    private val client = OkHttpClient()
    private fun url(s: MockWebServer) = s.url("/").toString().trimEnd('/')

    @After fun tearDown() { old.shutdown(); moved.shutdown() }

    @Test fun parserAcceptsTheAnimeAndNovelIds() {
        val r = parseRemoteSources("""{"schema":1,"sources":{"kr":{"enabled":false},"ak":{"baseUrl":"https://ak.example.org"},"rj":{"baseUrl":"http://bad.example.org"},"nv":{"minVersionCode":9}}}""")
        assertFalse(r.isEnabled("kr", 1))
        assertEquals("ak.example.org", r.host("ak"))
        assertNull(r.host("rj"))
        assertFalse(r.isEnabled("nv", 1))
    }

    private fun unusedDao(): com.fuwanime.data.local.NovelProgressDao = java.lang.reflect.Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(com.fuwanime.data.local.NovelProgressDao::class.java),
    ) { _, m, _ -> if (m.returnType == kotlinx.coroutines.flow.Flow::class.java) kotlinx.coroutines.flow.emptyFlow<Any>() else error("not used") } as com.fuwanime.data.local.NovelProgressDao

    private fun assertFalse(b: Boolean) = assertTrue(!b)

    @Test fun animekompiRequestsTheOverrideAndSendsItAsReferer() = runBlocking {
        var base = url(old)
        val s = AnimekompiSource(client, base = { base })
        old.enqueue(MockResponse().setBody("""{"anime":[],"hasMore":false}"""))
        moved.enqueue(MockResponse().setBody("""{"anime":[],"hasMore":false}"""))
        runCatching { s.browse("popular", 1) }
        assertEquals("${url(old)}/", old.takeRequest().getHeader("Referer"))
        base = url(moved)
        runCatching { s.browse("popular", 1) }
        val req = moved.takeRequest()
        assertEquals("${url(moved)}/", req.getHeader("Referer"))
        assertEquals(1, old.requestCount)
        assertEquals(url(moved), s.currentBase)
    }

    @Test fun kuramanimeAndRajadonghuaRequestTheOverride() = runBlocking {
        moved.enqueue(MockResponse().setBody("<html></html>"))
        runCatching { KuramanimeSource(client, base = { url(moved) }).browse("popular", 1) }
        assertTrue(moved.requestCount >= 1 && old.requestCount == 0)
        val before = moved.requestCount
        moved.enqueue(MockResponse().setBody("{}"))
        runCatching { RajadonghuaSource(client, base = { url(moved) }).browse("popular", 1) }
        assertTrue(moved.requestCount > before && old.requestCount == 0)
    }

    @Test fun kuramanimeDropsCookiesWhenTheBaseChanges() = runBlocking {
        var base = url(old)
        val s = KuramanimeSource(client, base = { base })
        old.enqueue(MockResponse().setBody("<html></html>").addHeader("Set-Cookie", "cf=old; Path=/"))
        old.enqueue(MockResponse().setBody("<html></html>"))
        runCatching { s.browse("popular", 1) }
        old.takeRequest()
        runCatching { s.browse("popular", 2) }
        assertTrue(old.takeRequest().getHeader("Cookie").orEmpty().contains("cf=old"))
        base = url(moved)
        moved.enqueue(MockResponse().setBody("<html></html>"))
        runCatching { s.browse("popular", 1) }
        assertTrue(!moved.takeRequest().getHeader("Cookie").orEmpty().contains("cf=old"))
    }

    @Test fun novelRequestsTheOverrideAndFallsBackToTheCompiledHost() = runBlocking {
        moved.enqueue(MockResponse().setBody("<html></html>"))
        runCatching { NovelSource(client, base = { url(moved) }).browse(1) }
        assertEquals("/novels?sort=new", moved.takeRequest().path)
        assertEquals(0, old.requestCount)
        assertEquals("https://ranahnovel.com", NovelSource.BASE)
    }

    @Test fun disabledAnimeSourcesAreNotQueried() = runBlocking {
        val repo = AnimeRepository(
            api = com.fuwanime.FakeAnimeApi(),
            kuramanime = KuramanimeSource(client, base = { url(old) }),
            animekompi = AnimekompiSource(client, base = { url(old) }),
            rajadonghua = RajadonghuaSource(client, base = { url(old) }),
            enabled = { false },
        )
        assertTrue(repo.kuramanimeBrowse().getOrThrow().isEmpty())
        assertTrue(repo.animekompiSearch("x").getOrThrow().isEmpty())
        assertTrue(repo.rajadonghuaBrowse().getOrThrow().isEmpty())
        assertTrue(repo.alternateStream("Naruto", "1").isFailure)
        assertEquals(0, old.requestCount)
    }

    @Test fun disabledNovelSourceListsNothing() = runBlocking {
        val repo = NovelRepository(client, progressDao = unusedDao(), base = { url(old) }, enabled = { false })
        assertTrue(repo.browse().isEmpty())
        assertTrue(repo.search("x").isEmpty())
        assertEquals(0, old.requestCount)
    }
}
