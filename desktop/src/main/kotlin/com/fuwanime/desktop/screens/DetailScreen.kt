package com.fuwanime.desktop.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.Episode
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.desktop_episode_row
import com.fuwanime.desktop.res.desktop_episodes
import com.fuwanime.desktop.res.desktop_favorite_add
import com.fuwanime.desktop.res.desktop_favorite_remove
import com.fuwanime.desktop.ui.QuietPill
import com.fuwanime.desktop.res.desktop_show_less
import com.fuwanime.desktop.res.desktop_show_more
import com.fuwanime.desktop.res.desktop_watch_episode
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.Cover
import com.fuwanime.desktop.ui.ErrorState
import com.fuwanime.desktop.ui.Load
import com.fuwanime.desktop.ui.LoadCache
import com.fuwanime.desktop.ui.PrimaryPill
import com.fuwanime.desktop.ui.SectionTitle
import com.fuwanime.desktop.ui.rememberLoad
import org.jetbrains.compose.resources.stringResource

/**
 * The episode the Watch button offers: the one after the newest watched episode, or the first episode for a
 * title not started. When everything is watched it stays on the newest. [episodes] may be in any order.
 */
fun nextEpisodeToWatch(episodes: List<Episode>, watchedIds: Set<String>): Episode? {
    val ordered = episodes.sortedBy { it.sortKey }
    val lastWatched = ordered.indexOfLast { it.id in watchedIds }
    return ordered.getOrNull(lastWatched + 1) ?: ordered.lastOrNull()
}

@Composable
fun DetailScreen(repo: AnimeRepository, loads: LoadCache, animeId: String, watchedIds: Set<String>, isFavorite: Boolean, listState: LazyListState, onFavorite: (Anime) -> Unit, onPlay: (Anime, Episode) -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    val anime by rememberLoad(loads, "detail/$animeId", retry) { repo.detail(animeId) }
    val episodes by rememberLoad(loads, "episodes/$animeId", retry) { repo.episodePage(animeId, 0) }
    val known = (anime as? Load.Ready)?.value ?: repo.cachedAnime(animeId)
    DetailContent(anime, episodes, watchedIds, listState, isFavorite = isFavorite, onFavorite = { known?.let(onFavorite) }, onRetry = { retry++ }, onPlay = { e -> known?.let { onPlay(it, e) } })
}

/** "Which episode next?": the title's own card with the one primary action, then the episodes as a table. */
@Composable
fun DetailContent(
    anime: Load<Anime>,
    episodes: Load<List<Episode>>,
    watchedIds: Set<String> = emptySet(),
    listState: LazyListState = rememberLazyListState(),
    isFavorite: Boolean = false,
    onFavorite: () -> Unit = {},
    onRetry: () -> Unit = {},
    onPlay: (Episode) -> Unit = {},
) {
    val list = (episodes as? Load.Ready)?.value.orEmpty()
    val next = nextEpisodeToWatch(list, watchedIds)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(vertical = 32.dp),
    ) {
        when (anime) {
            Load.Loading -> item { Centered { androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(264.dp).clip(RoundedCornerShape(16.dp)).background(Fuwa.card)) } }
            is Load.Failed -> item { Centered { ErrorState(anime.error, onRetry) } }
            is Load.Ready -> item { Centered { Header(anime.value, next, isFavorite, onFavorite, onPlay) } }
        }
        item { Centered { SectionTitle(stringResource(Res.string.desktop_episodes), Modifier.padding(top = 32.dp, bottom = 12.dp)) } }
        when (episodes) {
            Load.Loading -> items(6) { Centered { androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(48.dp).clip(RoundedCornerShape(10.dp)).background(Fuwa.card)) } }
            is Load.Failed -> item { Centered { ErrorState(episodes.error, onRetry) } }
            // Newest first, as the catalogues list them.
            is Load.Ready -> items(list.sortedByDescending { it.sortKey }, key = { it.id }) { e ->
                Centered { EpisodeRow(e, watched = e.id in watchedIds, isNext = e.id == next?.id) { onPlay(e) } }
            }
        }
    }
}

@Composable
private fun Header(anime: Anime, next: Episode?, isFavorite: Boolean, onFavorite: () -> Unit, onPlay: (Episode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Fuwa.card).padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Cover(anime.poster, Modifier.width(150.dp), ground = Fuwa.nested)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(anime.title, color = Fuwa.text, fontWeight = FontWeight.Bold, fontSize = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineSmall)
            val meta = listOf(anime.type, anime.displayYear, anime.status, anime.studio).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, color = Fuwa.text2, fontSize = 14.sp, style = MaterialTheme.typography.bodyMedium)
            if (anime.genres.isNotEmpty()) Text(anime.genres.joinToString(", "), color = Fuwa.meta, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            if (anime.synopsis.isNotBlank()) {
                Text(anime.synopsis, color = Fuwa.text2, fontSize = 14.sp, lineHeight = 21.sp, maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(if (expanded) Res.string.desktop_show_less else Res.string.desktop_show_more),
                    color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable { expanded = !expanded },
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (next != null) PrimaryPill(stringResource(Res.string.desktop_watch_episode, next.number)) { onPlay(next) }
                QuietPill(stringResource(if (isFavorite) Res.string.desktop_favorite_remove else Res.string.desktop_favorite_add), onPanel = true, onClick = onFavorite)
            }
        }
    }
}

/** One table row. Lavender marks progress only: the watched dot and the episode that is up next. */
@Composable
private fun EpisodeRow(episode: Episode, watched: Boolean, isNext: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).height(48.dp).clip(RoundedCornerShape(10.dp))
            .background(if (isNext) Fuwa.card else Fuwa.ground).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // The number is said once: as the row's label, with the episode's own title beside it only when it has one.
        Text(stringResource(Res.string.desktop_episode_row, episode.number), color = if (isNext) Fuwa.lavender else if (watched) Fuwa.meta else Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.width(120.dp), style = MaterialTheme.typography.bodyMedium)
        Text(episode.title, color = if (watched) Fuwa.meta else Fuwa.text2, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(episode.releaseDate, color = Fuwa.meta, fontSize = 13.sp, style = MaterialTheme.typography.bodySmall)
        androidx.compose.foundation.layout.Box(Modifier.width(8.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(if (watched) Fuwa.lavender else androidx.compose.ui.graphics.Color.Transparent))
    }
}
