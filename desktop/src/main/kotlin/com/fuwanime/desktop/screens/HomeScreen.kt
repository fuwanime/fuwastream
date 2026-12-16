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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.mutableIntStateOf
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
import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.LatestRelease
import com.fuwanime.data.SortOrder
import com.fuwanime.desktop.player.clock
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.browse_home_continue
import com.fuwanime.desktop.res.browse_home_latest
import com.fuwanime.desktop.res.desktop_home_popular
import com.fuwanime.desktop.res.desktop_watch_episode
import com.fuwanime.desktop.store.HistoryRow
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.Cover
import com.fuwanime.desktop.ui.CoverCard
import com.fuwanime.desktop.ui.ErrorState
import com.fuwanime.desktop.ui.GRID_COLUMNS
import com.fuwanime.desktop.ui.GridRow
import com.fuwanime.desktop.ui.Load
import com.fuwanime.desktop.ui.LoadCache
import com.fuwanime.desktop.ui.PrimaryPill
import com.fuwanime.desktop.ui.SectionTitle
import com.fuwanime.desktop.ui.SkeletonGrid
import com.fuwanime.desktop.ui.rememberLoad
import org.jetbrains.compose.resources.stringResource

@Composable
fun HomeScreen(repo: AnimeRepository, loads: LoadCache, resume: List<HistoryRow>, listState: LazyListState, notice: (@Composable () -> Unit)?, onResume: (HistoryRow) -> Unit, onOpen: (Anime) -> Unit) {
    var retry by remember { mutableIntStateOf(0) }
    val latest by rememberLoad(loads, "home/latest", retry) { repo.latestReleases(limit = 24) }
    val popular by rememberLoad(loads, "home/popular", retry) { repo.explore(page = 0, sort = SortOrder.POPULAR) }
    HomeContent(latest, popular, listState, resume = resume, onResume = onResume, notice = notice, onRetry = { retry++ }, onOpen = onOpen)
}

/**
 * Obsidian v4.2 Home:
 * uncropped featured hero at top (either active resume or lead latest release),
 * followed by Continue Watching, Latest Releases, and Popular grids.
 */
@Composable
fun HomeContent(
    latest: Load<List<LatestRelease>>,
    popular: Load<List<Anime>>,
    listState: LazyListState = rememberLazyListState(),
    resume: List<HistoryRow> = emptyList(),
    onResume: (HistoryRow) -> Unit = {},
    notice: (@Composable () -> Unit)? = null,
    onRetry: () -> Unit = {},
    onOpen: (Anime) -> Unit = {},
) {
    val leadResume = resume.firstOrNull()
    val leadLatest = (latest as? Load.Ready)?.value?.firstOrNull()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().background(Fuwa.ground),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(vertical = 28.dp),
    ) {
        if (leadResume != null) {
            item { Centered { ResumeHero(leadResume, onResume = { onResume(leadResume) }) } }
        } else if (leadLatest != null) {
            item { Centered { ReleaseHero(leadLatest, onOpen = { onOpen(leadLatest.anime) }) } }
        }

        if (notice != null) item { Centered { notice() } }

        if (resume.size > 1) {
            item { Centered { SectionTitle(stringResource(Res.string.browse_home_continue), meta = "${resume.size}") } }
            items(resume.chunked(3)) { row -> Centered { GridRow(row, columns = 3) { h, m -> ResumeTile(h, m) { onResume(h) } } } }
            item { Spacer(Modifier.height(4.dp)) }
        }

        item { Centered { SectionTitle(stringResource(Res.string.browse_home_latest)) } }
        when (latest) {
            Load.Loading -> item { Centered { SkeletonGrid() } }
            is Load.Failed -> item { Centered { ErrorState(latest.error, onRetry) } }
            is Load.Ready -> items(latest.value.chunked(GRID_COLUMNS)) { row ->
                Centered {
                    GridRow(row) { r, m ->
                        CoverCard(
                            anime = r.anime,
                            meta = r.anime.displayYear.ifBlank { r.anime.type },
                            modifier = m,
                            badge = r.episodeLabel.ifBlank { null },
                        ) { onOpen(r.anime) }
                    }
                }
            }
        }

        item { Centered { SectionTitle(stringResource(Res.string.desktop_home_popular), Modifier.padding(top = 12.dp)) } }
        when (popular) {
            Load.Loading -> item { Centered { SkeletonGrid() } }
            is Load.Failed -> item { Centered { ErrorState(popular.error, onRetry) } }
            is Load.Ready -> items(popular.value.chunked(GRID_COLUMNS)) { row ->
                Centered {
                    GridRow(row) { a, m ->
                        val meta = listOf(a.type, a.displayYear).filter { it.isNotBlank() }.joinToString(" · ")
                        CoverCard(a, meta, m) { onOpen(a) }
                    }
                }
            }
        }
    }
}

/** Centred desktop column so top bar and content share exact edges. */
@Composable
internal fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.widthIn(max = Fuwa.column).fillMaxWidth().padding(horizontal = 24.dp)) { content() }
}

/** Featured hero for the latest unfinished episode: uncropped 2:3 poster on the right, progress + primary CTA on the left. */
@Composable
private fun ResumeHero(row: HistoryRow, onResume: () -> Unit) {
    val shape = RoundedCornerShape(Fuwa.radiusLg)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Fuwa.card)
            .border(1.dp, Fuwa.border, shape)
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                stringResource(Res.string.browse_home_continue),
                color = Fuwa.lavender,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                row.animeTitle,
                color = Fuwa.text,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                "Ep ${row.episodeNumber} · ${clock(row.positionMs)} / ${clock(row.durationMs)}",
                color = Fuwa.text2,
                fontSize = 14.sp,
                style = MaterialTheme.typography.bodyMedium,
            )
            Box(Modifier.widthIn(max = 420.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Fuwa.nested)) {
                Box(Modifier.fillMaxWidth(row.progress.coerceIn(0f, 1f)).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Fuwa.lavender))
            }
            Spacer(Modifier.height(4.dp))
            Row {
                PrimaryPill(stringResource(Res.string.desktop_watch_episode, row.episodeNumber), onClick = onResume)
            }
        }
        Cover(row.animePoster, Modifier.width(140.dp), ground = Fuwa.nested, borderColor = Fuwa.borderStrong)
    }
}

/** Featured hero when there is no active resume item: showcases the newest release with an uncropped poster. */
@Composable
private fun ReleaseHero(release: LatestRelease, onOpen: () -> Unit) {
    val anime = release.anime
    val shape = RoundedCornerShape(Fuwa.radiusLg)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Fuwa.card)
            .border(1.dp, Fuwa.border, shape)
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val tag = listOf(release.episodeLabel, anime.type, anime.displayYear).filter { it.isNotBlank() }.joinToString(" · ")
            if (tag.isNotBlank()) {
                Text(tag, color = Fuwa.lavender, fontWeight = FontWeight.Bold, fontSize = 13.sp, style = MaterialTheme.typography.labelMedium)
            }
            Text(
                anime.title,
                color = Fuwa.text,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                lineHeight = 34.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineMedium,
            )
            if (anime.genres.isNotEmpty()) {
                Text(anime.genres.take(4).joinToString(" · "), color = Fuwa.meta, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            if (anime.synopsis.isNotBlank()) {
                Text(anime.synopsis, color = Fuwa.text2, fontSize = 14.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(4.dp))
            Row {
                val epNum = release.episodeLabel.replace(Regex("[^0-9.]"), "").ifBlank { "1" }
                PrimaryPill(stringResource(Res.string.desktop_watch_episode, epNum), onClick = onOpen)
            }
        }
        Cover(anime.poster, Modifier.width(140.dp), ground = Fuwa.nested, borderColor = Fuwa.borderStrong)
    }
}

/** Compact Continue Watching tile with hover border feedback and Lavender progress bar. */
@Composable
private fun ResumeTile(row: HistoryRow, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Fuwa.radiusMd)
    Row(
        modifier
            .clip(shape)
            .background(if (hovered) Fuwa.hover else Fuwa.card)
            .border(1.dp, if (hovered) Fuwa.lavender else Fuwa.border, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(row.animePoster, Modifier.height(84.dp), ground = Fuwa.nested)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(row.animeTitle, color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text("Ep ${row.episodeNumber} · ${clock(row.positionMs)} / ${clock(row.durationMs)}", color = Fuwa.text2, fontSize = 13.sp, maxLines = 1, style = MaterialTheme.typography.bodySmall)
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Fuwa.nested)) {
                Box(Modifier.fillMaxWidth(row.progress.coerceIn(0f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Fuwa.lavender))
            }
        }
    }
}
