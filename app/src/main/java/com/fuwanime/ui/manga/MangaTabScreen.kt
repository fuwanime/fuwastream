package com.fuwanime.ui.manga

import com.fuwanime.ui.motion.OpenManga
import androidx.annotation.StringRes
import com.fuwanime.ui.components.SectionHeader
import com.fuwanime.data.manga.MangaTag
import com.fuwanime.data.manga.MangaType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuwanime.R
import com.fuwanime.ui.components.LocalNavBarPadding
import com.fuwanime.util.fuwaViewModel

/** The Manga tab: search and filters on top; shelves (Lanjut baca, Populer, Terbaru) until a search or filter is active. */
@Composable
fun MangaTabScreen(
    onMangaClick: OpenManga,
    onRead: (mangaId: String, chapterId: String) -> Unit,
    @StringRes headerRes: Int = R.string.manga_tab,
    onSettings: (() -> Unit)? = null,
    onNovel: (() -> Unit)? = null,
) {
    val homeVm: MangaHomeViewModel = fuwaViewModel { c, _ -> MangaHomeViewModel(c.mangaRepository, c.mangaLibrary) }
    val exploreVm: MangaExploreViewModel = fuwaViewModel { c, _ -> MangaExploreViewModel(c.mangaRepository) }
    val home by homeVm.state.collectAsStateWithLifecycle()
    val explore by exploreVm.state.collectAsStateWithLifecycle()
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        homeVm.start()
        exploreVm.start()
    }
    val genre by pendingMangaGenre.collectAsStateWithLifecycle()
    LaunchedEffect(genre) {
        genre?.let { exploreVm.applyGenre(it); pendingMangaGenre.value = null }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(headerRes),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { searchFocus.requestFocus() }) {
                Icon(Icons.Rounded.Search, stringResource(R.string.browse_search))
            }
            if (onSettings != null) {
                IconButton(onClick = onSettings) {
                    Icon(Icons.Rounded.Settings, stringResource(R.string.browse_settings))
                }
            }
        }
        ReadingTypeTabs(
            selected = explore.type,
            onAll = { exploreVm.setType(null) },
            onType = { exploreVm.setType(it) },
            onNovel = onNovel,
        )
        OutlinedTextField(
            value = explore.query,
            onValueChange = exploreVm::onQueryChange,
            placeholder = { Text(stringResource(R.string.manga_search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (explore.query.isNotEmpty()) {
                    IconButton(onClick = { exploreVm.onQueryChange("") }) { Icon(Icons.Rounded.Clear, stringResource(R.string.browse_clear)) }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp).focusRequester(searchFocus),
        )
        Column(Modifier.padding(top = 12.dp)) { MangaFilterBar(explore, exploreVm) }
        if (explore.filtered) {
            MangaResultsGrid(explore, exploreVm, onMangaClick, topPad = 0.dp)
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + LocalNavBarPadding.current)) {
                mangaHomeItems(
                    home, topPad = 0.dp, onRetry = homeVm::refresh, onMangaClick = onMangaClick, onRead = onRead,
                    middle = { GenreTiles(explore.tags, onPick = exploreVm::toggleTag, onType = exploreVm::setType) },
                )
            }
        }
    }
}

/**
 * The reading catalogue's top-level split: everything, the three comic formats, and light novels.
 * Comic formats apply a type filter; light novels live in their own module and open its catalogue.
 */
@Composable
private fun ReadingTypeTabs(selected: MangaType?, onAll: () -> Unit, onType: (MangaType) -> Unit, onNovel: (() -> Unit)?) {
    val entries = listOf<Pair<String, () -> Unit>>(
        stringResource(R.string.manga_filter_all) to onAll,
        MangaType.MANGA.label to { onType(MangaType.MANGA) },
        MangaType.MANHWA.label to { onType(MangaType.MANHWA) },
        MangaType.MANHUA.label to { onType(MangaType.MANHUA) },
        stringResource(R.string.reading_tab_light_novel) to { onNovel?.invoke() },
    )
    val selectedIndex = when (selected) {
        null -> 0
        MangaType.MANGA -> 1
        MangaType.MANHWA -> 2
        MangaType.MANHUA -> 3
    }
    PrimaryScrollableTabRow(selectedTabIndex = selectedIndex, edgePadding = 12.dp) {
        entries.forEachIndexed { index, (label, onClick) ->
            Tab(selected = selectedIndex == index, onClick = onClick, text = { Text(label) })
        }
    }
}

/** Shortcuts for the genres people browse most; a tap applies that genre filter (Comix tag names are English). */
private val GENRE_TILES = listOf(
    "Action" to R.string.manga_genre_action, "Romance" to R.string.manga_genre_romance, "Horror" to R.string.manga_genre_horror,
    "Comedy" to R.string.manga_genre_comedy, "Fantasy" to R.string.manga_genre_fantasy, "Isekai" to R.string.manga_genre_isekai,
)

@Composable
private fun GenreTiles(tags: List<MangaTag>, onPick: (String) -> Unit, onType: (MangaType) -> Unit) {
    val byName = tags.associateBy { it.name.lowercase() }
    val genres = GENRE_TILES.mapNotNull { (name, label) -> byName[name.lowercase()]?.let { it.id to stringResource(label) } }
    // Type tiles first (they need no tag list), then the genres.
    val tiles: List<Pair<String, () -> Unit>> =
        listOf(MangaType.MANHWA, MangaType.MANHUA, MangaType.MANGA).map { t -> t.label to { onType(t) } } +
            genres.map { (id, label) -> label to { onPick(id) } }
    val colors = listOf(
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer,
    )
    val onColors = listOf(
        MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
    )
    Column(Modifier.padding(top = 24.dp)) {
        SectionHeader(stringResource(R.string.manga_home_genres))
        Spacer(Modifier.height(12.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(tiles, key = { _, t -> t.first }) { i, (label, onClick) ->
                Box(
                    Modifier.size(width = 132.dp, height = 72.dp).clip(RoundedCornerShape(20.dp)).background(colors[i % colors.size]).clickable(onClick = onClick).padding(12.dp),
                    contentAlignment = Alignment.BottomStart,
                ) { Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = onColors[i % onColors.size]) }
            }
        }
    }
}
