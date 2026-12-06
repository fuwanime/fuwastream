package com.fuwanime

import com.fuwanime.data.manga.mangaCacheClient
import com.fuwanime.data.manga.mangaTtlSeconds
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MangaHttpCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var client: OkHttpClient
    private lateinit var cache: Cache

    @Before fun setUp() {
        server.start()
        cache = Cache(tmp.newFolder("m"), 1L * 1024 * 1024)
        client = mangaCacheClient(OkHttpClient(), cache)
    }

    @After fun tearDown() = runCatching { server.shutdown() }.let { }

    /** Two GETs of [path]; returns how many reached the server. */
    private fun hits(path: String, vararg replies: MockResponse): Int {
        replies.forEach { server.enqueue(it) }
        repeat(2) { client.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.body?.string() } }
        return server.requestCount
    }

    private fun ok() = MockResponse().setBody("x".repeat(400)).setHeader("Cache-Control", "no-store")

    @Test fun detailIsServedFromCacheTheSecondTime() = assertEquals(1, hits("/v1/manga/detail/abc", ok()))

    @Test fun forbiddenIsNotCached() =
        assertEquals(2, hits("/v1/manga/detail/abc", MockResponse().setResponseCode(403).setBody("x".repeat(400)), ok()))

    @Test fun challengeServedAs200IsNotCached() {
        val challenge = { MockResponse().setBody("<html><title>Just a moment...</title>" + "x".repeat(400)).setHeader("Cache-Control", "no-store") }
        assertEquals(2, hits("/v1/manga/detail/abc", challenge(), challenge()))
        val cfChl = { MockResponse().setBody("<script>window._cf_chl_opt={}</script>" + "x".repeat(400)) }
        assertEquals(4, hits("/v1/manga/detail/def", cfChl(), cfChl()))
    }

    @Test fun tinyStubIsNotCached() = assertEquals(2, hits("/v1/manga/detail/abc", MockResponse().setBody("x"), MockResponse().setBody("x")))

    @Test fun evictAllMakesTheNextCallHitTheNetwork() {
        assertEquals(1, hits("/v1/manga/detail/abc", ok()))
        cache.evictAll()
        server.enqueue(ok())
        client.newCall(Request.Builder().url(server.url("/v1/manga/detail/abc")).build()).execute().use { it.body?.string() }
        assertEquals(2, server.requestCount)
    }

    @Test fun listingsAndChaptersAreFreshForAtMostThreeMinutes() {
        assertTrue(mangaTtlSeconds(server.url("/v1/manga/list"))!! <= 180)
        assertTrue(mangaTtlSeconds(server.url("/v1/chapter/list/abc"))!! <= 180)
        assertTrue(mangaTtlSeconds(server.url("/manga/foo/"))!! <= 180)
    }

    @Test fun mangaParkReaderUrlIsNotCached() {
        assertNull(mangaTtlSeconds(server.url("/title/12345-foo/678-ch-5")))
        assertEquals(2, hits("/title/12345-foo/678-ch-5", ok(), ok()))
    }

    @Test fun cloudflareChallengeIsNotCached() = assertEquals(
        2,
        hits("/v1/manga/detail/abc", ok().setHeader("cf-mitigated", "challenge"), ok().setHeader("cf-mitigated", "challenge")),
    )

    @Test fun pageListIsNotCached() {
        assertEquals(2, hits("/v1/chapter/detail/c1", ok(), ok()))
        assertEquals(4, hits("/manga/foo-chapter-12/", ok(), ok()))
    }

    @Test fun userSearchIsNotCached() {
        assertEquals(2, hits("/v1/manga/list?q=naruto", ok(), ok()))
        assertEquals(4, hits("/?post_type=manga&s=naruto", ok(), ok()))
    }
}
