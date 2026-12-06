package com.fuwanime.data.manga

import com.fuwanime.util.runSuspendCatching
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.coroutines.coroutineContext

/**
 * Shares one in-flight [block] per key. The work runs in [scope], not in the first caller's, so a caller
 * that leaves does not cancel it for the others. Entries are dropped on completion: failures are not cached.
 * shortcut: no ref-counted cancel, an abandoned request runs to completion; upgrade if profiling shows waste.
 */
internal class Coalescer<K : Any, V>(private val scope: CoroutineScope) {
    private val inFlight = ConcurrentHashMap<K, Deferred<V>>()

    suspend fun get(key: K, block: suspend () -> V): V {
        val fresh = scope.async(start = CoroutineStart.LAZY) { block() }
        val shared = inFlight.putIfAbsent(key, fresh) ?: fresh.also {
            it.invokeOnCompletion { _ -> inFlight.remove(key, it) }
            it.start()
        }
        if (shared !== fresh) fresh.cancel()
        return shared.await()
    }
}

/**
 * Runs [lookup] for the first [limit] distinct names, name i starting [staggerMs] * i after the first so a hit on an
 * early name usually costs one request (parallel bursts get Cloudflare-throttled). Returns the hit of the earliest
 * name that has one; null means "searched, no match". Rethrows when every lookup threw.
 */
internal suspend fun <T : Any> firstHit(
    names: List<String>, limit: Int, staggerMs: Long = 300, lookup: suspend (String) -> T?,
): T? = coroutineScope {
    val jobs = names.filter { it.isNotBlank() }.distinct().take(limit)
        .mapIndexed { i, n -> async { delay(i * staggerMs); runSuspendCatching { lookup(n) } } }
    var error: Throwable? = null
    var completed = false
    for (job in jobs) {
        val r = job.await()
        r.getOrNull()?.let { hit -> coroutineContext.cancelChildren(); return@coroutineScope hit }
        if (r.isSuccess) completed = true else if (error == null) error = r.exceptionOrNull()
    }
    if (!completed) error?.let { throw it }
    null
}
