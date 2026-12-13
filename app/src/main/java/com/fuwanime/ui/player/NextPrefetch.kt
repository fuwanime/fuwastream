package com.fuwanime.ui.player


const val PRERESOLVE_REMAINING_MS = 90_000L
const val PRERESOLVE_MIN_PROGRESS = 0.85f
const val PRERESOLVE_TTL_MS = 8 * 60_000L
private const val SHORT_EPISODE_MS = 3 * 60_000L

/** True once the next episode's stream should be resolved in the background. Pure, so it is JVM-tested. */
fun shouldPreResolve(positionMs: Long, durationMs: Long, nextId: String?, doneFor: String?, offline: Boolean): Boolean {
    if (nextId == null || offline || nextId == doneFor || durationMs <= 0 || positionMs < 0) return false
    // Short clips: 90 s left would be most of the episode, so only the progress rule applies.
    if (durationMs < SHORT_EPISODE_MS) return positionMs.toFloat() / durationMs >= PRERESOLVE_MIN_PROGRESS
    return durationMs - positionMs <= PRERESOLVE_REMAINING_MS
}

/** A stream resolved ahead of time; stream URLs carry expiring tokens, hence the TTL. */
class PreResolved<T>(val key: String, val value: T, val atMs: Long) {
    fun fresh(now: Long, key: String) = this.key == key && now - atMs in 0 until PRERESOLVE_TTL_MS
}

