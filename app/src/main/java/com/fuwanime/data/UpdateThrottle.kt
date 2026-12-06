package com.fuwanime.data

import com.fuwanime.data.remote.GitHubRelease
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Serves the latest release from a persisted copy for [intervalMs] after the last successful fetch.
 * The mutex makes simultaneous triggers (foreground, Beranda, worker) share one network call.
 */
class ThrottledRelease(
    private val clock: () -> Long,
    private val fetch: suspend () -> GitHubRelease?,
    private val load: suspend () -> Pair<Long, GitHubRelease>?,
    private val save: suspend (Long, GitHubRelease) -> Unit,
    private val intervalMs: Long = 60 * 60 * 1000L,
) {
    private val lock = Mutex()

    suspend fun get(force: Boolean = false): GitHubRelease? = lock.withLock {
        if (!force) {
            val cached = load()
            if (cached != null && clock() - cached.first in 0 until intervalMs) return cached.second
        }
        // Offline (null) is not stamped, so the next trigger retries.
        fetch()?.also { save(clock(), it) }
    }
}
