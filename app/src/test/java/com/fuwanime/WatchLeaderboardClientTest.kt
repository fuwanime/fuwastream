package com.fuwanime

import com.fuwanime.data.account.AccountApiClient
import com.fuwanime.data.account.AccountAuthState
import com.fuwanime.data.account.AccountAuthStore
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.account.AccountUser
import com.fuwanime.data.leaderboard.WatchBoard
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Wire behaviour of the community watch leaderboard: parsing, the board parameter and opt-out. */
class WatchLeaderboardClientTest {
    private lateinit var tempDir: File
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("fuwa-board-test").toFile()
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    private fun client(signedIn: Boolean): AccountApiClient {
        val store = AccountAuthStore(File(tempDir, "auth.json"))
        val baseUrl = server.url("/").toString().trimEnd('/')
        if (signedIn) {
            store.save(
                AccountAuthState(
                    user = AccountUser("u1", "sakamoto", null, 1000L),
                    accessToken = "acc-1",
                    refreshToken = "ref-1",
                    serverUrl = baseUrl,
                ),
            )
        }
        return AccountApiClient(OkHttpClient(), store)
    }

    @Test
    fun boardRequestCarriesTheBoardParameterAndParsesBothValueKinds() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {"board":"time","entries":[
                  {"rank":1,"username":"a","displayName":"A","totalWatchMs":7200000,"isSelf":false},
                  {"rank":2,"username":"b","totalWatchMs":600000,"isSelf":false}
                ],"standing":null,"updatedAt":"2026-01-01T00:00:00.000Z"}
                """.trimIndent(),
            ),
        )

        val res = client(signedIn = true).watchLeaderboard(WatchBoard.Time)
        assertTrue(res is AccountResult.Ok)
        val body = (res as AccountResult.Ok).data
        assertEquals(2, body.entries.size)
        assertEquals(7_200_000L, body.entries[0].totalWatchMs)
        // displayName is optional on the wire; the second row omits it.
        assertNull(body.entries[1].displayName)
        // Signed out: the server has no standing to report.
        assertNull(body.standing)

        val request = server.takeRequest()
        assertEquals("/api/v1/community/leaderboard/watch?board=time", request.path)
    }

    @Test
    fun streakBoardUsesTheStreakParameterAndParsesBestStreak() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"board":"streak","entries":[{"rank":1,"username":"c","bestStreak":42,"isSelf":true}]}""",
            ),
        )

        val res = client(signedIn = true).watchLeaderboard(WatchBoard.Streak)
        assertTrue(res is AccountResult.Ok)
        val entry = (res as AccountResult.Ok).data.entries.single()
        assertEquals(42, entry.bestStreak)
        // A streak row has no watch time, so the screen must not print a duration for it.
        assertNull(entry.totalWatchMs)
        assertTrue(entry.isSelf)

        assertEquals("/api/v1/community/leaderboard/watch?board=streak", server.takeRequest().path)
    }

    @Test
    fun optOutRoundTripsThroughTheSettingsEndpoint() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"optOut":false}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"optOut":true}"""))

        val api = client(signedIn = true)
        assertEquals(false, (api.leaderboardSettings() as AccountResult.Ok).data.optOut)
        assertEquals(true, (api.setLeaderboardOptOut(true) as AccountResult.Ok).data.optOut)

        val read = server.takeRequest()
        assertEquals("/api/v1/community/leaderboard/watch/settings", read.path)
        val write = server.takeRequest()
        assertEquals("POST", write.method)
        assertEquals("""{"optOut":true}""", write.body.readUtf8())
    }

    @Test
    fun failedRefreshIsReportedAsError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":"unavailable"}"""))
        val res = client(signedIn = true).refreshWatchLeaderboard()
        assertTrue(res is AccountResult.Error)
        assertEquals(503, (res as AccountResult.Error).code)
    }

    @Test
    fun boardParsingToleratesMissingOptionalFields() = runBlocking {
        // The server omits standing for anonymous callers and may omit updatedAt on a cold start.
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"board":"time","entries":[]}"""))
        val res = client(signedIn = true).watchLeaderboard(WatchBoard.Time)
        assertTrue(res is AccountResult.Ok)
        val body = (res as AccountResult.Ok).data
        assertTrue(body.entries.isEmpty())
        assertNull(body.updatedAt)
        assertFalse(body.board != "time")
    }
}
