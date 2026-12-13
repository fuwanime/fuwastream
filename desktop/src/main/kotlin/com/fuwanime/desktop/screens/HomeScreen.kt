package com.fuwanime.desktop.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.LatestRelease
import com.fuwanime.data.SortOrder
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.browse_home_latest
import com.fuwanime.desktop.res.desktop_home_popular
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.CoverCard
import com.fuwanime.desktop.ui.ErrorState
import com.fuwanime.desktop.ui.GRID_COLUMNS
import com.fuwanime.desktop.ui.GridRow
import com.fuwanime.desktop.ui.Load
import com.fuwanime.desktop.ui.SectionTitle
import com.fuwanime.desktop.ui.SkeletonGrid
import com.fuwanime.desktop.ui.rememberLoad
import org.jetbrains.compose.resources.stringResource

@Composable
fun HomeScreen(repo: AnimeRepository, listState: LazyListState, onOpen: (Anime) -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    val latest by rememberLoad(retry) { repo.latestReleases(limit = 24) }
    val popular by rememberLoad(retry) { repo.explore(page = 0, sort = SortOrder.POPULAR) }
    HomeContent(latest, popular, listState, onRetry = { retry++ }, onOpen = onOpen)
}

/** "What do I watch now?": the newest episodes first, then what is popular. One gradient, behind the top only. */
@Composable
fun HomeContent(
    latest: Load<List<LatestRelease>>,
    popular: Load<List<Anime>>,
    listState: LazyListState = rememberLazyListState(),
    onRetry: () -> Unit = {},
    onOpen: (Anime) -> Unit = {},
) {
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(480.dp).background(Fuwa.gradientTop))
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 32.dp),
        ) {
            item { Centered { SectionTitle(stringResource(Res.string.browse_home_latest)) } }
            when (latest) {
                Load.Loading -> item { Centered { SkeletonGrid() } }
                is Load.Failed -> item { Centered { ErrorState(latest.error, onRetry) } }
                is Load.Ready -> items(latest.value.chunked(GRID_COLUMNS)) { row ->
                    Centered { GridRow(row) { r, m -> CoverCard(r.anime, r.episodeLabel, m) { onOpen(r.anime) } } }
                }
            }
            item { Centered { SectionTitle(stringResource(Res.string.desktop_home_popular), Modifier.padding(top = 16.dp)) } }
            when (popular) {
                Load.Loading -> item { Centered { SkeletonGrid() } }
                is Load.Failed -> item { Centered { ErrorState(popular.error, onRetry) } }
                is Load.Ready -> items(popular.value.chunked(GRID_COLUMNS)) { row ->
                    Centered { GridRow(row) { a, m -> CoverCard(a, a.displayYear, m) { onOpen(a) } } }
                }
            }
        }
    }
}

/** The page's centred column, used by every list row so header and content share its edges. */
@Composable
internal fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.widthIn(max = Fuwa.column).fillMaxWidth().padding(horizontal = 24.dp)) { content() }
}
