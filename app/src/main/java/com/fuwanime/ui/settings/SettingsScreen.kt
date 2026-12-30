package com.fuwanime.ui.settings

import androidx.compose.ui.Alignment
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material.icons.rounded.Explicit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.res.Resources
import androidx.compose.ui.res.stringResource
import com.fuwanime.R
import com.fuwanime.data.local.BackupPrefs
import com.fuwanime.data.backup.BackupWorker
import com.fuwanime.data.backup.BackupRepository
import com.fuwanime.data.backup.BackupOutcome
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Autorenew
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.provider.DocumentsContract
import android.net.Uri
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import com.fuwanime.ui.components.readableWidth
import com.fuwanime.ui.components.frostedStyle
import dev.chrisbanes.haze.hazeSource
import com.fuwanime.ui.components.frosted
import dev.chrisbanes.haze.HazeState
import android.os.Build
import android.Manifest
import android.app.Activity
import androidx.compose.material.icons.rounded.Language
import com.fuwanime.util.currentLanguageTag
import com.fuwanime.util.setAppLanguage
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import com.fuwanime.data.APP_LOCK_GRACE_OPTIONS
import com.fuwanime.ui.lock.LocalAppLock
import com.fuwanime.ui.lock.LocalAppLockAuth
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import com.fuwanime.ui.components.FuwaSnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.BuildConfig
import com.fuwanime.FuwaApp
import com.fuwanime.data.DownloadRepository
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.manga.MangaDownloadRepository
import com.fuwanime.data.local.AppSettings
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.data.local.ThemeMode
import com.fuwanime.data.notify.DailyDigestWorker
import com.fuwanime.data.notify.EpisodeNotifier
import com.fuwanime.data.notify.EpisodeNotifyWorker
import com.fuwanime.data.notify.NotificationAccess
import com.fuwanime.data.notify.ReleaseNotifyWorker
import com.fuwanime.data.notify.MangaUpdateWorker
import com.fuwanime.data.notify.AppUpdateWorker
import com.fuwanime.data.notify.notificationAccess
import com.fuwanime.data.notify.openNotificationSettings
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    val store: SettingsStore,
    private val library: LibraryRepository,
    private val downloads: DownloadRepository,
    private val mangaDownloads: MangaDownloadRepository,
    val backup: BackupRepository,
    val webDav: com.fuwanime.data.backup.WebDavSync,
    private val refreshHomeSurfaces: () -> Unit = {},
    private val cancelJobs: suspend () -> Unit = {},
    private val wipeLocalState: suspend () -> Unit = {},
) : ViewModel() {
    val backupPrefs: StateFlow<BackupPrefs?> = store.backup.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val settings: StateFlow<AppSettings> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun update(block: suspend SettingsStore.() -> Unit) = viewModelScope.launch { store.block() }
    fun clearHistory() = viewModelScope.launch { library.clearHistory() }
    fun clearSearches() = viewModelScope.launch { library.clearSearches() }

    /**
     * Deletes everything local: jobs are cancelled first, downloads are cleared while their rows still exist,
     * then database, preferences (age confirmation kept), credentials, caches, WebView data and folder grants.
     * The user's own backup file in their picked folder is never deleted.
     */
    fun deleteAllData(onDone: () -> Unit = {}) = viewModelScope.launch {
        cancelJobs()
        downloads.clearAll()
        mangaDownloads.clearAll()
        store.clearUserData()
        wipeLocalState()
        refreshHomeSurfaces()
        onDone()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsRoute(onBack: () -> Unit, onOpenLegal: (String) -> Unit, onOpenProfile: () -> Unit, onOpenSourceStatus: () -> Unit = {}, onOpenStorage: () -> Unit = {}, onQrSend: () -> Unit = {}, onQrReceive: () -> Unit = {}, onOpenLeaderboard: () -> Unit = {}) {
    val vm: SettingsViewModel = fuwaViewModel { c, _ ->
        SettingsViewModel(c.settingsStore, c.libraryRepository, c.downloadRepository, c.mangaDownloads, c.backupRepository, c.webDavSync, c::refreshHomeSurfaces, c::cancelDataJobs, c::wipeLocalState)
    }
    val s by vm.settings.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var showWhatsNew by remember { mutableStateOf(false) }
    var showSourceOrder by remember { mutableStateOf(false) }
    val backupPrefs by vm.backupPrefs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val res = context.resources
    val say: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    val aniList = remember { (context.applicationContext as FuwaApp).container.aniListSync }
    val aniListUser by aniList.account.collectAsStateWithLifecycle()
    var notifyAccess by remember { mutableStateOf(notificationAccess(context)) }
    // Re-check after the user returns from the Android notification settings.
    LifecycleResumeEffect(Unit) {
        notifyAccess = notificationAccess(context)
        onPauseOrDispose { }
    }
    var pendingNotifyEnable by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingNotifyEnable
        pendingNotifyEnable = null
        notifyAccess = notificationAccess(context)
        if (granted) {
            action?.invoke()
        } else {
            scope.launch {
                val result = snackbar.showSnackbar(
                    message = res.getString(R.string.mine_notify_permission_denied),
                    actionLabel = res.getString(R.string.mine_notify_open_settings),
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) openNotificationSettings(context)
            }
        }
    }
    val enableNotifications: (() -> Unit) -> Unit = { action ->
        when (notifyAccess) {
            NotificationAccess.GRANTED -> action()
            NotificationAccess.PERMISSION_MISSING -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    pendingNotifyEnable = action
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    action()
                }
            }
            NotificationAccess.APP_BLOCKED, NotificationAccess.CHANNEL_BLOCKED -> {
                action()
                openNotificationSettings(context)
                scope.launch {
                    snackbar.showSnackbar(
                        res.getString(
                            if (notifyAccess == NotificationAccess.CHANNEL_BLOCKED) R.string.mine_notify_channel_blocked_desc
                            else R.string.mine_notify_blocked_desc,
                        ),
                    )
                }
            }
        }
    }
    val sendTestNotification: () -> Unit = {
        val sent = EpisodeNotifier(context).notifyTest()
        say(res.getString(if (sent) R.string.mine_notify_test_sent else R.string.mine_notify_test_blocked))
    }
    val restore = rememberRestoreFlow(vm.backup, onRestored = {}, onMessage = say)
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Keep access across reboots; without this the daily worker loses the folder.
        val granted = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.isSuccess
        if (!granted) {
            say(res.getString(R.string.mine_backup_folder_unusable))
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            vm.store.setBackupTree(uri.toString())
            if (vm.store.backup.first().auto) BackupWorker.schedule(context)
            say(backupMessage(res, vm.backup.backupNow()))
        }
    }

    val pickDownloadFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // The move happens later in the background, so access must survive restarts.
        val granted = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.isSuccess
        if (!granted) say(res.getString(R.string.mine_backup_folder_unusable))
        else scope.launch { vm.store.setDownloadFolder(uri.toString()) }
    }
    var showWebDav by remember { mutableStateOf(false) }
    var webDavCfg by remember { mutableStateOf(com.fuwanime.data.backup.WebDavConfig()) }
    val reloadWebDav = { scope.launch { webDavCfg = withContext(Dispatchers.IO) { vm.webDav.store.load() } }; Unit }
    LaunchedEffect(Unit) { reloadWebDav() }
    if (showWebDav) WebDavDialog(vm.webDav, onDismiss = { showWebDav = false }, onChanged = { reloadWebDav() }, say = say)
    var chooseLocation by remember { mutableStateOf(false) }
    if (chooseLocation) {
        AlertDialog(
            onDismissRequest = { chooseLocation = false },
            title = { Text(stringResource(R.string.mine_download_location)) },
            text = {
                Column {
                    Text(stringResource(R.string.mine_download_location_desc))
                    val ask = s.downloadAsk
                    Row(Modifier.fillMaxWidth().clickable { scope.launch { vm.store.setDownloadAsk(!ask) } }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = ask, onCheckedChange = { scope.launch { vm.store.setDownloadAsk(it) } })
                        Text(stringResource(R.string.mine_download_ask))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { chooseLocation = false; pickDownloadFolder.launch(null) }) { Text(stringResource(R.string.mine_download_location_pick)) } },
            dismissButton = { TextButton(onClick = { chooseLocation = false; scope.launch { vm.store.setDownloadFolder(null) } }) { Text(stringResource(R.string.mine_download_location_app)) } },
        )
    }

    val hazeState = remember { HazeState() }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.mine_settings)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.mine_back)) } },
                scrollBehavior = scrollBehavior,
                // Transparent so the frosted layer shows the list scrolling underneath.
                colors = TopAppBarDefaults.largeTopAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
                modifier = Modifier.frosted(hazeState),
            )
        },
        snackbarHost = { FuwaSnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxHeight().readableWidth().hazeSource(hazeState),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 32.dp),
        ) {
            item { ActionRow(Icons.Rounded.Person, stringResource(R.string.profile_title), stringResource(R.string.profile_settings_desc), onOpenProfile) }
            item { Group(stringResource(R.string.mine_group_display)) }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Icon(Icons.Rounded.DarkMode, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 16.dp, start = 8.dp))
                        Text(stringResource(R.string.mine_theme), style = MaterialTheme.typography.bodyLarge)
                    }
                    SingleChoiceSegmentedButtonRow(Modifier.padding(top = 12.dp)) {
                        val modes = listOf(ThemeMode.SYSTEM to stringResource(R.string.mine_theme_system), ThemeMode.LIGHT to stringResource(R.string.mine_theme_light), ThemeMode.DARK to stringResource(R.string.mine_theme_dark))
                        modes.forEachIndexed { i, (mode, label) ->
                            SegmentedButton(
                                selected = s.themeMode == mode,
                                onClick = { vm.update { setThemeMode(mode) } },
                                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                            ) { Text(label) }
                        }
                    }
                }
            }
            item {
                var languageTag by remember { mutableStateOf(currentLanguageTag(context)) }
                // Language names stay in their own language on purpose.
                val languages = listOf(null to stringResource(R.string.mine_language_system), "id" to "Bahasa Indonesia", "ms" to "Bahasa Melayu", "en" to "English", "zh-CN" to "中文（简体）")
                ChoiceRow(Icons.Rounded.Language, stringResource(R.string.mine_language), languages.map { it.first }, languageTag, { tag -> languages.first { it.first == tag }.second }) { tag ->
                    languageTag = tag
                    (context as? Activity)?.let { setAppLanguage(it, tag) }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                item {
                    SwitchRow(Icons.Rounded.Palette, stringResource(R.string.mine_dynamic_color), stringResource(R.string.mine_dynamic_color_desc), s.dynamicColor) {
                        vm.update { setDynamicColor(it) }
                    }
                }
            }
            item {
                SwitchRow(Icons.Rounded.Contrast, stringResource(R.string.mine_amoled), stringResource(R.string.mine_amoled_desc), s.amoledBlack) {
                    vm.update { setAmoledBlack(it) }
                }
                SwitchRow(Icons.Rounded.BlurOff, stringResource(R.string.mine_reduce_transparency), stringResource(R.string.mine_reduce_transparency_desc), s.reduceTransparency) {
                    vm.update { setReduceTransparency(it) }
                }
            }

            item { Group(stringResource(R.string.mine_group_content)) }
            item {
                val hideMature by vm.store.hideMature.collectAsStateWithLifecycle(true)
                SwitchRow(
                    Icons.Rounded.VisibilityOff,
                    stringResource(R.string.mine_hide_mature),
                    stringResource(R.string.mine_hide_mature_desc),
                    hideMature,
                ) { vm.update { setHideMature(it) } }
            }

            item {
                val incognito by vm.store.incognito.collectAsStateWithLifecycle(false)
                SwitchRow(
                    Icons.Rounded.VisibilityOff,
                    stringResource(R.string.incognito_title),
                    stringResource(R.string.incognito_desc) + "\n" + stringResource(R.string.incognito_note),
                    incognito,
                ) { vm.update { setIncognito(it) } }
            }

            item { Group(stringResource(R.string.mine_group_player)) }
            item {
                val qualityLabels = mapOf(
                    "auto" to stringResource(R.string.mine_quality_auto),
                    "data_saver" to stringResource(R.string.mine_quality_data_saver),
                    "best" to stringResource(R.string.mine_quality_best),
                    "manual" to stringResource(R.string.mine_quality_manual),
                )
                ChoiceRow(
                    Icons.Rounded.HighQuality,
                    stringResource(R.string.mine_quality_mode),
                    listOf("auto", "data_saver", "best", "manual"),
                    s.qualityMode,
                    { mode -> qualityLabels[mode] ?: qualityLabels.getValue("auto") },
                ) { vm.update { setQualityMode(it) } }
            }
            item {
                ChoiceRow(Icons.Rounded.HighQuality, stringResource(R.string.mine_default_quality), listOf(360, 480, 720, 1080, 1440, 2160), s.preferredQuality, { "${it}p" }) {
                    vm.update { setPreferredQuality(it) }
                }
            }
            item {
                ChoiceRow(
                    Icons.Rounded.SignalCellularAlt,
                    stringResource(R.string.mine_mobile_quality),
                    listOf(0, 360, 480, 720, 1080),
                    s.mobileDataQuality,
                    { if (it == 0) res.getString(R.string.mine_follow_default) else "${it}p" },
                ) {
                    vm.update { setMobileDataQuality(it) }
                }
            }
            item {
                ActionRow(
                    Icons.Rounded.Reorder,
                    stringResource(R.string.mine_source_order),
                    com.fuwanime.data.sourceOrder(s.sourceOrder).joinToString(" › ") { SOURCE_NAMES.getValue(it) },
                ) { showSourceOrder = true }
            }
            item {
                SwitchRow(Icons.Rounded.SkipNext, stringResource(R.string.mine_autoplay), stringResource(R.string.mine_autoplay_desc), s.autoPlayNext) {
                    vm.update { setAutoPlayNext(it) }
                }
            }
            item {
                SwitchRow(Icons.Rounded.PictureInPictureAlt, stringResource(R.string.mine_auto_pip), stringResource(R.string.mine_auto_pip_desc), s.autoPip) {
                    vm.update { setAutoPip(it) }
                }
            }
            item {
                SwitchRow(Icons.Rounded.Headphones, stringResource(R.string.mine_bg_audio), stringResource(R.string.mine_bg_audio_desc), s.backgroundAudio) {
                    vm.update { setBackgroundAudio(it) }
                }
            }
            item {
                SwitchRow(
                    Icons.Rounded.FastForward,
                    stringResource(R.string.mine_skip_op),
                    stringResource(R.string.mine_skip_op_desc),
                    s.autoSkipOp,
                ) {
                    vm.update { setAutoSkipOp(it) }
                }
            }
            item {
                SwitchRow(
                    Icons.Rounded.FastForward,
                    stringResource(R.string.mine_jump85),
                    stringResource(R.string.mine_jump85_desc),
                    s.jumpAheadButton,
                ) {
                    vm.update { setJumpAheadButton(it) }
                }
            }
            item {
                ChoiceRow(Icons.Rounded.TouchApp, stringResource(R.string.mine_double_tap), listOf(5, 10, 15, 30), s.doubleTapSeekSeconds, { res.getString(R.string.mine_seconds_short, it) }) {
                    vm.update { setDoubleTapSeekSeconds(it) }
                }
            }

            item { Group(stringResource(R.string.mine_group_notifications)) }
            if (notifyAccess != NotificationAccess.GRANTED) {
                item {
                    NotificationBlockedCard(
                        title = stringResource(
                            if (notifyAccess == NotificationAccess.CHANNEL_BLOCKED) R.string.mine_notify_channel_blocked_title
                            else R.string.mine_notify_blocked_title,
                        ),
                        subtitle = stringResource(
                            if (notifyAccess == NotificationAccess.CHANNEL_BLOCKED) R.string.mine_notify_channel_blocked_desc
                            else R.string.mine_notify_blocked_desc,
                        ),
                        action = stringResource(
                            if (notifyAccess == NotificationAccess.PERMISSION_MISSING) R.string.mine_notify_grant
                            else R.string.mine_notify_open_settings,
                        ),
                        onAction = { enableNotifications {} },
                    )
                }
            }
            item {
                SwitchRow(
                    Icons.Rounded.NotificationsActive,
                    stringResource(R.string.mine_notify_new),
                    stringResource(R.string.mine_notify_new_desc),
                    s.notifyNewEpisodes,
                ) { enabled ->
                    if (enabled) enableNotifications { vm.update { setNotifyNewEpisodes(true) } }
                    else vm.update { setNotifyNewEpisodes(false) }
                }
            }
            item {
                // Digest sits above the per-title switches on purpose: it is the recommended way to
                // stay informed without a ping per show.
                SwitchRow(
                    Icons.Rounded.MarkEmailRead,
                    stringResource(R.string.mine_notify_digest),
                    stringResource(R.string.mine_notify_digest_desc),
                    s.notifyDailyDigest,
                ) { enabled ->
                    if (enabled) {
                        enableNotifications {
                            vm.update { setNotifyDailyDigest(true) }
                            DailyDigestWorker.schedule(context)
                        }
                    } else {
                        vm.update { setNotifyDailyDigest(false) }
                        DailyDigestWorker.cancel(context)
                    }
                }
            }
            item {
                SwitchRow(
                    Icons.Rounded.LiveTv,
                    stringResource(R.string.mine_notify_releases),
                    stringResource(R.string.mine_notify_releases_desc),
                    s.notifyOngoingAnime,
                ) { enabled ->
                    if (enabled) enableNotifications { vm.update { setNotifyOngoingAnime(true) } }
                    else vm.update { setNotifyOngoingAnime(false) }
                }
            }
            if (BuildConfig.UPDATER) item {
                SwitchRow(
                    Icons.Rounded.SystemUpdateAlt,
                    stringResource(R.string.mine_notify_app_updates),
                    stringResource(R.string.mine_notify_app_updates_desc),
                    s.notifyAppUpdates,
                ) { enabled ->
                    if (enabled) enableNotifications { vm.update { setNotifyAppUpdates(true) } }
                    else vm.update { setNotifyAppUpdates(false) }
                }
            }
            item {
                ActionRow(
                    Icons.Rounded.NotificationsActive,
                    stringResource(R.string.mine_notify_test),
                    stringResource(R.string.mine_notify_test_desc),
                ) {
                    when (notifyAccess) {
                        NotificationAccess.GRANTED -> sendTestNotification()
                        NotificationAccess.PERMISSION_MISSING -> enableNotifications(sendTestNotification)
                        NotificationAccess.APP_BLOCKED, NotificationAccess.CHANNEL_BLOCKED -> {
                            say(res.getString(R.string.mine_notify_test_blocked))
                            openNotificationSettings(context)
                        }
                    }
                }
            }
            item {
                ActionRow(
                    Icons.Rounded.Autorenew,
                    stringResource(R.string.mine_notify_check_now),
                    stringResource(R.string.mine_notify_check_desc),
                ) {
                    EpisodeNotifyWorker.runNow(context)
                    ReleaseNotifyWorker.runNow(context)
                    MangaUpdateWorker.runNow(context)
                    AppUpdateWorker.runNow(context, force = true)
                    say(res.getString(R.string.mine_notify_check_scheduled))
                }
            }
            item {
                Text(
                    stringResource(R.string.mine_notify_first_run),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }

            item { Group(stringResource(R.string.mine_group_downloads)) }
            item {
                ChoiceRow(Icons.Rounded.Download, stringResource(R.string.mine_download_quality), listOf(360, 480, 720, 1080), s.downloadQuality, { "${it}p" }) {
                    vm.update { setDownloadQuality(it) }
                }
            }
            item {
                SwitchRow(Icons.Rounded.Wifi, stringResource(R.string.mine_wifi_only), stringResource(R.string.mine_wifi_only_desc), s.downloadWifiOnly) {
                    vm.update { setDownloadWifiOnly(it) }
                }
            }
            item {
                ActionRow(
                    Icons.Rounded.Folder,
                    stringResource(R.string.mine_download_location),
                    when {
                        s.downloadAsk -> stringResource(R.string.mine_download_location_ask)
                        s.downloadFolder != null -> folderName(res, Uri.parse(s.downloadFolder!!))
                        else -> stringResource(R.string.mine_download_location_app)
                    },
                ) { chooseLocation = true }
            }

            item { Group(stringResource(R.string.mine_group_backup)) }
            backupPrefs?.let { b ->
                item {
                    ActionRow(Icons.Rounded.Folder, stringResource(R.string.mine_backup_folder), b.treeUri?.let { folderName(res, Uri.parse(it)) } ?: stringResource(R.string.mine_backup_folder_none)) {
                        pickFolder.launch(null)
                    }
                }
                if (b.treeUri != null) {
                    item {
                        SwitchRow(Icons.Rounded.Autorenew, stringResource(R.string.mine_backup_auto), stringResource(R.string.mine_backup_auto_desc), b.auto) { on ->
                            scope.launch { vm.store.setBackupAuto(on) }
                            if (on) BackupWorker.schedule(context) else BackupWorker.cancel(context)
                        }
                    }
                }
                item {
                    ActionRow(Icons.Rounded.Backup, stringResource(R.string.mine_backup_now), backupStatusLabel(res, b)) {
                        scope.launch { say(backupMessage(res, vm.backup.backupNow())) }
                    }
                }
                item { ActionRow(Icons.Rounded.Restore, stringResource(R.string.mine_restore_file), stringResource(R.string.mine_restore_file_desc), restore) }
                item { ActionRow(Icons.Rounded.Autorenew, stringResource(R.string.webdav_title), webDavStatusLabel(context, webDavCfg)) { showWebDav = true } }
                item { ActionRow(Icons.Rounded.QrCode2, stringResource(R.string.mine_qr_send), stringResource(R.string.mine_qr_send_desc), onQrSend) }
                item { ActionRow(Icons.Rounded.QrCodeScanner, stringResource(R.string.mine_qr_receive), stringResource(R.string.mine_qr_receive_desc), onQrReceive) }
            }

            if (aniList.enabled) {
                item { Group(stringResource(R.string.anilist_title)) }
                val user = aniListUser
                item {
                    if (user == null) {
                        ActionRow(Icons.Rounded.Autorenew, stringResource(R.string.anilist_title), stringResource(R.string.anilist_connect_desc)) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(aniList.startLogin()))) }
                        }
                    } else {
                        ActionRow(Icons.Rounded.Autorenew, stringResource(R.string.anilist_connected_as, user), stringResource(R.string.anilist_connected_desc), onClick = null)
                    }
                }
                if (user != null) item { ActionRow(Icons.Rounded.LinkOff, stringResource(R.string.anilist_disconnect), null) { aniList.logout() } }
            }

            item { Group(stringResource(R.string.mine_group_data)) }
            item {
                ActionRow(
                    Icons.Rounded.Folder,
                    stringResource(R.string.storage_title),
                    stringResource(R.string.storage_desc),
                    onClick = onOpenStorage,
                )
            }
            item {
                ActionRow(Icons.Rounded.DeleteSweep, stringResource(R.string.mine_clear_watch_history), stringResource(R.string.mine_clear_watch_history_desc)) {
                    confirm = res.getString(R.string.mine_clear_watch_history_confirm) to {
                        vm.clearHistory()
                        scope.launch { snackbar.showSnackbar(res.getString(R.string.mine_history_cleared)) }
                    }
                }
            }
            item {
                ActionRow(Icons.Rounded.ManageSearch, stringResource(R.string.mine_clear_searches), null) {
                    vm.clearSearches()
                    scope.launch { snackbar.showSnackbar(res.getString(R.string.mine_searches_cleared)) }
                }
            }
            item {
                ActionRow(
                    Icons.Rounded.DeleteForever,
                    stringResource(R.string.mine_delete_all),
                    stringResource(R.string.mine_delete_all_desc),
                ) {
                    confirm = res.getString(R.string.mine_delete_all_confirm) to {
                        vm.deleteAllData {
                            scope.launch { snackbar.showSnackbar(res.getString(R.string.mine_all_deleted)) }
                        }
                    }
                }
            }

            item { ActionRow(Icons.Rounded.Info, stringResource(R.string.source_status_title), stringResource(R.string.source_status_desc), onOpenSourceStatus) }

            item { Group(stringResource(R.string.mine_group_support)) }
            item {
                Card(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(com.fuwanime.ui.legal.TRAKTEER_URL)))
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(
                                stringResource(R.string.mine_donate_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                stringResource(R.string.mine_donate_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }
            item {
                ActionRow(
                    Icons.Rounded.EmojiEvents,
                    stringResource(R.string.leaderboard_title),
                    stringResource(R.string.leaderboard_open_desc),
                    onOpenLeaderboard,
                )
            }

            item { Group(stringResource(R.string.mine_group_legal)) }
            item {
                val appLock = LocalAppLock.current
                val lockAuth = LocalAppLockAuth.current
                if (appLock != null && lockAuth != null) {
                    val lockOn by appLock.enabled.collectAsStateWithLifecycle()
                    val grace by appLock.graceSeconds.collectAsStateWithLifecycle()
                    // Re-checked on return, e.g. after enrolling a fingerprint in system settings.
                    var lockAvailable by remember { mutableStateOf(lockAuth.available()) }
                    LifecycleResumeEffect(Unit) {
                        lockAvailable = lockAuth.available()
                        onPauseOrDispose { }
                    }
                    Column {
                        SwitchRow(
                            Icons.Rounded.Lock,
                            stringResource(R.string.applock_title),
                            stringResource(if (lockAvailable || lockOn) R.string.applock_desc else R.string.applock_unavailable),
                            lockOn,
                            enabled = lockAvailable || lockOn,
                        ) { want ->
                            // Turning it on needs a successful authentication first, so the user can always get back in.
                            if (want) lockAuth.request(R.string.applock_enable_title, R.string.applock_prompt_sub) { appLock.setEnabled(true) }
                            else appLock.setEnabled(false)
                        }
                        if (lockOn) {
                            ChoiceRow(Icons.Rounded.Lock, stringResource(R.string.applock_grace_title), APP_LOCK_GRACE_OPTIONS, grace, {
                                if (it == 0) res.getString(R.string.applock_grace_now) else res.getString(R.string.applock_grace_seconds, it)
                            }) { appLock.setGraceSeconds(it) }
                        }
                    }
                }
            }
            item {
                ActionRow(Icons.Rounded.PrivacyTip, stringResource(R.string.mine_privacy_policy), stringResource(R.string.mine_privacy_policy_desc)) {
                    onOpenLegal("privacy")
                }
            }
            item {
                ActionRow(Icons.Rounded.Description, stringResource(R.string.mine_terms), stringResource(R.string.mine_terms_desc)) {
                    onOpenLegal("terms")
                }
            }
            item {
                ActionRow(Icons.Rounded.Person, stringResource(R.string.mine_developer_info), stringResource(R.string.mine_developer_info_desc)) {
                    onOpenLegal("about")
                }
            }

            item { Group(stringResource(R.string.mine_group_about)) }
            item {
                ActionRow(Icons.Rounded.BugReport, stringResource(R.string.crash_report_title), stringResource(R.string.crash_report_desc)) {
                    com.fuwanime.crash.openIssue(context, (context.applicationContext as FuwaApp).crashStore.pending())
                }
            }
            item { ActionRow(Icons.Rounded.NewReleases, stringResource(R.string.mine_whats_new), stringResource(R.string.mine_whats_new_desc)) { showWhatsNew = true } }
            item {
                ActionRow(Icons.Rounded.Info, stringResource(R.string.mine_version, BuildConfig.VERSION_NAME), stringResource(R.string.mine_version_desc), onClick = null)
            }
            item {
                ActionRow(Icons.Rounded.AutoAwesome, stringResource(R.string.mine_third_party), stringResource(R.string.mine_third_party_desc), onClick = null)
            }
        }
    }

    if (showWhatsNew) com.fuwanime.ui.legal.WhatsNewDialog { showWhatsNew = false }
    if (showSourceOrder) SourceOrderDialog(com.fuwanime.data.sourceOrder(s.sourceOrder), { vm.update { setSourceOrder(it) } }) { showSourceOrder = false }
    confirm?.let { (title, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(title) },
            confirmButton = { TextButton(onClick = { action(); confirm = null }) { Text(stringResource(R.string.mine_delete)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.mine_cancel)) } },
        )
    }
}

private val SOURCE_NAMES = mapOf(
    "opl" to "Oploverz", "od" to "Otakudesu", "kr" to "Kuramanime", "ak" to "Animekompi", "ab" to "Anoboy",
)

/** Reorders the anime catalogues; every move is saved at once. */
@Composable
private fun SourceOrderDialog(order: List<String>, onChange: (List<String>) -> Unit, onDismiss: () -> Unit) {
    fun move(i: Int, by: Int) = onChange(order.toMutableList().apply { add(i + by, removeAt(i)) })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mine_source_order)) },
        text = {
            Column {
                Text(stringResource(R.string.mine_source_order_desc), style = MaterialTheme.typography.bodyMedium)
                order.forEachIndexed { i, id ->
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${i + 1}. ${SOURCE_NAMES.getValue(id)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        IconButton(onClick = { move(i, -1) }, enabled = i > 0) {
                            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.mine_list_move_up))
                        }
                        IconButton(onClick = { move(i, 1) }, enabled = i < order.lastIndex) {
                            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.mine_list_move_down))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.mine_close)) } },
        dismissButton = {
            TextButton(onClick = { onChange(com.fuwanime.data.DEFAULT_SOURCE_ORDER) }, enabled = order != com.fuwanime.data.DEFAULT_SOURCE_ORDER) {
                Text(stringResource(R.string.mine_source_order_reset))
            }
        },
    )
}

@Composable
private fun Group(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) {
            { Text(subtitle) }
        } else null,
        leadingContent = { Icon(icon, null) },
        // The row is the one control (TalkBack reads it once); the Switch just shows the state.
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(horizontal = 8.dp),
    )
}

@Composable
private fun NotificationBlockedCard(title: String, subtitle: String, action: String, onAction: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Icon(Icons.Rounded.NotificationsOff, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(top = 8.dp),
            )
            TextButton(
                onClick = onAction,
                modifier = Modifier.align(androidx.compose.ui.Alignment.End),
            ) { Text(action, color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, subtitle: String?, onClick: (() -> Unit)?) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) {
            { Text(subtitle) }
        } else null,
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceRow(
    icon: ImageVector,
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, end = 16.dp))
            Text(title, style = MaterialTheme.typography.bodyLarge)
        }
        FlowRow(Modifier.padding(start = 48.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { opt ->
                FilterChip(selected = opt == selected, onClick = { onSelect(opt) }, label = { Text(label(opt)) })
            }
        }
    }
}

private fun backupMessage(res: Resources, outcome: BackupOutcome): String = when (outcome) {
    BackupOutcome.Written -> res.getString(R.string.mine_backup_written)
    BackupOutcome.SkippedEmpty -> res.getString(R.string.mine_backup_skipped_empty)
    BackupOutcome.NoFolder -> res.getString(R.string.mine_backup_no_folder)
    is BackupOutcome.Failed -> backupErrorLabel(res, outcome.code)
}

/** "Download/Anime" from a tree id like "primary:Download/Anime". */
internal fun folderName(res: Resources, tree: Uri): String =
    runCatching { DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':') }.getOrNull()?.ifEmpty { null } ?: res.getString(R.string.mine_backup_folder_storage)
