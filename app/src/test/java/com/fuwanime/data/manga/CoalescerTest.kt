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
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class CoalescerTest {
    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Test fun concurrentCallersShareOneCall() = runBlocking {
        val c = Coalescer<String, Int>(scope())
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val block: suspend () -> Int = { calls.incrementAndGet(); started.complete(Unit); gate.await(); 7 }
        val a = async { c.get("k", block) }
        started.await()
        val b = async { c.get("k", block) }
        yield()
        gate.complete(Unit)
        assertEquals(listOf(7, 7), listOf(a.await(), b.await()))
        assertEquals(1, calls.get())
    }

    @Test fun cancelledCallerDoesNotCancelSharedWork() = runBlocking {
        val c = Coalescer<String, Int>(scope())
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val block: suspend () -> Int = { calls.incrementAndGet(); started.complete(Unit); gate.await(); 7 }
        val first = async(start = CoroutineStart.UNDISPATCHED) { c.get("k", block) }
        started.await()
        val second = async { c.get("k", block) }
        yield()
        first.cancel()
        gate.complete(Unit)
        assertEquals(7, second.await())
        assertEquals(1, calls.get())
    }

    @Test fun failureIsNotCachedAndNextCallRetries() = runBlocking {
        val c = Coalescer<String, Int>(scope())
        try { c.get("k") { throw IOException("x") }; fail() } catch (_: IOException) {}
        yield()
        assertEquals(5, c.get("k") { 5 })
    }

    @Test fun firstHitKeepsNamePriority() = runTest {
        val hit = firstHit(listOf("a", "b", "c"), 3) { n -> if (n == "a") { delay(200); "A" } else if (n == "b") "B" else null }
        assertEquals("A", hit)
    }

    @Test fun firstHitSkipsFailedAndMissingNames() = runTest {
        val hit = firstHit(listOf("a", "b"), 3) { n -> if (n == "a") throw IOException("x") else "B" }
        assertEquals("B", hit)
        assertNull(firstHit(listOf("a", "b"), 3) { _ -> null })
    }

    @Test fun firstHitStartsNamesStaggered() = runTest {
        val starts = mutableListOf<Long>()
        firstHit(listOf("a", "b", "c"), 3) { _ -> starts += currentTime; null }
        assertEquals(listOf(0L, 300L, 600L), starts)
    }

    @Test fun firstHitEarlyHitSendsOnlyOneRequest() = runTest {
        val asked = mutableListOf<String>()
        assertEquals("A", firstHit(listOf("a", "b", "c"), 3) { n -> asked += n; "A" })
        assertEquals(listOf("a"), asked)
    }

    @Test fun firstHitRethrowsWhenEveryLookupThrew() = runTest {
        try { firstHit(listOf("a", "b"), 3) { n -> throw IOException(n) }; fail() } catch (e: IOException) { assertEquals("a", e.message) }
    }

    @Test fun firstHitIsNullWhenOneLookupCompletedWithoutHit() = runTest {
        assertNull(firstHit(listOf("a", "b"), 3) { n -> if (n == "a") throw IOException("x") else null })
    }
}
