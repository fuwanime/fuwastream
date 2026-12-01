package com.fuwanime.ui.explore

import com.fuwanime.R
import com.fuwanime.data.manga.titleKey
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.dedupeByTitle
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fuwanime.data.Anime
import com.fuwanime.data.AnimeRepository
import com.fuwanime.data.LibraryRepository
import com.fuwanime.data.SortOrder
import com.fuwanime.data.isMatureAnimeGenre
import com.fuwanime.data.hasMatureGenre
import com.fuwanime.data.remote.isKuramanimeId
import com.fuwanime.data.remote.isRajadonghuaId
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.data.manga.MangaRepository
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import com.fuwanime.data.remote.AnimeApiService
import com.fuwanime.util.UiText
import com.fuwanime.util.friendlyText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StatusFilter(@StringRes val label: Int) {
    ALL(R.string.browse_all), ONGOING(R.string.common_status_airing), FINISHED(R.string.common_status_finished),
}

/** [apiType] is the API's `type` value; null means no type filter. Donghua is source-scoped. */
enum class TypeFilter(@StringRes val label: Int, val apiType: String?) {
    ALL(R.string.browse_all, null),
    SERIES(R.string.browse_type_series, "SERIES"),
    MOVIE(R.string.browse_type_movie, "MOVIE"),
    LIVE_ACTION(R.string.browse_type_live_action, "LIVE ACTION"),
    ONA(R.string.browse_type_ona, "ONA"),
    OVA(R.string.browse_type_ova, "OVA"),
    SPECIAL(R.string.browse_type_special, "SPECIAL"),
    DONGHUA(R.string.browse_type_donghua, "DONGHUA"),
    MANGA(R.string.browse_type_manga2, "MANGA"),
    MANHWA(R.string.browse_type_manhwa, "MANHWA"),
    MANHUA(R.string.browse_type_manhua, "MANHUA"),
    LIGHT_NOVEL(R.string.browse_type_light_novel, "LIGHT_NOVEL");

    /** Reading-mode type chips. */
    companion object {
        val readingEntries = listOf(MANGA, MANHWA, MANHUA, LIGHT_NOVEL)
    }

    /** Content-type match for manga results (Manhwa/Manhua from the source's own type). */
    fun matchesManga(manga: Manga): Boolean = when (this) {
        ALL -> true
        MANGA -> manga.type?.equals("Manga", true) == true
        MANHWA -> manga.type?.equals("Manhwa", true) == true
        MANHUA -> manga.type?.equals("Manhua", true) == true
        LIGHT_NOVEL -> false
        else -> true
    }

    /**
     * Donghua is served by its own source and only shown under [DONGHUA]; ALL and SERIES keep the
     * normal anime catalogs so the two never mix by accident.
     */
    fun matches(anime: Anime): Boolean = when {
        anime.type.equals("DONGHUA", true) || isRajadonghuaId(anime.id) -> this == DONGHUA
        this == DONGHUA -> false
        apiType == null -> true
        else -> anime.type.trim().replace('-', ' ').equals(apiType, ignoreCase = true)
    }

    /** Raw type-string match for places without an [Anime] (e.g. formatting a stored type). */
    fun matches(type: String): Boolean =
        apiType == null || type.trim().replace('-', ' ').equals(apiType, ignoreCase = true)
}

/** Which catalogs a search touches; manga never mixes into an anime-only run (and vice versa). */
enum class SearchKind(@StringRes val label: Int) {
    ANIME(R.string.browse_kind_anime),
    MANGA(R.string.browse_kind_manga),
    ALL(R.string.browse_kind_all);

    val includesAnime: Boolean get() = this != MANGA
    val includesManga: Boolean get() = this != ANIME
}

/** Age facet; the initial value follows the hide-18+ setting. */
enum class MaturityFilter(@StringRes val label: Int) {
    ALL(R.string.browse_maturity_all),
    ALL_AGES(R.string.browse_maturity_all_ages),
    ADULT(R.string.browse_maturity_adult),
}

data class ExploreFilters(
    val query: String = "",
    val kind: SearchKind = SearchKind.ANIME,
    /** Every selected genre must match (AND). */
    val genres: Set<String> = emptySet(),
    val status: StatusFilter = StatusFilter.ALL,
    val type: TypeFilter = TypeFilter.ALL,
    val sort: SortOrder = SortOrder.POPULAR,
    val maturity: MaturityFilter = MaturityFilter.ALL_AGES,
) {
    val activeCount: Int get() = genres.size + listOfNotNull(
        status.takeIf { it != StatusFilter.ALL },
        type.takeIf { it != TypeFilter.ALL },
        maturity.takeIf { it == MaturityFilter.ADULT },
    ).size
}

data class ExploreUiState(
    val filters: ExploreFilters = ExploreFilters(),
    val results: List<Anime> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: UiText? = null,
    /** Manga hits, only for kinds that include manga. */
    val mangaResults: List<Manga> = emptyList(),
    val mangaLoading: Boolean = false,
    val kuramanimeLoading: Boolean = false,
    val animekompiLoading: Boolean = false,
    val donghuaLoading: Boolean = false,
)

class ExploreViewModel(
    private val repo: AnimeRepository,
    private val library: LibraryRepository,
    private val mangaRepository: MangaRepository,
    private val settingsStore: SettingsStore,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val _state = MutableStateFlow(
        ExploreUiState(filters = ExploreFilters(genres = setOfNotNull(savedState.get<String>("genre")?.takeIf { it.isNotBlank() }))),
    )
    val state: StateFlow<ExploreUiState> = _state.asStateFlow()

    val recentSearches: StateFlow<List<String>> =
        library.recentSearches.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val matureContent: StateFlow<Boolean> =
        settingsStore.hideMature.map { !it }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Default-on 18+ filter; the age facet can still reveal explicit titles on demand. */
    val hideMature: StateFlow<Boolean> =
        settingsStore.hideMature.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val raw = mutableListOf<Anime>()
    private val seen = HashSet<String>()
    private var nextPage = 0
    private var loadJob: Job? = null
    private var debounceJob: Job? = null
    private var kuramanimeJob: Job? = null
    private var kuramanimeRaw = emptyList<Anime>()
    private var mangaJob: Job? = null
    private var animekompiJob: Job? = null
    private var animekompiRaw = emptyList<Anime>()
    private var donghuaJob: Job? = null
    private var donghuaRaw = emptyList<Anime>()
    private var donghuaPage = 0
    private var donghuaEnd = false

    init {
        viewModelScope.launch {
            settingsStore.searchKind.first()
                .takeIf { it.isNotBlank() }
                ?.let { name -> runCatching { SearchKind.valueOf(name) }.getOrNull() }
                ?.let { kind -> _state.update { s -> s.copy(filters = s.filters.copy(kind = kind)) } }
            settingsStore.hideMature.first().let { hidden ->
                val facet = if (hidden) MaturityFilter.ALL_AGES else MaturityFilter.ALL
                _state.update { s -> s.copy(filters = s.filters.copy(maturity = facet)) }
            }
            reload()
        }
        viewModelScope.launch {
            settingsStore.hideMature.distinctUntilChanged().drop(1).collect { hidden ->
                // Keep an explicit adult ask; otherwise the facet follows the switch.
                _state.update { s ->
                    val facet = when {
                        s.filters.maturity == MaturityFilter.ADULT -> MaturityFilter.ADULT
                        hidden -> MaturityFilter.ALL_AGES
                        else -> MaturityFilter.ALL
                    }
                    s.copy(filters = s.filters.copy(maturity = facet))
                }
                reload()
            }
        }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(filters = it.filters.copy(query = query)) }
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(450)
            reload()
        }
    }

    fun submitSearch(query: String = _state.value.filters.query) {
        debounceJob?.cancel()
        _state.update { it.copy(filters = it.filters.copy(query = query)) }
        viewModelScope.launch { library.addSearch(query) }
        reload()
    }

    fun removeRecent(query: String) = viewModelScope.launch { library.removeSearch(query) }
    fun clearRecent() = viewModelScope.launch { library.clearSearches() }

    fun toggleGenre(genre: String) = updateFilters { it.copy(genres = if (genre in it.genres) it.genres - genre else it.genres + genre) }
    fun setStatus(status: StatusFilter) = updateFilters { it.copy(status = status) }
    fun setType(type: TypeFilter) = updateFilters { it.copy(type = type) }
    fun setSort(sort: SortOrder) = updateFilters { it.copy(sort = sort) }
    fun setMaturity(maturity: MaturityFilter) = updateFilters { it.copy(maturity = maturity) }

    fun setKind(kind: SearchKind) {
        if (_state.value.filters.kind == kind) return
        _state.update { it.copy(filters = it.filters.copy(kind = kind)) }
        viewModelScope.launch { settingsStore.setSearchKind(kind.name) }
        reload()
    }

    fun clearFilters() = updateFilters {
        it.copy(
            genres = emptySet(),
            status = StatusFilter.ALL,
            type = TypeFilter.ALL,
            maturity = if (hideMature.value) MaturityFilter.ALL_AGES else MaturityFilter.ALL,
        )
    }

    /** Applies the age facet: adult-only, all-ages, or everything except what the switch hides. */
    private fun allowsMature(isMature: Boolean): Boolean {
        val f = _state.value.filters
        return when (f.maturity) {
            MaturityFilter.ADULT -> isMature
            MaturityFilter.ALL_AGES -> !isMature
            MaturityFilter.ALL -> !hideMature.value || !isMature
        }
    }

    /** Facet check for a title from any anime source. Kuramanime cards carry no genres, so they pass. */
    private fun animeAllowed(anime: Anime): Boolean {
        val mature = anime.hasMatureGenre()
        return when (_state.value.filters.maturity) {
            MaturityFilter.ADULT -> mature || (isKuramanimeId(anime.id) && anime.genres.isEmpty())
            MaturityFilter.ALL_AGES -> !mature
            MaturityFilter.ALL -> !hideMature.value || !mature
        }
    }

    /** includeMature for repository fetches: the adult facet needs the titles the setting would drop. */
    private fun includeMature(): Boolean = _state.value.filters.maturity != MaturityFilter.ALL_AGES

    private fun updateFilters(change: (ExploreFilters) -> ExploreFilters) {
        val before = _state.value.filters
        val after = change(before)
        if (after == before) return
        _state.update { it.copy(filters = after) }
        // Sort, query, type, genre and the adult facet affect the server query; status is filtered client-side.
        if (after.sort != before.sort || after.query != before.query || after.type != before.type ||
            after.genres != before.genres || after.maturity != before.maturity
        ) reload()
        else refilter(fillPage = true)
    }

    fun reload() {
        loadJob?.cancel()
        donghuaJob?.cancel()
        mangaJob?.cancel()
        kuramanimeJob?.cancel()
        animekompiJob?.cancel()
        val f = _state.value.filters
        raw.clear()
        seen.clear()
        nextPage = 0
        kuramanimeRaw = emptyList()
        animekompiRaw = emptyList()
        donghuaRaw = emptyList()
        donghuaPage = 0
        donghuaEnd = false
        val showAnime = f.kind.includesAnime
        _state.update {
            it.copy(
                results = emptyList(),
                mangaResults = if (f.kind.includesManga) it.mangaResults else emptyList(),
                loading = showAnime,
                endReached = !showAnime,
                error = null,
            )
        }
        if (!showAnime) {
            mangaJob?.cancel()
            kuramanimeJob?.cancel()
            animekompiJob?.cancel()
            donghuaJob?.cancel()
            _state.update { it.copy(kuramanimeLoading = false, animekompiLoading = false, donghuaLoading = false, mangaLoading = false) }
        } else if (f.type == TypeFilter.DONGHUA) {
            // Donghua owns its pager; the normal anime catalogs stay out of the list.
            kuramanimeJob?.cancel()
            animekompiJob?.cancel()
            _state.update { it.copy(kuramanimeLoading = false, animekompiLoading = false) }
            loadMore()
        } else {
            loadMore()
            searchKuramanime(f.query)
            searchAnimekompi(f.query)
        }
        if (f.kind.includesManga) searchManga(f.query) else _state.update { it.copy(mangaResults = emptyList(), mangaLoading = false) }
    }

    /** Manga hits for kinds that include manga; anime-only runs never call the manga sources. */
    private fun searchManga(query: String) {
        mangaJob?.cancel()
        if (!_state.value.filters.kind.includesManga) {
            _state.update { it.copy(mangaResults = emptyList(), mangaLoading = false) }
            return
        }
        val q = query.trim()
        if (q.length < 2) {
            _state.update { it.copy(mangaResults = emptyList(), mangaLoading = false) }
            return
        }
        mangaJob = viewModelScope.launch {
            _state.update { it.copy(mangaLoading = true) }
            val (local, english) = coroutineScope {
                val id = async {
                    try {
                        (1..3).flatMap { page -> mangaRepository.searchIndonesiaPaged(q, page).items }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
                val en = async { try { mangaRepository.searchComix(q) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() } }
                id.await() to en.await()
            }
            val merged = dedupeByTitle((local + english).distinctBy { it.id })
                .filter { allowsMature(it.hasMatureTag()) }
                .take(60)
            _state.update { it.copy(mangaResults = merged, mangaLoading = false) }
        }
    }

    /** Kuramanime as an additive anime source: search when typing, popular browse when query is empty. */
    private fun searchKuramanime(query: String) {
        kuramanimeJob?.cancel()
        val q = query.trim()
        kuramanimeJob = viewModelScope.launch {
            _state.update { it.copy(kuramanimeLoading = true) }
            val result = try {
                if (q.length >= 2) {
                    repo.kuramanimeSearch(q, includeMature())
                } else {
                    coroutineScope {
                        (1..3).map { page -> async { repo.kuramanimeBrowse("popular", page, includeMature()).getOrDefault(emptyList()) } }
                            .awaitAll().flatten().let { Result.success(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            kuramanimeRaw = result.getOrDefault(emptyList()).take(if (q.length >= 2) 50 else 60)
            _state.update { it.copy(kuramanimeLoading = false) }
            refilter(fillPage = false)
        }
    }

    /** Animekompi as an additive anime source: search when typing, popular browse when query is empty. */
    private fun searchAnimekompi(query: String) {
        animekompiJob?.cancel()
        val q = query.trim()
        animekompiJob = viewModelScope.launch {
            _state.update { it.copy(animekompiLoading = true) }
            val result = try {
                if (q.length >= 2) {
                    repo.animekompiSearch(q, includeMature())
                } else {
                    coroutineScope {
                        (1..3).map { page -> async { repo.animekompiBrowse("popular", page, includeMature()).getOrDefault(emptyList()) } }
                            .awaitAll().flatten().let { Result.success(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            animekompiRaw = result.getOrDefault(emptyList()).take(if (q.length >= 2) 50 else 60)
            _state.update { it.copy(animekompiLoading = false) }
            refilter(fillPage = false)
        }
    }

    fun loadMore() {
        val s = _state.value
        if (!s.filters.kind.includesAnime || s.endReached || (loadJob?.isActive == true)) return
        if (s.filters.type == TypeFilter.DONGHUA) {
            loadMoreDonghua()
            return
        }
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loadingMore = !it.loading, error = null) }
            val startCount = _state.value.results.size
            // Genre/status filtering can be client-side, so keep fetching until enough new matches show up.
            repeat(MAX_PAGES_PER_BATCH) {
                val f = _state.value.filters
                val page = repo.explore(nextPage, f.sort, f.query, f.type.apiType, f.genres.sorted().firstOrNull(), includeMature = includeMature()).getOrElse { e ->
                    _state.update { it.copy(loading = false, loadingMore = false, error = e.friendlyText()) }
                    return@launch
                }
                nextPage++
                page.forEach { if (seen.add(it.id)) raw += it }
                val end = page.size < AnimeApiService.EXPLORE_PAGE_SIZE
                if (end) _state.update { it.copy(endReached = true) }
                val matches = refilter(fillPage = false)
                if (end || matches - startCount >= MIN_BATCH) {
                    _state.update { it.copy(loading = false, loadingMore = false) }
                    return@launch
                }
            }
            _state.update { it.copy(loading = false, loadingMore = false) }
        }
    }

    /** Donghua has its own pager: browse pages when idle, one search batch when a keyword is typed. */
    private fun loadMoreDonghua() {
        if (donghuaEnd || donghuaJob?.isActive == true) return
        val f = _state.value.filters
        val q = f.query.trim()
        donghuaJob = viewModelScope.launch {
            _state.update { it.copy(donghuaLoading = true, loadingMore = !it.loading, loading = false, error = null) }
            val result = try {
                if (q.length >= 2) {
                    donghuaEnd = true
                    repo.rajadonghuaSearch(q, includeMature()).map { it.take(50) }
                } else {
                    donghuaPage++
                    val order = when (f.sort) {
                        SortOrder.POPULAR -> "popular"
                        SortOrder.LATEST -> "latest"
                        SortOrder.TITLE -> "title"
                    }
                    repo.rajadonghuaBrowse(order, donghuaPage, includeMature()).map { items ->
                        // A short page means the catalog is exhausted.
                        if (items.size < DONGHUA_PAGE_SIZE) donghuaEnd = true
                        items
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            result.onSuccess { items -> items.forEach { if (seen.add(it.id)) donghuaRaw += it } }
                .onFailure { e -> _state.update { it.copy(error = e.friendlyText()) } }
            _state.update { it.copy(donghuaLoading = false, loadingMore = false, endReached = donghuaEnd) }
            refilter(fillPage = false)
        }
    }

    private fun refilter(fillPage: Boolean): Int {
        val f = _state.value.filters
        val filtered = if (!f.kind.includesAnime) emptyList() else raw.filter { a ->
            matchesGenres(a, f.genres) &&
                when (f.status) {
                    StatusFilter.ALL -> true
                    StatusFilter.ONGOING -> a.isOngoing
                    StatusFilter.FINISHED -> !a.isOngoing && !a.isUpcoming
                } &&
                // Server-filtered pages already match; keyword searches are type-filtered here.
                f.type.matches(a) &&
                animeAllowed(a)
        }
        val krFiltered = if (!f.kind.includesAnime || f.type == TypeFilter.DONGHUA) emptyList() else kuramanimeRaw.filter { a ->
            // For explicit searches, trust the source's keyword match; for browse, apply local filters.
            (f.query.trim().length >= 2 || matchesGenres(a, f.genres)) &&
                when (f.status) {
                    StatusFilter.ALL -> true
                    StatusFilter.ONGOING -> a.isOngoing
                    StatusFilter.FINISHED -> !a.isOngoing && !a.isUpcoming
                } && f.type.matches(a) && animeAllowed(a)
        }
        val akFiltered = if (!f.kind.includesAnime || f.type == TypeFilter.DONGHUA) emptyList() else animekompiRaw.filter { a ->
            (f.query.trim().length >= 2 || matchesGenres(a, f.genres)) &&
                when (f.status) {
                    StatusFilter.ALL -> true
                    StatusFilter.ONGOING -> a.isOngoing
                    StatusFilter.FINISHED -> !a.isOngoing && !a.isUpcoming
                } && f.type.matches(a) && animeAllowed(a)
        }
        val rjdFiltered = if (!f.kind.includesAnime || f.type != TypeFilter.DONGHUA) emptyList() else donghuaRaw.filter { a ->
            (f.query.trim().length >= 2 || matchesGenres(a, f.genres)) &&
                when (f.status) {
                    StatusFilter.ALL -> true
                    StatusFilter.ONGOING -> a.isOngoing
                    StatusFilter.FINISHED -> !a.isOngoing && !a.isUpcoming
                } && f.type.matches(a) && animeAllowed(a)
        }
        // Sources merge into one deduped list; donghua only ever appears through its own chip.
        val merged = (filtered + krFiltered + akFiltered + rjdFiltered)
            .distinctBy { it.id }
            .distinctBy { titleKey(it.title).ifEmpty { it.title.trim().lowercase() } }
        val mangaShown = if (f.kind.includesManga) {
            _state.value.mangaResults.filter { m ->
                matchesGenres(m, f.genres) &&
                f.type.matchesManga(m) &&
                    (f.query.trim().length >= 2 || f.genres.isEmpty()) &&
                    allowsMature(m.hasMatureTag())
            }
        } else emptyList()
        _state.update { it.copy(results = merged, mangaResults = mangaShown) }
        if (fillPage) {
            if (merged.size < MIN_BATCH && !_state.value.endReached) loadMore()
        }
        return merged.size + mangaShown.size
    }

    private companion object {
        const val MIN_BATCH = 18
        const val MAX_PAGES_PER_BATCH = 6
        const val DONGHUA_PAGE_SIZE = 48
    }
}
