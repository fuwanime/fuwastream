package com.fuwanime.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashFormatTest {
    private fun report(stack: String) = CrashReport(0L, "2.14.0", 42014000, 35, "Google Pixel", "arm64-v8a", "main", stack)

    @Test fun headerFields() {
        val t = report("trace").format()
        listOf("App: 2.14.0 (42014000)", "Android: 35", "Device: Google Pixel", "ABI: arm64-v8a", "Thread: main", "trace").forEach { assertTrue(it, it in t) }
    }

    @Test fun stackCappedAtSixtyFramesAndThreeCauses() {
        fun deep(n: Int, cause: Throwable? = null) = RuntimeException("e$n", cause).also { it.stackTrace = Array(100) { i -> StackTraceElement("C", "m$i", "F.kt", i) } }
        val s = stackText(deep(1, deep(2, deep(3, deep(4)))))
        assertEquals(3 * 60, s.lines().count { it.startsWith("\tat ") })
        assertTrue("Caused by: java.lang.RuntimeException: e3" in s)
        assertTrue("e4" !in s)
    }

    @Test fun wholeTextCappedAt16Kb() = assertTrue(report("x".repeat(100_000)).format().length <= CRASH_MAX_CHARS)
}
