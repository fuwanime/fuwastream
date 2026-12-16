package com.fuwanime.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.data.account.CoreAccountOutcome
import com.fuwanime.desktop.player.PlayerScreen
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.account_status_never
import com.fuwanime.desktop.res.account_status_synced
import com.fuwanime.desktop.res.account_status_syncing
import com.fuwanime.desktop.res.desktop_export_done
import com.fuwanime.desktop.res.desktop_import_done
import com.fuwanime.desktop.res.desktop_import_invalid
import com.fuwanime.desktop.res.desktop_import_too_new
import com.fuwanime.desktop.screens.AccountView
import com.fuwanime.desktop.screens.DetailScreen
import com.fuwanime.desktop.screens.ExploreScreen
import com.fuwanime.desktop.screens.HomeScreen
import com.fuwanime.desktop.screens.LibraryContent
import com.fuwanime.desktop.screens.ScheduleScreen
import com.fuwanime.desktop.screens.SettingsActions
import com.fuwanime.desktop.screens.SettingsContent
import com.fuwanime.desktop.screens.SettingsView
import com.fuwanime.desktop.shell.Navigator
import com.fuwanime.desktop.shell.Screen
import com.fuwanime.desktop.shell.TopBar
import com.fuwanime.desktop.store.DesktopSyncStatus
import com.fuwanime.desktop.store.ImportResult
import com.fuwanime.desktop.store.awaitDesktopGoogleLoginCode
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.theme.FuwaTheme
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val systemLocale: Locale = Locale.getDefault()

/** "" follows the system. Indonesian is the app's base language, so "id" simply has no translation folder. */
fun localeFor(tag: String): Locale = if (tag.isBlank()) systemLocale else Locale.forLanguageTag(tag)

/** The window's content: the top bar over the current screen. [graph] is null only in layout tests. */
@Composable
fun App(graph: AppGraph? = null, nav: Navigator = remember { Navigator() }, fullscreen: Boolean = false, onFullscreen: (Boolean) -> Unit = {}) {
    val language = graph?.library?.language.orEmpty()
    Locale.setDefault(localeFor(language))
    // A new language redraws everything, so no screen keeps text in the old one.
    key(language) {
        FuwaTheme { Shell(graph, nav, fullscreen, onFullscreen) }
    }
}

@Composable
private fun Shell(graph: AppGraph?, nav: Navigator, fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    var query by remember { mutableStateOf("") }
    val screen = nav.current
    val library = graph?.library
    // The player owns the whole window: no top bar, and leaving it always leaves fullscreen too.
    if (screen is Screen.Player && graph != null && library != null) {
        val scope = rememberCoroutineScope()
        key(screen.episode.id) {
            // Read once: the saved position must not move the player while it plays.
            val startMs = remember { library.historyOf(screen.episode.id)?.takeIf { !it.isFinished }?.positionMs ?: 0L }
            val deps = remember { graph.playerDeps { pos, dur -> library.saveProgress(screen.anime, screen.episode, pos, dur) } }
            PlayerScreen(
                deps = deps, episode = screen.episode, title = screen.anime.title, startMs = startMs,
                fullscreen = fullscreen, onFullscreen = onFullscreen,
                onNext = {
                    scope.launch {
                        val next = runCatching { graph.repository.adjacentEpisode(screen.anime.id, screen.episode, newer = true) }.getOrNull()
                        // The lookup takes a moment: if the user left this episode meanwhile, they stay where they went.
                        if (next != null && nav.current == screen) { nav.back(); nav.go(Screen.Player(screen.anime, next)) }
                    }
                },
                onBack = { onFullscreen(false); nav.back() },
                autoNext = library.autoPlayNext,
                sound = graph.sound,
            )
        }
        return
    }
    // Each screen on the back stack keeps its scroll position and what it had loaded, so Back finds a list as it was left.
    val saved = rememberSaveableStateHolder()
    saved.SaveableStateProvider(screen.toString()) {
        val listState = rememberLazyListState()
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
        Column(Modifier.fillMaxSize().background(Fuwa.ground)) {
            TopBar(
                active = nav.root, scrolled = scrolled, query = query,
                // Typing anywhere is a search: it lands on Explore.
                onQuery = { query = it; if (nav.current != Screen.Explore) nav.go(Screen.Explore) },
                onOpen = { if (it != Screen.Explore) query = ""; nav.go(it) },
                accountUsername = graph?.accountStore?.state?.user?.username,
            )
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val repo = graph?.repository
                fun open(anime: Anime) { repo?.prime(anime); nav.go(Screen.Detail(anime.id)) }
                when {
                    repo == null || library == null -> Placeholder(screen)
                    screen == Screen.Home -> HomeScreen(
                        repo, graph.loads, library.continueWatching(), listState,
                        notice = graph.update.value?.let { u -> { UpdateNotice(u, ::openInBrowser) } },
                        onResume = { h ->
                            // Back from the player lands on the title's page, not on Home.
                            val anime = Anime(h.animeId, h.animeTitle, poster = h.animePoster, cover = h.animeCover)
                            repo.prime(anime); nav.go(Screen.Detail(h.animeId)); nav.go(Screen.Player(anime, Episode(h.episodeId, h.episodeNumber, h.episodeTitle)))
                        },
                        onOpen = ::open,
                    )
                    screen == Screen.Explore -> ExploreScreen(repo, graph.explore, query, listState, onClearQuery = { query = "" }, onOpen = ::open)
                    screen == Screen.Schedule -> ScheduleScreen(repo, graph.loads, library.favoriteIds, listState, onOpen = ::open)
                    screen == Screen.Library -> LibraryContent(
                        library.history, library.favorites, listState,
                        onOpen = { nav.go(Screen.Detail(it)) }, onRemoveHistory = library::removeHistory, onRemoveFavorite = library::removeFavorite,
                    )
                    screen == Screen.Settings -> Settings(graph, listState)
                    screen is Screen.Detail -> DetailScreen(
                        repo, graph.loads, screen.animeId, library.watchedIds(screen.animeId), isFavorite = screen.animeId in library.favoriteIds, listState,
                        onFavorite = library::toggleFavorite, onPlay = { anime, e -> nav.go(Screen.Player(anime, e)) },
                    )
                    else -> Placeholder(screen)
                }
            }
        }
    }
}

@Composable
private fun Settings(graph: AppGraph, listState: androidx.compose.foundation.lazy.LazyListState) {
    val library = graph.library
    val auth = graph.accountStore.state
    val syncStatus = graph.accountSync.status
    var notice by remember { mutableStateOf<StringResource?>(null) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var recoveryCode by remember { mutableStateOf<String?>(null) }
    var accountBusy by remember { mutableStateOf(false) }

    val syncText = when (syncStatus) {
        DesktopSyncStatus.Syncing -> stringResource(Res.string.account_status_syncing)
        is DesktopSyncStatus.Error -> syncStatus.message
        is DesktopSyncStatus.Success -> "${stringResource(Res.string.account_status_synced)} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(syncStatus.syncedAt))}"
        DesktopSyncStatus.Idle -> if ((auth?.lastSyncedAt ?: 0L) > 0L) {
            "${stringResource(Res.string.account_status_synced)} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(auth!!.lastSyncedAt))}"
        } else {
            stringResource(Res.string.account_status_never)
        }
    }

    SettingsContent(
        SettingsView(
            quality = library.preferredQuality, order = library.order, autoPlayNext = library.autoPlayNext, hideMature = library.hideMature,
            language = library.language, version = AppVersion.load().name, notice = notice?.let { stringResource(it) },
            account = AccountView(
                username = auth?.user?.username,
                email = auth?.user?.email,
                syncStatusText = syncText,
                syncing = accountBusy || syncStatus == DesktopSyncStatus.Syncing,
                error = accountError,
                recoveryCode = recoveryCode,
            ),
        ),
        SettingsActions(
            onQuality = library::setPreferredQuality, onOrder = library::setOrder, onResetOrder = library::resetOrder,
            onAutoPlayNext = library::setAutoPlayNext, onHideMature = library::setHideMature, onLanguage = library::setLanguage,
            onExport = {
                chooseFile(save = true, suggestedName = "fuwanime-backup.json")?.let { file ->
                    runCatching { file.writeText(library.exportJson()) }.onSuccess { notice = Res.string.desktop_export_done }
                }
            },
            onImport = {
                chooseFile(save = false)?.let { file ->
                    // A backup is small; anything huge is not one, and is refused before it is read into memory.
                    val json = file.takeIf { it.length() <= MAX_BACKUP_BYTES }?.let { runCatching { it.readText() }.getOrNull() }
                    notice = when (json?.let(library::importJson) ?: ImportResult.Invalid) {
                        ImportResult.Done -> Res.string.desktop_import_done
                        ImportResult.TooNew -> Res.string.desktop_import_too_new
                        ImportResult.Invalid -> Res.string.desktop_import_invalid
                    }
                }
            },
            onClearHistory = library::clearHistory,
            onAccountLogin = { identifier, password ->
                if (accountBusy || identifier.isBlank() || password.isBlank()) return@SettingsActions
                accountError = null
                accountBusy = true
                graph.scope.launch {
                    val res = graph.accountSync.loginAndSync(identifier, password)
                    accountBusy = false
                    if (res is CoreAccountOutcome.Error) accountError = res.message
                }
            },
            onAccountRegister = { username, email, password ->
                if (accountBusy || username.isBlank() || password.length < 8) return@SettingsActions
                accountError = null
                accountBusy = true
                graph.scope.launch {
                    val res = graph.accountSync.registerAndSync(username, email.takeIf { it.isNotBlank() }, password)
                    accountBusy = false
                    when (res) {
                        is CoreAccountOutcome.Ok -> recoveryCode = res.data
                        is CoreAccountOutcome.Error -> accountError = res.message
                    }
                }
            },
            onAccountGoogleLogin = {
                if (accountBusy) return@SettingsActions
                accountError = null
                accountBusy = true
                graph.scope.launch {
                    val deviceName = "FuwaStream Desktop (${System.getProperty("os.name").orEmpty().take(32)})"
                    val code = awaitDesktopGoogleLoginCode(deviceName = deviceName, openBrowser = ::openInBrowser)
                    if (code.isNullOrBlank()) {
                        accountBusy = false
                        accountError = "Google sign-in timed out or was cancelled"
                        return@launch
                    }
                    val res = graph.accountSync.loginWithGoogleCode(code)
                    accountBusy = false
                    if (res is CoreAccountOutcome.Error) accountError = res.message
                }
            },
            onAccountSync = {
                graph.scope.launch { graph.accountSync.syncNow() }
            },
            onAccountLogout = {
                recoveryCode = null
                accountError = null
                graph.scope.launch { graph.accountSync.logout() }
            },
            onDismissRecoveryCode = { recoveryCode = null },
        ),
        listState,
    )
}

private const val MAX_BACKUP_BYTES = 64L * 1024 * 1024

/** Shown only in layout tests, where no data is wired. */
@Composable
private fun Placeholder(screen: Screen) {
    Text(screen::class.simpleName.orEmpty(), color = Fuwa.meta, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
}
