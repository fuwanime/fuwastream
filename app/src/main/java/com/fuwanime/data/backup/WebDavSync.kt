package com.fuwanime.data.backup

import com.fuwanime.data.LibraryRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** Settings dialog and worker entry points; the sync logic itself is [syncWebDav]. */
class WebDavSync(
    val store: WebDavStore,
    private val backup: BackupRepository,
    private val library: LibraryRepository,
    private val http: OkHttpClient,
) {
    private val running = Mutex()

    /** Null when the connection works, else an error code. */
    suspend fun test(cfg: WebDavConfig): String? = guarded { WebDavClient.from(http, cfg).test() }

    /** Null on success, else an error code; the result is also saved for the Settings subtitle. */
    suspend fun run(): String? = running.withLock {
        val cfg = store.load()
        val error = guarded {
            val client = WebDavClient.from(http, cfg)
            val sync = syncWebDav(
                client,
                localEmpty = library::isEmpty,
                merge = { remote -> backup.restore(remote.copy(settings = if (cfg.syncSettings) remote.settings else emptyList())) },
                snapshot = { backup.currentBackup().let { if (cfg.syncSettings) it else it.copy(settings = emptyList()) } },
            )
            if (sync != null) throw DavException(sync)
        }
        store.update { it.copy(lastMs = if (error == null) System.currentTimeMillis() else it.lastMs, lastError = error) }
        error
    }

    private suspend fun guarded(block: suspend () -> Unit): String? = withContext(Dispatchers.IO) {
        try {
            block(); null
        } catch (e: DavException) {
            e.code
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "io:${e.message}"
        }
    }
}
