package com.fuwanime

import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.remote.ApiResponse
import com.fuwanime.data.remote.DetailData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Test

class AnimeCoalescingTest {
    @Test fun twoConcurrentDetailCallsHitApiOnce() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val api = object : FakeAnimeApi() {
            override suspend fun detail(animeId: String, idUser: String, keyClient: String): ApiResponse<DetailData> {
                started.complete(Unit)
                gate.await()
                return super.detail(animeId, idUser, keyClient)
            }
        }
        val repo = AnimeRepository(api)
        val a = async { repo.detailWithSeasons("x") }
        started.await()
        val b = async { repo.detailWithSeasons("x") }
        delay(100)
        gate.complete(Unit)
        assertEquals(a.await().getOrThrow().anime.id, b.await().getOrThrow().anime.id)
        assertEquals(1, api.calls.count { it.startsWith("detail(") })
    }
}
