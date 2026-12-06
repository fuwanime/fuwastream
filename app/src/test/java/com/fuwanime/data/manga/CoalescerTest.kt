package com.fuwanime.data.manga

import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CoalescerTest {
    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Test fun concurrentCallersShareOneCall() = runBlocking {
        val c = Coalescer<String, Int>(scope())
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val block: suspend () -> Int = { calls.incrementAndGet(); gate.await(); 7 }
        val a = async { c.get("k", block) }
        val b = async { c.get("k", block) }
        delay(100)
        gate.complete(Unit)
        assertEquals(listOf(7, 7), listOf(a.await(), b.await()))
        assertEquals(1, calls.get())
    }

    @Test fun cancelledCallerDoesNotCancelSharedWork() = runBlocking {
        val c = Coalescer<String, Int>(scope())
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val block: suspend () -> Int = { calls.incrementAndGet(); gate.await(); 7 }
        val first = async(start = CoroutineStart.UNDISPATCHED) { c.get("k", block) }
        val second = async { c.get("k", block) }
        delay(100)
        first.cancel()
        gate.complete(Unit)
        assertEquals(7, second.await())
        assertEquals(1, calls.get())
    }

    @Test fun failureIsNotCachedAndNextCallRetries() = runBlocking {
        val c = Coalescer<String, Int>(scope())
        try { c.get("k") { throw IOException("x") }; fail() } catch (_: IOException) {}
        yield(); delay(50)
        assertEquals(5, c.get("k") { 5 })
    }

    @Test fun firstHitKeepsNamePriority() = runBlocking {
        val hit = firstHit(listOf("a", "b", "c"), 3) { n -> if (n == "a") { delay(200); "A" } else if (n == "b") "B" else null }
        assertEquals("A", hit)
    }

    @Test fun firstHitSkipsFailedAndMissingNames() = runBlocking {
        val hit = firstHit(listOf("a", "b"), 3) { n -> if (n == "a") throw IOException("x") else "B" }
        assertEquals("B", hit)
        assertNull(firstHit(listOf("a", "b"), 3) { _ -> null })
    }

    @Test fun firstHitRunsNamesInParallel() = runBlocking {
        val t0 = System.nanoTime()
        firstHit(listOf("a", "b", "c"), 3) { _ -> delay(300); null }
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 700)
    }
}
