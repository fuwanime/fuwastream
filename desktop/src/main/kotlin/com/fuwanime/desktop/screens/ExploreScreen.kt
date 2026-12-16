package com.fuwanime.desktop.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.SortOrder
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.browse_clear_filters
import com.fuwanime.desktop.res.browse_no_results
import com.fuwanime.desktop.res.common_sort_latest
import com.fuwanime.desktop.res.common_sort_popular
import com.fuwanime.desktop.res.common_sort_title
import com.fuwanime.desktop.res.common_tab_explore
import com.fuwanime.desktop.res.desktop_titles_count
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.CoverCard
import com.fuwanime.desktop.ui.EmptyState
import com.fuwanime.desktop.ui.ErrorState
import com.fuwanime.desktop.ui.GRID_COLUMNS
import com.fuwanime.desktop.ui.GridRow
import com.fuwanime.desktop.ui.QuietPill
import com.fuwanime.desktop.ui.SectionTitle
import com.fuwanime.desktop.ui.SkeletonGrid
import com.fuwanime.util.runSuspendCatching
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** Typing waits this long before a search goes out, so each keystroke is not a request. */
const val SEARCH_DEBOUNCE_MS = 350L

/** What the grid shows: pages already loaded, whether more may exist, and the failure of the last request. */
data class ExploreState(
    val items: List<Anime> = emptyList(),
    val loading: Boolean = true,
    val endReached: Boolean = false,
    val error: Throwable? = null,
) {
    val isEmpty get() = !loading && error == null && items.isEmpty()
}

/** Adds a page: repeats are dropped (catalogues overlap between pages) and an empty page ends the list. */
fun ExploreState.plusPage(page: List<Anime>): ExploreState {
    val fresh = page.filter { new -> items.none { it.id == new.id } }
    return copy(items = items + fresh, loading = false, endReached = fresh.isEmpty(), error = null)
}

/** The Explore list as it stands, kept outside the screen so Back from a title finds the same rows. */
class ExploreHolder {
    var sort by mutableStateOf(SortOrder.POPULAR)
    var state by mutableStateOf(ExploreState())
    var page by mutableStateOf(0)
    var attempt by mutableStateOf(0)
    /** The question the current rows answer; a different one starts a new list. */
    var asked: Pair<String, SortOrder>? = null
}

@Composable
fun ExploreScreen(repo: AnimeRepository, holder: ExploreHolder, query: String, listState: LazyListState, onClearQuery: () -> Unit, onOpen: (Anime) -> Unit) {
    var sort by holder::sort
    var state by holder::state
    var page by holder::page
    var attempt by holder::attempt

    LaunchedEffect(query, sort) {
        if (holder.asked == query to sort) return@LaunchedEffect
        if (query.isNotBlank()) delay(SEARCH_DEBOUNCE_MS)
        holder.asked = query to sort
        state = ExploreState(); page = 0; attempt++
    }
    val loadedFor = remember { intArrayOf(-1, -1) }
    LaunchedEffect(page, attempt) {
        if (attempt == 0) return@LaunchedEffect
        if (loadedFor[0] == -1 && state.items.isNotEmpty() && !state.loading) { loadedFor[0] = page; loadedFor[1] = attempt; return@LaunchedEffect }
        loadedFor[0] = page; loadedFor[1] = attempt
        state = state.copy(loading = true, error = null)
        state = runSuspendCatching { repo.explore(page = page, sort = sort, keyword = query).getOrThrow() }
            .fold({ state.plusPage(it) }, { state.copy(loading = false, error = it) })
    }
    val nearEnd by remember {
        derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 3 }
    }
    LaunchedEffect(nearEnd, state.loading) {
        if (nearEnd && !state.loading && !state.endReached && state.error == null && state.items.isNotEmpty()) page++
    }
    ExploreContent(state, sort, query, listState, onSort = { sort = it }, onClear = { onClearQuery(); sort = SortOrder.POPULAR }, onRetry = { attempt++ }, onOpen = onOpen)
}

/** Clean desktop Explore header with title + count on left, clear + sort controls on right, and 6-column cover grid. */
@Composable
fun ExploreContent(
    state: ExploreState,
    sort: SortOrder,
    query: String,
    listState: LazyListState = rememberLazyListState(),
    onSort: (SortOrder) -> Unit = {},
    onClear: () -> Unit = {},
    onRetry: () -> Unit = {},
    onOpen: (Anime) -> Unit = {},
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().background(Fuwa.ground),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(vertical = 28.dp),
    ) {
        item {
            Centered {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(
                        text = query.trim().ifBlank { stringResource(Res.string.common_tab_explore) },
                        meta = if (state.items.isNotEmpty()) stringResource(Res.string.desktop_titles_count, state.items.size) else null,
                    )
                    Spacer(Modifier.weight(1f))
                    if (query.isNotBlank()) {
                        QuietPill(stringResource(Res.string.browse_clear_filters), onClick = onClear)
                    }
                    QuietPill(stringResource(Res.string.common_sort_popular), selected = sort == SortOrder.POPULAR) { onSort(SortOrder.POPULAR) }
                    QuietPill(stringResource(Res.string.common_sort_latest), selected = sort == SortOrder.LATEST) { onSort(SortOrder.LATEST) }
                    QuietPill(stringResource(Res.string.common_sort_title), selected = sort == SortOrder.TITLE) { onSort(SortOrder.TITLE) }
                }
            }
        }
        items(state.items.chunked(GRID_COLUMNS)) { row ->
            Centered {
                GridRow(row) { a, m ->
                    val meta = listOf(a.type, a.displayYear).filter { it.isNotBlank() }.joinToString(" · ")
                    CoverCard(a, meta, m) { onOpen(a) }
                }
            }
        }
        when {
            state.error != null -> item { Centered { ErrorState(state.error, onRetry) } }
            state.loading -> item { Centered { SkeletonGrid(rows = if (state.items.isEmpty()) 3 else 1) } }
            state.isEmpty -> item { Centered { EmptyState(stringResource(Res.string.browse_no_results), stringResource(Res.string.browse_clear_filters), onClear) } }
        }
    }
}
