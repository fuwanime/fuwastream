package com.fuwanime.desktop

import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.AnimeStack
import com.fuwanime.data.account.CoreAccountClient
import com.fuwanime.data.streamHeaders
import com.fuwanime.desktop.player.PlayerDeps
import com.fuwanime.desktop.player.SoundMemory
import com.fuwanime.desktop.screens.ExploreHolder
import com.fuwanime.desktop.store.DesktopAccountStore
import com.fuwanime.desktop.store.DesktopAccountSync
import com.fuwanime.desktop.ui.LoadCache
import com.fuwanime.desktop.store.Library
import com.fuwanime.desktop.store.StateStore
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.fuwanime.data.core.CoreConfigHolder
import androidx.compose.runtime.mutableStateOf
import com.fuwanime.data.remote.AnimeApiService
import com.fuwanime.data.remote.DohFallbackDns
import com.fuwanime.data.remote.GitHubApi
import com.fuwanime.data.remote.RemoteSourcesStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import com.fuwanime.desktop.store.DesktopSyncStatus

/** Everything the screens share, built once per run. */
class AppGraph(dataDir: File) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val httpClient: OkHttpClient = AnimeApiService.createHttpClient().newBuilder().dns(DohFallbackDns()).build()
    val library = Library(StateStore(File(dataDir, "state.json")))
    val accountStore = DesktopAccountStore(File(dataDir, "account.json"))
    val accountClient = CoreAccountClient(
        httpClient = httpClient,
        tokens = accountStore,
        deviceName = "FuwaStream Desktop (${System.getProperty("os.name").orEmpty().take(32)})",
    )
    val accountSync = DesktopAccountSync(accountStore, accountClient, library)

    /** The maintainer's sources.json: kill switch and base-URL overrides, the same file Android reads. */
    private val remoteSources = RemoteSourcesStore(File(dataDir, "sources"), httpClient).also { scope.launch { it.refresh() } }
    private val versionCode get() = CoreConfigHolder.config.versionCode.toLong()

    private val stack = AnimeStack(
        httpClient = httpClient,
        apiHttpClient = httpClient,
        cacheOnly = null,
        hideMature = { library.hideMature },
        order = { library.order },
        base = { id, compiled -> { remoteSources.state.value.host(id)?.let { "https://$it" } ?: compiled } },
        // versionCode 0 means an unversioned dev run: nothing is switched off by "minimum version" rules.
        enabled = { id -> remoteSources.state.value.isEnabled(id, versionCode.takeIf { it > 0 } ?: Long.MAX_VALUE) },
    )
    val akBase: () -> String = stack.akBase

    /** Kept for the whole run: loaded lists (so Back does not reload them), the Explore list, and the player's volume. */
    val loads = LoadCache()
    val explore = ExploreHolder()
    val sound = SoundMemory()

    /** A newer release, looked up once per run in the background; null until known or when there is none. */
    val update = mutableStateOf<Update?>(null)

    init {
        // Auto sync: debounce local edits, pull periodically while the app runs, and sync once at startup.
        library.onChanged = {
            if (accountStore.state != null && accountSync.status != DesktopSyncStatus.Syncing) {
                debouncedSync?.cancel()
                debouncedSync = scope.launch {
                    delay(AUTO_SYNC_DEBOUNCE_MS)
                    if (accountStore.state != null && accountSync.status != DesktopSyncStatus.Syncing) accountSync.syncNow()
                }
            }
        }
        scope.launch {
            while (isActive) {
                delay(AUTO_SYNC_INTERVAL_MS)
                if (accountStore.state != null) accountSync.syncNow()
            }
        }
        scope.launch {
            val config = CoreConfigHolder.config
            update.value = updateFor(runCatching { GitHubApi.latest() }.getOrNull(), config.versionName, config.updaterEnabled && config.versionCode > 0, config.updateRepo)
        }
        if (accountStore.state != null) {
            scope.launch { accountSync.syncNow() }
        }
    }
    private var debouncedSync: Job? = null
    val repository: AnimeRepository = stack.repository

    fun playerDeps(savePosition: (Long, Long) -> Unit) = PlayerDeps(
        stream = repository::stream,
        alternate = repository::alternateStream,
        higher = repository::higherSources,
        headers = { url -> url.toHttpUrlOrNull()?.let { streamHeaders(it, CoreConfigHolder.config.userAgent, akBase()) }.orEmpty() },
        preferredQuality = { library.preferredQuality },
        savePosition = savePosition,
    )

    private companion object {
        const val AUTO_SYNC_DEBOUNCE_MS = 1_500L
        const val AUTO_SYNC_INTERVAL_MS = 10 * 60_000L
    }
}
