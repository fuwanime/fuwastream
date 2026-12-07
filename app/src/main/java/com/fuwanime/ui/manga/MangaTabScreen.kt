package com.fuwanime.ui.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuwanime.R
import com.fuwanime.ui.components.LocalNavBarPadding
import com.fuwanime.ui.components.SectionHeader
import com.fuwanime.ui.motion.OpenManga
import com.fuwanime.util.fuwaViewModel

/** Manga Home: pull-to-refresh shelves only. Search, type tabs and filters live in Explore. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaTabScreen(
    onMangaClick: OpenManga,
    onRead: (mangaId: String, chapterId: String) -> Unit,
    onUpdatesAll: () -> Unit,
    onGenre: (String) -> Unit,
) {
    val vm: MangaHomeViewModel = fuwaViewModel { c, _ -> MangaHomeViewModel(c.mangaRepository, c.mangaLibrary, c.libraryRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.start() }

    PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + LocalNavBarPadding.current)) {
            mangaHomeItems(state, onRetry = vm::refresh, onMangaClick = onMangaClick, onRead = onRead, onUpdatesAll = onUpdatesAll, onGenre = onGenre)
        }
    }
}

/** Shortcuts for the genres people browse most; a tap opens Explore on that genre (Comix tag names are English). */
private val GENRE_TILES = listOf(
    "Action" to R.string.manga_genre_action, "Romance" to R.string.manga_genre_romance, "Horror" to R.string.manga_genre_horror,
    "Comedy" to R.string.manga_genre_comedy, "Fantasy" to R.string.manga_genre_fantasy, "Isekai" to R.string.manga_genre_isekai,
)

@Composable
internal fun GenreTiles(onGenre: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val containers = listOf(colors.primaryContainer, colors.secondaryContainer, colors.tertiaryContainer)
    val onContainers = listOf(colors.onPrimaryContainer, colors.onSecondaryContainer, colors.onTertiaryContainer)
    Column(Modifier.padding(top = 24.dp)) {
        SectionHeader(stringResource(R.string.manga_home_genres))
        Spacer(Modifier.height(12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(GENRE_TILES, key = { _, t -> t.first }) { i, (name, label) ->
                Box(
                    Modifier.size(width = 132.dp, height = 72.dp).clip(RoundedCornerShape(20.dp)).background(containers[i % 3])
                        .clickable(onClick = { onGenre(name) }).semantics { role = Role.Button }.padding(12.dp),
                    contentAlignment = Alignment.BottomStart,
                ) { Text(stringResource(label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = onContainers[i % 3]) }
            }
        }
    }
}
