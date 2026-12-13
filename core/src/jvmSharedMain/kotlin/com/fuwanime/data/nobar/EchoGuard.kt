package com.fuwanime.data.nobar

/** Marks player changes made by the sync loop itself, so the listener does not broadcast them back as if the user did them. */
class EchoGuard(private val now: () -> Long = System::currentTimeMillis, private val windowMs: Long = 1_500) {
    @Volatile private var until = 0L
    fun mark() { until = now() + windowMs }
    val active: Boolean get() = now() < until
}
