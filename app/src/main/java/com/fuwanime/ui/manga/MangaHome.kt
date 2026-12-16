package com.fuwanime.ui.manga

import com.fuwanime.ui.motion.OpenManga
import android.text.format.DateUtils
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.fuwanime.ui.components.LocalBlurEnabled
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fuwanime.R
import com.fuwanime.data.Anime
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.local.LibraryUpdateEntity
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.MangaLibrary
import com.fuwanime.data.manga.MangaOrder
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.ui.components.ErrorState
import com.fuwanime.ui.components.ImageScrim
import com.fuwanime.ui.components.MicroPill
import com.fuwanime.ui.components.NetImage
import com.fuwanime.ui.components.PosterCard
import com.fuwanime.ui.components.PosterRow
import com.fuwanime.ui.components.SectionHeader
import com.fuwanime.ui.components.SkeletonBox
import com.fuwanime.ui.home.MangaContinueCard
import com.fuwanime.ui.motion.pressScale
import com.fuwanime.ui.motion.sharedKey
import com.fuwanime.ui.motion.sharedPosterKey
import com.fuwanime.util.UiText
import com.fuwanime.util.friendlyText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MangaShelf(val items: List<Manga> = emptyList(), val loading: Boolean = true, val error: UiText? = null)

data class MangaHomeState(
    val indonesia: MangaShelf = MangaShelf(),
    val komiku: MangaShelf = MangaShelf(),
    val popular: MangaShelf = MangaShelf(),
    val latest: MangaShelf = MangaShelf(),
    val continueReading: List<MangaHistoryEntity> = emptyList(),
    /** Newest detected chapter per followed title (see [latestUpdatePerTitle]). */
    val updates: List<LibraryUpdateEntity> = emptyList(),
    val refreshing: Boolean = false,
    /** Comix failed; the Indonesian shelves stay visible and the Comix ones are hidden. */
    val catalogDown: Boolean = false,
)

class MangaHomeViewModel(private val repo: MangaRepository, library: MangaLibrary, updates: LibraryRepository) : ViewModel() {
    private val indonesia = MutableStateFlow(MangaShelf())
    private val komiku = MutableStateFlow(MangaShelf())
    private val popular = MutableStateFlow(MangaShelf())
    private val latest = MutableStateFlow(MangaShelf())
    private val catalogDown = MutableStateFlow(false)
    private val refreshing = MutableStateFlow(false)
    private var started = false

    val state: StateFlow<MangaHomeState> = combine(
        combine(indonesia, komiku, ::Pair),
        popular,
        latest,
        combine(library.continueReading, catalogDown, updates.updates) { c, d, u -> Triple(c, d, u) },
        refreshing,
    ) { ik, p, l, cd, r ->
        MangaHomeState(
            ik.first, ik.second, p, l, cd.first.take(MAX_CONTINUE), latestUpdatePerTitle(cd.third, MAX_UPDATES), r,
            catalogDown = cd.second,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MangaHomeState())

    /** Loads once, when manga mode is first shown. */
    fun start() {
        if (!started) refresh()
    }

    fun refresh() {
        if (started) repo.clearHttpCache() // user refresh or retry: the first load may use the cache
        started = true
        refreshing.value = true
        viewModelScope.launch {
            coroutineScope {
                launch { loadWith(indonesia) { (1..3).flatMap { repo.popularIndonesia(it).items }.distinctBy { it.id } } }
                launch { loadWith(komiku) { (1..3).flatMap { repo.popularKomiku(it).items }.distinctBy { it.id } } }
                launch { loadWith(popular) { (1..3).flatMap { runCatching { repo.browse(MangaOrder.POPULAR, offset = (it - 1) * 30).items }.getOrDefault(emptyList()) }.distinctBy { it.id } } }
                launch { loadWith(latest) { (1..3).flatMap { runCatching { repo.browse(MangaOrder.LATEST, offset = (it - 1) * 30).items }.getOrDefault(emptyList()) }.distinctBy { it.id } } }
            }
            // Show notice only when English shelves failed but Indonesian shelves are available.
            val englishFailed = popular.value.error != null || latest.value.error != null || (popular.value.items.isEmpty() && latest.value.items.isEmpty() && !popular.value.loading && !latest.value.loading)
            val indonesiaAvailable = indonesia.value.items.isNotEmpty() || komiku.value.items.isNotEmpty() || indonesia.value.error == null || komiku.value.error == null
            catalogDown.value = englishFailed && indonesiaAvailable
            refreshing.value = false
        }
    }

    private suspend fun load(shelf: MutableStateFlow<MangaShelf>, order: MangaOrder) = loadWith(shelf) { repo.browse(order).items }

    private suspend fun loadWith(shelf: MutableStateFlow<MangaShelf>, fetch: suspend () -> List<Manga>) {
        shelf.update { it.copy(loading = true, error = null) }
        try {
            shelf.value = MangaShelf(fetch(), loading = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Keep what is already on screen when only a refresh failed.
            shelf.update { it.copy(loading = false, error = e.friendlyText()) }
        }
    }
}

/** Manga Home: the items of the shelf list, in [mangaHomeShelves] order. */
fun LazyListScope.mangaHomeItems(
    state: MangaHomeState,
    onRetry: () -> Unit,
    onMangaClick: OpenManga,
    onRead: (mangaId: String, chapterId: String) -> Unit,
    onUpdatesAll: () -> Unit,
    onGenre: (String) -> Unit,
) {
    val heroItems = (state.popular.items.ifEmpty { state.indonesia.items }).take(5)
    if (heroItems.isNotEmpty() || (state.popular.loading && state.indonesia.loading)) {
        item(key = "mHero") {
            if (heroItems.isEmpty()) {
                SkeletonBox(
                    Modifier.padding(top = 8.dp).padding(horizontal = 16.dp).fillMaxWidth().height(216.dp),
                    shape = MaterialTheme.shapes.large,
                )
            } else {
                MangaHeroPager(heroItems, onMangaClick)
            }
        }
    }
    if (state.catalogDown) {
        item(key = "mCatalogDown") {
            MangaSourceNotice(onRetry, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
    for (key in mangaHomeShelves(state)) when (key) {
        MangaShelfKey.CONTINUE -> item(key = "mContinue") {
            MangaSection(R.string.manga_home_continue) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.continueReading, key = { it.chapterId }) { h ->
                        MangaContinueCard(h, onClick = { onRead(h.mangaId, h.chapterId) })
                    }
                }
            }
        }
        MangaShelfKey.UPDATES -> item(key = "mUpdates") {
            val now = remember { System.currentTimeMillis() }
            val byId = state.updates.associateBy { it.contentId }
            val captions = state.updates.associate {
                it.contentId to stringResource(
                    R.string.manga_update_caption, it.label,
                    DateUtils.getRelativeTimeSpanString(it.foundAt, now, DateUtils.MINUTE_IN_MILLIS).toString(),
                )
            }
            MangaSection(R.string.manga_home_updates, onSeeAll = onUpdatesAll) {
                PosterRow(
                    state.updates.map { Anime(id = it.contentId, title = it.title, poster = it.poster) },
                    loading = false,
                    onClick = { a -> byId[a.id]?.let { onRead(it.contentId, chapterIdOf(it)) } },
                    caption = { captions[it.id] },
                    isNew = { byId[it.id]?.seen == false },
                )
            }
        }
        MangaShelfKey.POPULAR -> {
            if (state.popular.items.size >= 4) {
                item(key = "mPopular") {
                    val status = mangaStatusLabel()
                    MangaSection(R.string.manga_home_popular) {
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            state.popular.items.take(4).chunked(2).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    row.forEach { m ->
                                        PosterCard(
                                            anime = m.toPoster(),
                                            onClick = { onMangaClick(m.id, "manga-mPopular") },
                                            modifier = Modifier.weight(1f),
                                            caption = status(m.status),
                                            sharedOrigin = "manga-mPopular",
                                        )
                                    }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            } else {
                shelf(R.string.manga_home_popular, "mPopular", state.popular, onRetry, onMangaClick)
            }
        }
        MangaShelfKey.LATEST -> shelf(R.string.manga_home_latest, "mLatest", state.latest, onRetry, onMangaClick)
        MangaShelfKey.GENRES -> item(key = "mGenres") { GenreTiles(onGenre) }
        MangaShelfKey.INDONESIA -> shelf(R.string.manga_home_popular_id, "mIndonesia", state.indonesia, onRetry, onMangaClick)
        MangaShelfKey.KOMIKU -> shelf(R.string.manga_home_komiku, "mKomiku", state.komiku, onRetry, onMangaClick)
    }
}

private const val MAX_CONTINUE = 8
private const val MAX_UPDATES = 12

private fun LazyListScope.shelf(title: Int, key: String, shelf: MangaShelf, onRetry: () -> Unit, onMangaClick: OpenManga) {
    if (shelf.error != null && shelf.items.isEmpty()) {
        item(key = key) { MangaSection(title) { ErrorState(shelf.error, onRetry) } }
    } else {
        item(key = key) {
            val status = mangaStatusLabel()
            val byId = shelf.items.associateBy { it.id }
            MangaSection(title) {
                PosterRow(shelf.items.map { it.toPoster() }, shelf.loading, { onMangaClick(it.id, "manga-$key") }, caption = { a -> byId[a.id]?.let { status(it.status) } }, origin = "manga-$key")
            }
        }
    }
}

@Composable
private fun MangaHeroPager(items: List<Manga>, onMangaClick: OpenManga) {
    val pager = rememberPagerState { items.size }
    val colors = MaterialTheme.colorScheme
    val heroShape = MaterialTheme.shapes.large
    Column(Modifier.padding(top = 8.dp)) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth().height(216.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            beyondViewportPageCount = 1,
        ) { page ->
            val manga = items[page]
            val press = remember { MutableInteractionSource() }
            Surface(
                color = colors.surfaceContainerLow,
                shape = heroShape,
                modifier = Modifier
                    .fillMaxSize()
                    .pressScale(press)
                    .border(1.dp, colors.outlineVariant.copy(alpha = 0.25f), heroShape),
            ) {
                Box(Modifier.fillMaxSize().clickable(interactionSource = press, indication = null) { onMangaClick(manga.id, "manga-hero") }) {
                    val ctx = LocalContext.current
                    val cover = manga.coverUrl.orEmpty()
                    AsyncImage(
                        model = remember(cover) { ImageRequest.Builder(ctx).data(cover).size(64).memoryCacheKey("$cover#ambient").crossfade(250).build() },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().background(colors.surfaceContainerHigh)
                            .then(if (LocalBlurEnabled.current) Modifier.blur(36.dp, BlurredEdgeTreatment.Rectangle) else Modifier),
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.horizontalGradient(
                                0f to ImageScrim.copy(alpha = 0.88f),
                                0.62f to ImageScrim.copy(alpha = 0.72f),
                                1f to ImageScrim.copy(alpha = 0.45f),
                            ),
                        ),
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.65f to ImageScrim.copy(alpha = 0.35f),
                                1f to ImageScrim.copy(alpha = 0.78f),
                            ),
                        ),
                    )
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                            MicroPill(
                                text = stringResource(R.string.browse_hero_rank, page + 1),
                                container = colors.primary,
                                content = colors.onPrimary,
                            )
                            Text(
                                manga.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                            )
                            val kind = listOfNotNull(manga.type, manga.year?.toString()).joinToString(" · ")
                            val sub = listOf(kind, manga.tags.take(2).joinToString(" · "))
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.80f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Box(
                            Modifier
                                .width(96.dp)
                                .aspectRatio(0.7f)
                                .shadow(12.dp, MaterialTheme.shapes.medium)
                                .clip(MaterialTheme.shapes.medium)
                                .background(ImageScrim.copy(alpha = 0.45f))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), MaterialTheme.shapes.medium),
                        ) {
                            NetImage(
                                url = cover,
                                modifier = Modifier.fillMaxSize().sharedKey(sharedPosterKey(manga.id, "manga-hero")),
                                contentDescription = manga.title,
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }
            }
        }
        Row(
            Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(items.size) { i ->
                val selected = pager.currentPage == i
                val w by animateDpAsState(
                    if (selected) 20.dp else 6.dp,
                    spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
                    label = "mDot",
                )
                Box(
                    Modifier
                        .height(6.dp)
                        .width(w)
                        .clip(CircleShape)
                        .background(if (selected) colors.primary else colors.outlineVariant),
                )
            }
        }
    }
}

@Composable
private fun MangaSection(title: Int, onSeeAll: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 24.dp)) {
        SectionHeader(stringResource(title), onSeeAll = onSeeAll)
        Spacer(Modifier.height(12.dp))
        content()
    }
}
