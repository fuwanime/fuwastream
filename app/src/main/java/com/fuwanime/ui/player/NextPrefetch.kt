package com.fuwanime.ui.player

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext

const val PRERESOLVE_REMAINING_MS = 90_000L
const val PRERESOLVE_MIN_PROGRESS = 0.85f
const val PRERESOLVE_TTL_MS = 8 * 60_000L
private const val SHORT_EPISODE_MS = 3 * 60_000L

/** True once the next episode's stream should be resolved in the background. Pure, so it is JVM-tested. */
fun shouldPreResolve(positionMs: Long, durationMs: Long, nextId: String?, doneFor: String?, offline: Boolean): Boolean {
    if (nextId == null || offline || nextId == doneFor || durationMs <= 0 || positionMs < 0) return false
    val progress = positionMs.toFloat() / durationMs
    // Short clips: 90 s left would be most of the episode, so only the progress rule applies.
    val nearEnd = durationMs >= SHORT_EPISODE_MS && durationMs - positionMs <= PRERESOLVE_REMAINING_MS
    return nearEnd || progress >= PRERESOLVE_MIN_PROGRESS
}

/** A stream resolved ahead of time; stream URLs carry expiring tokens, hence the TTL. */
class PreResolved<T>(val key: String, val value: T, val atMs: Long) {
    fun fresh(now: Long, key: String) = this.key == key && now - atMs in 0 until PRERESOLVE_TTL_MS
}

/**
 * Runs all [branches] at once and returns the first non-null result (ties go to the earlier branch),
 * cancelling the rest. Branches that throw or return null are ignored; null after [timeoutMs] or when none succeed.
 */
suspend fun <T : Any> firstSuccess(timeoutMs: Long, vararg branches: suspend () -> T?): T? = withTimeoutOrNull(timeoutMs) {
    coroutineScope {
        val pending: MutableList<Deferred<T?>> = branches.map { b ->
            async { try { b() } catch (e: CancellationException) { throw e } catch (e: Exception) { null } }
        }.toMutableList()
        while (pending.isNotEmpty()) {
            val (done, value) = select<Pair<Deferred<T?>, T?>> { pending.forEach { d -> d.onAwait { d to it } } }
            if (value != null) {
                coroutineContext.cancelChildren()
                return@coroutineScope value
            }
            pending.remove(done)
        }
        null
    }
}
