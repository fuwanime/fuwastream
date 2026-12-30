package com.fuwanime.ui.navigation

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import com.fuwanime.data.local.AppSettings
import com.fuwanime.ui.home.HomeLayerTracker
import com.fuwanime.ui.home.LocalHomeLayerTracker
import com.fuwanime.ui.theme.BlackPages
import com.fuwanime.ui.theme.LocalFuwaDark
import com.fuwanime.ui.theme.LocalMurasaki
import com.fuwanime.ui.theme.LocalShelfColors
import com.fuwanime.ui.theme.NavGlass
import com.fuwanime.ui.theme.lerp
import com.fuwanime.ui.theme.modeAccent
import com.fuwanime.ui.theme.shelfColors
import com.fuwanime.ui.theme.towards
import com.fuwanime.ui.theme.withAccent
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import com.fuwanime.ui.manga.MangaTabScreen
import com.fuwanime.ui.manga.MangaReaderRoute
import com.fuwanime.ui.manga.MangaDetailRoute
import com.fuwanime.ui.novel.NovelRoute
import com.fuwanime.ui.novel.NovelDetailRoute
import com.fuwanime.ui.novel.NovelReaderRoute
import com.fuwanime.data.local.ContentMode
import com.fuwanime.ui.schedule.ReadingScheduleRoute
import com.fuwanime.ui.library.ReadingLibraryRoute
import androidx.compose.ui.res.stringResource
import com.fuwanime.R
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.getValue
import com.fuwanime.ui.components.IncognitoBadge
import com.fuwanime.ui.profile.ProfileSheet
import androidx.compose.animation.expandHorizontally
import com.fuwanime.ui.components.frostedStyle
import com.fuwanime.ui.components.LocalBlurEnabled
import com.fuwanime.ui.components.LocalNavBarPadding
import com.fuwanime.ui.components.tintedGlass
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemColors
import androidx.compose.material3.NavigationRail
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.fuwanime.ui.components.OfflinePill
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.material3.NavigationBarItemDefaults
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import android.widget.Toast
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalAnimationApi
import com.fuwanime.ui.motion.passTouchesThrough
import com.fuwanime.ui.motion.sharedEpisodeKey
import com.fuwanime.FuwaApp
import com.fuwanime.data.Anime
import com.fuwanime.data.matchKey
import com.fuwanime.data.searchQuery
import com.fuwanime.data.community.CommunityItem
import com.fuwanime.data.remote.isAnimekompiId
import com.fuwanime.data.remote.isKuramanimeId
import com.fuwanime.data.remote.isOtakudesuId
import com.fuwanime.data.remote.isRajadonghuaId
import com.fuwanime.ui.motion.LocalNavScope
import com.fuwanime.ui.motion.LocalReduceMotion
import com.fuwanime.ui.motion.LocalSharedScope
import com.fuwanime.ui.motion.Motion
import com.fuwanime.ui.motion.OpenManga
import com.fuwanime.ui.motion.predictiveBackScale
import com.fuwanime.ui.motion.rememberReduceMotion
import com.fuwanime.data.Episode
import com.fuwanime.data.meta.anilistIdOf
import com.fuwanime.ui.detail.DetailRoute
import com.fuwanime.ui.detail.UpcomingDetailRoute
import com.fuwanime.ui.home.UpcomingAllRoute
import com.fuwanime.ui.explore.ExploreRoute
import com.fuwanime.ui.home.HomeRoute
import com.fuwanime.ui.library.LibraryRoute
import com.fuwanime.ui.library.UpdatesRoute
import com.fuwanime.ui.legal.LegalRoute
import com.fuwanime.ui.settings.SourceStatusRoute
import com.fuwanime.ui.settings.StorageRoute
import com.fuwanime.ui.player.PlayerRoute
import com.fuwanime.ui.detail.TrailerPlayerRoute
import com.fuwanime.ui.donate.LeaderboardRoute
import com.fuwanime.ui.schedule.ScheduleRoute
import com.fuwanime.ui.profile.ProfileRoute
import com.fuwanime.ui.community.CommunityFeedRoute
import com.fuwanime.ui.community.CommunityFollowsRoute
import com.fuwanime.ui.community.CommunityProfileRoute
import com.fuwanime.ui.community.CommunityProfileSettingsRoute
import com.fuwanime.ui.community.PicksDetailRoute
import com.fuwanime.ui.community.PicksEditorRoute
import com.fuwanime.ui.community.PicksRoute
import com.fuwanime.ui.settings.SettingsRoute
import com.fuwanime.ui.leaderboard.WatchLeaderboardRoute
import com.fuwanime.ui.stats.StatsRoute
import com.fuwanime.ui.transfer.QrExportRoute
import com.fuwanime.ui.transfer.QrScanRoute

internal object Routes {
    const val HOME = "home"
    const val EXPLORE = "explore?genre={genre}&focus={focus}"
    const val SCHEDULE = "schedule"
    const val LIBRARY = "library"
    const val DETAIL = "detail/{animeId}?from={from}"
    const val PLAYER = "player/{animeId}/{episodeId}?number={number}&thumb={thumb}&shared={shared}"
    const val TRAILER = "trailer?url={url}&title={title}&thumb={thumb}"
    const val SETTINGS = "settings"
    const val QR_EXPORT = "qr_export"
    const val QR_SCAN = "qr_scan"
    const val STATS = "stats"
    const val UPDATES = "updates"
    const val PROFILE = "profile"
    const val LEADERBOARD = "leaderboard"
    const val WATCH_LEADERBOARD = "watch_leaderboard"
    const val PICKS = "picks"
    const val PICKS_DETAIL = "picks_detail/{slug}"
    const val PICKS_PUBLISH = "picks_publish"
    const val PICKS_EDIT = "picks_edit/{slug}"
    const val PICKS_DEEP_LINK = "picks_link/{slug}"
    const val COMMUNITY_PROFILE = "user_profile/{username}"
    const val COMMUNITY_FOLLOWS = "user_follows/{username}/{kind}"
    const val COMMUNITY_FEED = "community_feed"
    const val COMMUNITY_PROFILE_SETTINGS = "community_profile_settings"
    fun picksDetail(slug: String) = "picks_detail/${Uri.encode(slug)}"
    fun picksEdit(slug: String) = "picks_edit/${Uri.encode(slug)}"
    fun picksDeepLink(slug: String) = "picks_link/${Uri.encode(slug)}"
    fun communityProfile(username: String) = "user_profile/${Uri.encode(username)}"
    fun communityFollows(username: String, kind: String) = "user_follows/${Uri.encode(username)}/$kind"
    const val LEGAL = "legal/{type}"
    const val SOURCE_STATUS = "source_status"
    const val STORAGE = "storage"
    const val MANGA_DETAIL = "manga/{mangaId}?from={from}&src={src}"
    /** "See all" page of the home screen "Coming Soon" shelf. */
    const val UPCOMING = "upcoming"
    /** AniList-only detail page for titles the streaming sources do not have yet. */
    const val UPCOMING_DETAIL = "upcoming/{anilistId}"
    fun upcomingDetail(anilistId: Int) = "upcoming/$anilistId"

    /**
     * [from] names the row the cover was tapped in; it keys the shared poster transition. [src] is the Explore source chip the
     * title was opened under ("sh", "km", ...); blank means every source's chapters are merged.
     */
    fun mangaDetail(id: String, from: String? = null, src: String? = null) =
        "manga/${Uri.encode(id)}?from=${Uri.encode(from.orEmpty())}&src=${Uri.encode(src.orEmpty())}"
    const val MANGA_READER = "manga/{mangaId}/read/{chapterId}?src={src}"
    fun mangaReader(mangaId: String, chapterId: String, src: String? = null) =
        "manga/${Uri.encode(mangaId)}/read/${Uri.encode(chapterId)}?src=${Uri.encode(src.orEmpty())}"

    const val NOVEL = "novel"
    const val NOVEL_DETAIL = "novel/{slug}"
    const val NOVEL_READER = "novel/{slug}/read/{number}"
    fun novelDetail(slug: String) = "novel/${Uri.encode(slug)}"
    fun novelReader(slug: String, number: Int) = "novel/${Uri.encode(slug)}/read/$number"

    fun legal(type: String) = "legal/${Uri.encode(type)}"

    fun explore(genre: String? = null, focus: Boolean = false) =
        "explore?genre=${Uri.encode(genre.orEmpty())}&focus=$focus"

    /** [from] names the row the poster was tapped in; it keys the shared poster transition. */
    fun detail(animeId: String, from: String? = null) =
        "detail/${Uri.encode(animeId)}?from=${Uri.encode(from.orEmpty())}"

    /** [thumb] is shown in the video area until the first frame; [shared] is the key of the image that flies into it. */
    fun player(animeId: String, episodeId: String, number: String, thumb: String = "", shared: String? = null) =
        "player/${Uri.encode(animeId)}/${Uri.encode(episodeId)}?number=${Uri.encode(number)}" +
            "&thumb=${Uri.encode(thumb)}&shared=${Uri.encode(shared.orEmpty())}"

    /** The anime trailer plays on its own page, like any other stream. */
    fun trailer(url: String, title: String, thumb: String = "") =
        "trailer?url=${Uri.encode(url)}&title=${Uri.encode(title)}&thumb=${Uri.encode(thumb)}"
}

internal enum class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME(Routes.HOME, R.string.common_tab_home, Icons.Outlined.Home, Icons.Rounded.Home),
    EXPLORE(Routes.EXPLORE, R.string.common_tab_explore, Icons.Outlined.Explore, Icons.Rounded.Explore),
    SCHEDULE(Routes.SCHEDULE, R.string.common_tab_schedule, Icons.Outlined.CalendarMonth, Icons.Rounded.CalendarMonth),
    LIBRARY(Routes.LIBRARY, R.string.common_tab_library, Icons.Outlined.VideoLibrary, Icons.Rounded.VideoLibrary),
}

/** Tab icon; the Library tab shows a book in Manga mode, the others do not change. */
internal fun tabIcon(tab: Tab, reading: Boolean, selected: Boolean): ImageVector = when {
    tab == Tab.LIBRARY && reading -> if (selected) Icons.AutoMirrored.Rounded.MenuBook else Icons.AutoMirrored.Outlined.MenuBook
    selected -> tab.selectedIcon
    else -> tab.icon
}

/** Detail, player and the manga detail/reader sit on top of the tabs; moving to or from them is a slide under a shared element. */
private fun NavBackStackEntry.isOverlay() = destination.route in OverlayRoutes

private val OverlayRoutes = setOf(Routes.DETAIL, Routes.PLAYER, Routes.MANGA_DETAIL, Routes.MANGA_READER, Routes.UPCOMING, Routes.UPCOMING_DETAIL)

/** The bottom bar floats as a capsule over the tab content. */
private val NavCapsule = RoundedCornerShape(36.dp)

private val NavInactive: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

// shortcut: nav transitions are plain vals outside composition, so they use the Motion tokens with tween, not
// MaterialTheme.motionScheme specs; move them when the NavHost transitions can read composition.
private val FadeThroughIn = fadeIn(tween(Motion.Medium, Motion.FadeThroughDelay, Motion.EmphasizedDecelerate)) +
    scaleIn(tween(Motion.Medium, Motion.FadeThroughDelay, Motion.EmphasizedDecelerate), initialScale = Motion.FadeThroughScale)
private val FadeThroughOut = fadeOut(tween(Motion.FadeThroughOut, easing = Motion.EmphasizedAccelerate))
// The page underneath is always fully visible, so the flying poster never floats over an empty screen (the old
// fade-through left ~100 ms of blank). Opening: the new page slides in ~10% and covers it in 150 ms. Closing: the
// page beneath is there at once (slides back, no fade) while the top page slides off and fades in 150 ms.
private val PageIn = slideInHorizontally(tween(Motion.Page, easing = Motion.EmphasizedDecelerate)) { it / Motion.PageShiftDivisor } +
    fadeIn(tween(Motion.Cover, easing = LinearEasing))
private val PageOut = fadeOut(tween(Motion.Long), targetAlpha = 1f) // stays put and visible until the poster lands
private val PageBackIn = slideInHorizontally(tween(Motion.Page, easing = Motion.EmphasizedDecelerate)) { -it / Motion.PageShiftDivisor }
// Predictive back drives this with the gesture progress: the leaving page shrinks and slides, the page beneath is
// already there (no blank screen).
private val PageBackOut = slideOutHorizontally(tween(Motion.Page, easing = Motion.EmphasizedAccelerate)) { it / Motion.PageShiftDivisor } +
    scaleOut(tween(Motion.Page, easing = Motion.EmphasizedAccelerate), targetScale = predictiveBackScale(1f)) +
    fadeOut(tween(Motion.Cover, easing = LinearEasing))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.involvesOverlay() =
    initialState.isOverlay() || targetState.isOverlay()

/**
 * Exposes the destination's enter/exit scope to shared elements and entrance animations inside it, on an opaque
 * background so a page fading in covers the one beneath instead of mixing with it.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun AnimatedContentScope.Scoped(content: @Composable () -> Unit) {
    // A leaving page stays composed (its shared element may still be flying) but takes no touches, so the page
    // beneath is usable at once. Read from this destination's own transition: LocalNavScope is provided below.
    val exiting = transition.targetState == EnterExitState.PostExit
    CompositionLocalProvider(LocalNavScope provides this) {
        Box(
            Modifier
                .passTouchesThrough(exiting)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) { content() }
    }
}

private fun NavBackStackEntry.from(): String? = arguments?.getString("from")?.takeIf { it.isNotBlank() }

private fun NavHostController.navigateTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FuwaNavHost(
    initialTarget: LaunchTarget? = null,
    onInitialTargetConsumed: () -> Unit = {},
    // Hoisted by the activity so the back stack survives the host leaving composition while locked.
    nav: androidx.navigation.NavHostController = rememberNavController(),
) {
    val store = (LocalContext.current.applicationContext as FuwaApp).container.settingsStore
    val reading = store.contentMode.collectAsStateWithLifecycle(ContentMode.ANIME).value == ContentMode.READING
    val settings by store.settings.collectAsStateWithLifecycle(AppSettings())
    val base = MaterialTheme.colorScheme
    val dynamic = settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val dark = LocalFuwaDark.current
    val manga = remember(base, dynamic, dark) { base.withAccent(if (dynamic) null else modeAccent(reading = true, dark = dark)) }
    // Effects spec has no overshoot; reduce motion snaps.
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val end = if (reading) 1f else 0f
    val t = if (rememberReduceMotion()) end else animateFloatAsState(end, spec, label = "mode").value
    val scheme = remember(base, manga, t) { base.towards(manga, t) }
    val shelf = remember(base, manga, dynamic, dark, t) {
        val fixed = dark && !dynamic
        lerp(shelfColors(base, reading = false, fixed), shelfColors(manga, reading = true, fixed), t)
    }
    MaterialTheme(
        colorScheme = scheme,
        motionScheme = MaterialTheme.motionScheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
    ) {
        CompositionLocalProvider(LocalShelfColors provides shelf) { FuwaNavHostBody(initialTarget, onInitialTargetConsumed, nav) }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun FuwaNavHostBody(
    initialTarget: LaunchTarget?,
    onInitialTargetConsumed: () -> Unit,
    nav: androidx.navigation.NavHostController,
) {
    val backStack by nav.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val currentTab = Tab.entries.firstOrNull { tab -> destination?.hierarchy?.any { it.route == tab.route } == true }

    val nobarContext = LocalContext.current
    val container = (nobarContext.applicationContext as FuwaApp).container
    val contentMode by container.settingsStore.contentMode.collectAsStateWithLifecycle(ContentMode.ANIME)
    val reading = contentMode == ContentMode.READING
    val modeScope = rememberCoroutineScope()
    val setMode: (Boolean) -> Unit = { toReading ->
        modeScope.launch { container.settingsStore.setContentMode(if (toReading) ContentMode.READING else ContentMode.ANIME) }
    }
    val incognito by container.settingsStore.incognito.collectAsStateWithLifecycle(initialValue = false)
    val animeRepository = container.animeRepository
    val netState by container.networkStatus.state.collectAsStateWithLifecycle()
    val openAnime: (Anime, String) -> Unit = { anime, from ->
        // AniList-only titles ("Segera Hadir") are not in the source cache; never prime them.
        val anilistId = anilistIdOf(anime.id)
        if (anilistId != null) {
            nav.navigate(Routes.upcomingDetail(anilistId))
        } else {
            // The detail header needs the poster on its first frame to be the shared poster's landing spot.
            animeRepository.prime(anime)
            nav.navigate(Routes.detail(anime.id, from))
        }
    }
    val play: (String, Episode, String?, String) -> Unit = { animeId, ep, shared, thumb ->
        nav.navigate(Routes.player(animeId, ep.id, ep.number, thumb, shared))
    }
    val reduceMotion = rememberReduceMotion()
    val profile by remember(container) { container.profileRepository.observe() }.collectAsStateWithLifecycle(initialValue = null)
    var profileSheet by rememberSaveable { mutableStateOf(false) }
    var accountSheet by rememberSaveable { mutableStateOf(false) }
    val accountAuth by container.accountAuthStore.state.collectAsStateWithLifecycle()
    val openMangaFrom: OpenManga = { id, from -> nav.navigate(Routes.mangaDetail(id, from)) }
    val openMangaInSource: (String, String, String) -> Unit = { id, from, src -> nav.navigate(Routes.mangaDetail(id, from, src)) }
    val openManga: (String) -> Unit = { openMangaFrom(it, "") }
    // Fresh Explore entry (no restoreState) so the new genre/focus arguments take effect.
    val openExplore: (String?, Boolean) -> Unit = { genre, focus ->
        nav.navigate(Routes.explore(genre, focus)) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
        }
    }

    val nobarHost by container.nobarHostFlow.collectAsStateWithLifecycle(initialValue = null)
    val navScope = rememberCoroutineScope()

    suspend fun joinNobarRoom(code: String) {
        val room = container.nobarSession
        val started = container.nobarHostFlow.first() != null && room.join(code) &&
            withTimeoutOrNull(10_000) { room.remoteState.filterNotNull().first() }?.also { nav.navigate(Routes.player(it.animeId, it.episodeId, "")) } != null
        if (!started) {
            room.leave()
            Toast.makeText(nobarContext, R.string.nobar_err_notfound, Toast.LENGTH_LONG).show()
        }
    }

    // Resolves a Fuwa Picks item back to its catalogue entry so list items open the anime/manga detail directly.
    val openPicksItem: (CommunityItem) -> Unit = { item ->
        navScope.launch {
            if (item.mediaType.equals("manga", ignoreCase = true)) {
                val direct = item.sourceId?.takeIf { it.isNotBlank() }
                val manga = direct?.let { id -> runCatching { container.mangaRepository.detail(id) }.getOrNull() }
                    ?: runCatching {
                        container.mangaRepository.findAnywhere(listOf(item.title).filter { it.isNotBlank() })
                    }.getOrNull()
                if (manga != null) {
                    nav.navigate(Routes.mangaDetail(manga.id, "picks"))
                } else {
                    Toast.makeText(nobarContext, R.string.picks_item_not_found, Toast.LENGTH_SHORT).show()
                }
            } else {
                val direct = item.sourceId?.takeIf { id ->
                    isAnimekompiId(id) || isKuramanimeId(id) || isOtakudesuId(id) || isRajadonghuaId(id)
                }
                if (direct != null) {
                    nav.navigate(Routes.detail(direct, "picks"))
                } else {
                    val queries = listOf(searchQuery(item.title), item.title)
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                    var match: Anime? = null
                    for (q in queries) {
                        val results = runCatching { container.animeRepository.explore(page = 0, keyword = q) }
                            .getOrNull()?.getOrNull().orEmpty()
                        match = results.firstOrNull { matchKey(it.title) == item.canonicalKey }
                        if (match == null && results.size == 1) match = results.first()
                        if (match != null) break
                    }
                    if (match != null) {
                        openAnime(match, "picks")
                    } else {
                        Toast.makeText(nobarContext, R.string.picks_item_not_found, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    // Deep links from a notification, shortcut or widget.
    LaunchedEffect(initialTarget) {
        when (val target = initialTarget ?: return@LaunchedEffect) {
            is LaunchTarget.Anime -> nav.navigate(Routes.detail(target.id))
            is LaunchTarget.Manga -> nav.navigate(Routes.mangaDetail(target.id))
            LaunchTarget.Search -> openExplore(null, true)
            LaunchTarget.Schedule -> nav.navigateTab(Routes.SCHEDULE)
            LaunchTarget.Stats -> nav.navigate(Routes.STATS)
            is LaunchTarget.Resume -> resumeRoute(container.libraryRepository.historyEntry(target.episodeId))?.let { nav.navigate(it) }
            is LaunchTarget.Episode -> nav.navigate(Routes.player(target.animeId, target.episodeId, target.number))
            is LaunchTarget.MangaChapter -> nav.navigate(Routes.mangaReader(target.mangaId, target.chapterId))
            is LaunchTarget.Nobar -> joinNobarRoom(target.code)
            is LaunchTarget.Picks -> nav.navigate(Routes.picksDeepLink(target.slug))
        }
        onInitialTargetConsumed()
    }

    // Wide screens get a rail beside the content; phones get a bar floating over it, frosted, with lists padded by
    // LocalNavBarPadding so their last items scroll clear of it.
    val rail = useNavRail(LocalConfiguration.current.screenWidthDp)
    val density = LocalDensity.current
    var barHeight by remember { mutableStateOf(0.dp) }
    val colors = MaterialTheme.colorScheme
    val shelf = LocalShelfColors.current
    val pageEnd = shelf?.pageEnd ?: colors.background
    val navBar = shelf?.navBar ?: colors.surfaceContainer
    val navPill = shelf?.navPill ?: colors.primary
    val onNavPill = shelf?.onNavPill ?: colors.onPrimary
    // The purple bar is glass over the tab behind it; where blur is off it is the same purple, solid.
    val navHaze = remember { HazeState() }
    val navGlass = !rail && LocalMurasaki.current && LocalBlurEnabled.current
    // On anime Home both bars take the colour of the box passing them; the other tabs keep their own.
    val homeLayers = remember { HomeLayerTracker() }
    val layerColors = shelf?.layers.orEmpty()
    val layerBlend = with(density) { 36.dp.toPx() }
    val homeShare = animateFloatAsState(
        if ((currentTab == null || currentTab == Tab.HOME) && !reading) 1f else 0f,
        tween(if (reduceMotion) 0 else Motion.Short),
        label = "homeLayers",
    )
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = onNavPill,
        selectedTextColor = colors.onSurface,
        indicatorColor = navPill,
        unselectedIconColor = NavInactive,
        unselectedTextColor = NavInactive,
    )
    val railColors = NavigationRailItemDefaults.colors(
        selectedIconColor = onNavPill,
        selectedTextColor = colors.onSurface,
        indicatorColor = navPill,
        unselectedIconColor = NavInactive,
        unselectedTextColor = NavInactive,
    )
    fun onTab(tab: Tab) {
        if (tab == Tab.EXPLORE) nav.navigateTab(Routes.explore()) else nav.navigateTab(tab.route)
    }
    // The Scaffold this replaced set the content colour; without it, plain Text falls back to black.
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
    Row(Modifier.fillMaxSize().background(colors.background)) {
        if (rail) {
            AnimatedVisibility(
                visible = currentTab != null,
                // Animate the width too, so the content beside the rail moves smoothly instead of jumping 80dp.
                enter = expandHorizontally(expandFrom = Alignment.Start) + slideInHorizontally { -it },
                exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + slideOutHorizontally { -it },
            ) {
                NavigationRail(containerColor = colors.surfaceContainerLow) {
                    Tab.entries.take(2).forEach { tab -> RailItem(tab, currentTab, reading, ::onTab, railColors) }
                    ModeNavButton(reading, onToggle = { setMode(!reading) }, Modifier.padding(vertical = 8.dp))
                    Tab.entries.drop(2).forEach { tab -> RailItem(tab, currentTab, reading, ::onTab, railColors) }
                }
            }
        }
        val systemNav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val navPad = navContentPadding(rail, currentTab != null, barHeight.value, systemNav.value).dp
        Box(Modifier.weight(1f).fillMaxHeight()) {
          CompositionLocalProvider(LocalNavBarPadding provides navPad, LocalHomeLayerTracker provides homeLayers) {
            Column(Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = currentTab != null,
                enter = if (reduceMotion) EnterTransition.None else expandVertically(),
                exit = if (reduceMotion) ExitTransition.None else shrinkVertically(),
            ) {
                ModeTopBar(
                    onSupport = {
                        runCatching { nobarContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(com.fuwanime.ui.legal.TRAKTEER_URL))) }
                    },
                    onSettings = { nav.navigate(Routes.SETTINGS) },
                    incognito = incognito,
                    onTurnOffIncognito = { modeScope.launch { container.settingsStore.setIncognito(false) } },
                    profile = profile,
                    reduceMotion = reduceMotion,
                    onProfile = { profileSheet = true },
                    accountSignedIn = accountAuth != null,
                    onAccount = { accountSheet = true },
                    tint = { homeLayers.top(it, layerColors, layerBlend, homeShare.value) },
                )
            }
            // The bar already pads the status bar, so tab screens below it must not pad it again.
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .then(if (currentTab != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)
                    // Only while the bar is up, so the player is never drawn into it.
                    .then(if (navGlass && currentTab != null) Modifier.hazeSource(navHaze) else Modifier),
            ) {
            SharedTransitionLayout {
                CompositionLocalProvider(LocalSharedScope provides this, LocalReduceMotion provides reduceMotion) {
                    NavHost(
                        navController = nav,
                        startDestination = Routes.HOME,
                        // Tabs fade through; detail/player move along the X axis under their flying shared element.
                        enterTransition = { if (involvesOverlay()) PageIn else FadeThroughIn },
                        exitTransition = { if (involvesOverlay()) PageOut else FadeThroughOut },
                        popEnterTransition = { if (involvesOverlay()) PageBackIn else FadeThroughIn },
                        popExitTransition = { if (involvesOverlay()) PageBackOut else FadeThroughOut },
                    ) {
                        composable(Routes.HOME) {
                            Scoped { ModeCrossfade(reading) { r ->
                                if (r) {
                                    MangaTabScreen(
                                        onMangaClick = openMangaFrom,
                                        onRead = { m, c -> nav.navigate(Routes.mangaReader(m, c)) },
                                        onUpdatesAll = { nav.navigate(Routes.UPDATES) },
                                        onGenre = { g -> openExplore(g, false) },
                                    )
                                } else {
                                HomeRoute(
                                    onAnimeClick = openAnime,
                                    onContinue = { e ->
                                        nav.navigate(
                                            Routes.player(
                                                e.animeId, e.episodeId, e.episodeNumber,
                                                e.episodeThumbnail.ifBlank { e.animeCover },
                                                shared = sharedEpisodeKey(e.episodeId, "home-cw"),
                                            ),
                                        )
                                    },
                                    onMangaContinue = { h -> nav.navigate(Routes.mangaReader(h.mangaId, h.chapterId)) },
                                    onSchedule = { nav.navigateTab(Routes.SCHEDULE) },
                                    onExplore = { g -> openExplore(g, false) },
                                    onUpcomingAll = { nav.navigate(Routes.UPCOMING) },
                                    nobarAvailable = nobarHost != null,
                                    onJoinNobar = { code -> navScope.launch { joinNobarRoom(code) } },
                                    loadPublicRooms = { container.nobarSession.publicRooms() },
                                    onOpenLeaderboard = { nav.navigate(Routes.LEADERBOARD) },
                                    onOpenPicks = { nav.navigate(Routes.PICKS) },
                                )
                                }
                            } }
                        }
                        composable(
                            Routes.EXPLORE,
                            arguments = listOf(
                                navArgument("genre") { type = NavType.StringType; defaultValue = "" },
                                navArgument("focus") { type = NavType.BoolType; defaultValue = false },
                            ),
                        ) { entry ->
                            Scoped {
                                ExploreRoute(
                                    focusSearch = entry.arguments?.getBoolean("focus") == true,
                                    onAnimeClick = openAnime,
                                    onMangaClick = openMangaFrom,
                                    onMangaSourceClick = openMangaInSource,
                                    onNovelOpen = { nav.navigate(Routes.novelDetail(it)) },
                                    mangaMode = reading,
                                    genre = entry.arguments?.getString("genre").orEmpty(),
                                )
                            }
                        }
                        composable(
                            Routes.MANGA_DETAIL,
                            arguments = listOf(
                                navArgument("mangaId") { type = NavType.StringType },
                                navArgument("from") { type = NavType.StringType; defaultValue = "" },
                                navArgument("src") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { entry ->
                            val id = entry.arguments?.getString("mangaId").orEmpty()
                            val src = entry.arguments?.getString("src").orEmpty()
                            Scoped {
                                MangaDetailRoute(
                                    id,
                                    origin = entry.from(),
                                    source = src,
                                    onBack = { nav.popBackStack() },
                                    onRead = { m, c -> nav.navigate(Routes.mangaReader(m, c, src)) },
                                    onGenre = { g ->
                                        // A manga genre only makes sense in the reading-mode Explore.
                                        modeScope.launch {
                                            container.settingsStore.setContentMode(ContentMode.READING)
                                            openExplore(g, false)
                                        }
                                    },
                                )
                            }
                        }
                        composable(
                            Routes.MANGA_READER,
                            arguments = listOf(
                                navArgument("mangaId") { type = NavType.StringType },
                                navArgument("chapterId") { type = NavType.StringType },
                                navArgument("src") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { entry ->
                            Scoped {
                                MangaReaderRoute(
                                    entry.arguments?.getString("mangaId").orEmpty(),
                                    entry.arguments?.getString("chapterId").orEmpty(),
                                    source = entry.arguments?.getString("src").orEmpty(),
                                    onBack = { nav.popBackStack() },
                                )
                            }
                        }
                        composable(Routes.NOVEL) {
                            Scoped { NovelRoute(onNovel = { nav.navigate(Routes.novelDetail(it)) }, onBack = { nav.popBackStack() }) }
                        }
                        composable(
                            Routes.NOVEL_DETAIL,
                            arguments = listOf(navArgument("slug") { type = NavType.StringType }),
                        ) { entry ->
                            val slug = entry.arguments?.getString("slug").orEmpty()
                            Scoped {
                                NovelDetailRoute(slug, onRead = { s, n -> nav.navigate(Routes.novelReader(s, n)) }, onBack = { nav.popBackStack() })
                            }
                        }
                        composable(
                            Routes.NOVEL_READER,
                            arguments = listOf(
                                navArgument("slug") { type = NavType.StringType },
                                navArgument("number") { type = NavType.IntType },
                            ),
                        ) { entry ->
                            val slug = entry.arguments?.getString("slug").orEmpty()
                            val number = entry.arguments?.getInt("number") ?: 1
                            Scoped {
                                NovelReaderRoute(slug, number, onNavigate = { nav.navigate(Routes.novelReader(slug, it)) }, onBack = { nav.popBackStack() })
                            }
                        }
                        composable(Routes.SCHEDULE) {
                            Scoped { ModeCrossfade(reading) { r ->
                                if (r) {
                                    ReadingScheduleRoute(
                                        onMangaClick = openMangaFrom,
                                        onRead = { m, c -> nav.navigate(Routes.mangaReader(m, c)) },
                                        onNovelClick = { nav.navigate(Routes.NOVEL) })
                                } else {
                                    ScheduleRoute(onAnimeClick = openAnime)
                                }
                            } }
                        }
                        composable(Routes.LIBRARY) {
                            Scoped { ModeCrossfade(reading) { r ->
                                if (r) {
                                    ReadingLibraryRoute(onMangaClick = openManga)
                                } else {
                                LibraryRoute(
                                    onAnimeClick = openAnime,
                                    onResume = { e -> nav.navigate(playerRouteFor(e, "library")) },
                                    onPlayDownload = { d -> nav.navigate(Routes.player(d.animeId, d.episodeId, d.episodeNumber)) },
                                    onStats = { nav.navigate(Routes.STATS) },
                                    onUpdates = { nav.navigate(Routes.UPDATES) },
                                    onMangaClick = openManga,
                                    onQrSend = { nav.navigate(Routes.QR_EXPORT) },
                                    onQrReceive = { nav.navigate(Routes.QR_SCAN) },
                                )
                                }
                            } }
                        }
                        composable(
                            Routes.DETAIL,
                            arguments = listOf(
                                navArgument("animeId") { type = NavType.StringType },
                                navArgument("from") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { entry ->
                            Scoped {
                                DetailRoute(
                                    origin = entry.from(),
                                    entryKey = entry.id,
                                    onBack = { nav.popBackStack() },
                                    onPlay = { anime, ep, shared, thumb -> play(anime.id, ep, shared, thumb) },
                                    onPlayTrailer = { url, title, thumb ->
                                        nav.navigate(Routes.trailer(url, title, thumb))
                                    },
                                    onAnimeClick = openAnime,
                                    onGenre = { g -> openExplore(g, false) },
                                    onOpenManga = openManga,
                                )
                            }
                        }
                        composable(Routes.UPCOMING) {
                            Scoped {
                                UpcomingAllRoute(
                                    onBack = { nav.popBackStack() },
                                    onAnimeClick = openAnime,
                                )
                            }
                        }
                        composable(
                            Routes.UPCOMING_DETAIL,
                            arguments = listOf(
                                navArgument("anilistId") { type = NavType.IntType },
                            ),
                        ) { entry ->
                            val anilistId = entry.arguments?.getInt("anilistId") ?: 0
                            Scoped {
                                UpcomingDetailRoute(
                                    anilistId = anilistId,
                                    onBack = { nav.popBackStack() },
                                    onPlayTrailer = { url, title, thumb ->
                                        nav.navigate(Routes.trailer(url, title, thumb))
                                    },
                                    onAnimeClick = openAnime,
                                )
                            }
                        }
                        composable(
                            Routes.PLAYER,
                            arguments = listOf(
                                navArgument("animeId") { type = NavType.StringType },
                                navArgument("episodeId") { type = NavType.StringType },
                                navArgument("number") { type = NavType.StringType; defaultValue = "" },
                                navArgument("thumb") { type = NavType.StringType; defaultValue = "" },
                                navArgument("shared") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { entry ->
                            Scoped {
                                PlayerRoute(
                                    sharedKey = entry.arguments?.getString("shared")?.takeIf { it.isNotBlank() },
                                    onBack = { nav.popBackStack() },
                                    onOpenAnime = { a ->
                                        nav.popBackStack()
                                        openAnime(a, "player")
                                    },
                                    onOpenEpisode = { animeId, episodeId ->
                                        nav.popBackStack()
                                        nav.navigate(Routes.player(animeId, episodeId, ""))
                                    },
                                )
                            }
                        }
                        composable(
                            Routes.TRAILER,
                            arguments = listOf(
                                navArgument("url") { type = NavType.StringType },
                                navArgument("title") { type = NavType.StringType; defaultValue = "" },
                                navArgument("thumb") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { entry ->
                            TrailerPlayerRoute(
                                url = entry.arguments?.getString("url").orEmpty(),
                                title = entry.arguments?.getString("title").orEmpty(),
                                thumbnail = entry.arguments?.getString("thumb").orEmpty(),
                                onBack = { nav.popBackStack() },
                            )
                        }
                        composable(Routes.UPDATES) {
                            Scoped {
                                UpdatesRoute(
                                    onBack = { nav.popBackStack() },
                                    onAnime = { id -> nav.navigate(Routes.detail(id, "updates")) },
                                    onChapter = { m, c -> nav.navigate(Routes.mangaReader(m, c)) },
                                )
                            }
                        }
                        composable(Routes.STATS) { Scoped { StatsRoute(onBack = { nav.popBackStack() }, onExplore = { nav.navigateTab(Routes.explore()) }) } }
                        composable(Routes.SETTINGS) {
                            Scoped { BlackPages {
                                SettingsRoute(
                                    onBack = { nav.popBackStack() },
                                    onOpenLegal = { type -> nav.navigate(Routes.legal(type)) },
                                    onOpenProfile = { nav.navigate(Routes.PROFILE) },
                                    onOpenSourceStatus = { nav.navigate(Routes.SOURCE_STATUS) },
                                    onOpenStorage = { nav.navigate(Routes.STORAGE) },
                                    onQrSend = { nav.navigate(Routes.QR_EXPORT) },
                                    onQrReceive = { nav.navigate(Routes.QR_SCAN) },
                                    onOpenLeaderboard = { nav.navigate(Routes.LEADERBOARD) },
                                )
                            } }
                        }
                        composable(Routes.STORAGE) { Scoped { BlackPages { StorageRoute(onBack = { nav.popBackStack() }) } } }
                        composable(Routes.SOURCE_STATUS) { Scoped { BlackPages { SourceStatusRoute(onBack = { nav.popBackStack() }) } } }
                        composable(Routes.QR_EXPORT) { Scoped { QrExportRoute(onBack = { nav.popBackStack() }) } }
                        composable(Routes.QR_SCAN) { Scoped { QrScanRoute(onBack = { nav.popBackStack() }) } }
                        composable(Routes.PROFILE) {
                            Scoped {
                                ProfileRoute(
                                    onBack = { nav.popBackStack() },
                                    onOpenPicks = { nav.navigate(Routes.PICKS) },
                                    onOpenPicksList = { slug -> nav.navigate(Routes.picksDetail(slug)) },
                                    onEditPicksList = { slug -> nav.navigate(Routes.picksEdit(slug)) },
                                    onStats = { nav.navigate(Routes.STATS) },
                                    onLeaderboard = { nav.navigate(Routes.WATCH_LEADERBOARD) },
                                )
                            }
                        }
                        composable(Routes.LEADERBOARD) { Scoped { LeaderboardRoute(onBack = { nav.popBackStack() }) } }
                        composable(Routes.WATCH_LEADERBOARD) {
                            Scoped {
                                WatchLeaderboardRoute(
                                    onBack = { nav.popBackStack() },
                                    onOpenProfile = { username -> nav.navigate(Routes.communityProfile(username)) },
                                )
                            }
                        }
                        composable(Routes.PICKS) {
                            Scoped {
                                PicksRoute(
                                    onBack = { nav.popBackStack() },
                                    onOpenDetail = { slug -> nav.navigate(Routes.picksDetail(slug)) },
                                    onPublish = { nav.navigate(Routes.PICKS_PUBLISH) },
                                    onOpenFeed = { nav.navigate(Routes.COMMUNITY_FEED) },
                                )
                            }
                        }
                        composable(
                            Routes.PICKS_DETAIL,
                            arguments = listOf(navArgument("slug") { type = NavType.StringType; defaultValue = "" }),
                        ) { entry ->
                            Scoped {
                                PicksDetailRoute(
                                    slug = entry.arguments?.getString("slug").orEmpty(),
                                    onBack = { nav.popBackStack() },
                                    onEdit = { slug -> nav.navigate(Routes.picksEdit(slug)) },
                                    onOpenProfile = { username -> nav.navigate(Routes.communityProfile(username)) },
                                    onOpenItem = openPicksItem,
                                )
                            }
                        }
                        composable(Routes.PICKS_PUBLISH) {
                            Scoped {
                                PicksEditorRoute(
                                    editSlug = null,
                                    onBack = { nav.popBackStack() },
                                    onDone = { slug ->
                                        nav.popBackStack()
                                        if (slug != null) nav.navigate(Routes.picksDetail(slug))
                                    },
                                    onOpenPublished = { slug -> nav.navigate(Routes.picksDetail(slug)) },
                                )
                            }
                        }
                        composable(
                            Routes.PICKS_EDIT,
                            arguments = listOf(navArgument("slug") { type = NavType.StringType; defaultValue = "" }),
                        ) { entry ->
                            Scoped {
                                PicksEditorRoute(
                                    editSlug = entry.arguments?.getString("slug")?.takeIf { it.isNotBlank() },
                                    onBack = { nav.popBackStack() },
                                    onDone = { nav.popBackStack() },
                                    onOpenPublished = { slug -> nav.navigate(Routes.picksDetail(slug)) },
                                )
                            }
                        }
                        composable(
                            Routes.PICKS_DEEP_LINK,
                            arguments = listOf(navArgument("slug") { type = NavType.StringType; defaultValue = "" }),
                        ) { entry ->
                            val slug = entry.arguments?.getString("slug").orEmpty()
                            Scoped {
                                PicksDetailRoute(
                                    slug = slug,
                                    onBack = { nav.popBackStack() },
                                    onEdit = { target -> nav.navigate(Routes.picksEdit(target)) },
                                    fallbackUrl = com.fuwanime.data.community.picksShareUrl(slug),
                                    onOpenProfile = { username -> nav.navigate(Routes.communityProfile(username)) },
                                    onOpenItem = openPicksItem,
                                )
                            }
                        }
                        composable(Routes.COMMUNITY_FEED) {
                            Scoped {
                                CommunityFeedRoute(
                                    onBack = { nav.popBackStack() },
                                    onOpenList = { slug -> nav.navigate(Routes.picksDetail(slug)) },
                                    onOpenProfile = { username -> nav.navigate(Routes.communityProfile(username)) },
                                )
                            }
                        }
                        composable(
                            Routes.COMMUNITY_PROFILE,
                            arguments = listOf(navArgument("username") { type = NavType.StringType; defaultValue = "" }),
                        ) { entry ->
                            val username = entry.arguments?.getString("username").orEmpty()
                            Scoped {
                                CommunityProfileRoute(
                                    username = username,
                                    onBack = { nav.popBackStack() },
                                    onOpenList = { slug -> nav.navigate(Routes.picksDetail(slug)) },
                                    onOpenFollows = { user, kind -> nav.navigate(Routes.communityFollows(user, kind)) },
                                    onOpenSettings = { nav.navigate(Routes.COMMUNITY_PROFILE_SETTINGS) },
                                    onEditList = { slug -> nav.navigate(Routes.picksEdit(slug)) },
                                )
                            }
                        }
                        composable(
                            Routes.COMMUNITY_FOLLOWS,
                            arguments = listOf(
                                navArgument("username") { type = NavType.StringType; defaultValue = "" },
                                navArgument("kind") { type = NavType.StringType; defaultValue = "followers" },
                            ),
                        ) { entry ->
                            val username = entry.arguments?.getString("username").orEmpty()
                            val kind = entry.arguments?.getString("kind") ?: "followers"
                            Scoped {
                                CommunityFollowsRoute(
                                    username = username,
                                    kind = kind,
                                    onBack = { nav.popBackStack() },
                                    onOpenProfile = { user -> nav.navigate(Routes.communityProfile(user)) },
                                )
                            }
                        }
                        composable(Routes.COMMUNITY_PROFILE_SETTINGS) {
                            Scoped { CommunityProfileSettingsRoute(onBack = { nav.popBackStack() }) }
                        }
                        composable(
                            Routes.LEGAL,
                            arguments = listOf(navArgument("type") { type = NavType.StringType; defaultValue = "privacy" }),
                        ) { entry ->
                            Scoped {
                                LegalRoute(
                                    type = entry.arguments?.getString("type") ?: "privacy",
                                    onBack = { nav.popBackStack() },
                                )
                            }
                        }
                    }
                }
            }
            }
            }
            // Floats over the tab content just above the bar, so showing it never shifts the layout.
            if (incognito && currentTab == null) {
                IncognitoBadge(
                    onTurnOff = { modeScope.launch { container.settingsStore.setIncognito(false) } },
                    modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.statusBars).padding(end = 8.dp, top = 2.dp),
                )
            }
            if (currentTab != null) {
                OfflinePill(netState, reduceMotion, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp + navPad))
                val sheetProfile = profile
                if (profileSheet && sheetProfile != null) {
                    ProfileSheet(
                        p = sheetProfile,
                        reduceMotion = reduceMotion,
                        onEquip = { id -> modeScope.launch { container.profileRepository.setEquippedBorder(id) } },
                        onOpenProfile = { profileSheet = false; nav.navigate(Routes.PROFILE) },
                        onDismiss = { profileSheet = false },
                    )
                }
                if (accountSheet) {
                    TopBarAccountOverlay(
                        signedIn = accountAuth != null,
                        onDismiss = { accountSheet = false },
                    )
                }
            }
          }
            if (!rail) {
                // Unscoped overload: inside the Row, the RowScope one would be picked otherwise.
                androidx.compose.animation.AnimatedVisibility(
                    visible = currentTab != null,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    // The measured box includes the margins and the system bar, so tab lists clear the whole capsule.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                            // Fades the content out under the capsule instead of cutting it off.
                            .drawBehind {
                                val end = homeLayers.bottom(pageEnd, layerColors, layerBlend, homeShare.value)
                                drawRect(Brush.verticalGradient(listOf(Color.Transparent, end.copy(alpha = 0.92f))))
                            }
                            .navigationBarsPadding()
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                    ) {
                        NavigationBar(
                            modifier = Modifier
                                .shadow(12.dp, NavCapsule)
                                .clip(NavCapsule)
                                .background(navBar)
                                .then(if (navGlass) Modifier.tintedGlass(navHaze, navBar, NavGlass) else Modifier)
                                .border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), NavCapsule),
                            containerColor = Color.Transparent,
                            // Keeps the first and last tab off the capsule's round ends.
                            windowInsets = WindowInsets(left = 6.dp, right = 6.dp),
                        ) {
                            // Home, Explore | mode switch | Schedule, Library: the switch sits dead centre.
                            Tab.entries.forEachIndexed { i, tab ->
                                if (i == 2) {
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        ModeNavButton(reading, onToggle = { setMode(!reading) })
                                    }
                                }
                                val selected = tab == currentTab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { onTab(tab) },
                                    icon = { Icon(tabIcon(tab, reading, selected), null) },
                                    label = { NavLabel(stringResource(tab.label), selected) },
                                    colors = itemColors,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun RailItem(
    tab: Tab,
    currentTab: Tab?,
    reading: Boolean,
    onTab: (Tab) -> Unit,
    colors: NavigationRailItemColors,
) {
    val selected = tab == currentTab
    NavigationRailItem(
        selected = selected,
        onClick = { onTab(tab) },
        icon = { Icon(tabIcon(tab, reading, selected), null) },
        label = { NavLabel(stringResource(tab.label), selected) },
        colors = colors,
    )
}

@Composable
private fun NavLabel(text: String, selected: Boolean) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, navLabelFontScale(d.fontScale))) {
        Text(text, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TopBarAccountOverlay(signedIn: Boolean, onDismiss: () -> Unit) {
    if (!signedIn) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = onDismiss,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box {
                com.fuwanime.ui.account.AccountAuthScreen(onAuthenticated = onDismiss)
                androidx.compose.material3.TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp),
                ) {
                    Text(stringResource(R.string.watch_close))
                }
            }
        }
    } else {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                com.fuwanime.ui.account.AccountManageCard()
            }
        }
    }
}
