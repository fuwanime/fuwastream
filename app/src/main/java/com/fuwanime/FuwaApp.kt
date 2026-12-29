package com.fuwanime

import com.fuwanime.data.manga.KomikuSource
import com.fuwanime.data.manga.KakaMangaSource
import com.fuwanime.data.manga.MangaParkSource
import com.fuwanime.data.manga.RawkumaSource
import com.fuwanime.data.manga.RoomMangaCacheStore
import com.fuwanime.data.manga.ShinigamiApi
import com.fuwanime.data.manga.ShinigamiSource
import com.fuwanime.data.manga.WebtoonSource
import com.fuwanime.data.manga.WT_REFERER
import com.fuwanime.data.manga.isWebtoonImage
import com.fuwanime.data.manga.mangaImageReferer
import com.fuwanime.data.manga.MangaDns
import com.fuwanime.data.manga.MangaSources
import com.fuwanime.data.manga.SH_API_HOST
import com.fuwanime.data.remote.RemoteSourcesStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import com.fuwanime.data.backup.BackupWorker
import com.fuwanime.data.backup.WebDavSync
import com.fuwanime.data.backup.WebDavStore
import com.fuwanime.data.backup.WebDavSyncWorker
import com.fuwanime.data.backup.BackupRepository
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okio.Path.Companion.toOkioPath
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.DownloadRepository
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.CollectionListRepository
import com.fuwanime.data.ProfileRepository
import com.fuwanime.data.manga.MangaLibrary
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.IncognitoGate
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.data.manga.MangaDownloadRepository
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.data.novel.NovelRepository
import com.fuwanime.data.novel.NovelSource
import okhttp3.HttpUrl.Companion.toHttpUrl
import com.fuwanime.data.manga.MangaChapterTranslator
import com.fuwanime.data.manga.MangaTranslator
import com.fuwanime.data.meta.AniListApi
import com.fuwanime.data.meta.AniSkipApi
import com.fuwanime.data.meta.AnimeLinkRepository
import com.fuwanime.data.meta.SkipRepository
import com.fuwanime.data.meta.UpcomingRepository
import com.fuwanime.playback.PlaybackHolder
import java.io.File
import java.util.concurrent.TimeUnit
import com.fuwanime.data.remote.AnimeApiService
import com.fuwanime.data.manga.mangaCacheClient
import com.fuwanime.data.remote.ForceCache
import com.fuwanime.data.remote.AnimekompiSource
import com.fuwanime.data.remote.KuramanimeSource
import com.fuwanime.data.remote.OtakudesuSource
import com.fuwanime.data.remote.RajadonghuaSource
import com.fuwanime.data.remote.refererBaseFor
import com.fuwanime.data.remote.NetworkStatus
import com.fuwanime.data.remote.apiCacheClient
import com.fuwanime.data.AppInstaller
import com.fuwanime.data.UpdateRepository
import com.fuwanime.data.notify.DailyDigestWorker
import com.fuwanime.data.notify.EpisodeNotifyWorker
import com.fuwanime.data.notify.ReleaseNotifyWorker
import com.fuwanime.data.notify.MangaUpdateWorker
import com.fuwanime.data.notify.AppUpdateWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.fuwanime.widget.HomeSurfaces
import okhttp3.Cache
import okhttp3.OkHttpClient

// Code contributor: Andra
/** Manual DI: one instance of each dependency for the whole process. */
class AppContainer(private val app: Application) {
    // MangaDns resolves blocked Indonesian hosts (plus fuwanime.cyou) over HTTPS; everything derived from this client inherits it.
    val httpClient: OkHttpClient = AnimeApiService.createHttpClient().newBuilder().dns(MangaDns(domains = { mangaSources.dohDomains + "fuwanime.cyou" })).build()

    /** Connectivity plus "showing cached data since"; drives the offline indicators. */
    val networkStatus = NetworkStatus().also { it.start(app) }

    /** API-only client with the 50 MB disk cache; images keep [httpClient] and Coil's own cache. */
    private val apiCache: Cache? = runCatching { Cache(app.cacheDir.resolve("api_cache"), 50L * 1024 * 1024) }.getOrNull()
    private val apiHttpClient = apiCacheClient(httpClient, apiCache, networkStatus)
    private val database = FuwaDatabase.create(app)

    /** First step of "Hapus semua data": stops jobs that would write data back. */
    suspend fun cancelDataJobs() = com.fuwanime.data.cancelDataJobs(app)

    fun apiCacheBytes(): Long = runCatching { (apiCache?.size() ?: 0L) + (mangaHttpCache?.size() ?: 0L) }.getOrDefault(0L)
    fun clearApiCaches() { runCatching { apiCache?.evictAll() }; runCatching { mangaHttpCache?.evictAll() } }

    /** Last step of "Hapus semua data": database, credential files, caches, WebView data and folder grants. */
    suspend fun wipeLocalState() {
        com.fuwanime.data.wipeLocalState(app, database, apiCache, mangaHttpCache, readerImageLoader)
        aniListSync.reload()
        accountAuthStore.clear()
    }

    val settingsStore = SettingsStore(app)
    val appLock by lazy { com.fuwanime.data.AppLock(app.getSharedPreferences("applock", android.content.Context.MODE_PRIVATE)) }
    private val incognito: IncognitoGate = { settingsStore.incognito.first() }
    val libraryRepository = LibraryRepository(database, incognito).also {
        it.onEpisodeWatched = {
            runCatching { aniListSync.requestPush() }
            if (accountAuthStore.current() != null) {
                runCatching { com.fuwanime.data.account.AccountSyncWorker.enqueueNow(app) }
            }
        }
    }
    val collectionListRepository = CollectionListRepository(database)
    /** Levelling follows the login state: a signed-in account has its own rows, guests get the device-local profile. */
    val profileRepository by lazy {
        ProfileRepository(
            database, incognito, settingsStore.customAvatarPath, settingsStore.customBorderPath,
            owner = { com.fuwanime.data.local.profileOwnerFor(accountAuthStore.state.value?.user?.id) },
            ownerFlow = accountAuthStore.state.map { com.fuwanime.data.local.profileOwnerFor(it?.user?.id) }.distinctUntilChanged(),
        )
    }
    val mangaLibrary = MangaLibrary(database, incognito)
    private val animeStack = com.fuwanime.data.AnimeStack(
        httpClient = httpClient,
        apiHttpClient = apiHttpClient,
        cacheOnly = ForceCache,
        hideMature = { settingsStore.hideMature.first() },
        order = { com.fuwanime.data.sourceOrder(settingsStore.settings.first().sourceOrder) },
        base = ::remoteBase,
        enabled = ::remoteEnabled,
    )
    private val akBase = animeStack.akBase
    val animeRepository = animeStack.repository

    /** For writes that must outlive the screen that started them (e.g. saving progress on exit). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val downloadRepository = DownloadRepository(app, database.downloadDao(), animeRepository, appScope, settingsStore)

    /** Re-renders the "Lanjutkan" shortcut and widget after history changes. */
    fun refreshHomeSurfaces() {
        appScope.launch { HomeSurfaces.refresh(app, libraryRepository) }
    }

    /** In-app update checker against GitHub Releases. */
    val updateRepository = UpdateRepository(settingsStore)

    /** Video requests get the same UA as the API but none of its JSON headers. */
    val videoHttpClient: OkHttpClient = httpClient.newBuilder().apply {
        interceptors().clear()
        // Animekompi's /api/episodes/stream proxy refuses requests that do not look like they come from its own page.
        addInterceptor { chain ->
            val req = chain.request()
            // The player sets the User-Agent itself; only Animekompi's proxy headers are added here.
            val extra = com.fuwanime.data.streamHeaders(req.url, AnimeApiService.USER_AGENT, akBase()) - "User-Agent"
            chain.proceed(if (extra.isEmpty()) req else req.newBuilder().apply { extra.forEach { (k, v) -> header(k, v) } }.build())
        }
    }.build()

    /** Downloads a release APK and opens the system installer, so updating needs no browser. */
    val appInstaller by lazy { AppInstaller(app, videoHttpClient) }

    val playbackHolder by lazy { PlaybackHolder(app, videoHttpClient) }

    /** AniList and AniSkip: no catalog User-Agent or JSON headers, and short timeouts so enrichment gives up fast. */
    val metaHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder().apply { interceptors().clear() }
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }
    /** Opt-in AniList progress push; a no-op unless a client id was built in and the user connected. */
    val aniListSync: com.fuwanime.data.sync.AniListSync by lazy {
        val linkDao = database.animeLinkDao()
        com.fuwanime.data.sync.AniListSync(
            clientId = BuildConfig.ANILIST_CLIENT_ID,
            store = com.fuwanime.data.sync.AniListAuthStore(java.io.File(app.filesDir, "anilist_auth.json")),
            client = com.fuwanime.data.sync.AniListClient(metaHttpClient),
            history = { libraryRepository.allHistory.first() },
            link = { id -> linkDao.get(id)?.takeIf { it.state == com.fuwanime.data.meta.LinkState.LINKED.name }?.let { r -> r.anilistId?.let { it to r.totalEpisodes } } },
            schedule = { com.fuwanime.data.sync.AniListSyncWorker.enqueue(app) },
            cancel = { com.fuwanime.data.sync.AniListSyncWorker.cancel(app) },
            // R6-9: no AniList pushes while incognito is on.
            incognito = incognito,
        )
    }
    val animeLinkRepository by lazy { AnimeLinkRepository(database.animeLinkDao(), AniListApi.create(metaHttpClient)) }
    /** AniList-driven "Segera Hadir" shelf and the AniList-only detail page for those titles. */
    val upcomingRepository by lazy { UpcomingRepository(AniListApi.create(metaHttpClient)) }
    val skipRepository by lazy { SkipRepository(AniSkipApi.create(metaHttpClient)) }

    /** Shinigami's API answers browser-like clients; Comix, Komiku and Webtoon share this client. */
    val mangaHttpClient: OkHttpClient by lazy {
        val base = metaHttpClient.newBuilder()
            .addInterceptor { chain ->
                // A validated remote host replaces Shinigami's compiled API host (before the header rule reads the URL).
                val req = chain.request()
                val host = remoteSources.state.value.host("sh")
                val moved = if (host != null && req.url.host == SH_API_HOST) runCatching { req.url.newBuilder().host(host).build() }.getOrNull() else null // invalid host: keep the compiled one
                chain.proceed(if (moved != null) req.newBuilder().url(moved).build() else req)
            }
            .addInterceptor { chain ->
                val req = chain.request()
                // Sources are read per request: they are built from this client.
                val extra = mangaSources.all.firstNotNullOfOrNull { it.requestHeaders(req.url).takeIf(Map<String, String>::isNotEmpty) }
                chain.proceed(if (extra == null) req else req.newBuilder().apply { extra.forEach { (k, v) -> header(k, v) } }.build())
            }
            .build()
        mangaCacheClient(base, mangaHttpCache)
    }
    /** 20 MB disk cache for manga API responses; wiped by "Hapus semua data". */
    val mangaHttpCache: Cache? by lazy { runCatching { Cache(app.cacheDir.resolve("manga_http"), 20L * 1024 * 1024) }.getOrNull() }
    /**
     * Coil's client: same as [httpClient] plus the Referer image CDNs demand. Webtoon's pstatic CDN and
     * MangaGoku's 2xstorage CDN both answer HTTP 403 without it, so thumbnails and reader pages would be blank.
     */
    val imageHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .addInterceptor { chain ->
                val req = chain.request()
                val referer = if (isWebtoonImage(req.url.toString())) WT_REFERER else mangaImageReferer(req.url.toString())
                chain.proceed(if (referer == null) req else req.newBuilder().header("Referer", referer).build())
            }
            .build()
    }
    /** Reader pages get their own disk and memory cache so a long chapter cannot evict library covers; no crossfade. Coil has no per-request disk cache, hence a second loader. */
    val readerImageLoader: ImageLoader by lazy {
        ImageLoader.Builder(app)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { imageHttpClient })) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(app, 0.15).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(app.cacheDir.resolve("reader_pages").toOkioPath())
                    .maxSizeBytes(128L * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            .build()
    }
    /** The maintainers' `sources.json`: kill switch and base-URL overrides. The saved copy loads at once; the refresh runs in the background. */
    val remoteSources by lazy { RemoteSourcesStore(app.noBackupFilesDir.resolve("sources"), metaHttpClient).also { appScope.launch { it.refresh() } } }
    private fun remoteHost(id: String): () -> String? = { remoteSources.state.value.host(id) }
    /** Anime and novel hosts: the validated override as `https://host`, else the compiled base. */
    private fun remoteBase(id: String, compiled: String): () -> String = { remoteHost(id)()?.let { "https://$it" } ?: compiled }
    private fun remoteEnabled(id: String) = remoteSources.state.value.isEnabled(id, BuildConfig.VERSION_CODE.toLong())
    /** Watch-party server host from the `nb` entry, or null while the entry is missing, disabled or has no host: the feature stays hidden. */
    private fun nobarHost(): String? = remoteSources.state.value.let { if (it.isEnabled("nb", BuildConfig.VERSION_CODE.toLong())) it.host("nb") else null }
    val nobarHostFlow: kotlinx.coroutines.flow.Flow<String?> by lazy { remoteSources.state.map { s -> if (s.isEnabled("nb", BuildConfig.VERSION_CODE.toLong())) s.host("nb") else null }.distinctUntilChanged() }
    val nobarSession by lazy {
        com.fuwanime.data.nobar.NobarSession(
            http = metaHttpClient, host = ::nobarHost, deviceId = settingsStore::nobarDeviceId,
            profile = { profileRepository.observe().first().let { it.name to it.equippedBorder } }, scope = appScope,
        )
    }
    private val shinigami by lazy { ShinigamiSource(ShinigamiApi.create(mangaHttpClient), remoteHost("sh")) }
    private val komiku by lazy { KomikuSource(mangaHttpClient, remoteHost("km")) }
    private val webtoon by lazy { WebtoonSource(mangaHttpClient) }
    private val kakaManga by lazy { KakaMangaSource(mangaHttpClient) }
    private val mangaPark by lazy { MangaParkSource(mangaHttpClient, remoteHost("mp")) }
    private val rawkuma by lazy { RawkumaSource(mangaHttpClient, mature = { !settingsStore.hideMature.first() }, remoteHost = remoteHost("rk")) }

    /** The manga source registry, built once. Order is rank order and merge order (sh, km, wt, kk, mp, rk). */
    val mangaSources by lazy { MangaSources(listOf(shinigami, komiku, webtoon, kakaManga, mangaPark, rawkuma), enabled = ::remoteEnabled) }

    val mangaRepository by lazy {
        MangaRepository(
            appLanguage = { app.resources.configuration.locales[0].language },
            shinigami = shinigami,
            komiku = komiku,
            webtoon = webtoon,
            kakaManga = kakaManga,
            mangaPark = mangaPark,
            rawkuma = rawkuma,
            sources = mangaSources,
            mature = { !settingsStore.hideMature.first() },
            store = RoomMangaCacheStore(database.mangaCacheDao()),
            httpCache = mangaHttpCache,
            onOutcome = { id, ok ->
                libraryRepository.recordSourceOutcome("manga:$id", ok)
                settingsStore.recordSourceLast(id, ok, System.currentTimeMillis())
            },
            isOnline = { networkStatus.state.value.online },
        )
    }

    val mangaDownloadDao by lazy { database.mangaDownloadDao() }

    /** Downloaded manga chapters (app-private files), fetched one at a time by MangaDownloadWorker. */
    val mangaDownloads by lazy { MangaDownloadRepository(app, mangaDownloadDao, settingsStore) }
    val novelRepository by lazy { NovelRepository(httpClient, database.novelProgressDao(), remoteBase("nv", NovelSource.BASE), { remoteEnabled("nv") }, incognito) }

    /** Manga chapter translator: ML Kit OCR on-device, text translated by Google's free endpoint. */
    val mangaTranslator: MangaChapterTranslator by lazy {
        MangaTranslator(app, videoHttpClient)
    }

    /** Daily backup file in a folder the user picked; survives an uninstall. */
    val backupRepository by lazy { BackupRepository(app, libraryRepository, settingsStore) }
    /** Own client: no catalogue headers, generous read timeout for the whole backup file, never follows redirects (the password must not leave the host). */
    val webDavSync by lazy {
        val http = metaHttpClient.newBuilder().followRedirects(false).followSslRedirects(false).readTimeout(60, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
        WebDavSync(WebDavStore(app.filesDir.resolve("webdav_auth.json")), backupRepository, libraryRepository, http)
    }

    val accountAuthStore by lazy {
        com.fuwanime.data.account.AccountAuthStore(app.filesDir.resolve("fuwa_account_auth.json"))
    }
    val accountApiClient by lazy {
        com.fuwanime.data.account.AccountApiClient(metaHttpClient, accountAuthStore)
    }
    val accountSyncRepository by lazy {
        com.fuwanime.data.account.AccountSyncRepository(accountAuthStore, accountApiClient, backupRepository)
    }
    /** Local collection list → published Fuwa Picks list mapping (SharedPreferences, no Room migration). */
    val publishedListsStore by lazy { com.fuwanime.data.community.PublishedListsStore(app) }
    /** Public Trakteer leaderboard; follows the account server URL when the user signed in to a custom one. */
    val leaderboardApi by lazy {
        com.fuwanime.data.donate.LeaderboardApi(
            metaHttpClient,
            serverUrl = { accountAuthStore.current()?.serverUrl ?: com.fuwanime.data.account.DEFAULT_ACCOUNT_SERVER_URL },
        )
    }
}

class FuwaApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    val crashStore by lazy { com.fuwanime.crash.CrashStore(noBackupFilesDir) }

    override fun onCreate() {
        super.onCreate()
        com.fuwanime.crash.installCrashHandler(crashStore)
        com.fuwanime.data.core.CoreConfigHolder.config = com.fuwanime.data.core.CoreConfig(
            userAgent = AnimeApiService.USER_AGENT,
            updateRepo = BuildConfig.UPDATE_REPO,
            debug = BuildConfig.DEBUG,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            updaterEnabled = BuildConfig.UPDATER,
        )
        container = AppContainer(this)
        // No download can be alive at process start; this clears an APK left by a crash or kill.
        container.appScope.launch(Dispatchers.IO) { File(cacheDir, "update").deleteRecursively() }
        // Loads the saved sources.json (kill switch works offline) and refreshes it in the background.
        container.appScope.launch { container.remoteSources }
        EpisodeNotifyWorker.schedule(this)
        ReleaseNotifyWorker.schedule(this)
        DailyDigestWorker.schedule(this)
        MangaUpdateWorker.schedule(this)
        AppUpdateWorker.schedule(this)
        container.appScope.launch {
            val backup = container.settingsStore.backup.first()
            if (backup.treeUri != null && backup.auto) BackupWorker.schedule(this@FuwaApp)
            if (withContext(Dispatchers.IO) { container.webDavSync.store.load().periodic }) WebDavSyncWorker.schedule(this@FuwaApp)
            if (container.accountAuthStore.current() != null) {
                com.fuwanime.data.account.AccountSyncWorker.schedulePeriodic(this@FuwaApp)
            }
        }
    }

    // Coil 3 ignores HTTP cache headers by default, matching the old respectCacheHeaders(false).
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.imageHttpClient })) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache").toOkioPath())
                .maxSizeBytes(256L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()
}
