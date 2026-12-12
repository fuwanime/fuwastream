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
