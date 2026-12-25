package com.fuwanime.ui.explore
import com.fuwanime.ui.components.FuwaLoading

import com.fuwanime.ui.components.GenreSheet
import com.fuwanime.ui.components.GenreChip
import com.fuwanime.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuwanime.data.label
import com.fuwanime.data.SortOrder
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.FuwaChip
import com.fuwanime.ui.components.LocalNavBarPadding
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.PosterCard
import com.fuwanime.ui.components.PosterSkeleton
import com.fuwanime.ui.components.TagChip
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.titleKey
import com.fuwanime.ui.manga.mangaStatusLabel
import com.fuwanime.ui.manga.toPoster
import com.fuwanime.ui.motion.Motion
import com.fuwanime.ui.motion.OpenAnime
import com.fuwanime.ui.motion.OpenManga
import com.fuwanime.ui.motion.rememberStaggerState
import com.fuwanime.ui.motion.staggerIn
import com.fuwanime.ui.manga.MangaCatalogueScreen
import com.fuwanime.util.fuwaViewModel
import kotlin.math.roundToInt

private val AnimeOnlyTypes = listOf(
    TypeFilter.ALL, TypeFilter.SERIES, TypeFilter.MOVIE,
    TypeFilter.ONA, TypeFilter.OVA, TypeFilter.SPECIAL, TypeFilter.DONGHUA,
)

private val GeneralAnimeGenres = listOf(
    "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Isekai", "Romance", "School",
    "Slice of Life", "Supernatural", "Mystery", "Psychological", "Sci-Fi", "Mecha", "Sports",
    "Magic", "Super Power", "Martial Arts", "Historical", "Military", "Seinen", "Shounen",
    "Shoujo", "Harem", "Horror", "Thriller", "Game", "Parody", "Demons",
)

@Composable
fun ExploreRoute(
    focusSearch: Boolean,
    onAnimeClick: OpenAnime,
    onMangaClick: OpenManga,
    onMangaSourceClick: (mangaId: String, from: String, source: String) -> Unit,
    onNovelOpen: (slug: String) -> Unit,
    mangaMode: Boolean = false,
    genre: String = "",
) {
    if (mangaMode) MangaCatalogueScreen(focusSearch, genre, onMangaClick, onMangaSourceClick, onNovelOpen) else AnimeExploreRoute(focusSearch, onAnimeClick, onMangaClick)
}

@Composable
private fun AnimeExploreRoute(focusSearch: Boolean, onAnimeClick: OpenAnime, onMangaClick: OpenManga) {
    val vm: ExploreViewModel = fuwaViewModel { c, h ->
        ExploreViewModel(c.animeRepository, c.libraryRepository, c.mangaRepository, c.settingsStore, h)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val recent by vm.recentSearches.collectAsStateWithLifecycle()
    ExploreScreen(state, recent, focusSearch, vm, onAnimeClick, onMangaClick)
}

@Composable
private fun ExploreScreen(
    state: ExploreUiState,
    recent: List<String>,
    focusSearch: Boolean,
    vm: ExploreViewModel,
    onAnimeClick: OpenAnime,
    onMangaClick: OpenManga,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var searchFocused by remember { mutableStateOf(false) }
    LaunchedEffect(focusSearch) { if (focusSearch) focusRequester.requestFocus() }

    val showRecent = searchFocused && state.filters.query.isBlank() && recent.isNotEmpty()
    // The header (title, search, filters) slides away with the grid and returns on the first scroll up, so at large
    // font sizes the grid isn't left with a thin strip.
    var headerPx by remember { mutableIntStateOf(0) }
    var headerOffset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state.filters, showRecent, searchFocused) { headerOffset = 0f }
    // Recent searches scroll below a header that must stay put: the search field is focused.
    val pinned by rememberUpdatedState(showRecent)
    val collapse = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!pinned) headerOffset = headerOffsetAfterScroll(headerOffset, consumed.y, headerPx.toFloat())
                return Offset.Zero
            }
        }
    }
    val headerDp = with(LocalDensity.current) { headerPx.toDp() }

    Box(Modifier.fillMaxSize().clipToBounds().nestedScroll(collapse)) {
        if (showRecent) {
            RecentSearches(
                recent,
                topPad = headerDp,
                onPick = {
                    vm.submitSearch(it)
                    focusManager.clearFocus()
                },
                onRemove = { vm.removeRecent(it) },
                onClear = { vm.clearRecent() },
            )
        } else {
            ResultsGrid(state, vm, onAnimeClick, onMangaClick, topPad = headerDp)
        }
    Column(
        Modifier
            .offset { IntOffset(0, headerOffset.roundToInt()) }
            .background(MaterialTheme.colorScheme.background)
            .onSizeChanged { headerPx = it.height }
            .padding(top = 8.dp, bottom = 6.dp),
    ) {
        // Last Random pick: it is skipped while any other title is loaded, so genre-filtered pools stop repeating.
        var lastRandomId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        val randomAction: (() -> Unit)? = state.results.takeIf { it.isNotEmpty() }?.let { r -> {
            if (r.size <= RANDOM_POOL_MIN && !state.endReached) vm.loadMore()
            pickRandom(r, avoidId = lastRandomId)?.let { lastRandomId = it.id; onAnimeClick(it, "explore") }
            Unit
        } }
        val randomCd = stringResource(R.string.browse_random_cd)
        // Row 1: M3 tonal search pill with inline Random dice (when empty) or Clear button.
        TextField(
            value = state.filters.query,
            onValueChange = vm::onQueryChange,
            placeholder = { Text(stringResource(R.string.ux_search_all)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (state.filters.query.isNotEmpty()) {
                    IconButton(onClick = { vm.onQueryChange("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.browse_clear)) }
                } else if (randomAction != null) {
                    IconButton(onClick = randomAction, modifier = Modifier.semantics { contentDescription = randomCd }) {
                        Icon(Icons.Rounded.Casino, randomCd, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = MaterialTheme.shapes.extraLarge,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                focusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                vm.submitSearch()
                focusManager.clearFocus()
            }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { searchFocused = it.isFocused },
        )

        if (!showRecent) {
            Spacer(Modifier.height(8.dp))
            FilterBar(state.filters, vm)
        }
    }
    }
}

/** Recent queries as fully rounded tonal chips: tap one to search it, trailing cross forgets it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearches(items: List<String>, topPad: Dp, onPick: (String) -> Unit, onRemove: (String) -> Unit, onClear: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(top = topPad + 8.dp, bottom = 16.dp + LocalNavBarPadding.current)) {
        item(key = "recent-header") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.browse_recent_searches), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear) { Text(stringResource(R.string.browse_clear_all)) }
            }
        }
        item(key = "recent-chips") {
            FlowRow(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items.forEach { q ->
                    InputChip(
                        selected = false,
                        onClick = { onPick(q) },
                        label = { Text(q, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.History, null, Modifier.size(18.dp)) },
                        trailingIcon = {
                            IconButton(onClick = { onRemove(q) }) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.browse_clear), Modifier.size(16.dp))
                            }
                        },
                        shape = RoundedCornerShape(50),
                        border = null,
                        colors = InputChipDefaults.inputChipColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            leadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            trailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterBar(filters: ExploreFilters, vm: ExploreViewModel) {
    // Row 2: unified filter sheet chip, quick sort/status menu, mode-scoped Anime formats, and active genre chips.
    var genresOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    val filterCount = filters.genres.size + (if (filters.status != StatusFilter.ALL) 1 else 0)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "genre") { GenreChip(filterCount) { genresOpen = true } }
        item(key = "sort") {
            Box {
                val sortLabel = if (filters.status == StatusFilter.ALL) stringResource(filters.sort.label)
                else "${stringResource(filters.sort.label)} · ${stringResource(filters.status.label)}"
                FuwaChip(
                    label = sortLabel,
                    selected = filters.sort != SortOrder.POPULAR || filters.status != StatusFilter.ALL,
                    onClick = { sortOpen = true },
                    leadingIcon = { Icon(Icons.Rounded.Sort, null, Modifier.size(16.dp)) },
                    trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp)) },
                )
                DropdownMenu(
                    sortOpen,
                    onDismissRequest = { sortOpen = false },
                    shape = MaterialTheme.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    MenuLabel(stringResource(R.string.browse_sort_menu))
                    SortOrder.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(stringResource(s.label)) },
                            onClick = { vm.setSort(s); sortOpen = false },
                            trailingIcon = { if (s == filters.sort) Icon(Icons.Rounded.Check, null) },
                            colors = MenuDefaults.itemColors(
                                textColor = MaterialTheme.colorScheme.onSurface,
                                trailingIconColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    MenuLabel(stringResource(R.string.browse_status_menu))
                    StatusFilter.entries.forEach { st ->
                        DropdownMenuItem(
                            text = { Text(stringResource(st.label)) },
                            onClick = { vm.setStatus(st); sortOpen = false },
                            trailingIcon = { if (st == filters.status) Icon(Icons.Rounded.Check, null) },
                            colors = MenuDefaults.itemColors(
                                textColor = MaterialTheme.colorScheme.onSurface,
                                trailingIconColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                    }
                }
            }
        }
        items(filters.genres.toList(), key = { "active-$it" }) { g ->
            FuwaChip(
                label = g,
                selected = true,
                onClick = { vm.toggleGenre(g) },
                trailingIcon = { Icon(Icons.Rounded.Close, stringResource(R.string.browse_clear), Modifier.size(14.dp)) },
            )
        }
        items(AnimeOnlyTypes, key = { it.name }) { t ->
            FuwaChip(label = stringResource(t.label), selected = t == filters.type, onClick = { vm.setType(t) })
        }
    }
    if (genresOpen) {
        GenreSheet(
            genres = GeneralAnimeGenres.map { it to it },
            selected = filters.genres,
            onToggle = vm::toggleGenre,
            onClear = {
                filters.genres.forEach(vm::toggleGenre)
                vm.setStatus(StatusFilter.ALL)
            },
            onDismiss = { genresOpen = false },
            extraSections = {
                Text(stringResource(R.string.browse_status_menu), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusFilter.entries.forEach { st ->
                        FuwaChip(label = stringResource(st.label), selected = st == filters.status, onClick = { vm.setStatus(st) })
                    }
                }
            },
        )
    }
}

/**
 * Title of what is shown, plus one menu for sort order and airing status.
 * [onRandom] is null while there is nothing to pick from.
 */
@Composable
private fun ResultsHeader(filters: ExploreFilters, vm: ExploreViewModel, onRandom: (() -> Unit)?) {
    var menuOpen by remember { mutableStateOf(false) }
    val randomCd = stringResource(R.string.browse_random_cd)
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when {
                filters.query.trim().isNotEmpty() -> stringResource(R.string.browse_results_for, filters.query.trim())
                filters.kind == SearchKind.MANGA && filters.type == TypeFilter.LIGHT_NOVEL -> stringResource(R.string.browse_type_light_novel)
                filters.kind == SearchKind.MANGA -> stringResource(R.string.reading_library_title)
                filters.type == TypeFilter.DONGHUA -> stringResource(R.string.browse_type_donghua)
                filters.genres.isNotEmpty() -> filters.genres.joinToString(" + ")
                filters.type != TypeFilter.ALL -> stringResource(filters.type.label)
                else -> stringResource(R.string.browse_all_anime)
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        AssistChip(
            onClick = { onRandom?.invoke() },
            enabled = onRandom != null,
            label = { Text(stringResource(R.string.browse_random)) },
            leadingIcon = { Icon(Icons.Rounded.Casino, null, Modifier.size(18.dp)) },
            shape = RoundedCornerShape(50),
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            modifier = Modifier.padding(end = 8.dp).semantics { contentDescription = randomCd },
        )
        Box {
            FilledTonalButton(
                onClick = { menuOpen = true },
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(start = 16.dp, end = 12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Icon(Icons.Rounded.Sort, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (filters.status == StatusFilter.ALL) stringResource(filters.sort.label) else "${stringResource(filters.sort.label)} · ${stringResource(filters.status.label)}",
                    style = MaterialTheme.typography.labelLarge,
                )
                Icon(Icons.Rounded.ArrowDropDown, null)
            }
            DropdownMenu(
                menuOpen,
                onDismissRequest = { menuOpen = false },
                shape = MaterialTheme.shapes.medium,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                MenuLabel(stringResource(R.string.browse_sort_menu))
                SortOrder.entries.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(stringResource(s.label)) },
                        onClick = { vm.setSort(s); menuOpen = false },
                        trailingIcon = { if (s == filters.sort) Icon(Icons.Rounded.Check, null) },
                        colors = MenuDefaults.itemColors(
                            textColor = MaterialTheme.colorScheme.onSurface,
                            trailingIconColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MenuLabel(stringResource(R.string.browse_status_menu))
                StatusFilter.entries.forEach { st ->
                    DropdownMenuItem(
                        text = { Text(stringResource(st.label)) },
                        onClick = { vm.setStatus(st); menuOpen = false },
                        trailingIcon = { if (st == filters.status) Icon(Icons.Rounded.Check, null) },
                        colors = MenuDefaults.itemColors(
                            textColor = MaterialTheme.colorScheme.onSurface,
                            trailingIconColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun ResultsGrid(
    state: ExploreUiState,
    vm: ExploreViewModel,
    onAnimeClick: OpenAnime,
    onMangaClick: OpenManga,
    topPad: Dp,
) {
    val stagger = rememberStaggerState()
    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= gridState.layoutInfo.totalItemsCount - 9
        }
    }
    LaunchedEffect(nearEnd, state.results.size) {
        if (nearEnd && state.results.isNotEmpty() && !state.loading) vm.loadMore()
    }

    val showManga = state.filters.kind.includesManga
    val mangaCaption = mangaStatusLabel()
    val branch = when {
        state.loading && state.results.isEmpty() && state.mangaResults.isEmpty() -> ResultsBranch.LOADING
        state.error != null && state.results.isEmpty() && state.mangaResults.isEmpty() -> ResultsBranch.ERROR
        state.results.isEmpty() && state.mangaResults.isEmpty() && !state.loadingMore && !state.mangaLoading && !state.kuramanimeLoading && !state.animekompiLoading && !state.otakudesuLoading && !state.donghuaLoading -> ResultsBranch.EMPTY
        else -> ResultsBranch.RESULTS
    }
    Crossfade(branch, animationSpec = tween(Motion.Medium), label = "exploreResults") { shown ->
    when (shown) {
        ResultsBranch.LOADING -> LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(start = 16.dp, top = topPad + 16.dp, end = 16.dp, bottom = 16.dp + LocalNavBarPadding.current),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            userScrollEnabled = false,
        ) { items(12) { PosterSkeleton() } }

        ResultsBranch.ERROR -> Box(Modifier.padding(top = topPad)) { state.error?.let { ErrorState(it, vm::reload) } }

        ResultsBranch.EMPTY -> Box(Modifier.padding(top = topPad)) { MessageState(
            icon = Icons.Rounded.SearchOff,
            title = stringResource(R.string.browse_no_results),
            message = stringResource(if (state.sourceFailed) R.string.browse_no_results_source_failed else R.string.browse_no_results_hint),
            actionLabel = when {
                state.filters.activeCount > 0 -> stringResource(R.string.browse_clear_filters)
                state.sourceFailed -> stringResource(R.string.common_retry)
                else -> null
            },
            onAction = when {
                state.filters.activeCount > 0 -> vm::clearFilters
                state.sourceFailed -> vm::reload
                else -> null
            },
        ) }

        ResultsBranch.RESULTS -> LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(108.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPad + 12.dp, bottom = 16.dp + LocalNavBarPadding.current),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showManga && state.mangaResults.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "manga-header") {
                    Text(
                        stringResource(R.string.manga_tab),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                    )
                }
                items(state.mangaResults, key = { "manga-" + titleKey(it.title).ifEmpty { it.id } }) { manga ->
                    PosterCard(
                        manga.toPoster(),
                        onClick = { onMangaClick(manga.id, "manga-search") },
                        sharedOrigin = "manga-search",
                        modifier = Modifier.animateItem(),
                        caption = mangaCaption(manga.status),
                    )
                }
            }
            if (showManga && state.mangaResults.isNotEmpty() && state.results.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "anime-header") {
                    Text(
                        stringResource(if (state.filters.type == TypeFilter.DONGHUA) R.string.browse_type_donghua else R.string.browse_all_anime),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                    )
                }
            }
            itemsIndexed(state.results, key = { _, a -> a.id }) { index, anime ->
                PosterCard(
                    anime,
                    onClick = { onAnimeClick(anime, "explore") },
                    modifier = Modifier.animateItem().staggerIn(stagger, anime.id, index),
                    sharedOrigin = "explore",
                )
            }
            if (state.mangaLoading || state.kuramanimeLoading || state.animekompiLoading || state.otakudesuLoading || state.donghuaLoading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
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
                        TextButton(onClick = vm::loadMore) { Text(stringResource(R.string.browse_load_failed_retry)) }
                    }
                }
            }
        }
    }
    }
}

private enum class ResultsBranch { LOADING, ERROR, EMPTY, RESULTS }

/** Below this many loaded results, tapping Random also asks for the next page so the pool grows. */
private const val RANDOM_POOL_MIN = 6
