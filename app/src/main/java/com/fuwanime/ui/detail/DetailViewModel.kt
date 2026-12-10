package com.fuwanime.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.DownloadItem
import com.fuwanime.data.DownloadRepository
import com.fuwanime.data.DownloadState
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.data.Episode
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.CollectionListRepository
import com.fuwanime.data.local.CollectionListEntity
import com.fuwanime.data.SeasonEntry
import com.fuwanime.data.meta.AnimeLinkRepository
import com.fuwanime.data.meta.AnimeMeta
import com.fuwanime.data.notify.PinPlan
import com.fuwanime.data.notify.PinnedAiring
import com.fuwanime.data.notify.PinnedAiringScheduler
import com.fuwanime.data.notify.planPin
import com.fuwanime.data.manga.MangaRepository
import com.fuwanime.data.rankSimilar
import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.data.local.CollectionStatus
import com.fuwanime.data.local.ContentPreferenceEntity
import com.fuwanime.data.local.TitleNotifyMode
import com.fuwanime.data.remote.AnimeApiService.Companion.EPISODE_PAGE_SIZE
import com.fuwanime.data.remote.isKuramanimeId
import com.fuwanime.data.remote.isOtakudesuId
import com.fuwanime.data.remote.isRajadonghuaId
import android.content.res.Resources
import com.fuwanime.R
import com.fuwanime.util.UiText
import com.fuwanime.util.friendlyText
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.ceil

/** Franchise entries worth linking from a detail page. */
fun relatedSeasons(currentId: String, seasons: List<SeasonEntry>): List<SeasonEntry> =
    seasons.filter { it.anime.id.isNotBlank() && it.anime.id != currentId }.distinctBy { it.anime.id }

/** A page of episodes as shown in the range picker, e.g. "1–30". */
data class EpisodeRange(val page: Int, val label: UiText)

data class DetailUiState(
    val anime: Anime? = null,
    val loadingInfo: Boolean = true,
    val infoError: UiText? = null,
    val latestEpisode: Double? = null,
    val ranges: List<EpisodeRange> = emptyList(),
    val selectedPage: Int? = null,
    val episodes: List<Episode> = emptyList(),
    val loadingEpisodes: Boolean = true,
    val episodesError: UiText? = null,
    val newestFirst: Boolean = false,
    val episodeQuery: String = "",
    /** Earliest episode of the series; the primary button plays it when there is no history. */
    val firstEpisode: Episode? = null,
    /** Titles with closely matching genres, shown as "Anime Serupa". */
    val similar: List<Anime> = emptyList(),
    /** The whole franchise in airing order (this anime included), shown as "Season & Terkait". */
    val seasons: List<SeasonEntry> = emptyList(),
    /** AniList score, tags and next airing episode; null until (or unless) the anime is linked. */
    val meta: AnimeMeta? = null,
    /** "Baca versi manga": where the lookup of the source manga stands. */
    val mangaLookup: MangaLookup = MangaLookup.Idle,
)

sealed interface MangaLookup {
    data object Idle : MangaLookup
    data object Searching : MangaLookup
    data class Found(val mangaId: String) : MangaLookup
}

class DetailViewModel(
    private val repo: AnimeRepository,
    private val library: LibraryRepository,
    private val downloads: DownloadRepository,
    private val settings: SettingsStore,
    private val links: AnimeLinkRepository,
    private val manga: MangaRepository,
    private val collections: CollectionListRepository,
    saved: SavedStateHandle,
) : ViewModel() {

    val animeId: String = checkNotNull(saved["animeId"])

    val preferredQuality: StateFlow<Int> =
        settings.settings.map { it.preferredQuality }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 720)

    fun setPreferredQuality(height: Int) {
        viewModelScope.launch { settings.setPreferredQuality(height) }
    }

    private val _state = MutableStateFlow(DetailUiState(anime = repo.cachedAnime(animeId)))
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    val isFavorite: StateFlow<Boolean> =
        library.isFavorite(animeId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val collectionStatus: StateFlow<CollectionStatus?> =
        library.collectionStatus(animeId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val preference: StateFlow<ContentPreferenceEntity?> =
        library.titlePreference("ANIME", animeId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val progress: StateFlow<Map<String, WatchHistoryEntity>> =
        library.progressFor(animeId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private var episodeJob: Job? = null
    private var searchJob: Job? = null

    init {
        loadInfo()
        loadEpisodes()
    }

    /** Enrichment runs on its own; the detail is already on screen and never waits for AniList. */
    private fun loadMeta(anime: Anime) {
        viewModelScope.launch {
            val meta = links.link(anime)
            _state.update { it.copy(meta = meta) }
        }
    }

    /** Finds the manga this anime adapts in the app's manga sources; one lookup at a time, on the user's tap. */
    fun openManga() {
        val s = _state.value
        val names = s.meta?.sourceTitles.orEmpty()
        if (names.isEmpty() || s.mangaLookup == MangaLookup.Searching) return
        _state.update { it.copy(mangaLookup = MangaLookup.Searching) }
        viewModelScope.launch {
            val found = manga.findAnywhere(names)
            // A miss may be offline or a timeout, not a real absence, so the button stays usable for a retry.
            _state.update { it.copy(mangaLookup = found?.let { m -> MangaLookup.Found(m.id) } ?: MangaLookup.Idle) }
            if (found == null) say(R.string.watch_manga_not_found)
        }
    }

    /** The screen navigated to the found manga; a later tap looks again (the result is cached by the sources). */
    fun mangaOpened() = _state.update { it.copy(mangaLookup = MangaLookup.Idle) }

    /** True while this anime is the pinned airing countdown. */
    val pinned: StateFlow<Boolean> =
        settings.pinnedAiring.map { it?.animeId == animeId }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Explicit pin/unpin of the next episode's countdown; pinning replaces any earlier pin. */
    fun togglePin(context: android.content.Context) {
        val app = context.applicationContext
        viewModelScope.launch {
            if (pinned.value) return@launch PinnedAiringScheduler.unpin(app, settings)
            val s = _state.value
            val at = s.meta?.nextAiringAt
            val episode = s.meta?.nextEpisode
            val title = s.anime?.title
            if (episode == null || title == null || planPin(at, System.currentTimeMillis()).let { it == PinPlan.Unknown || it == PinPlan.Past }) {
                say(R.string.pin_airing_unavailable)
                return@launch
            }
            PinnedAiringScheduler.pin(app, settings, PinnedAiring(animeId, title, episode, at!!))
        }
    }

    /** "Bukan anime ini?": hide AniList info (and AniSkip) for this anime from now on. */
    fun unlinkMeta() {
        _state.update { it.copy(meta = null) }
        viewModelScope.launch { links.unlink(animeId) }
    }

    fun loadInfo() {
        _state.update { it.copy(loadingInfo = true, infoError = null) }
        viewModelScope.launch {
            repo.detailWithSeasons(animeId)
                .onSuccess { d ->
                    _state.update {
                        it.copy(anime = d.anime, loadingInfo = false, seasons = watchOrder(d.anime, d.seasons))
                    }
                    // Before loadSimilar (a suspend network call), so a quick "Tonton" finds the link.
                    loadMeta(d.anime)
                    loadSimilar(d.anime)
                }
                .onFailure { e ->
                    _state.update { it.copy(loadingInfo = false, infoError = e.friendlyText()) }
                    // The detail endpoint can be unreachable (upstream/Cloudflare) — the cached
                    // list data still carries genres, so "Anime Serupa" keeps working.
                    repo.cachedAnime(animeId)?.let { loadSimilar(it) }
                }
        }
    }

    /** Titles whose genres resemble this anime's, from a genre-filtered pool, without its own franchise. */
    private suspend fun loadSimilar(anime: Anime) {
        if (anime.genres.isEmpty()) return
        val candidates = repo.similarCandidates(anime).getOrNull().orEmpty()
        _state.update { s ->
            if (s.anime?.id != anime.id) return@update s
            s.copy(similar = rankSimilar(anime, candidates, exclude = s.seasons.map { it.anime.id }.toSet()))
        }
    }

    fun loadEpisodes() {
        episodeJob?.cancel()
        _state.update { it.copy(loadingEpisodes = true, episodesError = null) }
        episodeJob = viewModelScope.launch {
            val newest = repo.episodePage(animeId, 0).getOrElse { e ->
                _state.update { it.copy(loadingEpisodes = false, episodesError = e.friendlyText()) }
                return@launch
            }
            val latest = newest.maxOfOrNull { it.sortKey }?.takeIf { it != Double.MAX_VALUE }
            val pageCount = when {
                // Kuramanime/Raja Donghua return the whole list on page 0, regardless of episode number.
                isKuramanimeId(animeId) || isRajadonghuaId(animeId) || isOtakudesuId(animeId) -> 1
                newest.size < EPISODE_PAGE_SIZE || latest == null -> 1
                else -> ceil(latest / EPISODE_PAGE_SIZE).toInt().coerceAtLeast(1)
            }
            val ranges = buildRanges(pageCount, latest)

            // Open on the page with the user's last-watched episode, otherwise on episode 1.
            val history = library.continueWatching(500).first().firstOrNull { it.animeId == animeId }
            val resumePage = history?.let { h ->
                val n = h.episodeNumber.toDoubleOrNull()
                if (latest != null && n != null) ((latest - n) / EPISODE_PAGE_SIZE).toInt().coerceIn(0, pageCount - 1) else null
            }
            val startPage = resumePage ?: (pageCount - 1)

            _state.update { it.copy(latestEpisode = latest, ranges = ranges) }
            selectPage(startPage)
        }
    }

    private fun buildRanges(pageCount: Int, latest: Double?): List<EpisodeRange> {
        if (pageCount <= 1 || latest == null) return listOf(EpisodeRange(0, UiText(R.string.watch_range_all)))
        val top = latest.toInt()
        // Ascending: oldest page (highest index) first.
        return (pageCount - 1 downTo 0).map { page ->
            val high = top - page * EPISODE_PAGE_SIZE
            val low = (high - EPISODE_PAGE_SIZE + 1).coerceAtLeast(1)
            EpisodeRange(page, UiText.raw("$low–$high"))
        }
    }

    fun selectPage(page: Int) {
        _state.update { it.copy(selectedPage = page, loadingEpisodes = true, episodesError = null, episodeQuery = "") }
        viewModelScope.launch {
            repo.episodePage(animeId, page)
                .onSuccess { eps ->
                    if (eps.isEmpty() && page > 0) {
                        // Our page-count estimate overshot (gaps in numbering); drop the empty range.
                        _state.update { s -> s.copy(ranges = s.ranges.filterNot { it.page == page }) }
                        selectPage(page - 1)
                        return@onSuccess
                    }
                    if (_state.value.selectedPage == page) {
                        _state.update { it.copy(episodes = eps, loadingEpisodes = false) }
                        updatePrimary(eps, page)
                    }
                }
                .onFailure { e -> _state.update { it.copy(loadingEpisodes = false, episodesError = e.friendlyText()) } }
        }
    }

    private suspend fun updatePrimary(loaded: List<Episode>, page: Int) {
        if (_state.value.firstEpisode != null) return
        val lastPage = _state.value.ranges.maxOfOrNull { it.page } ?: 0
        val pageEpisodes = if (page == lastPage) loaded else repo.episodePage(animeId, lastPage).getOrNull().orEmpty()
        _state.update { it.copy(firstEpisode = pageEpisodes.minByOrNull { e -> e.sortKey }) }
    }

    fun toggleOrder() = _state.update { it.copy(newestFirst = !it.newestFirst) }

    fun searchEpisode(query: String) {
        val digits = query.filter { it.isDigit() || it == '.' }
        _state.update { it.copy(episodeQuery = digits) }
        searchJob?.cancel()
        if (digits.isBlank()) {
            _state.value.selectedPage?.let { selectPage(it) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(350)
            _state.update { it.copy(loadingEpisodes = true, episodesError = null) }
            repo.searchEpisodes(animeId, digits)
                .onSuccess { eps ->
                    // Exact match first, then the rest of the substring matches.
                    val sorted = eps.sortedWith(compareBy<Episode> { it.number != digits }.thenBy { it.sortKey })
                    _state.update { it.copy(episodes = sorted, loadingEpisodes = false) }
                }
                .onFailure { e -> _state.update { it.copy(loadingEpisodes = false, episodesError = e.friendlyText()) } }
        }
    }

    /** episodeId -> download, for the per-episode download button. */
    val downloadMap: StateFlow<Map<String, DownloadItem>> =
        downloads.forAnime(animeId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Resolved by the screen against the app locale; a lambda so counts can use plurals. */
    private val _messages = MutableStateFlow<((Resources) -> String)?>(null)
    val messages: StateFlow<((Resources) -> String)?> = _messages.asStateFlow()
    private fun say(text: UiText) { _messages.value = text::resolve }
    private fun say(@androidx.annotation.StringRes id: Int, vararg args: Any) = say(UiText(id, args.toList()))
    fun messageShown() { _messages.value = null }

    fun download(episode: Episode) {
        val anime = _state.value.anime ?: return
        viewModelScope.launch {
            val prefs = settings.settings.first()
            say(R.string.watch_msg_preparing_episode, episode.number)
            downloads.download(anime, episode, prefs.downloadQuality, prefs.downloadWifiOnly)
                .onSuccess { say(R.string.watch_msg_queued_episode, episode.number) }
                .onFailure { say(UiText(R.string.common_download_failed, listOf(it.friendlyText()))) }
        }
    }

    /**
     * Bulk-download episodes [from]..[to] (inclusive; null = no bound), oldest first, skipping ones already stored or
     * queued. At most [MAX_BULK_DOWNLOAD] per tap, starting at the low end, so "90 to 120" queues 90 first.
     */
    fun downloadEpisodes(from: Double?, to: Double?) {
        val anime = _state.value.anime ?: return
        viewModelScope.launch {
            val newest = repo.episodePage(animeId, 0).getOrNull()?.maxByOrNull { it.sortKey }
            if (newest == null || newest.sortKey == Double.MAX_VALUE) {
                say(R.string.watch_msg_no_episodes_download)
                return@launch
            }
            val pageCount = ceil(newest.sortKey / EPISODE_PAGE_SIZE).toInt().coerceAtLeast(1)
            val inFlight = downloads.forAnime(animeId).first()
            val all = if (isKuramanimeId(animeId) || isRajadonghuaId(animeId) || isOtakudesuId(animeId)) {
                repo.episodePage(animeId, 0).getOrNull().orEmpty()
            } else {
                (pageCount - 1 downTo 0).flatMap { page ->
                    repo.episodePage(animeId, page).getOrNull().orEmpty()
                }
            }
            val pending = all.filter { ep -> inFlight[ep.id]?.let { it.state == DownloadState.DONE || it.inProgress } != true }
            val inRange = episodesInRange(pending, from, to)
            val targets = inRange.take(MAX_BULK_DOWNLOAD)
            if (targets.isEmpty()) {
                say(if (all.any { episodesInRange(listOf(it), from, to).isNotEmpty() }) R.string.watch_msg_all_saved else R.string.watch_msg_none_in_range)
                return@launch
            }
            if (inRange.size > targets.size) say(R.string.watch_msg_more_in_range, MAX_BULK_DOWNLOAD)
            val prefs = settings.settings.first()
            _messages.value = { it.getQuantityString(R.plurals.watch_msg_preparing_count, targets.size, targets.size) }
            var queued = 0
            for (ep in targets) {
                downloads.download(anime, ep, prefs.downloadQuality, prefs.downloadWifiOnly)
                    .onSuccess { queued++ }
            }
            _messages.value = { it.getQuantityString(R.plurals.watch_msg_queued_count, queued, queued) }
        }
    }

    private companion object {
        /** Guard so "unduh semua" on long-running shows never explodes into 1000 stream requests. */
        const val MAX_BULK_DOWNLOAD = 30
    }

    fun deleteDownload(episode: Episode) {
        viewModelScope.launch {
            downloads.delete(episode.id)
            say(R.string.watch_msg_download_removed, episode.number)
        }
    }

    fun toggleFavorite() {
        val anime = _state.value.anime ?: return
        viewModelScope.launch { library.setFavorite(anime, !isFavorite.value) }
    }

    fun setCollectionStatus(status: CollectionStatus?) {
        val anime = _state.value.anime ?: return
        viewModelScope.launch { library.setCollectionStatus(anime, status) }
    }

    fun setHiddenFromContinue(hidden: Boolean) = viewModelScope.launch {
        library.hideAnimeFromContinue(animeId, hidden)
    }

    fun setNotificationMode(mode: TitleNotifyMode) = viewModelScope.launch {
        library.updateTitlePreference("ANIME", animeId) { it.copy(notifyMode = mode.name) }
    }

    fun setAutoDownload(enabled: Boolean) = viewModelScope.launch {
        // The download worker follows the collection; enabling this for an unsaved title
        // would otherwise look active but never download anything.
        val anime = _state.value.anime
        if (enabled && anime != null && !library.isFavorite(animeId).first()) {
            library.setCollectionStatus(anime, CollectionStatus.PLANNED)
        }
        library.updateTitlePreference("ANIME", animeId) { it.copy(autoDownload = enabled) }
    }

    /** Custom lists this anime belongs to, plus the picker's list catalogue. */
    val lists: StateFlow<List<CollectionListEntity>> =
        collections.lists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val listMemberships: StateFlow<Set<Long>> =
        collections.memberships("ANIME", animeId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun toggleList(listId: Long, add: Boolean) {
        val anime = _state.value.anime ?: return
        viewModelScope.launch {
            if (add) collections.addItem(listId, "ANIME", animeId, anime.title, anime.poster)
            else collections.removeItem(listId, "ANIME", animeId)
        }
    }

    fun createListAndAdd(name: String, emoji: String?) {
        val anime = _state.value.anime ?: return
        viewModelScope.launch {
            val id = collections.createList(name, emoji)
            if (id > 0) collections.addItem(id, "ANIME", animeId, anime.title, anime.poster)
        }
    }

    fun setPersonal(rating: Int, note: String) = viewModelScope.launch {
        library.setPersonal("ANIME", animeId, rating, note)
        say(R.string.ux_personal_saved)
    }

    fun markEpisode(episode: Episode, watched: Boolean) {
        val anime = _state.value.anime ?: return
        viewModelScope.launch {
            library.markEpisode(anime, episode, watched)
            say(R.string.ux_progress_updated)
        }
    }

    fun restartEpisode(episode: Episode) = viewModelScope.launch {
        library.restartEpisode(episode.id)
        say(R.string.ux_progress_updated)
    }

    fun markBefore(episode: Episode) {
        val anime = _state.value.anime ?: return
        val targets = _state.value.episodes.filter { it.sortKey < episode.sortKey }
        viewModelScope.launch {
            library.markEpisodes(anime, targets, true)
            say(R.string.ux_progress_updated)
        }
    }

    /** Displayed list respects the order toggle; search results keep relevance order. */
    fun displayed(state: DetailUiState): List<Episode> = when {
        state.episodeQuery.isNotBlank() -> state.episodes
        state.newestFirst -> state.episodes.sortedByDescending { it.sortKey }
        else -> state.episodes.sortedBy { it.sortKey }
    }
}

/** Episodes whose number is within [from]..[to] (null = unbounded), oldest first; unnumbered ones are left out. */
fun episodesInRange(episodes: List<Episode>, from: Double?, to: Double?): List<Episode> =
    episodes.filter { it.sortKey != Double.MAX_VALUE && (from == null || it.sortKey >= from) && (to == null || it.sortKey <= to) }
        .sortedBy { it.sortKey }
