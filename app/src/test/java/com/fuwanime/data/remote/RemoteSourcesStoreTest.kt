package com.fuwanime.data.remote

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RemoteSourcesStoreTest {
    private val server = MockWebServer()
    private lateinit var dir: File
    private var now = 1_000_000_000_000L
    private val off = """{"schema":1,"sources":{"mp":{"enabled":false}}}"""

    @Before fun setUp() { server.start(); dir = createTempDirectory("src").toFile() }
    @After fun tearDown() { server.shutdown(); dir.deleteRecursively() }

    private fun store() = RemoteSourcesStore(dir, OkHttpClient(), server.url("/sources.json").toString(), { now })
    private fun ok(body: String, etag: String? = "\"v1\"") = MockResponse().setBody(body).apply { if (etag != null) setHeader("ETag", etag) }

    @Test fun firstFetchStoresBodyAndEtagAndAppliesAtOnce() = runBlocking {
        server.enqueue(ok(off))
        val s = store()
        assertTrue(s.state.value.isEnabled("mp", 1))
        s.refresh()
        assertFalse(s.state.value.isEnabled("mp", 1))
        assertEquals(off, File(dir, "sources.json").readText())
        assertEquals("\"v1\"", File(dir, "sources.json.etag").readText())
    }

    @Test fun insideTtlMakesNoRequestAndAfterTtlSendsEtagAnd304KeepsCopy() = runBlocking {
        server.enqueue(ok(off))
        val s = store()
        s.refresh()
        now += 23 * 3_600_000L
        s.refresh()
        assertEquals(1, server.requestCount)
        now += 2 * 3_600_000L
        server.enqueue(MockResponse().setResponseCode(304))
        s.refresh()
        assertEquals(2, server.requestCount)
        server.takeRequest(); assertEquals("\"v1\"", server.takeRequest().getHeader("If-None-Match"))
        assertFalse(s.state.value.isEnabled("mp", 1))
        s.refresh() // the 304 renewed the timestamp
        assertEquals(2, server.requestCount)
    }

    @Test fun failuresKeepTheOldCopy() = runBlocking {
        server.enqueue(ok(off))
        val s = store()
        s.refresh()
        for (r in listOf(MockResponse().setResponseCode(500), MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE), MockResponse().setResponseCode(302).setHeader("Location", "https://evil.example/x"), ok("not json"), ok("""{"schema":2}"""))) {
            now += 25 * 3_600_000L
            server.enqueue(r)
            s.refresh()
            assertFalse(s.state.value.isEnabled("mp", 1))
            assertEquals(off, File(dir, "sources.json").readText())
        }
    }

    @Test fun persistedCopyLoadsWithoutNetwork() {
        File(dir, "sources.json").writeText(off)
        assertFalse(store().state.value.isEnabled("mp", 1))
        assertEquals(0, server.requestCount)
    }

    @Test fun corruptOrOversizePersistedCopyFallsBackToDefaults() {
        File(dir, "sources.json").writeText("{")
        assertTrue(store().state.value.isEnabled("mp", 1))
        File(dir, "sources.json").writeText(off + " ".repeat(70_000))
        assertTrue(store().state.value.isEnabled("mp", 1))
    }

    @Test fun unparsableOrUnsupportedSavedCopyIsRefetchedAtOnceEvenWhenFresh() = runBlocking {
        for (bad in listOf("{", """{"schema":2,"sources":{}}""")) {
            File(dir, "sources.json").writeText(bad)
            File(dir, "sources.json").setLastModified(now)
            server.enqueue(ok(off))
            val s = store()
            assertTrue(s.state.value.isEnabled("mp", 1))
            s.refresh()
            assertFalse(bad, s.state.value.isEnabled("mp", 1))
            assertEquals(off, File(dir, "sources.json").readText())
        }
        assertEquals(2, server.requestCount)
    }

    @Test fun aFailedRenameKeepsTheOldStateAndRetriesNextTime() = runBlocking {
        File(dir, "sources.json").apply { mkdirs(); File(this, "x").writeText("x") } // a non-empty directory blocks the rename
        server.enqueue(ok(off)); server.enqueue(ok(off))
        val s = store()
        s.refresh(); s.refresh()
        assertTrue(s.state.value.isEnabled("mp", 1))
        assertEquals(2, server.requestCount)
    }

    @Test fun aSourcesListDoesNotReplaceAGoodCopy() = runBlocking {
        server.enqueue(ok(off))
        val s = store()
        s.refresh()
        now += 7 * 3_600_000L
        server.enqueue(ok("""{"schema":1,"sources":[]}"""))
        s.refresh()
        assertFalse(s.state.value.isEnabled("mp", 1))
        assertEquals(off, File(dir, "sources.json").readText())
    }

    @Test fun refreshesAfterSixHours() = runBlocking {
        server.enqueue(ok(off))
        val s = store()
        s.refresh()
        now += 5 * 3_600_000L
        s.refresh()
        assertEquals(1, server.requestCount)
        now += 2 * 3_600_000L
        server.enqueue(MockResponse().setResponseCode(304))
        s.refresh()
        assertEquals(2, server.requestCount)
    }

    @Test fun oversizeBodyIsRejected() = runBlocking {
        server.enqueue(ok(off + " ".repeat(70_000)))
        val s = store()
        s.refresh()
        assertTrue(s.state.value.isEnabled("mp", 1))
        assertFalse(File(dir, "sources.json").exists())
    }

    @Test fun unreachableServerWithNoCopyKeepsDefaults() = runBlocking {
        server.shutdown()
        val s = store()
        s.refresh()
        assertTrue(s.state.value.isEnabled("mp", 1))
        assertNull(s.state.value.host("mp"))
    }
}
