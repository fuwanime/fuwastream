package com.fuwanime

import com.fuwanime.data.manga.ShinigamiApi
import com.fuwanime.data.manga.ShinigamiSource
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShinigamiPagingTest {
    private val server = MockWebServer().apply { start() }
    private val source = ShinigamiSource(ShinigamiApi.create(OkHttpClient(), server.url("/").toString()))

    @After fun tearDown() = server.shutdown()

    private fun list(hasNext: Boolean) = MockResponse().setBody(
        """{"retcode":0,"meta":{"has_next":$hasNext,"limit":30,"offset":30},"data":[{"manga_id":"m1","title":"Solo Leveling"}]}""",
    )

    @Test fun pageTwoAsksForOffsetAndMoreRemainWhileHasNext() = runBlocking {
        server.enqueue(list(hasNext = true))
        val page = source.browse("popularity", null, page = 2)
        val path = server.takeRequest().path!!
        assertTrue(path, path.contains("offset=30") && path.contains("limit=30"))
        assertEquals(Int.MAX_VALUE, page.total)
        assertEquals("sh:m1", page.items.single().id)
    }

    @Test fun lastPageEndsPaging() = runBlocking {
        server.enqueue(list(hasNext = false))
        val page = source.browse(null, null, page = 2)
        assertEquals(31, page.total)
    }

    @Test fun chaptersComeFromOneRequest() = runBlocking {
        server.enqueue(MockResponse().setBody(
            """{"retcode":0,"meta":{"has_next":false},"data":[{"chapter_id":"c2","chapter_number":2},{"chapter_id":"c1","chapter_number":1}]}""",
        ))
        val chapters = source.chapters("sh:m1")
        assertEquals(listOf("1", "2"), chapters.map { it.number })
        assertTrue(server.takeRequest().path!!.contains("limit=2000"))
        assertEquals(1, server.requestCount)
    }
}
