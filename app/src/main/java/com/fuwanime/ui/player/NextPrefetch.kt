package com.fuwanime.ui.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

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

/**
 * Runs all [branches] at once and returns the result of the first branch, in the given order, that succeeds:
 * a later branch wins only once every earlier one has thrown or returned null, so speed never overrides priority
 * (#135: the quick catalogue served video from a slow host). At [timeoutMs] the best finished result is returned,
 * so a hung first branch still falls back. The rest are cancelled; null when none succeed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
suspend fun <T : Any> firstByPriority(timeoutMs: Long, vararg branches: suspend () -> T?): T? {
    if (branches.isEmpty()) return null
    val done = List(branches.size) { CompletableDeferred<T?>() }
    // Detached scope: a loser stuck in a blocking execute() ignores cancellation, and joining it would break the cap.
    val scope = CoroutineScope(currentCoroutineContext().minusKey(Job) + SupervisorJob())
    branches.forEachIndexed { i, b ->
        scope.launch {
            done[i].complete(try { b() } catch (e: CancellationException) { throw e } catch (e: Exception) { null })
        }
    }
    return try {
        withTimeoutOrNull(timeoutMs) { done.firstNotNullOfOrNull { it.await() } }
            ?: done.firstNotNullOfOrNull { if (it.isCompleted) it.getCompleted() else null }
    } finally { scope.cancel() }
}
