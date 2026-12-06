package com.fuwanime.ui.schedule
import com.fuwanime.ui.components.FuwaLoading

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.MangaOrder
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.ui.manga.toPoster
import com.fuwanime.ui.components.LocalNavBarPadding
import com.fuwanime.ui.components.MessageState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.util.UiText
import com.fuwanime.util.friendlyText
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private data class ReadingScheduleState(
    val items: List<Manga> = emptyList(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: UiText? = null,
)

private class ReadingScheduleViewModel(private val repo: MangaRepository) : ViewModel() {
    private val _state = MutableStateFlow(ReadingScheduleState())
    val state: StateFlow<ReadingScheduleState> = _state.asStateFlow()

    fun load(refresh: Boolean = false) = viewModelScope.launch {
        _state.update { it.copy(loading = it.items.isEmpty(), refreshing = refresh, error = null) }
        runCatching { repo.browse(MangaOrder.LATEST, offset = 0).items }
            .onSuccess { list -> _state.update { it.copy(items = list, loading = false, refreshing = false) } }
            .onFailure { e -> _state.update { it.copy(loading = false, refreshing = false, error = e.friendlyText()) } }
    }
}

/** Jadwal in Reading mode: newly updated manga/manhwa/manhua, newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingScheduleRoute(onMangaClick: (String) -> Unit, onNovelClick: () -> Unit) {
    val vm: ReadingScheduleViewModel = fuwaViewModel { c, _ -> ReadingScheduleViewModel(c.mangaRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (state.items.isEmpty()) vm.load() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            stringResource(R.string.reading_schedule_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 2.dp),
        )
        Text(
            stringResource(R.string.reading_schedule_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
        )
        Text(
            stringResource(R.string.novel_entry),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(onClick = onNovelClick).padding(horizontal = 20.dp, vertical = 8.dp),
        )
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { vm.load(refresh = true) },
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                state.loading -> FuwaLoading(Modifier.align(Alignment.Center))
                state.error != null && state.items.isEmpty() ->
                    MessageState(Icons.Rounded.EventBusy, stringResource(R.string.reading_schedule_empty), message = null)
                state.items.isEmpty() -> MessageState(Icons.Rounded.EventBusy, stringResource(R.string.reading_schedule_empty))
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp + LocalNavBarPadding.current),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.items, key = { it.id }) { manga ->
                        LatestRow(manga, onClick = { onMangaClick(manga.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun LatestRow(manga: Manga, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetImage(manga.coverUrl.orEmpty(), Modifier.width(64.dp).aspectRatio(0.7f).clip(MaterialTheme.shapes.small), null)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(manga.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(4.dp))
            Text(
                listOfNotNull(manga.type, manga.tags.take(2).joinToString(" • ").takeIf { it.isNotBlank() }).joinToString(" · "),                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
