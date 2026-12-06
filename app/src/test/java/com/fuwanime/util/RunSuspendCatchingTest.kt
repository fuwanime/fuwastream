package com.fuwanime.util

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class RunSuspendCatchingTest {
    @Test fun catchesOrdinaryErrors() {
        val r = runSuspendCatching { throw IOException("x") }
        assertTrue(r.exceptionOrNull() is IOException)
    }

    @Test fun catchesErrorsToo() {
        val r = runSuspendCatching { throw StackOverflowError() }
        assertTrue(r.exceptionOrNull() is StackOverflowError)
    }

    @Test fun rethrowsCancellation() {
        try { runSuspendCatching { throw CancellationException("c") }; org.junit.Assert.fail() } catch (_: CancellationException) {}
    }

    @Test fun cancelledLoopStops() = runBlocking {
        var runs = 0
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            while (true) { runSuspendCatching { runs++; delay(10_000) } }
        }
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, runs)
    }
}
