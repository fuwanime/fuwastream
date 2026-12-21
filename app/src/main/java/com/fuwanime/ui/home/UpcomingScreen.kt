package com.fuwanime.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.Anime
import com.fuwanime.data.meta.UpcomingRepository
import com.fuwanime.ui.components.PosterCard
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.util.fuwaViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UpcomingAllUiState(
    val items: List<Anime> = emptyList(),
    val loading: Boolean = true,
    /** True when a load failed and there is nothing to show; the page offers a retry. */
    val failed: Boolean = false,
)

/** "See all" page behind the home screen "Coming Soon" shelf. */
class UpcomingAllViewModel(private val upcoming: UpcomingRepository) : ViewModel() {

    private val _state = MutableStateFlow(UpcomingAllUiState())
    val state: StateFlow<UpcomingAllUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            val items = upcoming.popular(UPCOMING_PAGE_SIZE)
            _state.update {
                if (items.isEmpty()) {
                    // A failed/empty refresh must not wipe an already-shown grid; only flag failure when nothing loaded yet.
                    it.copy(loading = false, failed = it.items.isEmpty())
                } else it.copy(loading = false, items = items)
            }
        }
    }

    private companion object { const val UPCOMING_PAGE_SIZE = 50 }
}

@Composable
fun UpcomingAllRoute(
    onBack: () -> Unit,
    onAnimeClick: (Anime, String) -> Unit,
) {
    val vm: UpcomingAllViewModel = fuwaViewModel { c, _ -> UpcomingAllViewModel(c.upcomingRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.watch_back)) }
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(R.string.browse_home_upcoming),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            when {
                state.loading -> UpcomingGridSkeleton()
                state.failed -> Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.upcoming_failed), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    IconButton(onClick = vm::load) { Icon(Icons.Rounded.Refresh, stringResource(R.string.common_retry)) }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(110.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.items, key = { it.id }) { anime ->
                        PosterCard(
                            anime,
                            onClick = { onAnimeClick(anime, "upcoming-all") },
                            caption = anime.airedStart.takeIf { it.isNotBlank() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingGridSkeleton() {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(110.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(12, key = { "sk$it" }) {
            SkeletonBox(Modifier.fillMaxWidth().aspectRatio(2f / 3f).height(186.dp))
        }
    }
}
