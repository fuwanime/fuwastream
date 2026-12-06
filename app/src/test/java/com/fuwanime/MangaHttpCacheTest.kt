package com.fuwanime

import com.fuwanime.data.manga.mangaCacheClient
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MangaHttpCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var client: OkHttpClient

    @Before fun setUp() {
        server.start()
        client = mangaCacheClient(OkHttpClient(), Cache(tmp.newFolder("m"), 1L * 1024 * 1024))
    }

    @After fun tearDown() = runCatching { server.shutdown() }.let { }

    /** Two GETs of [path]; returns how many reached the server. */
    private fun hits(path: String, vararg replies: MockResponse): Int {
        replies.forEach { server.enqueue(it) }
        repeat(2) { client.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.body?.string() } }
        return server.requestCount
    }

    private fun ok() = MockResponse().setBody("x").setHeader("Cache-Control", "no-store")

    @Test fun detailIsServedFromCacheTheSecondTime() = assertEquals(1, hits("/v1/manga/detail/abc", ok()))

    @Test fun serverErrorIsNotCached() =
        assertEquals(2, hits("/v1/manga/detail/abc", MockResponse().setResponseCode(503), MockResponse().setResponseCode(503)))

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
