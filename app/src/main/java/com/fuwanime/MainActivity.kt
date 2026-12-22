package com.fuwanime

import android.app.PictureInPictureUiState
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fuwanime.crash.CrashReportDialog
import com.fuwanime.ui.components.IncognitoBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.fuwanime.data.appContentVisible
import com.fuwanime.data.local.ThemeMode
import androidx.navigation.compose.rememberNavController
import com.fuwanime.ui.legal.AgeGateScreen
import com.fuwanime.ui.legal.FirstRunScreen
import com.fuwanime.ui.legal.WhatsNewAction
import com.fuwanime.ui.legal.WhatsNewDialog
import com.fuwanime.ui.legal.shouldShowFirstRun
import com.fuwanime.ui.legal.whatsNewAction
import androidx.lifecycle.withResumed
import com.fuwanime.ui.lock.AppLockAuth
import com.fuwanime.ui.lock.LocalAppLock
import com.fuwanime.ui.lock.LocalAppLockAuth
import com.fuwanime.ui.lock.LockOverlay
import com.fuwanime.ui.navigation.FuwaNavHost
import com.fuwanime.ui.navigation.LaunchTarget
import com.fuwanime.ui.navigation.Shortcuts
import com.fuwanime.ui.navigation.TAB_EXPLORE_SEARCH
import com.fuwanime.ui.navigation.TAB_SCHEDULE
import com.fuwanime.ui.navigation.isFreshLaunch
import com.fuwanime.ui.navigation.isPicksHostUrl
import com.fuwanime.ui.navigation.parseLaunchTarget
import com.fuwanime.ui.navigation.parseNobarLink
import com.fuwanime.ui.navigation.parsePicksLink
import com.fuwanime.ui.navigation.openInBrowser
import com.fuwanime.ui.player.LocalPipController
import com.fuwanime.ui.player.PipController
import com.fuwanime.ui.theme.FuwaTheme
import com.fuwanime.data.notify.AppUpdateWorker
import com.fuwanime.util.localizedContext
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var pip: PipController
    private lateinit var lockAuth: AppLockAuth

    /** Bumped on each return to the foreground while locked, so the unlock prompt opens again. */
    private val promptTick = mutableIntStateOf(0)

    /** Where a notification, shortcut or widget tap wants to land; consumed once by the nav host. */
    private val pendingTarget = mutableStateOf<LaunchTarget?>(null)

    private fun Intent.launchTarget(): LaunchTarget? {
        parseNobarLink(dataString)?.let { return LaunchTarget.Nobar(it) }
        if (isPicksHostUrl(dataString)) {
            parsePicksLink(dataString)?.let { return LaunchTarget.Picks(it) }
            // Malformed picks App Link: hand it back to the browser instead of showing a broken screen.
            dataString?.let { openInBrowser(this@MainActivity, it) }
            return null
        }
        return parseLaunchTarget(
            getStringExtra(EXTRA_OPEN_ANIME_ID), getStringExtra(EXTRA_OPEN_TAB), getStringExtra(EXTRA_RESUME_EPISODE_ID),
            getStringExtra(EXTRA_OPEN_MANGA_ID),
            getStringExtra(EXTRA_OPEN_EPISODE_ID), getStringExtra(EXTRA_OPEN_EPISODE_NUMBER), getStringExtra(EXTRA_OPEN_CHAPTER_ID),
        )
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(localizedContext(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pip = PipController(this)
        val appLock = (application as FuwaApp).container.appLock
        lockAuth = AppLockAuth(this, appLock)
        // Hides the recents thumbnail and screenshots only while the lock is on; collected before the first frame.
        lifecycleScope.launch {
            appLock.enabled.collect { on ->
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        if (intent != null && isFreshLaunch(savedInstanceState != null, intent.flags)) pendingTarget.value = intent.launchTarget()
        if (savedInstanceState == null) {
            intent?.let(::handleAniListRedirect)
            intent?.let(::handleGoogleAuthRedirect)
        }
        val store = (application as FuwaApp).container.settingsStore
        val settingsFlow = store.settings
        val ageFlow = store.ageConfirmed
        val onboardingFlow = store.onboarding
        // Existing installs are marked before the first frame reads the flags, so they never see the first run.
        val migrated = mutableStateOf(false)
        lifecycleScope.launch {
            runCatching { store.migrateExistingInstall() } // a failed write must not leave the screen blank
            migrated.value = true
        }

        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val ageConfirmed by ageFlow.collectAsStateWithLifecycle(initialValue = null)
            // Wait for persisted settings so the first frame already uses the right theme.
            val current = settings ?: return@setContent
            val confirmed = ageConfirmed ?: return@setContent
            if (!migrated.value) return@setContent
            val onboarding by onboardingFlow.collectAsStateWithLifecycle(initialValue = null)
            val flags = onboarding ?: return@setContent
            val scope = rememberCoroutineScope()

            val dark = when (current.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            val view = LocalView.current
            LaunchedEffect(dark) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            // The notification permission is asked in step 3 of the first run, not here.
            val showFirstRun = shouldShowFirstRun(confirmed, flags.firstRunDone, flags.lastSeenVersionCode)
            val showWhatsNew = confirmed && !showFirstRun &&
                whatsNewAction(BuildConfig.VERSION_CODE, flags.lastSeenVersionCode, fresh = false) == WhatsNewAction.Show

            // A crash report is offered once, and only after the age gate is cleared.
            val crashStore = (application as FuwaApp).crashStore
            var crashReport by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(confirmed) {
                if (confirmed) crashReport = withContext(Dispatchers.IO) { crashStore.pending() }
            }

            val locked by appLock.locked.collectAsStateWithLifecycle()
            val nav = rememberNavController()
            val tick by promptTick
            LaunchedEffect(locked, tick) {
                if (locked && !pip.isInPip.value) lifecycle.withResumed { lockAuth.promptUnlock() }
            }

            FuwaTheme(current) {
                CompositionLocalProvider(LocalPipController provides pip, LocalAppLock provides appLock, LocalAppLockAuth provides lockAuth) {
                    if (appContentVisible(locked, pip.isInPip.value)) {
                        if (confirmed && showFirstRun) {
                            FirstRunScreen(store) {
                                // fresh install: remember the version without showing "Yang baru"
                                scope.launch {
                                    if (whatsNewAction(BuildConfig.VERSION_CODE, null, fresh = true) == WhatsNewAction.SilentMark) {
                                        store.completeFirstRun(BuildConfig.VERSION_CODE)
                                    }
                                }
                            }
                        } else if (confirmed) {
                            androidx.compose.foundation.layout.Box {
                                FuwaNavHost(
                                    nav = nav,
                                    initialTarget = pendingTarget.value,
                                    onInitialTargetConsumed = { pendingTarget.value = null },
                                )
                            }
                            if (showWhatsNew && crashReport == null) {
                                WhatsNewDialog { scope.launch { store.setLastSeenVersionCode(BuildConfig.VERSION_CODE) } }
                            }
                            crashReport?.let { r ->
                                CrashReportDialog(r) { crashReport = null; scope.launch(Dispatchers.IO) { crashStore.markSeen() } }
                            }
                        } else {
                            AgeGateScreen(
                                onConfirm = { scope.launch { store.confirmAge() } },
                                onExit = { finish() },
                            )
                        }
                    }
                    // Not drawn in the PiP window, so a video playing there is never hidden.
                    if (locked && !pip.isInPip.value) LockOverlay { lockAuth.promptUnlock() }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // singleTask: taps on notifications, shortcuts and the widget while running arrive here.
        intent.launchTarget()?.let { pendingTarget.value = it }
        handleAniListRedirect(intent)
        handleGoogleAuthRedirect(intent)
    }

    /** `fuwastream://auth/google?code=...`: exchanges a one-time OAuth code for a FuwaStream session. */
    private fun handleGoogleAuthRedirect(intent: Intent) {
        val uri = intent.data?.takeIf { it.scheme == "fuwastream" && it.host == "auth" } ?: return
        val code = uri.getQueryParameter("code")?.takeIf { it.isNotBlank() } ?: return
        intent.data = null
        val container = (application as FuwaApp).container
        lifecycleScope.launch {
            val res = container.accountSyncRepository.loginWithGoogleCode(code)
            val msg = when (res) {
                is com.fuwanime.data.account.AccountResult.Ok -> {
                    com.fuwanime.data.account.AccountSyncWorker.schedulePeriodic(this@MainActivity)
                    "@${res.data.username}"
                }
                is com.fuwanime.data.account.AccountResult.Error -> res.message
            }
            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
        }
    }

    /** `fuwastream://anilist#access_token=...`: validated and stored by AniListSync; the token is never logged. */
    private fun handleAniListRedirect(intent: Intent) {
        val uri = intent.data?.takeIf { it.scheme == "fuwastream" && it.host == "anilist" } ?: return
        val sync = (application as FuwaApp).container.aniListSync
        intent.data = null // a recreated activity must not replay the token
        lifecycleScope.launch {
            val msg = if (sync.onRedirect(uri.toString())) getString(R.string.anilist_connected_as, sync.account.value) else getString(R.string.anilist_login_failed)
            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
        }
    }

    override fun onStop() {
        super.onStop()
        (application as FuwaApp).container.appLock.onStopped(SystemClock.elapsedRealtime())
    }

    override fun onStart() {
        super.onStart()
        val appLock = (application as FuwaApp).container.appLock
        // A restored or changed device may have no screen lock any more; never trap the user behind the cover.
        if (appLock.enabled.value && !lockAuth.available()) appLock.setEnabled(false)
        else if (appLock.onStarted(SystemClock.elapsedRealtime(), pip.isInPip.value) && !appLock.authenticating) promptTick.intValue++
        Shortcuts.publishFixed(this)
        AppUpdateWorker.runNow(this)
        com.fuwanime.data.account.AccountSyncWorker.enqueueIfStale(this@MainActivity)
        // Gated by its own 6 h TTL, so a long-lived process still picks up a kill switch.
        (application as FuwaApp).container.let { c -> c.appScope.launch { c.remoteSources.refresh() } }
        (application as FuwaApp).container.refreshHomeSurfaces()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val handler = com.fuwanime.ui.manga.ReaderKeys.handler
        if (handler != null && (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            // Consume DOWN and UP so the system volume panel stays hidden; page once per press, not on repeats.
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) handler(code == KeyEvent.KEYCODE_VOLUME_UP)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        pip.onUserLeaveHint()
    }

    override fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) pip.onPipUiState(pipState.isTransitioningToPip)
    }

    companion object {
        const val EXTRA_OPEN_ANIME_ID = "open_anime_id"
        const val EXTRA_OPEN_MANGA_ID = "open_manga_id"
        /** [TAB_EXPLORE_SEARCH] or [TAB_SCHEDULE]. */
        const val EXTRA_OPEN_TAB = "open_tab"
        const val EXTRA_RESUME_EPISODE_ID = "resume_episode_id"
        const val EXTRA_OPEN_EPISODE_ID = "open_episode_id"
        const val EXTRA_OPEN_EPISODE_NUMBER = "open_episode_number"
        const val EXTRA_OPEN_CHAPTER_ID = "open_chapter_id"
    }
}
