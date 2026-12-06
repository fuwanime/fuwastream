package com.fuwanime.util

import kotlin.concurrent.thread
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

class BoundedCacheTest {
    @Test fun evictsLeastRecentlyRead() {
        val c = BoundedCache<String, Int>(2)
        c["a"] = 1; c["b"] = 2
        c["a"] // refresh a
        c["c"] = 3
        assertNull(c["b"])
        assertEquals(1, c["a"]); assertEquals(3, c["c"])
    }

    @Test fun removeDrops() {
        val c = BoundedCache<String, Int>(2)
        c["a"] = 1; c.remove("a")
        assertNull(c["a"])
    }

    @Test fun concurrentSetNeverThrows() {
        val c = BoundedCache<Int, Int>(10)
        val errors = java.util.concurrent.atomic.AtomicInteger()
        (0 until 8).map { t -> thread { try { repeat(2000) { c[it % 50 + t] = it; c[it % 7] } } catch (e: Throwable) { errors.incrementAndGet() } } }.forEach { it.join() }
        assertEquals(0, errors.get())
    }
}
