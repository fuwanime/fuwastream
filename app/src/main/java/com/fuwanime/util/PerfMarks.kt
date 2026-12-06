package com.fuwanime.util

import com.fuwanime.BuildConfig
import java.util.concurrent.ConcurrentHashMap

/**
 * Wall-clock spans for work that crosses suspend points (a Trace section must begin and end on one thread).
 * Debug builds log `FuwaPerf <key> <ms>ms`; names are an API the benchmarks rely on, keep them constant.
 */
internal class PerfMarks(
    private val clockNs: () -> Long = System::nanoTime,
    private val sink: (String, Long) -> Unit = ::logPerf,
) {
    private val starts = ConcurrentHashMap<String, Long>()
    fun start(key: String) { starts[key] = clockNs() }

    /** Elapsed ms since [start], reported once; null when never started or already ended. */
    fun end(key: String): Long? = starts.remove(key)?.let { ((clockNs() - it) / 1_000_000).also { ms -> sink(key, ms) } }
}

private fun logPerf(key: String, ms: Long) {
    if (BuildConfig.DEBUG) android.util.Log.d("FuwaPerf", "$key ${ms}ms")
}

internal val perf = PerfMarks()

/** Perfetto slice around a non-suspending [block]. */
internal inline fun <T> traceSection(name: String, block: () -> T): T {
    android.os.Trace.beginSection(name)
    try { return block() } finally { android.os.Trace.endSection() }
}

/** [PerfMarks] span around a suspending [block], ended even on failure or cancellation. */
internal suspend inline fun <T> perfSpan(key: String, block: () -> T): T {
    perf.start(key)
    try { return block() } finally { perf.end(key) }
}
