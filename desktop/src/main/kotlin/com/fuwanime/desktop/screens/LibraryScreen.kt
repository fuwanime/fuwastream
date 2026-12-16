package com.fuwanime.desktop.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.desktop.player.clock
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.common_tab_library
import com.fuwanime.desktop.res.desktop_episode_row
import com.fuwanime.desktop.res.desktop_remove
import com.fuwanime.desktop.res.desktop_resume_at
import com.fuwanime.desktop.res.mine_favorites_empty_title
import com.fuwanime.desktop.res.mine_history_empty_body
import com.fuwanime.desktop.res.mine_history_empty_title
import com.fuwanime.desktop.res.mine_tab_favorites
import com.fuwanime.desktop.res.mine_tab_history
import com.fuwanime.desktop.res.mine_tab_with_count
import com.fuwanime.desktop.store.FavoriteRow
import com.fuwanime.desktop.store.HistoryRow
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.Cover
import com.fuwanime.desktop.ui.EmptyState
import com.fuwanime.desktop.ui.QuietPill
import com.fuwanime.desktop.ui.SectionTitle
import org.jetbrains.compose.resources.stringResource

/** History and favorites: each list shows its real count, progress on history rows, and direct removal. */
@Composable
fun LibraryContent(
    history: List<HistoryRow>,
    favorites: List<FavoriteRow>,
    listState: LazyListState = rememberLazyListState(),
    startOnFavorites: Boolean = false,
    onOpen: (animeId: String) -> Unit = {},
    onRemoveHistory: (String) -> Unit = {},
    onRemoveFavorite: (String) -> Unit = {},
) {
    var showFavorites by remember { mutableStateOf(startOnFavorites) }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().background(Fuwa.ground),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 28.dp),
    ) {
        item {
            Centered {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    SectionTitle(stringResource(Res.string.common_tab_library))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuietPill(stringResource(Res.string.mine_tab_with_count, stringResource(Res.string.mine_tab_history), history.size), selected = !showFavorites) { showFavorites = false }
                        QuietPill(stringResource(Res.string.mine_tab_with_count, stringResource(Res.string.mine_tab_favorites), favorites.size), selected = showFavorites) { showFavorites = true }
                    }
                }
            }
        }
        if (showFavorites) {
            if (favorites.isEmpty()) item { Centered { EmptyState(stringResource(Res.string.mine_favorites_empty_title)) } }
            items(favorites, key = { it.animeId }) { f ->
                Centered {
                    LibraryRow(
                        poster = f.poster,
                        title = f.title,
                        meta = listOf(f.type, f.year).filter { it.isNotBlank() }.joinToString(" · "),
                        progress = null,
                        onOpen = { onOpen(f.animeId) },
                        onRemove = { onRemoveFavorite(f.animeId) },
                    )
                }
            }
        } else {
            if (history.isEmpty()) item { Centered { EmptyState(stringResource(Res.string.mine_history_empty_title) + ". " + stringResource(Res.string.mine_history_empty_body)) } }
            items(history, key = { it.episodeId }) { h ->
                val meta = stringResource(Res.string.desktop_episode_row, h.episodeNumber) + " · " + stringResource(Res.string.desktop_resume_at, clock(h.positionMs))
                Centered {
                    LibraryRow(
                        poster = h.animePoster,
                        title = h.animeTitle,
                        meta = meta,
                        progress = h.progress.coerceIn(0f, 1f),
                        onOpen = { onOpen(h.animeId) },
                        onRemove = { onRemoveHistory(h.episodeId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(poster: String, title: String, meta: String, progress: Float?, onOpen: () -> Unit, onRemove: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Fuwa.radiusMd)
    Row(
        Modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(shape)
            .background(if (hovered) Fuwa.hover else Fuwa.card)
            .border(1.dp, if (hovered) Fuwa.borderStrong else Fuwa.border, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Cover(poster, Modifier.height(64.dp), ground = Fuwa.nested)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            if (meta.isNotBlank()) Text(meta, color = Fuwa.meta, fontSize = 13.sp, maxLines = 1, style = MaterialTheme.typography.bodySmall)
            if (progress != null) {
                Box(Modifier.widthIn(max = 260.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Fuwa.nested)) {
                    Box(Modifier.fillMaxWidth(progress).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Fuwa.lavender))
                }
            }
        }
        QuietPill(stringResource(Res.string.desktop_remove), onPanel = true, onClick = onRemove)
    }
}
