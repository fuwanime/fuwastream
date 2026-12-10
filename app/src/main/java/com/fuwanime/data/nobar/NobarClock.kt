package com.fuwanime.data.nobar

/** Server-clock offset from 4-timestamp ping samples. Keeps the last 8 and trusts the one with the smallest round trip. */
class NobarClock {
    private class Sample(val rtt: Long, val offset: Long)
    private val samples = ArrayDeque<Sample>()

    val count: Int get() = samples.size

    /** Add to local time to get server time; 0 until the first sample. */
    val offsetMs: Long get() = samples.minByOrNull { it.rtt }?.offset ?: 0L

    /** [t1] client send time, [serverMs] server stamp, [t3] client receive time. */
    fun addSample(t1: Long, serverMs: Long, t3: Long) {
        val rtt = t3 - t1
        if (rtt < 0) return
        samples.addLast(Sample(rtt, serverMs - (t1 + rtt / 2)))
        if (samples.size > 8) samples.removeFirst()
    }

    fun serverNow(localMs: Long): Long = localMs + offsetMs
}
