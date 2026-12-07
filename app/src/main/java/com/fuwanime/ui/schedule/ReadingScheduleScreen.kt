package com.fuwanime.ui.schedule

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.local.CollectionStatus
import com.fuwanime.data.local.LibraryUpdateEntity
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.MangaOrder
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.LocalNavBarPadding
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.ui.components.TagChip
import com.fuwanime.ui.motion.OpenManga
import com.fuwanime.ui.motion.sharedKey
import com.fuwanime.ui.motion.sharedPosterKey
import com.fuwanime.util.Day
import com.fuwanime.util.ReleaseEstimate
import com.fuwanime.util.UiText
import com.fuwanime.util.chapterDates
import com.fuwanime.util.chaptersForEstimate
import com.fuwanime.util.epochDay
import com.fuwanime.util.estimateRelease
import com.fuwanime.util.friendlyText
import com.fuwanime.util.fuwaViewModel
import com.fuwanime.util.relativeAge
import com.fuwanime.util.runSuspendCatching
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Days on the manga schedule follow WIB, like the anime schedule. */
internal val JakartaZone: TimeZone = TimeZone.getTimeZone("Asia/Jakarta")

/** One title on one day: the newest chapter detected that day and how many more were found. */
internal data class DetectedCard(
    val contentId: String,
    val title: String,
    val poster: String,
    val chapterId: String,
    val label: String,
    val foundAt: Long,
    val more: Int,
)

internal fun jakartaWeekday(millis: Long): Day =
    Day.of(Calendar.getInstance(JakartaZone).apply { timeInMillis = millis }.get(Calendar.DAY_OF_WEEK))

/** MANGA rows from today and the 6 days before, as one card per title per weekday, newest title first. */
internal fun detectedByDay(rows: List<LibraryUpdateEntity>, now: Long, tz: TimeZone = JakartaZone): Map<Day, List<DetectedCard>> {
    val today = epochDay(now, tz)
    val inWindow = rows.filter { it.mediaType == "MANGA" && epochDay(it.foundAt, tz) in (today - 6)..today }
    return Day.entries.associateWith { d ->
        inWindow.filter { jakartaWeekday(it.foundAt) == d }
            .groupBy { it.contentId }.values
            .map { g ->
                val top = g.maxBy { it.foundAt }
                DetectedCard(top.contentId, top.title, top.poster, top.id.removePrefix("MANGA:"), top.label, top.foundAt, g.size - 1)
            }
            .sortedByDescending { it.foundAt }
    }
}

/** Page of today's weekday when something was detected, else the "Terbaru" page (the one after the 7 days). */
internal fun initialSchedulePage(hasDetected: Boolean, todayIndex: Int): Int = if (hasDetected) todayIndex else Day.entries.size

internal data class LatestState(
    val items: List<Manga> = emptyList(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: UiText? = null,
)

/** A followed, not completed/dropped series that may get an estimated release day. */
internal data class OngoingSeries(val id: String, val title: String, val poster: String?)

internal data class SeriesEstimate(val contentId: String, val title: String, val poster: String, val estimate: ReleaseEstimate)

/** Series estimated for [day], minus those already shown as detected on that page. */
internal fun estimatedForDay(day: Day, all: List<SeriesEstimate>, detectedIds: Set<String>): List<SeriesEstimate> =
    all.filter { (it.estimate as? ReleaseEstimate.Weekly)?.weekday == day && it.contentId !in detectedIds }

internal fun unknownSeries(all: List<SeriesEstimate>): List<SeriesEstimate> = all.filter { it.estimate !is ReleaseEstimate.Weekly }

private const val MAX_ESTIMATED = 20
private const val ESTIMATE_TIMEOUT_MS = 8_000L

internal class ReadingScheduleViewModel(
    private val loadLatest: suspend () -> List<Manga>,
    updates: Flow<List<LibraryUpdateEntity>>,
    followsOngoing: Flow<Boolean>,
    private val now: () -> Long = System::currentTimeMillis,
    private val ongoing: Flow<List<OngoingSeries>> = flowOf(emptyList()),
    private val loadDates: suspend (String) -> List<Long> = { emptyList() },
) : ViewModel() {
    private val _estimates = MutableStateFlow<List<SeriesEstimate>?>(null)
    /** null until [loadEstimates] ran; filled one title at a time, kept in memory only. */
    val estimates: StateFlow<List<SeriesEstimate>?> = _estimates.asStateFlow()
    private var estimating = false

    private val _latest = MutableStateFlow(LatestState())
    val latest: StateFlow<LatestState> = _latest.asStateFlow()

    val detected: StateFlow<Map<Day, List<DetectedCard>>?> = updates
        .map { detectedByDay(it, now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val follows: StateFlow<Boolean> = followsOngoing.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Serial and lazy: at most 20 followed ongoing titles, 8 s each; a failed or slow title is skipped. */
    fun loadEstimates() {
        if (estimating) return
        estimating = true
        viewModelScope.launch {
            _estimates.value = emptyList()
            for (s in ongoing.first().take(MAX_ESTIMATED)) {
                val dates = withTimeoutOrNull(ESTIMATE_TIMEOUT_MS) { runSuspendCatching { loadDates(s.id) }.getOrNull() } ?: continue
                val e = estimateRelease(dates, now(), JakartaZone)
                _estimates.update { (it ?: emptyList()) + SeriesEstimate(s.id, s.title, s.poster.orEmpty(), e) }
            }
        }
    }

    fun load(refresh: Boolean = false) = viewModelScope.launch {
        _latest.update { it.copy(loading = it.items.isEmpty(), refreshing = refresh, error = null) }
        // The repository swallows source failures into an empty page, and the global latest list is never truly empty.
        runCatching { loadLatest().ifEmpty { throw java.io.IOException() } }
            .onSuccess { list -> _latest.update { it.copy(items = list, loading = false, refreshing = false) } }
            .onFailure { e -> _latest.update { it.copy(loading = false, refreshing = false, error = e.friendlyText()) } }
    }
}

/** Jadwal in Manga mode: chapters the app detected per weekday for followed titles, plus the global latest. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingScheduleRoute(
    onMangaClick: OpenManga,
    onRead: (mangaId: String, chapterId: String) -> Unit,
    onNovelClick: () -> Unit,
) {
    val vm: ReadingScheduleViewModel = fuwaViewModel { c, _ ->
        val ongoing = c.mangaLibrary.favorites.map { list ->
            list.filter { it.collectionStatus != CollectionStatus.COMPLETED.name && it.collectionStatus != CollectionStatus.DROPPED.name }
                .map { OngoingSeries(it.mangaId, it.title, it.coverUrl) }
        }
        ReadingScheduleViewModel(
            loadLatest = { c.mangaRepository.browse(MangaOrder.LATEST, offset = 0).items },
            updates = c.libraryRepository.updates,
            followsOngoing = ongoing.map { it.isNotEmpty() },
            ongoing = ongoing,
            loadDates = { id ->
                val list = chaptersForEstimate(c.mangaRepository.cachedChapters(id)) { c.mangaRepository.chapters(id) }
                withContext(Dispatchers.Default) { chapterDates(list) }
            },
        )
    }
    val latest by vm.latest.collectAsStateWithLifecycle()
    val detected by vm.detected.collectAsStateWithLifecycle()
    val follows by vm.follows.collectAsStateWithLifecycle()
    val estimates by vm.estimates.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (latest.items.isEmpty()) vm.load()
        vm.loadEstimates()
    }

    val today = remember { jakartaWeekday(System.currentTimeMillis()) }
    val latestPage = Day.entries.size
    val hasDetected = detected?.values?.any { it.isNotEmpty() } == true
    val pager = rememberPagerState(initialPage = initialSchedulePage(hasDetected, today.ordinal)) { latestPage + 1 }
    // Room answers after the first frame: move once from the placeholder page unless the user already swiped.
    LaunchedEffect(detected != null) {
        if (detected != null && pager.currentPage == latestPage && pager.settledPage == latestPage && hasDetected) {
            pager.scrollToPage(today.ordinal)
        }
    }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            stringResource(R.string.reading_schedule_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
        )
        Text(
            stringResource(R.string.reading_schedule_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        )
        TagChip(stringResource(R.string.novel_entry), onClick = onNovelClick, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
        PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage, edgePadding = 12.dp) {
            Day.entries.forEachIndexed { i, day ->
                Tab(
                    selected = pager.currentPage == i,
                    onClick = { scope.launch { pager.animateScrollToPage(i) } },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(day.full))
                            if (day == today) {
                                Spacer(Modifier.width(6.dp))
                                Badge(containerColor = MaterialTheme.colorScheme.primary) { Text(stringResource(R.string.browse_schedule_today_badge)) }
                            }
                        }
                    },
                )
            }
            Tab(
                selected = pager.currentPage == latestPage,
                onClick = { scope.launch { pager.animateScrollToPage(latestPage) } },
                text = { Text(stringResource(R.string.reading_schedule_tab_latest)) },
            )
        }
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            PullToRefreshBox(
                isRefreshing = latest.refreshing,
                onRefresh = { vm.load(refresh = true) },
                modifier = Modifier.fillMaxSize(),
            ) {
                val day = Day.entries.getOrNull(page)
                if (day == null) {
                    LatestPage(latest, onRetry = { vm.load() }, onMangaClick = onMangaClick)
                } else {
                    DayPage(detected?.get(day), follows, estimates.orEmpty(), day = day, isToday = day == today, onRead = onRead, onMangaClick = onMangaClick)
                }
            }
        }
    }
}

@Composable
private fun DayPage(
    cards: List<DetectedCard>?,
    follows: Boolean,
    estimates: List<SeriesEstimate>,
    day: Day,
    isToday: Boolean,
    onRead: (String, String) -> Unit,
    onMangaClick: OpenManga,
) {
    if (cards == null) return ScheduleRowsSkeleton()
    val estimated = remember(cards, estimates) { estimatedForDay(day, estimates, cards.map { it.contentId }.toSet()) }
    val unknown = remember(estimates, isToday) { if (isToday) unknownSeries(estimates) else emptyList() }
    if (cards.isEmpty() && estimated.isEmpty() && unknown.isEmpty()) {
        MessageState(
            Icons.Rounded.EventBusy,
            stringResource(if (follows) R.string.reading_schedule_empty_day else R.string.reading_schedule_empty_library),
            Modifier.padding(bottom = LocalNavBarPadding.current),
        )
        return
    }
    val res = LocalContext.current.resources
    val now = remember(cards) { System.currentTimeMillis() }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp + LocalNavBarPadding.current),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(cards, key = { it.contentId }) { c ->
            val ago = stringResource(R.string.reading_schedule_detected, relativeAge(res, now - c.foundAt))
            val chapter = stringResource(R.string.manga_chapter_number, c.label)
            CoverRow(
                poster = c.poster,
                title = c.title,
                caption = "$ago · $chapter",
                extra = if (c.more > 0) pluralMore(c.more) else null,
                onClick = { onRead(c.contentId, c.chapterId) },
            )
        }
        if (cards.isNotEmpty()) item(key = "tz-note") { Note(R.string.reading_schedule_note_tz) }
        if (estimated.isNotEmpty()) {
            item(key = "est-header") { SectionHeader(R.string.reading_schedule_estimated) }
            items(estimated, key = { "e:" + it.contentId }) { e ->
                val every = (e.estimate as ReleaseEstimate.Weekly).intervalDays
                EstimateRow(
                    e,
                    if (every == 1) stringResource(R.string.reading_schedule_estimated_daily)
                    else stringResource(R.string.reading_schedule_estimated_every, every),
                    onMangaClick,
                )
            }
            item(key = "est-note") { Note(R.string.reading_schedule_estimated_note) }
        }
        if (unknown.isNotEmpty()) {
            item(key = "unk-header") { SectionHeader(R.string.reading_schedule_unknown) }
            items(unknown, key = { "u:" + it.contentId }) { e -> EstimateRow(e, "", onMangaClick) }
        }
    }
}

@Composable
private fun EstimateRow(e: SeriesEstimate, caption: String, onMangaClick: OpenManga) {
    CoverRow(
        poster = e.poster,
        title = e.title,
        caption = caption,
        extra = null,
        posterKey = sharedPosterKey(e.contentId, ORIGIN_ESTIMATE),
        onClick = { onMangaClick(e.contentId, ORIGIN_ESTIMATE) },
    )
}

@Composable
private fun SectionHeader(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp).semantics { heading() },
    )
}

@Composable
private fun Note(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun pluralMore(n: Int) = stringResource(R.string.reading_schedule_more, n)

@Composable
private fun LatestPage(state: LatestState, onRetry: () -> Unit, onMangaClick: OpenManga) {
    when {
        state.loading -> ScheduleRowsSkeleton()
        state.error != null && state.items.isEmpty() -> ErrorState(state.error, onRetry)
        state.items.isEmpty() -> MessageState(Icons.Rounded.EventBusy, stringResource(R.string.reading_schedule_empty))
        else -> LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp + LocalNavBarPadding.current),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(state.items, key = { it.id }) { m ->
                CoverRow(
                    poster = m.coverUrl.orEmpty(),
                    title = m.title,
                    caption = listOfNotNull(m.type, m.tags.take(2).joinToString(" • ").takeIf { it.isNotBlank() }).joinToString(" · "),
                    extra = null,
                    posterKey = sharedPosterKey(m.id, ORIGIN_LATEST),
                    onClick = { onMangaClick(m.id, ORIGIN_LATEST) },
                )
            }
        }
    }
}

private const val ORIGIN_LATEST = "schedule-latest"
private const val ORIGIN_ESTIMATE = "schedule-estimate"

/** Whole 2:3 cover, title once, one caption line and an optional "+N chapters" line. */
@Composable
private fun CoverRow(
    poster: String,
    title: String,
    caption: String,
    extra: String?,
    onClick: () -> Unit,
    posterKey: String? = null,
) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetImage(
            poster,
            Modifier.width(76.dp).aspectRatio(2f / 3f).sharedKey(posterKey).clip(MaterialTheme.shapes.small),
            // The clickable row merges its texts for TalkBack; an image description would replace them.
            null,
            ContentScale.Fit,
        )
        Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (caption.isNotBlank()) {
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (extra != null) Text(extra, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ScheduleRowsSkeleton() {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(5) {
            Row {
                SkeletonBox(Modifier.width(76.dp).aspectRatio(2f / 3f), MaterialTheme.shapes.small)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBox(Modifier.fillMaxWidth().height(16.dp))
                    SkeletonBox(Modifier.fillMaxWidth(0.6f).height(12.dp))
                }
            }
        }
    }
}
