package com.fuwanime

import android.app.Application
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.donate.LeaderboardApi
import com.fuwanime.ui.donate.donorInitials
import com.fuwanime.ui.donate.formatRupiah
import com.fuwanime.ui.donate.goalProgress
import java.util.Locale
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LeaderboardTest {
    private val server = MockWebServer()
    private val http = OkHttpClient()

    @Before fun setUp() = server.start()
    @After fun tearDown() = server.shutdown()

    private val body = """
        {"period":"month","pageUrl":"https://trakteer.id/fuwanime",
         "creator":{"name":"FuwaNime","username":"fuwanime"},
         "unit":{"name":"Cendol","price":5000},
         "goal":{"title":"Membiayai Server Bulanan","collected":105000,"target":200000},
         "total":{"amount":105000,"supporters":3,"supports":3},
         "donors":[{"rank":1,"name":"Singint","amount":50000,"quantity":10,"supports":1,"lastAt":1797001574000}],
         "updatedAt":"2026-12-20T12:00:00.000Z"}
    """.trimIndent()

    @Test fun parsesTheServerReply() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        val api = LeaderboardApi(http, serverUrl = { server.url("/").toString() })
        val res = api.fetch("month")
        assertTrue(res is AccountResult.Ok)
        val data = (res as AccountResult.Ok).data
        assertEquals("month", data.period)
        assertEquals("Cendol", data.unit.name)
        assertEquals(5000, data.unit.price)
        assertEquals(105000L, data.total.amount)
        assertEquals(3, data.total.supporters)
        assertEquals("Membiayai Server Bulanan", data.goal?.title)
        assertEquals(200000L, data.goal?.target)
        assertEquals("Singint", data.donors[0].name)
        assertEquals(50000L, data.donors[0].amount)
        assertEquals(10, data.donors[0].quantity)
        assertEquals("/api/v1/donate/leaderboard?period=month", server.takeRequest().path)
    }

    @Test fun replyWithoutGoalParses() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"period":"all","creator":{"name":"FuwaNime","username":"fuwanime"},"unit":{"name":"Cendol","price":5000},
                   "total":{"amount":0,"supporters":0,"supports":0},"donors":[]}""",
            ),
        )
        val api = LeaderboardApi(http, serverUrl = { server.url("/").toString() })
        val data = (api.fetch("all") as AccountResult.Ok).data
        assertNull(data.goal)
        assertTrue(data.donors.isEmpty())
        assertEquals("/api/v1/donate/leaderboard?period=all", server.takeRequest().path)
    }

    @Test fun serverErrorBecomesAnErrorResult() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("{\"error\":\"leaderboard_unavailable\"}"))
        val api = LeaderboardApi(http, serverUrl = { server.url("/").toString() })
        val res = api.fetch("all")
        assertTrue(res is AccountResult.Error)
        assertEquals(503, (res as AccountResult.Error).code)
    }

    @Test fun supporterCheckEncodesTheNameAndReadsEligibility() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"name":"Singint","eligible":true,"amount":50000}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"name":"Nobody","eligible":false}"""))
        val api = LeaderboardApi(http, serverUrl = { server.url("/").toString() })

        val yes = api.checkSupporter("  Singint ") as AccountResult.Ok
        assertTrue(yes.data.eligible)
        assertEquals(50000L, yes.data.amount)
        assertEquals("/api/v1/donate/supporter?name=Singint", server.takeRequest().path)

        val no = api.checkSupporter("Nobody") as AccountResult.Ok
        assertTrue(!no.data.eligible)
        assertEquals(0L, no.data.amount)
    }

    @Test fun initialsRupiahAndGoalProgress() {
        assertEquals("AA", donorInitials("Aku atming kau member"))
        assertEquals("S", donorInitials("  singint "))
        assertEquals("?", donorInitials("   "))
        assertEquals("Rp 105.000", formatRupiah(105000, Locale.forLanguageTag("id-ID")))
        assertEquals("Rp 105,000", formatRupiah(105000, Locale.US))
        assertEquals(0.5f, goalProgress(100000, 200000))
        assertEquals(1f, goalProgress(300000, 200000))
        assertEquals(0f, goalProgress(10, 0))
    }
}
