package com.fuwanime.ui.home
import com.fuwanime.ui.components.ProgressLine
import android.content.res.Resources
import androidx.compose.ui.unit.Dp
import com.fuwanime.data.LatestRelease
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
import androidx.compose.foundation.layout.heightIn
import com.fuwanime.ui.components.LocalNavBarPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.fuwanime.ui.components.FuwaChip
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import com.fuwanime.ui.motion.LocalReduceMotion
import com.fuwanime.ui.motion.Motion
import com.fuwanime.ui.motion.sharedPosterKey
import com.fuwanime.ui.motion.sharedKey
import com.fuwanime.ui.motion.pressScale
import com.fuwanime.ui.motion.OpenAnime
import com.fuwanime.data.Anime
import com.fuwanime.util.remainingLabel
import com.fuwanime.ui.theme.PanelShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material3.CircularProgressIndicator
import com.fuwanime.data.UpdateRepository
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.ui.components.ContinueWatchingCard
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.RefreshHairline
import com.fuwanime.ui.components.PosterRow
import com.fuwanime.ui.components.SectionHeader
import com.fuwanime.util.compactNumber
import com.fuwanime.util.relativeTime
import com.fuwanime.util.fuwaViewModel

/** Cards of today's strip on Beranda; the schedule holds the rest. */
private const val TODAY_CARDS = 12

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
            onToggleFavorite = vm::toggleFavorite,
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
    onToggleFavorite: (Anime) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val reduceMotion = LocalReduceMotion.current
    val tracker = LocalHomeLayerTracker.current
    DisposableEffect(tracker, listState) {
        tracker?.follow(listState)
        onDispose { tracker?.release(listState) }
    }
    val feed = state.feed
    val heroPages = remember(state.feed, state.continueItems) { state.heroPages }
    ReportDrawnWhen { feed.popular.isNotEmpty() }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var showNobarSheet by remember { mutableStateOf(false) }

    PullToRefreshBox(isRefreshing = feed.refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 24.dp + LocalNavBarPadding.current),
            modifier = Modifier.fillMaxSize().homeLayerBackdrop(listState),
        ) {
            // Stays put while the boxes below slide over it.
            item(key = "hero") {
                val heroLoading = feed.loading && heroPages.pages.isEmpty()
                Crossfade(
                    heroLoading,
                    modifier = Modifier.pinnedShelf(listState, pin = !reduceMotion),
                    animationSpec = tween(Motion.Medium),
                    label = "hero",
                ) { loading ->
                    if (loading) {
                        ShelfHeroSkeleton(underlap = LayerOverlap)
                    } else if (heroPages.pages.isNotEmpty()) {
                        HomeHero(heroPages.pages, feed, state.favoriteIds, { onAnimeClick(it, "home-hero") }, onContinue, onToggleFavorite)
                    } else {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            val boxes = HomeLayerScope(this)

            // Right under the hero, so the first screen always shows what today brings.
            if (feed.loading || feed.today.isNotEmpty()) {
                boxes.item(LAYER_TODAY, key = "today") {
                    Section(stringResource(R.string.browse_home_today), subtitle = todayLabel, onSeeAll = onSchedule, top = 16.dp, gap = 8.dp) {
                        if (feed.today.isEmpty()) {
                            TodayStripSkeleton()
                        } else {
                            // The header's "see all" opens the schedule with the rest of the day.
                            val slots = remember(feed.today) { todayLineup(feed.today, scheduleClock()).take(TODAY_CARDS) }
                            TodayStrip(slots, onClick = { onAnimeClick(it, "home-today") }, origin = "home-today")
                        }
                    }
                }
            }

            // At most one banner, so the feed stays breathable.
            when {
                update != null -> boxes.item(LAYER_TODAY, key = "updateBanner") {
                    UpdateBanner(update, onClick = { showUpdateSheet = true }, onDismiss = onDismissUpdate)
                }
                !showRestore && state.updates.total > 0 -> boxes.item(LAYER_TODAY, key = "updatesSummary") { UpdatesSummary(state.updates) }
            }

            if (feed.error != null && feed.popular.isEmpty()) {
                boxes.item(LAYER_TODAY, key = "error") { ErrorState(feed.error, onRefresh) }
            }

            if (heroPages.continueRemainder.isNotEmpty()) {
                boxes.item(LAYER_TODAY, key = "cw") {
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
                boxes.item(LAYER_TODAY, key = "collectionLatest") {
                    Section(stringResource(R.string.ux_collection_updates)) {
                        PosterRow(
                            state.collectionLatest.map { it.anime },
                            loading = false,
                            onClick = { onAnimeClick(it, "home-collection") },
                            origin = "home-collection",
                            flat = true,
                            caption = { a -> state.collectionLatest.firstOrNull { it.anime.id == a.id }?.episodeLabel },
                        )
                    }
                }
            }

            if (feed.loading || feed.latest.isNotEmpty()) {
                boxes.item(LAYER_LATEST, key = "latest") {
                    Section(stringResource(R.string.browse_home_latest), top = 24.dp) {
                        val releases = remember(feed.latest) { feed.latest.associateBy { it.anime.id } }
                        val res = LocalContext.current.resources
                        PosterRow(feed.latest.map { it.anime }, feed.loading, { onAnimeClick(it, "home-latest") }, origin = "home-latest", flat = true, isNew = { true }, caption = { a ->
                            releases[a.id]?.let { releaseLabel(res, it) }
                        })
                    }
                }
            }

            // A fresh install has little of its own yet, so the offer waits below what there is to watch.
            if (update == null && showRestore) {
                boxes.item(LAYER_LATEST, key = "restoreBanner") { RestoreBanner(onRestore, onDismissRestore) }
            }

            boxes.item(LAYER_LATEST, key = "home-features") {
                HomeFeatureCards(
                    nobarAvailable = nobarAvailable,
                    onNobarClick = { showNobarSheet = true },
                    onPicksClick = onOpenPicks,
                )
            }

            if (goal != null) {
                boxes.item(LAYER_LATEST, key = "home-goal") { HomeGoalCard(goal, onOpenLeaderboard) }
            }

            if (feed.loading || feed.thisSeason.isNotEmpty()) {
                boxes.item(LAYER_LATEST, key = "season") {
                    Section(stringResource(R.string.browse_home_airing), subtitle = stringResource(R.string.browse_home_airing_subtitle)) {
                        val seasonRes = LocalContext.current.resources
                        val viewsFmt = stringResource(R.string.browse_views, "%1\$s")
                        PosterRow(
                            feed.thisSeason, feed.loading, { onAnimeClick(it, "home-season") },
                            origin = "home-season", flat = true, caption = { viewsFmt.format(compactNumber(seasonRes, it.views)) },
                        )
                    }
                }
            }

            boxes.item(LAYER_POPULAR, key = "popular") {
                Section(stringResource(R.string.common_sort_popular), subtitle = stringResource(R.string.browse_home_popular_subtitle), onSeeAll = { onExplore(null) }, top = 24.dp) {
                    val top = feed.popular.take(4)
                    if (top.isEmpty()) {
                        PosterRow(top, feed.loading, { onAnimeClick(it, "home-popular") }, flat = true)
                    } else {
                        PopularCapsules(top, { onAnimeClick(it, "home-popular") }, origin = "home-popular")
                    }
                }
            }

            if (feed.upcoming.isNotEmpty()) {
                boxes.item(LAYER_POPULAR, key = "upcoming") {
                    Section(stringResource(R.string.browse_home_upcoming), onSeeAll = onUpcomingAll) {
                        PosterRow(
                            feed.upcoming.take(12),
                            loading = false,
                            onClick = { onAnimeClick(it, "home-upcoming") },
                            origin = "home-upcoming",
                            flat = true,
                            caption = { a -> a.airedStart.takeIf { it.isNotBlank() } },
                        )
                    }
                }
            }

            boxes.item(LAYER_POPULAR, key = "genres") {
                Section(stringResource(R.string.browse_home_genres)) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QuickGenres.forEach { g ->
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

/** Live Trakteer goal: a ring that fills with the donations, the title and the rupiah pair; tapping opens the Top Donatur leaderboard. */
@Composable
private fun HomeGoalCard(goal: HomeViewModel.HomeGoal, onClick: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .padding(top = 24.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { goalProgress(goal.collected, goal.target) },
                modifier = Modifier.size(56.dp),
                color = colors.primary,
                strokeWidth = 5.dp,
                trackColor = colors.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
            )
            Icon(Icons.Rounded.Favorite, null, tint = colors.primary, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                goal.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(
                    R.string.leaderboard_goal_progress,
                    formatRupiah(goal.collected, locale),
                    formatRupiah(goal.target, locale),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Text(stringResource(R.string.home_goal_open), style = MaterialTheme.typography.labelMedium, color = colors.primary)
        }
    }
}

/** Two compact feature cards side by side: Watch Party (Nobar) on the left, Fuwa Picks on the right. */
@Composable
private fun HomeFeatureCards(nobarAvailable: Boolean, onNobarClick: () -> Unit, onPicksClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 24.dp).height(IntrinsicSize.Min),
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
        shape = PanelShape,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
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

/** Tonal update banner: a primaryContainer card, whole card taps through to the release notes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateBanner(info: UpdateRepository.UpdateInfo, onClick: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 20.dp),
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
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.padding(horizontal = 16.dp).padding(top = 20.dp),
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
            .width(280.dp)
            .pressScale(press),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.surfaceContainerLow,
        interactionSource = press,
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.height(104.dp).aspectRatio(2f / 3f).clip(MaterialTheme.shapes.medium)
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
                    ProgressLine(
                        progress,
                        colors.onSurface.copy(alpha = 0.14f),
                        Modifier.padding(top = 6.dp, bottom = 2.dp).fillMaxWidth().height(3.dp).clip(CircleShape),
                    )
                }
            }
        }
    }
}

/** Quiet one-row offer to bring back a backup, in the same surface as the cards around it. */
@Composable
private fun RestoreBanner(onRestore: () -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .padding(top = 28.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(colors.surfaceContainerLow)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Restore, null, tint = colors.primary, modifier = Modifier.size(24.dp))
        Text(
            stringResource(R.string.browse_restore_prompt),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurface,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        FilledTonalButton(onClick = onRestore, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.browse_restore), style = MaterialTheme.typography.labelLarge)
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, stringResource(R.string.browse_restore_dismiss_cd), tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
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

/** One feed section: emphasized shared header, 32dp rhythm between sections, 12dp down to the row; [top] and [gap] tighten it. */
@Composable
private fun Section(
    title: String,
    subtitle: String? = null,
    onSeeAll: (() -> Unit)? = null,
    top: Dp = 32.dp,
    gap: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    Column(Modifier.padding(top = top)) {
        SectionHeader(title, subtitle = subtitle, onSeeAll = onSeeAll, accent = false)
        Spacer(Modifier.height(gap))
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


/** "Episode 12 · 2 jam lalu"; null when the feed says neither. */
private fun releaseLabel(res: Resources, release: LatestRelease): String? =
    listOf(release.episodeLabel.trim(), relativeTime(res, release.updatedAt))
        .filter { it.isNotBlank() }
        .joinToString(" · ")
        .ifBlank { null }

/** The hero shelf for anime: the episode to resume first, then this season's most watched. */
@Composable
private fun HomeHero(
    pages: List<HeroPage>,
    feed: HomeFeed,
    favoriteIds: Set<String>,
    onOpen: (Anime) -> Unit,
    onContinue: (WatchHistoryEntity) -> Unit,
    onToggleFavorite: (Anime) -> Unit,
) {
    val res = LocalContext.current.resources
    // The resumed episode is not part of the ranking.
    val ranked = pages.filterIsInstance<HeroPage.Spotlight>()
    val releases = remember(feed.latest) { feed.latest.associateBy { it.anime.id } }
    val today = remember(feed.today) { todayLineup(feed.today, scheduleClock()).associateBy { it.anime.id } }
    val items = pages.map { page ->
        when (page) {
            is HeroPage.Continue -> ShelfItem(
                key = "continue",
                title = page.entry.animeTitle,
                poster = page.entry.animePoster,
                label = stringResource(R.string.browse_home_continue),
                meta = remainingLabel(res, page.entry.positionMs, page.entry.durationMs) ?: page.entry.episodeTitle,
                action = stringResource(R.string.watch_continue_ep, page.entry.episodeNumber),
                note = page.entry.episodeTitle.takeIf { it.isNotBlank() && remainingLabel(res, page.entry.positionMs, page.entry.durationMs) != null },
                progress = page.entry.progress,
            )
            is HeroPage.Spotlight -> {
                val anime = page.anime
                ShelfItem(
                    key = anime.id,
                    title = anime.title,
                    poster = anime.poster,
                    label = stringResource(R.string.browse_hero_rank, ranked.indexOf(page) + 1),
                    meta = (listOf(anime.type.takeIf { it.isNotBlank() }?.let { typeLabel(res, it) }.orEmpty(), anime.displayYear) + anime.genres.take(2))
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    // The freshest thing known about the title: its new episode, else when it airs today, else its audience.
                    note = releases[anime.id]?.let { releaseLabel(res, it) }
                        ?: today[anime.id]?.takeIf { it.phase == AirPhase.NEXT || it.phase == AirPhase.LATER }?.let { stringResource(R.string.browse_release_at, it.time) }
                        ?: anime.views.takeIf { it > 0 }?.let { stringResource(R.string.browse_views, compactNumber(res, it)) },
                    action = stringResource(R.string.system_action_watch),
                    sharedKey = sharedPosterKey(anime.id, "home-hero"),
                    favorite = anime.id in favoriteIds,
                )
            }
        }
    }
    ShelfHero(
        items = items,
        onOpen = { i ->
            when (val page = pages[i]) {
                is HeroPage.Continue -> onContinue(page.entry)
                is HeroPage.Spotlight -> onOpen(page.anime)
            }
        },
        autoAdvance = true,
        underlap = LayerOverlap,
        onToggleFavorite = { i -> (pages[i] as? HeroPage.Spotlight)?.let { onToggleFavorite(it.anime) } },
    )
}

/** Poster frame ratio from the image's own; clamped so a banner or a strip cannot squeeze the text column. */
internal fun heroPosterRatio(imageRatio: Float): Float = imageRatio.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.55f, 0.9f) ?: (2f / 3f)
