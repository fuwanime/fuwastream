package com.fuwanime.ui.home
import com.fuwanime.ui.components.FuwaLinearProgress
import com.fuwanime.ui.donate.formatRupiah
import com.fuwanime.ui.donate.goalProgress

import androidx.activity.compose.ReportDrawnWhen
import com.fuwanime.R
import com.fuwanime.util.typeLabel
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.ui.res.stringResource
import com.fuwanime.ui.settings.rememberRestoreFlow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material.icons.rounded.Restore
import com.fuwanime.ui.components.FuwaSnackbarHost
import com.fuwanime.ui.components.IconWithTooltip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import com.fuwanime.ui.components.LocalBlurEnabled
import com.fuwanime.ui.components.LocalNavBarPadding
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.fuwanime.ui.motion.LocalReduceMotion
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.fuwanime.ui.components.FuwaChip
import com.fuwanime.ui.components.ImageScrim
import com.fuwanime.ui.components.MicroPill
import com.fuwanime.ui.components.Pill
import com.fuwanime.ui.components.TagChip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import com.fuwanime.ui.motion.Motion
import com.fuwanime.ui.motion.sharedPosterKey
import com.fuwanime.ui.motion.sharedKey
import com.fuwanime.ui.motion.pressScale
import com.fuwanime.ui.motion.OpenAnime
import com.fuwanime.data.Anime
import com.fuwanime.data.UpdateRepository
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.ui.components.ContinueWatchingCard
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.RefreshHairline
import com.fuwanime.ui.components.PosterCard
import com.fuwanime.ui.components.PosterRow
import com.fuwanime.ui.components.SectionHeader
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.util.airTime
import com.fuwanime.util.compactNumber
import com.fuwanime.util.relativeTime
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.delay

val QuickGenres = listOf(
    "Action", "Fantasy", "Romance", "Comedy", "Isekai", "Slice of Life",
    "School", "Drama", "Supernatural", "Sci-Fi", "Mystery", "Sports",
)

@Composable
fun HomeRoute(
    onAnimeClick: OpenAnime,
    onContinue: (WatchHistoryEntity) -> Unit,
    onMangaContinue: (MangaHistoryEntity) -> Unit,
    onSchedule: () -> Unit,
    onExplore: (genre: String?) -> Unit,
    onUpcomingAll: () -> Unit = {},
    nobarAvailable: Boolean = false,
    onJoinNobar: (String) -> Unit = {},
    loadPublicRooms: suspend () -> List<com.fuwanime.data.nobar.PublicRoom> = { emptyList() },
    onOpenLeaderboard: () -> Unit = {},
    onOpenPicks: () -> Unit = {},
) {
    val vm: HomeViewModel = fuwaViewModel { c, _ ->
        HomeViewModel(
            c.animeRepository, c.libraryRepository, c.updateRepository, c.settingsStore,
            c.networkStatus, c.backupRepository, c.mangaLibrary, c.mangaRepository, c.appInstaller,
            c.upcomingRepository, c.leaderboardApi,
        )
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val goal by vm.goal.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    val install by vm.install.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { vm.onPermissionResult() }
    LaunchedEffect(install) {
        if (install is HomeViewModel.Install.NeedsPermission) vm.permissionIntent()?.let { permissionLauncher.launch(it) }
    }
    val showRestore by vm.showRestorePrompt.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.onOpened() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val restore = rememberRestoreFlow(
        vm.backup,
        onRestored = { vm.dismissRestorePrompt() },
        onMessage = { message -> scope.launch { snackbar.showSnackbar(message) } },
    )
    Box(Modifier.fillMaxSize()) {
        HomeScreen(
            state = state,
            todayLabel = stringResource(vm.today.full),
            onRefresh = vm::refresh,
            update = update,
            install = install,
            onInstallUpdate = vm::installUpdate,
            onDismissUpdate = vm::dismissUpdate,
            showRestore = showRestore,
            onRestore = restore,
            onDismissRestore = { vm.dismissRestorePrompt() },
            onAnimeClick = onAnimeClick,
            onContinue = onContinue,
            onMangaContinue = onMangaContinue,
            onHideContinue = vm::hideFromContinue,
            onSchedule = onSchedule,
            onExplore = onExplore,
            onUpcomingAll = onUpcomingAll,
            nobarAvailable = nobarAvailable,
            onJoinNobar = onJoinNobar,
            loadPublicRooms = loadPublicRooms,
            goal = goal,
            onOpenLeaderboard = onOpenLeaderboard,
            onOpenPicks = onOpenPicks,
        )
        FuwaSnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).padding(bottom = LocalNavBarPadding.current),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun HomeScreen(
    state: HomeUiState,
    todayLabel: String,
    onRefresh: () -> Unit,
    update: UpdateRepository.UpdateInfo?,
    install: HomeViewModel.Install,
    onInstallUpdate: () -> Unit,
    onDismissUpdate: () -> Unit,
    showRestore: Boolean,
    onRestore: () -> Unit,
    onDismissRestore: () -> Unit,
    onAnimeClick: OpenAnime,
    onContinue: (WatchHistoryEntity) -> Unit,
    onMangaContinue: (MangaHistoryEntity) -> Unit,
    onHideContinue: (HomeContinue) -> Unit,
    onSchedule: () -> Unit,
    onExplore: (String?) -> Unit,
    onUpcomingAll: () -> Unit = {},
    nobarAvailable: Boolean = false,
    onJoinNobar: (String) -> Unit = {},
    loadPublicRooms: suspend () -> List<com.fuwanime.data.nobar.PublicRoom> = { emptyList() },
    goal: HomeViewModel.HomeGoal? = null,
    onOpenLeaderboard: () -> Unit = {},
    onOpenPicks: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val feed = state.feed
    val heroPages = remember(state.feed, state.continueItems) { state.heroPages }
    ReportDrawnWhen { feed.popular.isNotEmpty() }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var showNobarSheet by remember { mutableStateOf(false) }

    PullToRefreshBox(isRefreshing = feed.refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalNavBarPadding.current), modifier = Modifier.fillMaxSize()) {
            item(key = "hero") {
                val heroLoading = feed.loading && heroPages.pages.isEmpty()
                Crossfade(heroLoading, animationSpec = tween(Motion.Medium), label = "hero") { loading ->
                    if (loading) {
                        SkeletonBox(
                            Modifier.padding(top = heroClearance()).padding(horizontal = 16.dp)
                                .fillMaxWidth().height(heroCardHeightDp(LocalDensity.current.fontScale).dp),
                            shape = MaterialTheme.shapes.large,
                        )
                    } else if (heroPages.pages.isNotEmpty()) {
                        HeroPager(heroPages.pages, { onAnimeClick(it, "home-hero") }, onContinue)
                    } else {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            // Show at most one priority banner below the hero so the feed stays breathable.
            when {
                update != null -> item(key = "updateBanner") {
                    UpdateBanner(update, onClick = { showUpdateSheet = true }, onDismiss = onDismissUpdate)
                }
                showRestore -> item(key = "restoreBanner") { RestoreBanner(onRestore, onDismissRestore) }
                state.updates.total > 0 -> item(key = "updatesSummary") { UpdatesSummary(state.updates) }
            }

            item(key = "home-features") {
                HomeFeatureCards(
                    nobarAvailable = nobarAvailable,
                    onNobarClick = { showNobarSheet = true },
                    onPicksClick = onOpenPicks,
                )
            }

            if (goal != null) {
                item(key = "home-goal") { HomeGoalCard(goal, onOpenLeaderboard) }
            }

            if (feed.error != null && feed.popular.isEmpty()) {
                item { ErrorState(feed.error, onRefresh) }
            }

            if (heroPages.continueRemainder.isNotEmpty()) {
                item(key = "cw") {
                    Section(stringResource(R.string.browse_home_continue)) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                heroPages.continueRemainder,
                                key = {
                                    when (it) {
                                        is HomeContinue.Anime -> "a-" + it.entry.episodeId
                                        is HomeContinue.Manga -> "m-" + it.entry.chapterId
                                    }
                                },
                            ) { item ->
                                when (item) {
                                    is HomeContinue.Anime -> ContinueWatchingCard(
                                        item.entry,
                                        onClick = { onContinue(item.entry) },
                                        sharedOrigin = "home-cw",
                                        onHide = { onHideContinue(item) },
                                    )
                                    is HomeContinue.Manga -> MangaContinueCard(
                                        item.entry,
                                        onClick = { onMangaContinue(item.entry) },
                                        onHide = { onHideContinue(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.collectionLatest.isNotEmpty()) {
                item(key = "collectionLatest") {
                    Section(stringResource(R.string.ux_collection_updates)) {
                        PosterRow(
                            state.collectionLatest.map { it.anime },
                            loading = false,
                            onClick = { onAnimeClick(it, "home-collection") },
                            origin = "home-collection",
                            caption = { a -> state.collectionLatest.firstOrNull { it.anime.id == a.id }?.episodeLabel },
                        )
                    }
                }
            }

            if (feed.loading || feed.latest.isNotEmpty()) {
                item(key = "latest") {
                    Section(stringResource(R.string.browse_home_latest)) {
                        val releases = remember(feed.latest) { feed.latest.associateBy { it.anime.id } }
                        val res = LocalContext.current.resources
                        PosterRow(feed.latest.map { it.anime }, feed.loading, { onAnimeClick(it, "home-latest") }, origin = "home-latest", isNew = { true }, caption = { a ->
                            releases[a.id]?.let { r ->
                                listOf(r.episodeLabel.trim(), relativeTime(res, r.updatedAt))
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                    .ifBlank { null }
                            }
                        })
                    }
                }
            }

            if (feed.loading || feed.today.isNotEmpty()) {
                item(key = "today") {
                    Section(stringResource(R.string.browse_home_today), subtitle = todayLabel, onSeeAll = onSchedule) {
                        val releaseFmt = stringResource(R.string.browse_release_at, "%1\$s")
                        PosterRow(feed.today, feed.loading, { onAnimeClick(it, "home-today") }, origin = "home-today", caption = { a ->
                            a.nextAirTime.takeIf { it.isNotBlank() }?.let { releaseFmt.format(airTime(it)) }
                        })
                    }
                }
            }

            if (feed.loading || feed.thisSeason.isNotEmpty()) {
                item(key = "season") {
                    Section(stringResource(R.string.browse_home_airing), subtitle = stringResource(R.string.browse_home_airing_subtitle)) {
                        val seasonRes = LocalContext.current.resources
                        val viewsFmt = stringResource(R.string.browse_views, "%1\$s")
                        PosterRow(
                            feed.thisSeason, feed.loading, { onAnimeClick(it, "home-season") },
                            origin = "home-season", caption = { viewsFmt.format(compactNumber(seasonRes, it.views)) },
                        )
                    }
                }
            }

            item(key = "popular") {
                Section(stringResource(R.string.common_sort_popular), subtitle = stringResource(R.string.browse_home_popular_subtitle), onSeeAll = { onExplore(null) }) {
                    val top = feed.popular.take(4)
                    if (top.isEmpty()) {
                        PosterRow(top, feed.loading, { onAnimeClick(it, "home-popular") })
                    } else {
                        PopularGrid(top, { onAnimeClick(it, "home-popular") }, origin = "home-popular")
                    }
                }
            }

            if (feed.upcoming.isNotEmpty()) {
                item(key = "upcoming") {
                    Section(stringResource(R.string.browse_home_upcoming), onSeeAll = onUpcomingAll) {
                        PosterRow(
                            feed.upcoming.take(12),
                            loading = false,
                            onClick = { onAnimeClick(it, "home-upcoming") },
                            origin = "home-upcoming",
                            caption = { a -> a.airedStart.takeIf { it.isNotBlank() } },
                        )
                    }
                }
            }

            item(key = "genres") {
                Section(stringResource(R.string.browse_home_genres)) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(QuickGenres, key = { it }) { g ->
                            FuwaChip(label = g, selected = false, onClick = { onExplore(g) })
                        }
                    }
                }
            }
        }

        // Sync progress hairline along the top edge, just under the shared mode bar.
        RefreshHairline(feed.syncing)
    }

    if (showUpdateSheet && update != null) {
        UpdateSheet(update, install, onInstall = onInstallUpdate, onDismiss = { showUpdateSheet = false })
    }
    if (showNobarSheet) {
        HomeNobarJoinSheet(
            onDismiss = { showNobarSheet = false },
            onJoin = { code ->
                showNobarSheet = false
                onJoinNobar(code)
            },
            loadPublicRooms = loadPublicRooms,
        )
    }
}

/** Live Trakteer goal bar: title, progress and the rupiah pair; tapping opens the Top Donatur leaderboard. */
@Composable
private fun HomeGoalCard(goal: HomeViewModel.HomeGoal, onClick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = goal.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FuwaLinearProgress(
                    progress = { goalProgress(goal.collected, goal.target) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(
                            R.string.leaderboard_goal_progress,
                            formatRupiah(goal.collected, locale),
                            formatRupiah(goal.target, locale),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.home_goal_open),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

/** Two compact feature cards side by side: Watch Party (Nobar) on the left, Fuwa Picks on the right. */
@Composable
private fun HomeFeatureCards(nobarAvailable: Boolean, onNobarClick: () -> Unit, onPicksClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (nobarAvailable) {
            HomeFeatureCard(
                icon = Icons.Rounded.Groups,
                title = stringResource(R.string.nobar_title),
                subtitle = stringResource(R.string.nobar_home_subtitle),
                onClick = onNobarClick,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        HomeFeatureCard(
            icon = Icons.Rounded.Bookmark,
            title = stringResource(R.string.picks_title),
            subtitle = stringResource(R.string.picks_open_desc),
            onClick = onPicksClick,
            modifier = (if (nobarAvailable) Modifier.weight(1f) else Modifier.fillMaxWidth()).fillMaxHeight(),
        )
    }
}

@Composable
private fun HomeFeatureCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeNobarJoinSheet(
    onDismiss: () -> Unit,
    onJoin: (String) -> Unit,
    loadPublicRooms: suspend () -> List<com.fuwanime.data.nobar.PublicRoom>,
) {
    var rawCode by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    // The how-to comes first; "continue" reveals the join-by-code form. Survives rotation.
    var guideDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var rooms by remember { mutableStateOf<List<com.fuwanime.data.nobar.PublicRoom>?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    LaunchedEffect(reloadKey) { rooms = null; rooms = loadPublicRooms() }

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        if (!guideDone) {
            com.fuwanime.ui.components.NobarGuide(
                onContinue = { guideDone = true },
                modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp),
            )
            return@ModalBottomSheet
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.nobar_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.nobar_home_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            androidx.compose.material3.OutlinedTextField(
                value = rawCode,
                onValueChange = {
                    rawCode = it
                    invalid = false
                },
                label = { Text(stringResource(R.string.nobar_code_label)) },
                isError = invalid,
                supportingText = if (invalid) {
                    { Text(stringResource(R.string.nobar_code_invalid)) }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            )
            Button(
                onClick = {
                    val normalized = com.fuwanime.data.nobar.RoomCode.normalize(rawCode)
                    if (normalized == null) {
                        invalid = true
                    } else {
                        onJoin(normalized)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.nobar_join),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            com.fuwanime.ui.player.NobarPublicRooms(
                rooms = rooms,
                onJoin = { onJoin(it.code) },
                onRefresh = { reloadKey++ },
            )
        }
    }
}

/** Breathing room above the hero card; the shared top bar above the list already clears the status bar. */
private fun heroClearance(): Dp = 8.dp

/** Tonal update banner: a primaryContainer card, whole card taps through to the release notes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateBanner(info: UpdateRepository.UpdateInfo, onClick: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.SystemUpdateAlt, null, modifier = Modifier.size(24.dp))
            Text(
                stringResource(R.string.browse_update_banner, info.tag.removePrefix("v")),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, stringResource(R.string.browse_update_dismiss_cd), modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Tonal "since last visit" summary card in the secondary container role. */
@Composable
private fun UpdatesSummary(updates: HomeUpdates) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Notifications, null, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(stringResource(R.string.ux_since_last), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.ux_updates_summary, updates.total), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/**
 * Resume card for a manga: whole 2:3 cover (never cropped) beside the title, one resume action that names
 * the chapter, and a thin page-progress bar. Shared by anime Home's Lanjutkan row and Manga Home.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MangaContinueCard(entry: MangaHistoryEntity, onClick: () -> Unit, onHide: (() -> Unit)? = null) {
    val progress = if (entry.pageCount > 0) ((entry.page + 1f) / entry.pageCount).coerceIn(0f, 1f) else 0f
    val press = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier
            .width(264.dp)
            .pressScale(press)
            .border(0.5.dp, colors.outlineVariant.copy(alpha = 0.25f), MaterialTheme.shapes.medium),
        shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLow,
        interactionSource = press,
    ) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.height(104.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small)
                    .background(colors.surfaceContainerHigh),
            ) {
                NetImage(entry.coverUrl.orEmpty(), Modifier.fillMaxSize(), entry.mangaTitle, contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f).height(104.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        entry.mangaTitle,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(top = 2.dp),
                    )
                    if (onHide != null) {
                        IconButton(onClick = onHide, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.ux_hide_continue), modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Column {
                    Text(
                        stringResource(R.string.manga_detail_resume, entry.chapterLabel),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp).fillMaxWidth().height(3.dp).clip(CircleShape),
                        color = colors.primary,
                        trackColor = colors.onSurface.copy(alpha = 0.14f),
                        drawStopIndicator = {},
                        gapSize = 0.dp,
                    )
                }
            }
        }
    }
}

/** Tonal restore banner: tertiaryContainer card with a fully rounded filled-tonal action. */
@Composable
private fun RestoreBanner(onRestore: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 12.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(24.dp))
                Text(
                    stringResource(R.string.browse_restore_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.browse_restore_dismiss_cd), modifier = Modifier.size(18.dp))
                }
                FilledTonalButton(onClick = onRestore, contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.browse_restore), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateSheet(info: UpdateRepository.UpdateInfo, install: HomeViewModel.Install, onInstall: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SystemUpdateAlt, null, tint = MaterialTheme.colorScheme.primary)
                Text(info.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 10.dp))
            }
            Text(info.tag.removePrefix("v"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(
                if (info.notes.isBlank()) AnnotatedString(stringResource(R.string.browse_update_no_notes)) else releaseNotesText(info.notes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
            )
            when (install) {
                is HomeViewModel.Install.Downloading -> {
                    Text(stringResource(R.string.browse_update_downloading), style = MaterialTheme.typography.labelLarge)
                    if (install.progress >= 0f) FuwaLinearProgress(Modifier.fillMaxWidth(), progress = { install.progress })
                    else FuwaLinearProgress(Modifier.fillMaxWidth())
                }
                else -> {
                    val failure = when (install) {
                        HomeViewModel.Install.Failed -> R.string.browse_update_failed
                        HomeViewModel.Install.DigestMismatch -> R.string.browse_update_verify_failed
                        HomeViewModel.Install.SignerMismatch -> R.string.browse_update_signer_failed
                        else -> null
                    }
                    if (failure != null) {
                        Text(stringResource(failure), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = onInstall,
                        enabled = info.apkUrl != null,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 12.dp),
                    ) {
                        Icon(Icons.Rounded.SystemUpdateAlt, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.browse_update_install))
                    }
                    Text(
                        stringResource(R.string.browse_update_install_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** One feed section: emphasized shared header, 24dp rhythm between sections, 12dp down to the row. */
@Composable
private fun Section(
    title: String,
    subtitle: String? = null,
    onSeeAll: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.padding(top = 24.dp)) {
        SectionHeader(title, subtitle = subtitle, onSeeAll = onSeeAll)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
fun Wordmark(onDark: Boolean = false) {
    val style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, letterSpacing = (-0.03).em)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Fuwa", style = style, color = MaterialTheme.colorScheme.primary)
        Text("Stream", style = style, color = if (onDark) Color.White else MaterialTheme.colorScheme.onSurface)
    }
}


/** The API's images are small: decode one tiny and blur it, so the stretched backdrop never shows its pixels. */
@Composable
private fun AmbientBackdrop(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    AsyncImage(
        // Own cache key, so this tiny bitmap never stands in for the sharp poster. Below Android 12 blur is a no-op; the upscale still softens it.
        model = remember(url) { ImageRequest.Builder(context).data(url).size(64).memoryCacheKey("$url#ambient").crossfade(250).build() },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh).then(if (LocalBlurEnabled.current) Modifier.blur(36.dp, BlurredEdgeTreatment.Rectangle) else Modifier),
    )
}

/** Live TalkBack state: true while touch exploration is on. */
@Composable
private fun rememberTouchExplorationOn(): Boolean {
    val am = LocalContext.current.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
    var on by remember { mutableStateOf(am.isTouchExplorationEnabled) }
    DisposableEffect(am) {
        val l = android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        am.addTouchExplorationStateChangeListener(l)
        onDispose { am.removeTouchExplorationStateChangeListener(l) }
    }
    return on
}

/** Featured carousel: large rounded tonal cards that peek past the edges, auto-advancing every 6s. */
@Composable
private fun HeroPager(items: List<HeroPage>, onOpen: (Anime) -> Unit, onContinue: (WatchHistoryEntity) -> Unit) {
    val pager = rememberPagerState { items.size }
    val talkBackOn = rememberTouchExplorationOn()
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(pager, items.size, talkBackOn, reduceMotion) {
        while (heroAutoAdvance(items.size, false, talkBackOn, reduceMotion)) {
            delay(6_000)
            if (heroAutoAdvance(items.size, pager.isScrollInProgress, talkBackOn, reduceMotion)) {
                pager.animateScrollToPage((pager.currentPage + 1) % items.size)
            }
        }
    }
    Column(Modifier.padding(top = heroClearance())) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth().height(heroCardHeightDp(LocalDensity.current.fontScale).dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            beyondViewportPageCount = 1,
        ) { page ->
            HeroCard(items[page], page, onOpen, onContinue)
        }
        Row(
            Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(items.size) { i ->
                val selected = pager.currentPage == i
                val w by animateDpAsState(
                    if (selected) 20.dp else 6.dp,
                    spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
                    label = "dot",
                )
                Box(
                    Modifier
                        .height(6.dp)
                        .width(w)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                )
            }
        }
    }
}

/**
 * Editorial hero card: blurred ambient backdrop for atmosphere + uncropped 2:3 poster cleanly framed on the right
 * (96dp wide) so artwork is never cropped, while the left column gets ~190dp+ so titles and CTAs never truncate.
 */
@Composable
private fun HeroCard(page: HeroPage, index: Int, onOpen: (Anime) -> Unit, onContinue: (WatchHistoryEntity) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    val poster = when (page) { is HeroPage.Continue -> page.entry.animePoster; is HeroPage.Spotlight -> page.anime.poster }
    val title = when (page) { is HeroPage.Continue -> page.entry.animeTitle; is HeroPage.Spotlight -> page.anime.title }
    val open = { when (page) { is HeroPage.Continue -> onContinue(page.entry); is HeroPage.Spotlight -> onOpen(page.anime) } }
    val shared = if (page is HeroPage.Spotlight) Modifier.sharedKey(sharedPosterKey(page.anime.id, "home-hero")) else Modifier
    val heroShape = MaterialTheme.shapes.large
    Surface(
        color = colors.surfaceContainerLow,
        shape = heroShape,
        modifier = Modifier
            .fillMaxSize()
            .pressScale(press)
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.25f), heroShape),
    ) {
        Box(Modifier.fillMaxSize().clickable(interactionSource = press, indication = null, onClick = open)) {
            AmbientBackdrop(poster, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to ImageScrim.copy(alpha = 0.88f),
                        0.62f to ImageScrim.copy(alpha = 0.72f),
                        1f to ImageScrim.copy(alpha = 0.45f),
                    ),
                ),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.65f to ImageScrim.copy(alpha = 0.35f),
                        1f to ImageScrim.copy(alpha = 0.78f),
                    ),
                ),
            )
            Row(
                Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    when (page) {
                        is HeroPage.Continue -> {
                            MicroPill(
                                text = stringResource(R.string.browse_home_continue),
                                container = colors.primary,
                                content = colors.onPrimary,
                            )
                            HeroTitle(page.entry.animeTitle)
                            LinearProgressIndicator(
                                progress = { page.entry.progress },
                                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp).clip(CircleShape),
                                color = colors.primary,
                                trackColor = Color.White.copy(alpha = 0.22f),
                                drawStopIndicator = {},
                                gapSize = 0.dp,
                            )
                            Button(
                                onClick = open,
                                modifier = Modifier.padding(top = 12.dp).heightIn(min = 40.dp),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.watch_continue_ep, page.entry.episodeNumber),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        is HeroPage.Spotlight -> {
                            val anime = page.anime
                            MicroPill(
                                text = stringResource(R.string.browse_hero_rank, index + 1),
                                container = colors.primary,
                                content = colors.onPrimary,
                            )
                            HeroTitle(anime.title)
                            val kind = listOf(
                                anime.type.takeIf { it.isNotBlank() }?.let { typeLabel(LocalContext.current.resources, it) }.orEmpty(),
                                anime.displayYear,
                            ).filter { it.isNotBlank() }.joinToString(" · ")
                            val sub = listOf(kind, anime.genres.take(2).joinToString(" · "))
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.80f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .width(96.dp)
                        .aspectRatio(0.7f)
                        .shadow(12.dp, MaterialTheme.shapes.medium)
                        .clip(MaterialTheme.shapes.medium)
                        .background(ImageScrim.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), MaterialTheme.shapes.medium),
                ) {
                    NetImage(
                        url = poster,
                        modifier = Modifier.fillMaxSize().then(shared),
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
    }
}

/** Poster frame ratio from the image's own; clamped so a banner or a strip cannot squeeze the text column. */
internal fun heroPosterRatio(imageRatio: Float): Float = imageRatio.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.55f, 0.9f) ?: (2f / 3f)

@Composable
private fun HeroTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.ExtraBold,
        color = Color.White,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

/** Two-column popular grid: real catalogue titles, equal cells, filled left-to-right. */
@Composable
private fun PopularGrid(items: List<Anime>, onClick: (Anime) -> Unit, origin: String) {
    val res = LocalContext.current.resources
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { anime ->
                    val caption = listOf(
                        anime.type.takeIf { it.isNotBlank() }?.let { typeLabel(res, it) }.orEmpty(),
                        stringResource(R.string.browse_views, compactNumber(res, anime.views)),
                    ).filter { it.isNotBlank() }.joinToString(" · ")
                    PosterCard(
                        anime = anime,
                        onClick = { onClick(anime) },
                        modifier = Modifier.weight(1f),
                        caption = caption,
                        sharedOrigin = origin,
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
