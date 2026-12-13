package com.fuwanime.desktop.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.fuwanime.util.runSuspendCatching

/** What a screen knows about one piece of remote data. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val error: Throwable) : Load<Nothing>
}

fun <T> Result<T>.toLoad(): Load<T> = fold({ Load.Ready(it) }, { Load.Failed(it) })

/** What screens already loaded during this run, so coming back to one shows it at once instead of loading again. */
class LoadCache {
    private val ready = java.util.concurrent.ConcurrentHashMap<String, Any>()
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: String): T? = ready[key] as T?
    fun put(key: String, value: Any) { ready[key] = value }
    fun drop(key: String) { ready.remove(key) }
}

/**
 * Loads [block] under [cacheKey]: a value already in [cache] is shown immediately and nothing is fetched.
 * A changed [retry] drops the cached value and loads again ("try again").
 */
@Composable
fun <T : Any> rememberLoad(cache: LoadCache, cacheKey: String, retry: Int = 0, block: suspend () -> Result<T>): State<Load<T>> =
    produceState<Load<T>>(cache.get<T>(cacheKey)?.let { Load.Ready(it) } ?: Load.Loading, cacheKey, retry) {
        if (retry > 0 && value is Load.Failed) cache.drop(cacheKey)
        val known = cache.get<T>(cacheKey)
        if (known != null) { value = Load.Ready(known); return@produceState }
        value = Load.Loading
        value = runSuspendCatching { block().getOrThrow() }.onSuccess { cache.put(cacheKey, it) }.toLoad()
    }
