package com.fuwanime.data.manga

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellableCallTest {
    private val release = CountDownLatch(1)
    private val request = Request.Builder().url("https://example.test/").build()

    @After fun letGo() = release.countDown()

    /** Blocks its thread like a dead host does: neither a coroutine timeout nor an interrupt reaches it. */
    private fun stuck() = OkHttpClient.Builder().addInterceptor { chain ->
        release.await(10, TimeUnit.SECONDS)
        throw IOException("connect timed out: ${chain.request().url}")
    }.build().newCall(request)

    private fun answering(text: String) = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(text.toResponseBody()).build()
    }.build().newCall(request)

    private fun elapsedMs(block: suspend () -> Unit): Long {
        val start = System.nanoTime()
        runBlocking { block() }
        return (System.nanoTime() - start) / 1_000_000
    }

    @Test fun aTimeoutDoesNotWaitForABlockedCall() {
        val call = stuck()
        val ms = elapsedMs { assertNull(withTimeoutOrNull(100) { call.cancellable { it.code } }) }
        assertTrue("took $ms ms", ms < 5_000)
        assertTrue(call.isCanceled())
    }

    @Test fun cancellingDoesNotWaitForABlockedCall() {
        val call = stuck()
        val ms = elapsedMs {
            kotlinx.coroutines.coroutineScope {
                val job = launch(Dispatchers.Default) { call.cancellable { it.code } }
                delay(100)
                job.cancelAndJoin()
            }
        }
        assertTrue("took $ms ms", ms < 5_000)
        assertTrue(call.isCanceled())
    }

    @Test fun returnsWhatReadReturns() = runBlocking { assertEquals("hello", answering("hello").cancellable { it.body?.string() }) }

    @Test fun failuresReachTheCaller() {
        val offline = OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build().newCall(request)
        assertThrows(IOException::class.java) { runBlocking { offline.cancellable { it.code } } }
        assertThrows(IllegalStateException::class.java) { runBlocking { answering("x").cancellable { error("bad page") } } }
    }
}
