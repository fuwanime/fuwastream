package com.fuwanime.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.SeasonEntry
import com.fuwanime.data.meta.AnimeMeta
import com.fuwanime.data.meta.UpcomingRepository
import com.fuwanime.data.meta.CastEntry
import com.fuwanime.data.meta.CastRole
import com.fuwanime.data.meta.metaOf
import com.fuwanime.data.matchKey
import com.fuwanime.data.searchQuery
import com.fuwanime.data.SortOrder
import com.fuwanime.data.meta.upcomingAnime
import com.fuwanime.data.meta.upcomingSeasons
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.PosterRow
import com.fuwanime.ui.components.SectionHeader
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.ui.components.fadeToBackground
import com.fuwanime.ui.motion.OpenAnime
import com.fuwanime.util.UiText
import com.fuwanime.data.rankSimilar
import com.fuwanime.util.compactNumber
import com.fuwanime.util.fuwaViewModel
import com.fuwanime.util.statusLabel
import com.fuwanime.util.typeLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UpcomingDetailUiState(
    val anime: Anime? = null,
    val meta: AnimeMeta? = null,
    /** Related franchise titles (self first) from AniList relations; carry the al-up: sentinel id. */
    val seasons: List<SeasonEntry> = emptyList(),
    /** Watchable titles from the streaming catalogue with closely matching genres. */
    val similar: List<Anime> = emptyList(),
    val loading: Boolean = true,
    val error: Boolean = false,
)

/**
 * Detail page for titles that exist only on AniList ("Segera Hadir"): full info, trailer, cast,
 * related franchise titles and watchable similar anime, without any episode list.
 */
class UpcomingDetailViewModel(
    private val upcoming: UpcomingRepository,
    private val animeRepository: AnimeRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val anilistId = savedState.get<Int>("anilistId") ?: 0

    private val _state = MutableStateFlow(UpcomingDetailUiState())
    val state: StateFlow<UpcomingDetailUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        if (anilistId <= 0) {
            _state.update { it.copy(loading = false, error = true) }
            return
        }
        _state.update { it.copy(loading = true, error = false) }
        viewModelScope.launch {
            val media = upcoming.byId(anilistId)
            if (media == null) {
                _state.update { it.copy(loading = false, error = true) }
                return@launch
            }
            val anime = upcomingAnime(media)
            if (anime == null) {
                _state.update { it.copy(loading = false, error = true) }
                return@launch
            }
            // Season & Terkait comes from the streaming catalogue, exactly like the normal detail page: match the
            // title (same base name, any season) and read that title's own season list. No AniList relations here.
            _state.update {
                it.copy(anime = anime, meta = metaOf(media), loading = false)
            }
            // "Anime Serupa": watchable titles from the streaming catalogue, so every card opens a real detail page.
            launch {
                val candidates = animeRepository.similarCandidates(anime).getOrNull().orEmpty()
                _state.update { s ->
                    s.copy(similar = rankSimilar(anime, candidates, exclude = s.seasons.map { it.anime.id }.toSet()))
                }
            }
            // "Season & Terkait": match this title to the streaming catalogue (same base name, any season) and take
            // that title's own season list, like the normal detail page. Every card then opens the normal detail
            // with episodes; when no source carries the title, the section stays hidden.
            launch {
                val match = streamingMatch(anime.title) ?: return@launch
                animeRepository.detailWithSeasons(match.id).onSuccess { d ->
                    _state.update { it.copy(seasons = watchOrder(anime, d.seasons)) }
                }
            }
        }
    }

    /**
     * The streaming-catalogue title matching an AniList title: same base name, any season (an upcoming Season 2
     * matches the catalogued Season 1, whose detail endpoint lists the whole franchise). Null when no source carries it.
     */
    private suspend fun streamingMatch(title: String): Anime? {
        val baseKey = matchKey(searchQuery(title))
        if (baseKey.isBlank()) return null
        val candidates = runCatching {
            animeRepository.explore(page = 0, sort = SortOrder.POPULAR, keyword = searchQuery(title))
        }.getOrNull()?.getOrDefault(emptyList()).orEmpty()
        val exact = candidates.firstOrNull { matchKey(it.title) == baseKey }
        if (exact != null) return exact
        return candidates
            .mapNotNull { c -> c to seasonlessKey(matchKey(c.title)) }
            .firstOrNull { it.second == baseKey }?.first
    }

    private fun seasonlessKey(key: String): String = key.replace(Regex("s\\d+$"), "")
}

@Composable
fun UpcomingDetailRoute(
    anilistId: Int,
    onBack: () -> Unit,
    onPlayTrailer: (url: String, title: String, thumb: String) -> Unit = { _, _, _ -> },
    onAnimeClick: OpenAnime,
) {
    val vm: UpcomingDetailViewModel = fuwaViewModel(key = "upcoming-detail") { c, h ->
        UpcomingDetailViewModel(c.upcomingRepository, c.animeRepository, h)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when {
            state.loading -> UpcomingDetailSkeleton()
            state.anime == null -> Box(
                Modifier.fillMaxSize().statusBarsPadding(),
                contentAlignment = Alignment.Center,
            ) { ErrorState(if (state.error) UiText(R.string.upcoming_failed) else UiText(R.string.common_error_generic), vm::load) }
            else -> state.anime?.let { anime ->
                UpcomingDetailContent(anime, state.meta, state.seasons, state.similar, onBack, onPlayTrailer, onAnimeClick)
            }
        }
    }
}

@Composable
private fun UpcomingDetailSkeleton() {
    Column(Modifier.fillMaxSize()) {
        SkeletonBox(Modifier.fillMaxWidth().height(280.dp), RoundedCornerShape(0.dp))
        Row(Modifier.padding(top = 12.dp, start = 20.dp, end = 20.dp)) {
            SkeletonBox(Modifier.width(116.dp).aspectRatio(2f / 3f))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                SkeletonBox(Modifier.fillMaxWidth().height(24.dp))
                Spacer(Modifier.height(8.dp))
                SkeletonBox(Modifier.fillMaxWidth(0.6f).height(14.dp))
            }
        }
        repeat(4) {
            SkeletonBox(
                Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp).fillMaxWidth().height(16.dp),
            )
        }
    }
}

@Composable
private fun UpcomingDetailContent(
    anime: Anime,
    meta: AnimeMeta?,
    seasons: List<SeasonEntry>,
    similar: List<Anime>,
    onBack: () -> Unit,
    onPlayTrailer: (url: String, title: String, thumb: String) -> Unit,
    onAnimeClick: OpenAnime,
) {
    val res = LocalContext.current.resources
    val selfLabel = stringResource(R.string.watch_now_viewing)
    androidx.compose.foundation.lazy.LazyColumn(
        contentPadding = PaddingValues(bottom = 32.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header") { UpcomingHeader(anime, onBack) }
        item(key = "stats") {
            val views = meta?.popularity?.toLong() ?: 0
            val favorites = meta?.favourites?.toLong() ?: 0
            if (views > 0 || favorites > 0) {
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        append(com.fuwanime.util.compactNumber(res, views))
                        append(" ${res.getString(R.string.watch_stat_members)}      ")
                        append(com.fuwanime.util.compactNumber(res, favorites))
                        append(" ${res.getString(R.string.watch_stat_favorites)}")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
                )
            }
        }
        if (meta != null) {
            item(key = "meta") { UpcomingMetaChips(meta, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) }
        }
        item(key = "genres") {
            if (anime.genres.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(anime.genres, key = { it }) { g ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) {
                            Text(g, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        }
        item(key = "synopsis") { UpcomingSynopsis(anime.synopsis) }
        item(key = "info") { UpcomingInfoGrid(anime, meta) }
        meta?.takeIf { it.trailerUrl.isNotBlank() }?.let { m ->
            item(key = "trailer") {
                UpcomingTrailerCard(
                    thumbnail = m.trailerThumbnail,
                    fallbackThumbnail = anime.cover.ifBlank { anime.poster },
                    title = anime.title,
                    onClick = { onPlayTrailer(m.trailerUrl, anime.title, m.trailerThumbnail.ifBlank { anime.cover }) },
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                )
            }
        }
        meta?.cast?.takeIf { it.isNotEmpty() }?.let { cast ->
            item(key = "cast") {
                Column(Modifier.padding(top = 24.dp)) {
                    SectionHeader(stringResource(R.string.watch_cast))
                    Spacer(Modifier.height(12.dp))
                    UpcomingCastRow(cast)
                }
            }
        }
        item(key = "source") {
            Text(
                stringResource(R.string.watch_anilist_info),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        if (seasons.isNotEmpty()) {
            item(key = "seasons") {
                Column(Modifier.padding(top = 16.dp)) {
                    SectionHeader(stringResource(R.string.watch_season_related))
                    Spacer(Modifier.height(12.dp))
                    val labels = seasons.associate { it.anime.id to it.label }
                    PosterRow(
                        seasons.map { it.anime },
                        loading = false,
                        // The franchise includes this title; its own card is not a link. Every other card carries the
                        // al-up: sentinel id, so navigation opens the AniList-only detail again.
                        onClick = { if (it.id != anime.id) onAnimeClick(it, "upcoming-season") },
                        caption = { a -> if (a.id == anime.id) selfLabel else labels[a.id]?.takeIf { it.isNotBlank() } },
                        origin = "upcoming-season",
                        highlightId = anime.id,
                    )
                }
            }
        }
        if (similar.isNotEmpty()) {
            item(key = "similar") {
                Column(Modifier.padding(top = 24.dp)) {
                    SectionHeader(stringResource(R.string.watch_similar))
                    Spacer(Modifier.height(12.dp))
                    PosterRow(
                        similar,
                        loading = false,
                        // Streaming-catalogue ids: the normal detail page (and its episode list) opens.
                        onClick = { onAnimeClick(it, "upcoming-similar") },
                        origin = "upcoming-similar",
                    )
                }
            }
        }
    }
}

@Composable
private fun UpcomingHeader(anime: Anime, onBack: () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    val res = LocalContext.current.resources
    Box(Modifier.fillMaxWidth()) {
        NetImage(
            anime.backdrop,
            Modifier.fillMaxWidth().height(280.dp).fadeToBackground(bg),
            stringResource(R.string.watch_backdrop_cd, anime.title),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0f to Color.Transparent, 1f to bg.copy(alpha = 0.9f)),
            ),
        )
        IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.watch_back))
        }
        Row(
            Modifier.padding(top = 190.dp, start = 20.dp, end = 20.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            NetImage(
                anime.poster,
                Modifier
                    .width(116.dp)
                    .aspectRatio(2f / 3f)
                    .shadow(24.dp, MaterialTheme.shapes.medium)
                    .clip(MaterialTheme.shapes.medium),
                anime.title,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                Text(
                    anime.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val altTitle = anime.alternativeTitles.split(',', ';').map { it.trim() }
                    .firstOrNull { it.isNotBlank() && it != anime.title }.orEmpty()
                if (altTitle.isNotBlank()) {
                    Text(
                        altTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Text(
                    listOf(
                        anime.displayYear,
                        anime.type.takeIf { it.isNotBlank() }?.let { typeLabel(res, it) }.orEmpty(),
                        statusLabel(res, anime.status),
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** Score, next-episode countdown and AniList tags; read-only (nothing to pin or play yet). */
@Composable
private fun UpcomingMetaChips(meta: AnimeMeta, modifier: Modifier) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    val chips = listOfNotNull(
        scoreLabel(meta.score),
        meta.nextAiringAt?.takeIf { it > now }?.let { at -> meta.nextEpisode?.let { airingLabel(LocalContext.current.resources, it, at, now) } },
    ) + meta.tags
    if (chips.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        chips.forEach { text ->
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun UpcomingSynopsis(text: String) {
    if (text.isBlank()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (text.length > 140) {
            androidx.compose.material3.TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    stringResource(if (expanded) R.string.watch_show_less else R.string.watch_read_more),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun UpcomingInfoGrid(anime: Anime, meta: AnimeMeta?) {
    val res = LocalContext.current.resources
    val totalEpisodes = meta?.totalEpisodes?.takeIf { it > 0 }
    val duration = meta?.durationMinutes?.takeIf { it > 0 }
    val rows = listOfNotNull(
        anime.studio.takeIf { it.isNotBlank() }?.let { res.getString(R.string.watch_info_studio) to it },
        anime.airedStart.takeIf { it.isNotBlank() }?.let { res.getString(R.string.watch_info_aired) to it },
        anime.displayYear.takeIf { it.isNotBlank() }?.let { res.getString(R.string.watch_info_year) to it },
        anime.type.takeIf { it.isNotBlank() }?.let { res.getString(R.string.watch_info_type) to typeLabel(res, it) },
        totalEpisodes?.let { res.getString(R.string.watch_info_total_episodes) to it.toString() },
        duration?.let { res.getString(R.string.watch_info_duration) to res.getString(R.string.stats_minutes, it) },
    )
    if (rows.isEmpty()) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { (k, v) ->
                Row {
                    Text(k, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
                    Text(v, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun UpcomingTrailerCard(
    thumbnail: String,
    fallbackThumbnail: String,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.watch_trailer)
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        NetImage(thumbnail.ifBlank { fallbackThumbnail }, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(56.dp).background(Color.Black.copy(alpha = 0.65f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(34.dp), tint = Color.White)
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .background(Color.Black.copy(alpha = 0.55f), MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** Characters and their Japanese voice actors from AniList, main cast first; swipe for more. */
@Composable
private fun UpcomingCastRow(cast: List<CastEntry>) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(cast, key = { it.role.name + it.character + it.voiceActor.orEmpty() }) { c ->
            val role = stringResource(if (c.role == CastRole.MAIN) R.string.watch_cast_main else R.string.watch_cast_supporting)
            Column(
                Modifier.width(88.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NetImage(c.imageUrl.orEmpty(), Modifier.size(72.dp).clip(CircleShape))
                Spacer(Modifier.height(6.dp))
                Text(c.character, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Text(
                    c.voiceActor ?: role,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
