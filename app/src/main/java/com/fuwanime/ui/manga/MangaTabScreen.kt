package com.fuwanime.ui.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuwanime.R
import com.fuwanime.ui.components.FuwaChip
import com.fuwanime.ui.components.LocalNavBarPadding
import com.fuwanime.ui.components.RefreshHairline
import com.fuwanime.ui.components.SectionHeader
import com.fuwanime.ui.motion.OpenManga
import com.fuwanime.util.fuwaViewModel

/** Manga Home: editorial full-bleed hero + pull-to-refresh shelves. Search, type tabs and filters live in Explore. */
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

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + LocalNavBarPadding.current)) {
                mangaHomeItems(state, onRetry = vm::refresh, onMangaClick = onMangaClick, onRead = onRead, onUpdatesAll = onUpdatesAll, onGenre = onGenre)
            }
        }
        RefreshHairline(state.refreshing)
    }
}

/** Shortcuts for the genres people browse most; a tap opens Explore on that genre (Comix tag names are English). */
private val GENRE_TILES = listOf(
    "Action" to R.string.manga_genre_action, "Romance" to R.string.manga_genre_romance, "Horror" to R.string.manga_genre_horror,
    "Comedy" to R.string.manga_genre_comedy, "Fantasy" to R.string.manga_genre_fantasy, "Isekai" to R.string.manga_genre_isekai,
)

@Composable
internal fun GenreTiles(onGenre: (String) -> Unit) {
    Column(Modifier.padding(top = 24.dp)) {
        SectionHeader(stringResource(R.string.manga_home_genres))
        Spacer(Modifier.height(12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(GENRE_TILES, key = { it.first }) { (name, label) ->
                FuwaChip(label = stringResource(label), selected = false, onClick = { onGenre(name) })
            }
        }
    }
}
