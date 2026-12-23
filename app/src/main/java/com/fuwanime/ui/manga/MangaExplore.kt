package com.fuwanime.ui.manga
import com.fuwanime.ui.components.FuwaLoading
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.fuwanime.ui.novel.NovelCatalogue
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.fuwanime.ui.explore.headerOffsetAfterScroll
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuwanime.util.fuwaViewModel

import com.fuwanime.ui.motion.OpenManga
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.fuwanime.ui.components.GenreSheet
import com.fuwanime.ui.components.GenreChip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.MangaOrder
import com.fuwanime.data.manga.MangaPage
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.data.manga.MangaStatus
import com.fuwanime.data.manga.MangaTag
import com.fuwanime.data.manga.filterManga
import com.fuwanime.data.manga.dedupeByTitle
import com.fuwanime.data.manga.MangaType
import com.fuwanime.data.manga.sameTitle
import com.fuwanime.data.manga.titleKey
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.FuwaChip
import com.fuwanime.ui.components.LocalNavBarPadding
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.PosterCard
import com.fuwanime.ui.components.PosterSkeleton
import com.fuwanime.ui.components.TagChip
import com.fuwanime.util.UiText
import com.fuwanime.util.friendlyText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val PREFETCH = 6
private const val PAGE_BATCH = 30

/** Load more when near end and more items may be available. */
fun shouldLoadMore(lastVisible: Int, loaded: Int, total: Int): Boolean =
    loaded < total && lastVisible >= loaded - PREFETCH

/** The Comix genre id a genre name from any source stands for, or null (Indonesian-only names have none). */
fun genreTagId(name: String, tags: List<MangaTag>): String? = tags.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }?.id

/** Shows one genre: the tag filter if the name is a known tag, else a text search. */
fun withGenre(s: MangaExploreState, name: String, tags: List<MangaTag>): MangaExploreState {
    val id = genreTagId(name, tags)
    return if (id != null) s.copy(query = "", status = null, tagIds = setOf(id)) else s.copy(query = name, status = null, tagIds = emptySet())
}

private fun orderFor(query: String) = if (query.isBlank()) MangaOrder.POPULAR else MangaOrder.RELEVANCE

data class MangaExploreState(
    val query: String = "",
    val status: MangaStatus? = null,
    val tagIds: Set<String> = emptySet(),
    val tags: List<MangaTag> = emptyList(),
    val type: MangaType? = null,
    /** Registry id of the chosen source chip ("sh", "km", ...); null = Semua (all sources merged). */
    val source: String? = null,
    /** Registry ids of the sources that get a chip, in rank order. */
    val sources: List<String> = emptyList(),
    val results: List<Manga> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: UiText? = null,
    /** Bumps with every fresh first page, so UI state tied to the old result list (scroll, pending paging) can be dropped. */
    val generation: Int = 0,
    /** English catalog failed; the shown results come from Indonesian sources. */
    val catalogDown: Boolean = false,
) {
    val endReached get() = results.size >= total
    val filtered get() = query.isNotBlank() || status != null || tagIds.isNotEmpty() || type != null
}

@OptIn(FlowPreview::class)
class MangaExploreViewModel(private val repo: MangaRepository) : ViewModel() {
    private val _state = MutableStateFlow(MangaExploreState())
    val state: StateFlow<MangaExploreState> = _state.asStateFlow()
    private val retry = MutableStateFlow(0)
    private var moreJob: Job? = null
    private var started = false

    private data class Applied(
        val q: String = "",
        val status: MangaStatus? = null,
        val tags: Set<String> = emptySet(),
        val type: MangaType? = null,
        val source: String? = null,
    )

    // What the shown results were fetched with (the query is debounced, so it can lag behind state.query).
    private var applied = Applied()
    private val raw = mutableListOf<Manga>()
    private val seenIds = HashSet<String>()
    private var englishPage = 0
    private var indoPage = 0
    private var englishHasMore = true
    private var indoHasMore = true
    private var englishError: UiText? = null
    private var sourcePage = 0
    private var sourceHasMore = true

    /** Starts the search pipeline when manga mode is first shown. */
    fun start() {
        if (started) return
        started = true
        _state.update { it.copy(sources = repo.exploreSourceIds()) }
        viewModelScope.launch {
            // Empty query (initial load, or cleared) applies at once; typing waits 400 ms.
            val query = _state.map { it.query }.debounce { if (it.isEmpty()) 0L else 400L }.distinctUntilChanged()
            val filters = _state.map { Applied("", it.status, it.tagIds, it.type, it.source) }.distinctUntilChanged()
            combine(query, filters, retry) { q, f, _ -> f.copy(q = q) }
                .collectLatest { applied = it; loadFirst(it) }
        }
        viewModelScope.launch {
            runCatching { repo.tags() }.onSuccess { all ->
                _state.update { s -> s.copy(tags = all.filter { it.group == "genre" || it.group == "theme" }) }
            }
        }
    }

    fun onQueryChange(q: String) = _state.update { it.copy(query = q) }
    fun setStatus(s: MangaStatus?) = _state.update { it.copy(status = s) }
    fun toggleTag(id: String) = _state.update { it.copy(tagIds = if (id in it.tagIds) it.tagIds - id else it.tagIds + id) }
    fun clearFilters() = _state.update { it.copy(query = "", status = null, tagIds = emptySet(), type = null) }
    fun setType(t: MangaType?) = _state.update { it.copy(type = t) }

    /** Picks the source chip: one source id lists only that source, null (Semua) merges every source as before. */
    fun setSource(id: String?) = _state.update { if (it.source == id) it else it.copy(source = id) }
    fun reload() { repo.clearHttpCache(); retry.update { it + 1 } }

    /** Shows one genre: try tag filter if known, else as a text search. */
    fun applyGenre(name: String) {
        viewModelScope.launch {
            val tags = withTimeoutOrNull(3_000) { _state.first { it.tags.isNotEmpty() }.tags }.orEmpty()
            _state.update { withGenre(it, name, tags) }
        }
    }

    private suspend fun <T> quiet(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun resetPages() {
        raw.clear()
        seenIds.clear()
        englishPage = 0
        indoPage = 0
        englishHasMore = true
        indoHasMore = true
        englishError = null
        sourcePage = 0
        sourceHasMore = true
    }

    private suspend fun loadFirst(a: Applied) {
        moreJob?.cancel()
        resetPages()
        val gen = _state.value.generation + 1
        _state.update { it.copy(results = emptyList(), total = 0, loading = true, loadingMore = false, error = null, generation = gen, catalogDown = false) }
        fetchNextBatch(a, initial = true, generation = gen)
    }

    /** [generation] is the one the caller saw; a request from before a filter change is ignored. */
    fun loadMore(generation: Int) {
        val s = _state.value
        if (generation != s.generation || s.loading || s.loadingMore || s.endReached) return
        val a = applied
        moreJob = viewModelScope.launch {
            _state.update { it.copy(loadingMore = true, error = null) }
            fetchNextBatch(a, initial = false, generation = generation)
        }
    }

    private suspend fun fetchNextBatch(a: Applied, initial: Boolean, generation: Int) {
        if (_state.value.generation != generation) return
        if (a.source != null) {
            fetchSourceBatch(a, a.source, initial, generation)
            return
        }
        val searching = a.q.isNotBlank()
        if (searching && indoPage == 0) fetchFirstSearchPage(a, generation) else fetchNextPages(a, searching, initial)
        finishBatch(a, initial, generation)
    }

    /** Shows hits as each source answers. The footer spinner stays until the last one has. */
    private suspend fun fetchFirstSearchPage(a: Applied, generation: Int) {
        // Only the Indonesian search has more pages.
        englishPage = 1
        englishHasMore = false
        indoPage = 1
        repo.searchFlow(a.q, a.type).collect { found ->
            if (_state.value.generation != generation) return@collect
            indoHasMore = !found.complete || found.hasMore
            raw.clear()
            raw += found.items
            seenIds.clear()
            found.items.mapTo(seenIds) { it.id }
            refilter()
        }
    }

    private suspend fun fetchNextPages(a: Applied, searching: Boolean, initial: Boolean) {
        val nextEnglishPage = if (englishHasMore) englishPage + 1 else -1
        val nextIndoPage = if (indoHasMore) indoPage + 1 else -1

        val (englishPageResult, indoResult) = coroutineScope {
            val en = async {
                if (nextEnglishPage < 0) return@async null
                try {
                    val offset = (nextEnglishPage - 1) * PAGE_BATCH
                    Result.success(repo.browse(MangaOrder.POPULAR, a.tags.toList(), offset, a.type))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            val id = async {
                if (nextIndoPage < 0) return@async null
                if (searching) {
                    try { repo.searchIndonesiaPaged(a.q, nextIndoPage) } catch (e: CancellationException) { throw e } catch (_: Exception) { MangaPage(emptyList(), 0, 0) }
                } else if (a.tags.size == 1) {
                    // Lists carry no genres, so ask Komiku's own genre filter and mark hits with it.
                    val genre = a.tags.first()
                    val km = quiet { repo.popularKomiku(nextIndoPage, a.type, genre) }
                    val items = km?.items.orEmpty().map { it.copy(tags = listOf(genre)) }.distinctBy { it.id }
                    val hasMore = km != null && km.items.isNotEmpty()
                    MangaPage(items, if (hasMore) nextIndoPage * PAGE_BATCH + 1 else nextIndoPage * PAGE_BATCH, (nextIndoPage - 1) * PAGE_BATCH)
                } else {
                    // Browse: combine Shinigami + Komiku popular pages.
                    val sh = quiet { repo.popularIndonesia(nextIndoPage, a.type) }
                    val km = quiet { repo.popularKomiku(nextIndoPage, a.type) }
                    val items = (sh?.items.orEmpty() + km?.items.orEmpty()).distinctBy { it.id }
                    val shMore = sh != null && sh.items.isNotEmpty() && sh.items.size >= PAGE_BATCH / 2 && sh.offset + sh.items.size < sh.total
                    val kmMore = km != null && km.items.isNotEmpty()
                    val hasMore = shMore || kmMore
                    MangaPage(items, if (hasMore) nextIndoPage * PAGE_BATCH + 1 else nextIndoPage * PAGE_BATCH, (nextIndoPage - 1) * PAGE_BATCH)
                }
            }
            en.await() to id.await()
        }

        if (nextEnglishPage > 0) {
            val page = englishPageResult?.getOrNull()
            if (page != null) {
                englishPage = nextEnglishPage
                englishHasMore = page.offset + page.items.size < page.total
                page.items.forEach { if (seenIds.add(it.id)) raw += it }
            } else {
                englishHasMore = false
                // A transient failure on "load more" keeps the existing results without an error.
                if (initial) englishError = englishPageResult?.exceptionOrNull()?.friendlyText()
            }
        }
        if (nextIndoPage > 0 && indoResult != null) {
            indoPage = nextIndoPage
            indoHasMore = indoResult.offset + indoResult.items.size < indoResult.total
            indoResult.items.forEach { if (seenIds.add(it.id)) raw += it }
        }

        refilter()
    }

    private suspend fun finishBatch(a: Applied, initial: Boolean, generation: Int) {
        val hasMore = englishHasMore || indoHasMore
        val filtered = _state.value.results
        val needMore = filtered.size < PAGE_BATCH && hasMore && _state.value.generation == generation

        if (needMore) {
            // Client-side filters (status/genre/type) can drop many items; keep fetching to fill the screen.
            fetchNextBatch(a, initial = false, generation = generation)
            return
        }

        val error = when {
            filtered.isNotEmpty() -> null
            a.tags.isNotEmpty() && raw.isNotEmpty() -> null
            else -> englishError
        }
        _state.update {
            it.copy(
                loading = false,
                loadingMore = false,
                total = if (hasMore) filtered.size + 1 else filtered.size,
                error = if (initial) error else if (filtered.isEmpty()) error else null,
                catalogDown = englishPage == 0 && indoPage > 0,
            )
        }
    }

    private fun stateSnapshotGeneration(): Int = _state.value.generation

    private fun anyMore(): Boolean = if (applied.source != null) sourceHasMore else englishHasMore || indoHasMore

    /** Source chip mode: pages of one source only, filled to a screenful the same way as the merged list. */
    private suspend fun fetchSourceBatch(a: Applied, source: String, initial: Boolean, generation: Int) {
        val next = sourcePage + 1
        // Komiku can filter by one genre itself; hits are marked with it, as in the merged list.
        val genre = if (source == "km" && a.q.isBlank() && a.tags.size == 1) a.tags.first() else null
        val page = repo.browseSource(source, next, a.q, a.type, genre, orderFor(a.q))
        if (_state.value.generation != generation) return
        sourcePage = next
        var fresh = 0
        page.items.forEach { m ->
            if (seenIds.add(m.id)) { fresh++; raw += if (genre != null) m.copy(tags = listOf(genre)) else m }
        }
        // A page with nothing new means the source ignores the page number (or ran out): stop instead of looping.
        sourceHasMore = page.hasMore && fresh > 0
        refilter()
        val filtered = _state.value.results
        if (filtered.size < PAGE_BATCH && sourceHasMore && _state.value.generation == generation) {
            // Client-side filters (status/genre/type) can drop many items; keep fetching to fill the screen.
            fetchSourceBatch(a, source, initial = false, generation = generation)
            return
        }
        _state.update {
            it.copy(
                loading = false,
                loadingMore = false,
                total = if (sourceHasMore) filtered.size + 1 else filtered.size,
                error = null,
                catalogDown = false,
            )
        }
    }

    private fun refilter(): Int {
        val a = applied
        val filtered = filterManga(dedupeByTitle(raw.toList()), a.status, a.type, a.tags)
        val hasMore = anyMore()
        _state.update { it.copy(results = filtered, total = if (hasMore) filtered.size + 1 else filtered.size) }
        return filtered.size
    }
}

/** One compact filter row: unified Genre+Status sheet, active genre pills and Manga/Manhwa/Manhua format chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MangaFilterBar(state: MangaExploreState, vm: MangaExploreViewModel) {
    var genresOpen by remember { mutableStateOf(false) }
    val filterCount = state.tagIds.size + (if (state.status != null) 1 else 0)
    val tagNames = remember(state.tags) { state.tags.associate { it.id to it.name } }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.tags.isNotEmpty() || state.status != null) {
            item(key = "mGenre") { GenreChip(filterCount) { genresOpen = true } }
        }
        items(state.tagIds.toList(), key = { "active-$it" }) { id ->
            FuwaChip(
                label = tagNames[id] ?: id,
                selected = true,
                onClick = { vm.toggleTag(id) },
                trailingIcon = { Icon(Icons.Rounded.Close, stringResource(R.string.browse_clear), Modifier.size(14.dp)) },
            )
        }
        item(key = "typeAll") {
            FuwaChip(stringResource(R.string.manga_filter_all), selected = state.type == null, onClick = { vm.setType(null) })
        }
        items(MangaType.entries, key = { it.name }) { t ->
            FuwaChip(t.label, selected = state.type == t, onClick = { vm.setType(if (state.type == t) null else t) })
        }
    }
    if (genresOpen) {
        GenreSheet(
            genres = state.tags.map { it.id to it.name },
            selected = state.tagIds,
            onToggle = vm::toggleTag,
            onClear = {
                state.tagIds.forEach(vm::toggleTag)
                vm.setStatus(null)
            },
            onDismiss = { genresOpen = false },
            extraSections = {
                Text(stringResource(R.string.browse_status_menu), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FuwaChip(stringResource(R.string.manga_filter_all), selected = state.status == null, onClick = { vm.setStatus(null) })
                    FuwaChip(stringResource(R.string.manga_status_ongoing), selected = state.status == MangaStatus.ONGOING, onClick = { vm.setStatus(MangaStatus.ONGOING) })
                    FuwaChip(stringResource(R.string.manga_status_completed), selected = state.status == MangaStatus.COMPLETED, onClick = { vm.setStatus(MangaStatus.COMPLETED) })
                }
            },
        )
    }
}

/** Source chips: "Semua" merges every source, any other chip lists (and later opens chapters of) that one source only. */
@Composable
fun MangaSourceBar(state: MangaExploreState, vm: MangaExploreViewModel) {
    val colors = MaterialTheme.colorScheme
    val dot: @Composable () -> Unit = { Box(Modifier.size(8.dp).background(colors.primary, CircleShape)) }
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "srcAll") {
            FuwaChip(
                label = stringResource(R.string.manga_filter_all),
                selected = state.source == null,
                onClick = { vm.setSource(null) },
                leadingIcon = if (state.source == null) dot else null,
            )
        }
        items(state.sources, key = { "src-$it" }) { id ->
            FuwaChip(
                label = sourceLabel("$id:"),
                selected = state.source == id,
                onClick = { vm.setSource(id) },
                leadingIcon = if (state.source == id) dot else null,
            )
        }
    }
}

/** What Explore lists: comics from the sources, or light novels. */
enum class ReadingKind { COMIC, NOVEL }

/** Floating Komik | Novel switch above the bottom bar; colours come from the app theme. */
@Composable
fun ReadingKindToggle(kind: ReadingKind, onChange: (ReadingKind) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            KindSegment(stringResource(R.string.explore_kind_comic), Icons.Rounded.MenuBook, kind == ReadingKind.COMIC) { onChange(ReadingKind.COMIC) }
            KindSegment(stringResource(R.string.explore_kind_novel), Icons.Rounded.AutoStories, kind == ReadingKind.NOVEL) { onChange(ReadingKind.NOVEL) }
        }
    }
}

@Composable
private fun KindSegment(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .clip(shape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, colors.primary.copy(alpha = 0.6f), shape) else Modifier)
            .clickable(onClick = onClick)
            .defaultMinSize(minWidth = 112.dp, minHeight = 44.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun MangaResultsGrid(state: MangaExploreState, vm: MangaExploreViewModel, onMangaClick: OpenManga, topPad: Dp) {
    // A new first page starts with a fresh grid state, so it opens at the top.
    key(state.generation) { MangaResultsGridBody(state, vm, onMangaClick, topPad) }
}

@Composable
private fun MangaResultsGridBody(state: MangaExploreState, vm: MangaExploreViewModel, onMangaClick: OpenManga, topPad: Dp) {
    val gridState = rememberLazyGridState()
    val last by remember { derivedStateOf { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
    // Keyed on loading too: paging asked for while the search was still filling in is asked again once it is done.
    LaunchedEffect(last, state.results.size, state.total, state.loading) {
        if (state.results.isNotEmpty() && shouldLoadMore(last, state.results.size, state.total)) vm.loadMore(state.generation)
    }
    // Extra room so the last row is not hidden by the floating Komik | Novel switch.
    val bottom = 24.dp + LocalNavBarPadding.current + 64.dp
    when {
        state.loading && state.results.isEmpty() -> LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(start = 16.dp, top = topPad + 16.dp, end = 16.dp, bottom = bottom),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = false,
        ) { items(12) { PosterSkeleton() } }

        state.error != null && state.results.isEmpty() -> Box(Modifier.padding(top = topPad)) { ErrorState(state.error, vm::reload) }

        state.source == "wt" && state.query.isBlank() -> Box(Modifier.padding(top = topPad)) {
            // WEBTOON has no public listing to browse; it can only be searched.
            MessageState(
                icon = Icons.Rounded.Search,
                title = stringResource(R.string.manga_source_search_only_title),
                message = stringResource(R.string.manga_source_search_only_hint),
                actionLabel = null,
                onAction = null,
            )
        }

        state.results.isEmpty() -> Box(Modifier.padding(top = topPad)) {
            MessageState(
                icon = Icons.Rounded.SearchOff,
                title = stringResource(R.string.browse_no_results),
                message = stringResource(R.string.browse_no_results_hint),
                actionLabel = if (state.filtered) stringResource(R.string.browse_clear_filters) else null,
                onAction = if (state.filtered) vm::clearFilters else null,
            )
        }

        else -> {
            val status = mangaStatusLabel()
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(108.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad + 12.dp, bottom = bottom),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (state.catalogDown) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        MangaSourceNotice(vm::reload, Modifier.padding(bottom = 4.dp))
                    }
                }
                // Keyed by title, which is unique here: a hit's id may change to a better source's while a search fills in.
                items(state.results, key = { titleKey(it.title).ifEmpty { it.id } }) { m ->
                    PosterCard(m.toPoster(), onClick = { onMangaClick(m.id, "manga-explore") }, modifier = Modifier.animateItem(), caption = status(m.status), sharedOrigin = "manga-explore")
                }
                if (state.loadingMore || (!state.endReached && state.error == null)) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            FuwaLoading(Modifier.size(28.dp))
                        }
                    }
                }
                if (state.error != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { vm.loadMore(state.generation) }) { Text(stringResource(R.string.browse_load_failed_retry)) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reading-mode Explore: a catalogue that lists popular titles at once, narrowed by search, source chips and filters.
 * [onMangaClick] opens a title from "Semua"; [onMangaSourceClick] opens one picked under a source chip, with that source's id,
 * so its chapter list only shows that source's chapters. A floating switch flips the page between comics and light novels.
 */
@Composable
fun MangaCatalogueScreen(
    focusSearch: Boolean,
    genre: String,
    onMangaClick: OpenManga,
    onMangaSourceClick: (mangaId: String, from: String, source: String) -> Unit,
    onNovelOpen: (slug: String) -> Unit,
) {
    val vm: MangaExploreViewModel = fuwaViewModel { c, _ -> MangaExploreViewModel(c.mangaRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var kind by rememberSaveable { mutableStateOf(ReadingKind.COMIC) }
    LaunchedEffect(Unit) { vm.start() }
    LaunchedEffect(focusSearch) { if (focusSearch) { kind = ReadingKind.COMIC; focusRequester.requestFocus() } }
    // Saved with the nav entry, so coming back from a detail page does not re-apply (and wipe the user's filters).
    var genreApplied by rememberSaveable(genre) { mutableStateOf(false) }
    LaunchedEffect(genre) {
        if (genre.isNotBlank() && !genreApplied) { genreApplied = true; kind = ReadingKind.COMIC; vm.applyGenre(genre) }
    }
    val colors = MaterialTheme.colorScheme
    var headerPx by remember { mutableIntStateOf(0) }
    var headerOffset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state.query, state.status, state.tagIds, state.type, state.source) { headerOffset = 0f }
    val collapse = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                headerOffset = headerOffsetAfterScroll(headerOffset, consumed.y, headerPx.toFloat())
                return Offset.Zero
            }
        }
    }
    val headerDp = with(LocalDensity.current) { headerPx.toDp() }
    // A title picked under a source chip remembers that source; under "Semua" it keeps the merged chapter list.
    val open: OpenManga = { id, from ->
        val src = state.source
        if (src == null) onMangaClick(id, from) else onMangaSourceClick(id, from, src)
    }

    Box(Modifier.fillMaxSize().clipToBounds()) {
        if (kind == ReadingKind.COMIC) {
            Box(Modifier.fillMaxSize().nestedScroll(collapse)) {
                MangaResultsGrid(state, vm, open, topPad = headerDp)
                Column(
                    Modifier
                        .offset { IntOffset(0, headerOffset.roundToInt()) }
                        .background(colors.background)
                        .onSizeChanged { headerPx = it.height }
                        .padding(top = 8.dp, bottom = 6.dp),
                ) {
                    TextField(
                        value = state.query,
                        onValueChange = vm::onQueryChange,
                        placeholder = {
                            Text(
                                state.source?.let { stringResource(R.string.browse_search_in_source, sourceLabel("$it:")) }
                                    ?: stringResource(R.string.browse_search_all_sources),
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { vm.onQueryChange("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.browse_clear)) }
                            }
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = colors.surfaceContainerHigh,
                            unfocusedContainerColor = colors.surfaceContainerHigh,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = colors.primary,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focusRequester),
                    )
                    Spacer(Modifier.height(8.dp))
                    MangaSourceBar(state, vm)
                    Spacer(Modifier.height(4.dp))
                    MangaFilterBar(state, vm)
                }
            }
        } else {
            NovelCatalogue(onNovel = onNovelOpen, onBack = null, embedded = true, bottomPad = LocalNavBarPadding.current + 72.dp)
        }
        ReadingKindToggle(
            kind = kind,
            onChange = { kind = it },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalNavBarPadding.current + 12.dp),
        )
    }
}
