package com.fuwanime

import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.data.sync.AniListAuth
import com.fuwanime.data.sync.AniListClient
import com.fuwanime.data.sync.AniListUpdate
import com.fuwanime.data.sync.RemoteEntry
import com.fuwanime.data.sync.AniListAuthStore
import com.fuwanime.data.sync.PushResult
import com.fuwanime.data.sync.SpacedLimiter
import com.fuwanime.data.sync.buildBatchMutation
import com.fuwanime.data.sync.chunkUpdates
import com.fuwanime.data.sync.parseAniListRedirect
import com.fuwanime.data.sync.pendingLoginValid
import com.fuwanime.data.sync.pendingUpdates
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AniListSyncTest {
    @Test fun redirectFragmentYieldsTheToken() {
        assertEquals("abc.def-1", parseAniListRedirect("fuwastream://anilist#access_token=abc.def-1&token_type=Bearer&expires_in=31536000"))
    }

    @Test fun redirectWithoutTokenOrWithErrorIsRejected() {
        assertNull(parseAniListRedirect("fuwastream://anilist"))
        assertNull(parseAniListRedirect("fuwastream://anilist#error=access_denied&error_description=x"))
        assertNull(parseAniListRedirect("fuwastream://anilist#access_token="))
        assertNull(parseAniListRedirect("fuwastream://anilist?access_token=query-is-not-the-fragment"))
        assertNull(parseAniListRedirect("fuwastream://other#access_token=t"))
    }

    @Test fun pendingLoginExpiresAfterThreeMinutes() {
        assertTrue(pendingLoginValid(now = 1_000_000, startedAt = 1_000_000 - 2 * 60_000))
        assertFalse(pendingLoginValid(now = 1_000_000, startedAt = 1_000_000 - 4 * 60_000))
        assertFalse(pendingLoginValid(now = 1_000_000, startedAt = 0))
    }

    @Test fun chunksAreAtMostTen() {
        val list = (1..23).map { AniListUpdate(it, 1) }
        assertEquals(listOf(10, 10, 3), chunkUpdates(list).map { it.size })
        assertTrue(chunkUpdates(emptyList()).isEmpty())
    }

    @Test fun mutationUsesOneAliasPerEntry() {
        val q = buildBatchMutation(listOf(AniListUpdate(11, 3), AniListUpdate(22, 12, completed = true)))
        assertEquals(
            "mutation{m0:SaveMediaListEntry(mediaId:11,progress:3){id} m1:SaveMediaListEntry(mediaId:22,progress:12,status:COMPLETED){id}}",
            q,
        )
    }

    private fun row(anime: String, ep: String, pos: Long, dur: Long = 1000) =
        WatchHistoryEntity("$anime-$ep", anime, "t", "", "", ep, "", "", pos, dur, 0)

    @Test fun pendingTakesHighestWatchedEpisodeOfMappedTitlesOnly() {
        val rows = listOf(row("a", "1", 1000), row("a", "3", 900), row("a", "4", 100), row("b", "2", 1000), row("c", "1", 1000))
        val ids = mapOf("a" to (100 to null), "c" to (300 to null)) // b unmapped
        assertEquals(listOf(AniListUpdate(100, 3), AniListUpdate(300, 1)), pendingUpdates(rows, ids, emptyMap()))
    }

    @Test fun pendingSkipsAlreadyPushedNonIntegerAndOutOfRangeEpisodes() {
        val rows = listOf(row("a", "3", 1000), row("b", "S2E1", 1000), row("c", "30", 1000), row("d", "12", 1000))
        val ids = mapOf("a" to (100 to 12), "b" to (200 to 12), "c" to (300 to 12), "d" to (400 to 12))
        val out = pendingUpdates(rows, ids, mapOf(100 to 3))
        assertEquals(listOf(AniListUpdate(400, 12, completed = true)), out)
    }

    @Test fun pendingNeverLowersRemoteProgress() {
        val rows = listOf(row("a", "5", 1000), row("b", "8", 1000), row("c", "3", 1000))
        val ids = mapOf("a" to (100 to 12), "b" to (200 to 12), "c" to (300 to 12))
        val remote = mapOf(100 to RemoteEntry(12, "CURRENT"), 200 to RemoteEntry(5, "CURRENT"))
        // a: remote 12 > local 5 -> nothing; b: local 8 > remote 5 -> send; c: not on the remote list -> send
        assertEquals(listOf(AniListUpdate(200, 8), AniListUpdate(300, 3)), pendingUpdates(rows, ids, emptyMap(), remote))
    }

    @Test fun pendingKeepsRemoteStatusUnlessItIsOpen() {
        val rows = listOf(row("a", "12", 1000), row("b", "12", 1000), row("c", "12", 1000), row("d", "12", 1000))
        val ids = mapOf("a" to (100 to 12), "b" to (200 to 12), "c" to (300 to 12), "d" to (400 to 12))
        val remote = mapOf(
            100 to RemoteEntry(3, "REPEATING"), 200 to RemoteEntry(3, "PLANNING"),
            300 to RemoteEntry(3, "COMPLETED"), 400 to RemoteEntry(3, "PAUSED"),
        )
        assertEquals(
            listOf(AniListUpdate(100, 12), AniListUpdate(200, 12, true), AniListUpdate(300, 12), AniListUpdate(400, 12)),
            pendingUpdates(rows, ids, emptyMap(), remote),
        )
    }

    @Test fun listReturnsRemoteProgressAndStatusByMedia() = runBlocking {
        MockWebServer().use { s ->
            s.enqueue(MockResponse().setBody("""{"data":{"MediaListCollection":{"lists":[{"entries":[{"mediaId":11,"progress":24,"status":"CURRENT"}]},{"entries":[{"mediaId":22,"progress":0,"status":"PLANNING"}]}]}}}"""))
            s.enqueue(MockResponse().setResponseCode(500))
            assertEquals(mapOf(11 to RemoteEntry(24, "CURRENT"), 22 to RemoteEntry(0, "PLANNING")), client(s).list("t", 5))
            assertNull(client(s).list("t", 5))
        }
    }

    @Test fun limiterSpacesCallsByTheGap() = runBlocking {
        var now = 0L
        val slept = mutableListOf<Long>()
        val limiter = SpacedLimiter(2_500, { now }, { ms -> slept += ms; now += ms })
        limiter.await()
        now += 1_000
        limiter.await()
        limiter.await()
        assertEquals(listOf(1_500L, 2_500L), slept)
    }

    @Test fun storeRoundTripsAndClears() {
        val f = File(createTempDirectory("al").toFile(), "anilist_auth.json")
        val store = AniListAuthStore(f)
        assertNull(store.load().token)
        store.save(AniListAuth(token = "t", userName = "u", pushed = mapOf("100" to 3)))
        assertEquals(AniListAuth(token = "t", userName = "u", pushed = mapOf("100" to 3)), AniListAuthStore(f).load())
        store.clear()
        assertFalse(f.exists())
        assertNull(store.load().token)
    }

    private fun client(server: MockWebServer) = AniListClient(OkHttpClient(), server.url("/").toString())

    @Test fun pushSendsBearerTokenAndReportsConfirmedMedia() = runBlocking {
        MockWebServer().use { s ->
            s.enqueue(MockResponse().setBody("""{"data":{"m0":{"id":1},"m1":{"id":2}}}"""))
            val r = client(s).push("tok", listOf(AniListUpdate(11, 3), AniListUpdate(22, 4)))
            assertEquals(PushResult.Ok(setOf(11, 22)), r)
            val req = s.takeRequest()
            assertEquals("Bearer tok", req.getHeader("Authorization"))
            assertTrue(req.body.readUtf8().contains("SaveMediaListEntry(mediaId:11"))
        }
    }

    @Test fun partialErrorsOnlyConfirmTheSucceededAliases() = runBlocking {
        MockWebServer().use { s ->
            s.enqueue(MockResponse().setBody("""{"data":{"m0":{"id":1},"m1":null},"errors":[{"message":"x"}]}"""))
            assertEquals(PushResult.Ok(setOf(11)), client(s).push("t", listOf(AniListUpdate(11, 3), AniListUpdate(22, 4))))
        }
    }

    @Test fun rateLimitUnauthorizedAndServerErrorsAreDistinguished() = runBlocking {
        MockWebServer().use { s ->
            s.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "30"))
            s.enqueue(MockResponse().setResponseCode(401))
            s.enqueue(MockResponse().setResponseCode(500))
            val u = listOf(AniListUpdate(11, 3))
            assertEquals(PushResult.RateLimited, client(s).push("t", u))
            assertEquals(PushResult.Unauthorized, client(s).push("t", u))
            assertEquals(PushResult.Failed, client(s).push("t", u))
        }
    }

    @Test fun viewerReturnsTheUserNameOrNull() = runBlocking {
        MockWebServer().use { s ->
            s.enqueue(MockResponse().setBody("""{"data":{"Viewer":{"id":5,"name":"pino"}}}"""))
            s.enqueue(MockResponse().setResponseCode(400).setBody("""{"errors":[{"message":"Invalid token"}],"data":null}"""))
            assertEquals(5 to "pino", client(s).viewer("t"))
            assertNull(client(s).viewer("bad"))
        }
    }
}
