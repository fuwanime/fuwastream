package com.fuwanime.crash

import org.junit.Assert.assertEquals
import org.junit.Test

class GlobalExceptionHandlerTest {
    private val boom = RuntimeException("boom")

    @Test fun writesThenCallsPreviousOnce() {
        val log = mutableListOf<String>()
        GlobalExceptionHandler({ _, _ -> log += "prev" }, { _, _ -> log += "write" }).uncaughtException(Thread.currentThread(), boom)
        assertEquals(listOf("write", "prev"), log)
    }

    @Test fun previousStillCalledWhenWriteThrows() {
        var prev = 0
        GlobalExceptionHandler({ _, _ -> prev++ }, { _, _ -> error("disk full") }).uncaughtException(Thread.currentThread(), boom)
        assertEquals(1, prev)
    }

    @Test fun reentrantCrashDoesNotLoop() {
        var writes = 0
        lateinit var h: GlobalExceptionHandler
        h = GlobalExceptionHandler(null, { t, e -> writes++; h.uncaughtException(t, e) })
        h.uncaughtException(Thread.currentThread(), boom)
        assertEquals(1, writes)
    }
}
