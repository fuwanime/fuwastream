package com.fuwanime.data

import com.fuwanime.ui.player.firstByPriority
import com.fuwanime.data.remote.AnimeApiService
import com.fuwanime.data.remote.AnimekompiSource
import com.fuwanime.data.remote.AnoboySource
import com.fuwanime.data.remote.OploverzSource
import com.fuwanime.data.remote.OtakudesuSource
import com.fuwanime.data.remote.KuramanimeSource
import com.fuwanime.data.remote.RajadonghuaSource
import com.fuwanime.data.remote.isAnimekompiId
import com.fuwanime.data.remote.isAnoboyId
import com.fuwanime.data.remote.isKuramanimeId
import com.fuwanime.data.remote.isOploverzId
import com.fuwanime.data.remote.isOtakudesuId
import com.fuwanime.data.remote.isRajadonghuaId
import com.fuwanime.data.manga.Coalescer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

enum class SortOrder(val apiValue: String) {
    POPULAR("views"),
    TITLE("alphabet"),
    LATEST("latest"),
}

/**
 * Remote data with a small in-memory cache so screens can show what they already know
 * (e.g. a poster tapped on Home) while the full payload loads.
 */
/** [cachedApi] answers from the disk cache only (see ForceCache); it backs the cache-first read on Beranda. */
/** Overall cap for the fallback lookup so a dead mirror cannot hold the player spinner. */
private const val ALTERNATE_TIMEOUT_MS = 12_000L

/** Stands for the main catalogue in the fallback lookup: its ids carry no prefix. */
internal const val MAIN_PREFIX = ""

/** Pages of 30 matches read while looking for one episode number on the main catalogue. */
private const val MAIN_EPISODE_PAGES = 5

class AnimeRepository(
    private val api: AnimeApiService,
    private val cachedApi: AnimeApiService = api,
    private val kuramanime: KuramanimeSource? = null,
    private val animekompi: AnimekompiSource? = null,
    private val rajadonghua: RajadonghuaSource? = null,
    private val otakudesu: OtakudesuSource? = null,
    private val oploverz: OploverzSource? = null,
    private val anoboy: AnoboySource? = null,
    /** Maintainer kill switch per source id ("kr", "ak", "rj", "od", "opl", "ab"). A disabled source is not browsed, searched or used for fallback streams. */
    private val enabled: (String) -> Boolean = { true },
    /** Global "Mature content" preference; false hides anime carrying explicit mature genres. */
    private val mature: suspend () -> Boolean = { false },
    /** User's catalogue priority for fallback streams and the quality upgrade (see [sourceOrder]). */
    private val order: suspend () -> List<String> = { DEFAULT_SOURCE_ORDER },
    /** True when a video link answers on this device (see [LinkCheck]); null skips the check and distrusts the legacy storage host. */
    private val linkOpens: (suspend (String) -> Boolean)? = null,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    // Flights only (nothing cached afterwards): stream URLs carry expiring tokens.
    private val detailFlight = Coalescer<String, Result<AnimeDetail>>(scope)
    private val streamFlight = Coalescer<String, Result<EpisodeStream>>(scope)

    private val animeCache = ConcurrentHashMap<String, Anime>()

    /** Shinigami/Animekompi schedule cards have no genres; cache whether their detail is explicit. */
    private val animekompiAdult = ConcurrentHashMap<String, Boolean>()

    /** animeId -> (page -> episodes newest-first). Pages are fixed windows of 30 from the API. */
    private val episodePages = ConcurrentHashMap<String, MutableMap<Int, List<Episode>>>()
    private val episodeLock = Mutex()

    fun cachedAnime(id: String): Anime? = animeCache[id]

    /** Seeds the cache with what a list already shows, so the next screen can draw it before loading. */
    fun prime(anime: Anime) {
        if (anime.id.isNotBlank()) animeCache.putIfAbsent(anime.id, anime)
    }

    private suspend fun visible(list: List<Anime>): List<Anime> =
        if (mature()) list else list.filterNot { it.hasMatureGenre() }

    /** Lower-case genre name -> id for the genre endpoint; fetched once. */
    @Volatile
    private var genreIds: Map<String, String>? = null

    private fun remember(list: List<Anime>): List<Anime> {
        list.forEach { anime -> animeCache.merge(anime.id, anime, ::mergeAnime) }
        return list
    }

    /** Detail responses carry fields (studio) list responses lack, and vice versa; feeds without genres keep known ones. */
    private fun mergeAnime(old: Anime, new: Anime) = new.copy(
        studio = new.studio.ifBlank { old.studio },
        nextAirTime = new.nextAirTime.ifBlank { old.nextAirTime },
        cover = new.cover.ifBlank { old.cover },
        poster = new.poster.ifBlank { old.poster },
        genres = new.genres.ifEmpty { old.genres },
    )

    suspend fun explore(
        page: Int,
        sort: SortOrder = SortOrder.POPULAR,
        keyword: String = "",
        type: String? = null,
        genre: String? = null,
        cacheOnly: Boolean = false,
        /** Keep explicit titles even while the mature setting hides them (age facet "Dewasa"). */
        includeMature: Boolean = false,
    ): Result<List<Anime>> =
        io {
            val source = if (cacheOnly) cachedApi else api
            val q = keyword.trim()
            // Server endpoints are specialized: keyword search, type listing, or genre listing.
            // Prefer keyword when searching; otherwise prefer a selected genre for accurate genre browsing.
            val response = when {
                q.isNotBlank() -> source.explore(page = page, sort = sort.apiValue, keyword = q)
                genre != null -> {
                    val ids = ensureGenreIds()
                    val genreId = ids[genre.trim().lowercase()]
                    if (genreId != null) source.exploreByGenre(genreId, page, sort.apiValue)
                    else if (type != null) source.exploreByType(type = type, page = page, sort = sort.apiValue)
                    else source.explore(page = page, sort = sort.apiValue, keyword = "")
                }
                type != null -> source.exploreByType(type = type, page = page, sort = sort.apiValue)
                else -> source.explore(page = page, sort = sort.apiValue, keyword = "")
            }
            val items = response.data?.movie.orEmpty()
            val mapped = items.map { it.toAnime() }.distinctBy { it.id }
            remember(if (includeMature) mapped else visible(mapped))
        }

    private suspend fun ensureGenreIds(): Map<String, String> {
        genreIds?.let { return it }
        return try {
            api.genres().data?.genre.orEmpty()
                .filter { it.id.isNotBlank() && it.name.isNotBlank() }
                .associate { it.name.trim().lowercase() to it.id }
                .also { if (it.isNotEmpty()) genreIds = it }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Pool for "Anime Serupa": the most watched titles of this anime's two most specific genres, filtered by the
     * server. Falls back to the general popular list when the genre list is unavailable. Rank with [rankSimilar].
     */
    suspend fun similarCandidates(anime: Anime): Result<List<Anime>> = io {
        val ids = ensureGenreIds()
        val seeds = seedGenres(anime.genres).mapNotNull { ids[it.trim().lowercase()] }
        val items = if (seeds.isEmpty()) {
            api.explore(page = 0, sort = SortOrder.POPULAR.apiValue, keyword = "").data?.movie.orEmpty()
        } else {
            coroutineScope {
                seeds.map { id -> async { api.exploreByGenre(id, 0, SortOrder.POPULAR.apiValue).data?.movie.orEmpty() } }
                    .awaitAll()
                    .flatten()
            }
        }
        remember(visible(items.map { it.toAnime() }.distinctBy { it.id }))
    }

    suspend fun latestReleases(limit: Int = 20, cacheOnly: Boolean = false): Result<List<LatestRelease>> = io {
        val releases = (if (cacheOnly) cachedApi else api).latestEpisodes(limit).data?.movie.orEmpty()
            .filter { it.id.isNotBlank() }
            .map { it.toLatestRelease() }
            .distinctBy { it.anime.id }
        remember(releases.map { it.anime })
        val merged = releases.map { r -> r.copy(anime = animeCache[r.anime.id] ?: r.anime) }
        if (mature()) merged else merged.filterNot { it.anime.hasMatureGenre() }
    }

    suspend fun schedule(day: String, cacheOnly: Boolean = false): Result<List<Anime>> = io {
        remember(visible((if (cacheOnly) cachedApi else api).schedule(day.lowercase()).data?.movie.orEmpty().map { it.toAnime() }))
    }

    /** Detail plus the franchise list ("S1", "Movie", …) that only the detail response carries. */
    suspend fun detailWithSeasons(id: String): Result<AnimeDetail> = detailFlight.get(id) { loadDetail(id) }

    private suspend fun loadDetail(id: String): Result<AnimeDetail> = io {
        if (isAnimekompiId(id)) {
            val ak = animekompi ?: throw SourceException(SourceError.NotFound, "ak")
            val anime = ak.detail(id)
            AnimeDetail(animeCache.merge(id, anime, ::mergeAnime)!!, emptyList())
        } else if (isKuramanimeId(id)) {
            val kr = kuramanime ?: throw SourceException(SourceError.NotFound, "kr")
            val anime = kr.detail(id)
            AnimeDetail(animeCache.merge(id, anime, ::mergeAnime)!!, emptyList())
        } else if (isRajadonghuaId(id)) {
            val rjd = rajadonghua ?: throw SourceException(SourceError.NotFound, "rj")
            val anime = rjd.detail(id)
            AnimeDetail(animeCache.merge(id, anime, ::mergeAnime)!!, emptyList())
        } else if (isOtakudesuId(id)) {
            val od = otakudesu ?: throw SourceException(SourceError.NotFound, "od")
            val anime = od.detail(id)
            AnimeDetail(animeCache.merge(id, anime, ::mergeAnime)!!, emptyList())
        } else if (isOploverzId(id)) {
            val opl = oploverz ?: throw SourceException(SourceError.NotFound, "opl")
            val anime = opl.detail(id)
            AnimeDetail(animeCache.merge(id, anime, ::mergeAnime)!!, emptyList())
        } else if (isAnoboyId(id)) {
            val ab = anoboy ?: throw SourceException(SourceError.NotFound, "ab")
            val anime = ab.detail(id)
            AnimeDetail(animeCache.merge(id, anime, ::mergeAnime)!!, emptyList())
        } else {
            val data = api.detail(id).data
            val anime = data?.movie?.toAnime() ?: throw SourceException(SourceError.NotFound)
            val seasons = data.season.orEmpty()
                .filter { it.id.isNotBlank() }
                .map { SeasonEntry(it.toAnime(), it.season?.trim().orEmpty()) }
            AnimeDetail(animeCache.merge(id, anime, ::mergeAnime)!!, seasons)
        }
    }

    suspend fun detail(id: String): Result<Anime> = detailWithSeasons(id).map { it.anime }

    suspend fun episodePage(animeId: String, page: Int, forceRefresh: Boolean = false): Result<List<Episode>> = io {
        if (!forceRefresh) {
            episodePages[animeId]?.get(page)?.let { return@io it }
        }
        val episodes = when {
            isAnimekompiId(animeId) ->
                // Animekompi returns the full list with the detail payload; newest-first on page 0.
                if (page != 0) emptyList()
                else (animekompi?.episodes(animeId).orEmpty())
            isKuramanimeId(animeId) ->
                // Kuramanime lists all episodes in one page; return newest-first on page 0 to match app convention.
                if (page != 0) emptyList()
                else (kuramanime?.episodes(animeId).orEmpty()).sortedByDescending { it.sortKey }
            isRajadonghuaId(animeId) ->
                // Raja Donghua also hands out the whole episode list at once.
                if (page != 0) emptyList()
                else (rajadonghua?.episodes(animeId).orEmpty()).sortedByDescending { it.sortKey }
            isOtakudesuId(animeId) ->
                // Otakudesu lists every episode on the detail page, newest first.
                if (page != 0) emptyList()
                else (otakudesu?.episodes(animeId).orEmpty()).sortedByDescending { it.sortKey }
            isOploverzId(animeId) ->
                if (page != 0) emptyList()
                else (oploverz?.episodes(animeId).orEmpty()).sortedByDescending { it.sortKey }
            isAnoboyId(animeId) ->
                if (page != 0) emptyList()
                else (anoboy?.episodes(animeId).orEmpty()).sortedByDescending { it.sortKey }
            else -> {
                api.episodes(animeId, page = page).data?.episode.orEmpty().map { it.toEpisode() }
            }
        }
        episodeLock.withLock {
            episodePages.getOrPut(animeId) { ConcurrentHashMap() }[page] = episodes
        }
        episodes
    }

    /** Server-side substring match on the episode number, e.g. "10" -> 10, 100–109, 110, 210… */
    suspend fun searchEpisodes(animeId: String, query: String): Result<List<Episode>> = io {
        if (isAnimekompiId(animeId)) {
            val q = query.trim()
            val all = episodePages[animeId]?.get(0) ?: animekompi?.episodes(animeId).orEmpty()
            all.filter { it.number.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true) }
        } else if (isKuramanimeId(animeId)) {
            val q = query.trim()
            val all = episodePages[animeId]?.get(0) ?: kuramanime?.episodes(animeId).orEmpty().sortedByDescending { it.sortKey }
            all.filter { it.number.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true) }
        } else if (isRajadonghuaId(animeId)) {
            val q = query.trim()
            val all = episodePages[animeId]?.get(0) ?: rajadonghua?.episodes(animeId).orEmpty().sortedByDescending { it.sortKey }
            all.filter { it.number.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true) }
        } else if (isOtakudesuId(animeId)) {
            val q = query.trim()
            val all = episodePages[animeId]?.get(0) ?: otakudesu?.episodes(animeId).orEmpty().sortedByDescending { it.sortKey }
            all.filter { it.number.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true) }
        } else if (isOploverzId(animeId) || isAnoboyId(animeId)) {
            val q = query.trim()
            val all = episodePages[animeId]?.get(0)
                ?: (if (isOploverzId(animeId)) oploverz?.episodes(animeId) else anoboy?.episodes(animeId))
                    .orEmpty().sortedByDescending { it.sortKey }
            all.filter { it.number.contains(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true) }
        } else {
            api.episodes(animeId, page = 0, search = query.trim()).data?.episode.orEmpty().map { it.toEpisode() }
        }
    }

    fun pageOf(animeId: String, episodeId: String): Int? =
        episodePages[animeId]?.entries?.firstOrNull { (_, eps) -> eps.any { it.id == episodeId } }?.key

    /**
     * Finds the chronologically adjacent episode, loading the neighbouring page when the
     * episode sits on a page boundary. [newer] = true means the next episode to watch.
     */
    suspend fun adjacentEpisode(animeId: String, episode: Episode, newer: Boolean): Episode? {
        val page = pageOf(animeId, episode.id) ?: locatePage(animeId, episode) ?: return null
        val list = episodePages[animeId]?.get(page) ?: return null
        val i = list.indexOfFirst { it.id == episode.id }
        if (i < 0) return null
        // Pages are newest-first, so "newer" means a lower index.
        return if (newer) {
            if (i > 0) list[i - 1]
            else if (page > 0) episodePage(animeId, page - 1).getOrNull()?.lastOrNull()
            else null
        } else {
            if (i < list.lastIndex) list[i + 1]
            else episodePage(animeId, page + 1).getOrNull()?.firstOrNull()
        }
    }

    /** For episodes opened from history: estimate the page from the episode number, then verify. */
    private suspend fun locatePage(animeId: String, episode: Episode): Int? {
        if (isAnimekompiId(animeId) || isKuramanimeId(animeId) || isRajadonghuaId(animeId) || isOtakudesuId(animeId) ||
            isOploverzId(animeId) || isAnoboyId(animeId)) {
            val page = pageOf(animeId, episode.id)
            if (page != null) return page
            // ensure page 0 loaded
            episodePage(animeId, 0).getOrNull()
            return pageOf(animeId, episode.id)
        }
        val latest = episodePage(animeId, 0).getOrNull()?.firstOrNull()?.sortKey ?: return null
        pageOf(animeId, episode.id)?.let { return it }
        val target = episode.sortKey
        if (target == Double.MAX_VALUE) return null
        val estimate = ((latest - target) / AnimeApiService.EPISODE_PAGE_SIZE).toInt().coerceAtLeast(0)
        for (candidate in listOf(estimate, estimate - 1, estimate + 1).filter { it >= 0 }) {
            val eps = episodePage(animeId, candidate).getOrNull() ?: continue
            if (eps.any { it.id == episode.id }) return candidate
        }
        return null
    }

    suspend fun stream(episodeId: String): Result<EpisodeStream> = streamFlight.get(episodeId) { loadStream(episodeId) }

    private suspend fun loadStream(episodeId: String): Result<EpisodeStream> = io {
        if (isAnimekompiId(episodeId)) {
            val ak = animekompi ?: throw SourceException(SourceError.StreamUnavailable, "ak")
            val stream = ak.stream(episodeId)
            if (stream.sources.isEmpty()) throw SourceException(SourceError.StreamUnavailable, "ak")
            stream
        } else if (isKuramanimeId(episodeId)) {
            val kr = kuramanime ?: throw SourceException(SourceError.StreamUnavailable, "kr")
            val stream = kr.stream(episodeId)
            if (stream.sources.isEmpty()) throw SourceException(SourceError.StreamUnavailable, "kr")
            stream
        } else if (isRajadonghuaId(episodeId)) {
            val rjd = rajadonghua ?: throw SourceException(SourceError.StreamUnavailable, "rj")
            val stream = rjd.stream(episodeId)
            if (stream.sources.isEmpty()) throw SourceException(SourceError.StreamUnavailable, "rj")
            stream
        } else if (isOtakudesuId(episodeId)) {
            val od = otakudesu ?: throw SourceException(SourceError.StreamUnavailable, "od")
            val stream = od.stream(episodeId)
            if (stream.sources.isEmpty()) throw SourceException(SourceError.StreamUnavailable, "od")
            stream
        } else if (isOploverzId(episodeId)) {
            val opl = oploverz ?: throw SourceException(SourceError.StreamUnavailable, "opl")
            val stream = opl.stream(episodeId)
            if (stream.sources.isEmpty()) throw SourceException(SourceError.StreamUnavailable, "opl")
            stream
        } else if (isAnoboyId(episodeId)) {
            val ab = anoboy ?: throw SourceException(SourceError.StreamUnavailable, "ab")
            val stream = ab.stream(episodeId)
            if (stream.sources.isEmpty()) throw SourceException(SourceError.StreamUnavailable, "ab")
            stream
        } else {
            val data = api.stream(episodeId).data ?: throw SourceException(SourceError.StreamUnavailable)
            val servers = data.server.orEmpty().filter { it.link.isNotBlank() }
            // Prefer direct files; other types are embed pages the native player can't open.
            val direct = servers.filter { it.type.equals("direct", ignoreCase = true) }
            val sources = (direct.ifEmpty { servers }).map { it.toSource() }
                .distinctBy { it.url }
                .sortedByDescending { it.height }
            EpisodeStream(episode = data.episode?.toEpisode(), sources = sources)
        }
    }

    /** Whether at least one link of [stream] opens on this device; the first one alone settles the usual case. */
    internal suspend fun plays(stream: EpisodeStream): Boolean {
        val check = linkOpens ?: return stream.sources.any { !isBlockedStorage(it.url) }
        val first = stream.sources.firstOrNull() ?: return false
        if (check(first.url)) return true
        return coroutineScope { stream.sources.drop(1).map { s -> async { check(s.url) } }.awaitAll() }.any { it }
    }

    /** [stream] with only the links that open on this device, or null when none does. */
    private suspend fun playable(stream: EpisodeStream): EpisodeStream? {
        val check = linkOpens ?: return stream.takeIf { s -> s.sources.any { !isBlockedStorage(it.url) } }
        val open = coroutineScope { stream.sources.map { s -> async { s.takeIf { check(it.url) } } }.awaitAll().filterNotNull() }
        return if (open.isEmpty()) null else stream.copy(sources = open)
    }

    /** The same title and episode on the main catalogue, which knows shows the scraped sites spell differently or lost. */
    private suspend fun mainCatalogueStream(title: String, number: String): EpisodeStream? {
        for ((query, keys) in titleLookups(title)) {
            val hits = api.explore(page = 0, sort = SortOrder.POPULAR.apiValue, keyword = query).data?.movie.orEmpty()
            for (hit in hits.map { it.toAnime() }.filter { lookupKey(it.title) in keys }) {
                val episode = mainCatalogueEpisode(hit, number) ?: continue
                loadStream(episode.id).getOrNull()?.let { playable(it) }?.let { return it }
            }
        }
        return null
    }

    /** The server matches numbers as text and lists the newest first, so "1" can sit behind 100, 110 and the rest. */
    private suspend fun mainCatalogueEpisode(anime: Anime, number: String): Episode? {
        for (page in 0 until MAIN_EPISODE_PAGES) {
            val list = api.episodes(anime.id, page = page, search = number).data?.episode.orEmpty().map { it.toEpisode() }
            list.firstOrNull { episodeKey(it.number) == number }?.let { return it }
            if (list.size < AnimeApiService.EPISODE_PAGE_SIZE) break
        }
        // A film is a single episode whatever number it got here ("Jujutsu Kaisen 0 Movie" is episode -1).
        if (number != "1" || !anime.type.equals("movie", ignoreCase = true)) return null
        return api.episodes(anime.id, page = 0).data?.episode.orEmpty().singleOrNull()?.toEpisode()
    }

    /**
     * Finds the same title and episode on another catalogue when the one being watched has nothing that plays.
     * The main catalogue is asked too, after the user's own order. Matching is exact after normalising
     * case/punctuation, so it never silently plays a different show.
     */
    suspend fun alternateStream(title: String, episodeNumber: String, skipPrefix: String? = null): Result<EpisodeStream> = io {
        val number = episodeNumber.trim().substringBefore('.').trim()
        if (lookupKey(title).isBlank() || number.isBlank()) throw IOException("No alternate source")
        // One branch per catalogue, run in parallel; the user's source order decides priority however fast the others answer (#135).
        val scraped = catalogueBranches(title, number).map { (prefix, lookup) ->
            Pair(prefix, suspend { lookup(::playable) })
        }
        val main = Pair(MAIN_PREFIX, suspend { mainCatalogueStream(title, number) })
        val branches = (scraped + main).filter { it.first != skipPrefix }.map { it.second }
        firstByPriority(ALTERNATE_TIMEOUT_MS, *branches.toTypedArray())?.let { return@io it }
        throw IOException("No alternate source")
    }

    /** Sources above [above]p for the same title and episode from every catalogue except the one whose id starts with [skipPrefix]. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    suspend fun higherSources(title: String, episodeNumber: String, skipPrefix: String?, above: Int): Result<List<StreamSource>> = io {
        val number = episodeNumber.trim().substringBefore('.').trim()
        if (lookupKey(title).isBlank() || number.isBlank()) return@io emptyList()
        val branches = catalogueBranches(title, number).filter { it.first != skipPrefix }.map { it.second }
        // Detached scope: a branch stuck in a blocking call ignores cancellation, so it must not hold the timeout.
        val scope = CoroutineScope(currentCoroutineContext().minusKey(Job) + SupervisorJob())
        val jobs = branches.map { b -> scope.async { runCatching { b { it } }.getOrNull() } }
        try {
            withTimeoutOrNull(ALTERNATE_TIMEOUT_MS) { jobs.awaitAll() }
            jobs.filter { it.isCompleted && !it.isCancelled }.flatMap { it.getCompleted()?.sources.orEmpty() }
                .filter { it.height > above }.distinctBy { it.url }
        } finally { scope.cancel() }
    }

    /**
     * One lookup per enabled catalogue as (episode id prefix, lookup), in the user's source order. The lookup takes a
     * filter that may drop links or refuse a stream; a refused one moves on to the next hit.
     */
    private suspend fun catalogueBranches(title: String, number: String): List<Pair<String, CatalogueLookup>> {
        suspend fun branch(
            search: suspend (String) -> List<Anime>,
            episodes: suspend (String) -> List<Episode>,
            stream: suspend (String) -> EpisodeStream?,
            accept: suspend (EpisodeStream) -> EpisodeStream?,
        ): EpisodeStream? {
            val seen = HashSet<String>()
            for ((query, keys) in titleLookups(title)) {
                // A site that does not answer will not answer another spelling either.
                val hits = runCatching { search(query) }.getOrNull() ?: return null
                for (candidate in hits.filter { lookupKey(it.title) in keys && seen.add(it.id) }) {
                    val episode = runCatching { episodes(candidate.id) }.getOrDefault(emptyList())
                        .firstOrNull { episodeKey(it.number) == number } ?: continue
                    val s = runCatching { stream(episode.id) }.getOrNull()
                    if (s != null && s.sources.isNotEmpty()) accept(s)?.let { return it }
                }
            }
            return null
        }
        return listOfNotNull<Pair<String, CatalogueLookup>>(
            otakudesu?.takeIf { enabled("od") }?.let { od -> "od:" to { accept -> branch(od::search, od::episodes, od::stream, accept) } },
            kuramanime?.takeIf { enabled("kr") }?.let { kr -> "kr:" to { accept -> branch(kr::search, kr::episodes, kr::stream, accept) } },
            animekompi?.takeIf { enabled("ak") }?.let { ak -> "ak:" to { accept -> branch(ak::search, ak::episodes, ak::stream, accept) } },
            oploverz?.takeIf { enabled("opl") }?.let { opl -> "opl:" to { accept -> branch(opl::search, opl::episodes, opl::stream, accept) } },
            anoboy?.takeIf { enabled("ab") }?.let { ab -> "ab:" to { accept -> branch(ab::search, ab::episodes, ab::stream, accept) } },
        ).byOrder(order())
    }

    /** Referer/Origin base for Animekompi and the Referer base for Rajadonghua downloads, following any remote override. */
    // --- Oploverz / Anoboy browse+search (additive, high-resolution catalogues) ---

    suspend fun oploverzBrowse(page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val opl = oploverz?.takeIf { enabled("opl") } ?: return@io emptyList()
        val items = opl.browse(page = page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun oploverzSearch(query: String, includeMature: Boolean = false): Result<List<Anime>> = io {
        val opl = oploverz?.takeIf { enabled("opl") } ?: return@io emptyList()
        val items = opl.search(query)
        remember(if (includeMature) items else visible(items))
    }

    suspend fun anoboyBrowse(page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val ab = anoboy?.takeIf { enabled("ab") } ?: return@io emptyList()
        val items = ab.browse(page = page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun anoboySearch(query: String, includeMature: Boolean = false): Result<List<Anime>> = io {
        val ab = anoboy?.takeIf { enabled("ab") } ?: return@io emptyList()
        val items = ab.search(query)
        remember(if (includeMature) items else visible(items))
    }

    val animekompiBase: String get() = animekompi?.currentBase ?: AnimekompiSource.BASE
    val rajadonghuaBase: String get() = rajadonghua?.currentBase ?: RajadonghuaSource.BASE

    private fun episodeKey(value: String): String = value.trim().substringBefore('.').trim()

    // --- Kuramanime browse/search (additive source) ---

    suspend fun kuramanimeBrowse(order: String = "popular", page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val kr = kuramanime?.takeIf { enabled("kr") } ?: return@io emptyList()
        val items = kr.browse(order, page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun kuramanimeLatest(page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val kr = kuramanime?.takeIf { enabled("kr") } ?: return@io emptyList()
        val items = kr.latest(page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun kuramanimeSearch(query: String, includeMature: Boolean = false): Result<List<Anime>> = io {
        val kr = kuramanime?.takeIf { enabled("kr") } ?: return@io emptyList()
        val items = kr.search(query)
        remember(if (includeMature) items else visible(items))
    }

    suspend fun kuramanimeSchedule(day: String): Result<List<Anime>> = io {
        val kr = kuramanime?.takeIf { enabled("kr") } ?: return@io emptyList()
        remember(visible(kr.schedule(day)))
    }

    // --- Animekompi browse/search (additive source) ---

    suspend fun animekompiBrowse(order: String = "popular", page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val ak = animekompi?.takeIf { enabled("ak") } ?: return@io emptyList()
        val items = ak.browse(order, page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun animekompiLatest(page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val ak = animekompi?.takeIf { enabled("ak") } ?: return@io emptyList()
        val items = ak.latest(page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun animekompiSearch(query: String, includeMature: Boolean = false): Result<List<Anime>> = io {
        val ak = animekompi?.takeIf { enabled("ak") } ?: return@io emptyList()
        val items = ak.search(query)
        // /api/search omits genres (the example adult title only carries `uncensored`), so check details.
        remember(if (includeMature) items else filterAnimekompiAdults(items))
    }

    suspend fun animekompiSchedule(day: String): Result<List<Anime>> = io {
        val ak = animekompi?.takeIf { enabled("ak") } ?: return@io emptyList()
        val items = ak.schedule(day)
        // Schedule payloads carry no genres; resolve details only while the 18+ filter is on.
        val visibleItems = if (mature()) items else filterAnimekompiAdults(items)
        remember(visibleItems)
    }

    private suspend fun filterAnimekompiAdults(items: List<Anime>): List<Anime> {
        if (items.isEmpty()) return items
        val flags = coroutineScope {
            items.chunked(6).flatMap { chunk ->
                chunk.map { anime -> async { anime.hasMatureGenre() || isAnimekompiAdult(anime.id) } }.awaitAll()
            }
        }
        return items.filterIndexed { index, _ -> !flags[index] }
    }

    private suspend fun isAnimekompiAdult(id: String): Boolean {
        animekompiAdult[id]?.let { return it }
        val detail = runCatching { animekompi?.detail(id) }.getOrNull() ?: return false
        return detail.hasMatureGenre().also { animekompiAdult[id] = it }
    }

    // --- Raja Donghua browse/search (donghua-only additive source) ---

    suspend fun rajadonghuaBrowse(order: String = "popular", page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val rjd = rajadonghua?.takeIf { enabled("rj") } ?: return@io emptyList()
        val items = rjd.browse(order, page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun rajadonghuaLatest(page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val rjd = rajadonghua?.takeIf { enabled("rj") } ?: return@io emptyList()
        val items = rjd.latest(page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun rajadonghuaSearch(query: String, includeMature: Boolean = false): Result<List<Anime>> = io {
        val rjd = rajadonghua?.takeIf { enabled("rj") } ?: return@io emptyList()
        val items = rjd.search(query)
        remember(if (includeMature) items else visible(items))
    }

    // --- Otakudesu browse/search (additive source) ---

    /** Ongoing and complete listings, one page each; [order] "complete" reads the finished list. */
    suspend fun otakudesuBrowse(order: String = "ongoing", page: Int = 1, includeMature: Boolean = false): Result<List<Anime>> = io {
        val od = otakudesu?.takeIf { enabled("od") } ?: return@io emptyList()
        val items = od.browse(order, page).items
        remember(if (includeMature) items else visible(items))
    }

    suspend fun otakudesuSearch(query: String, includeMature: Boolean = false): Result<List<Anime>> = io {
        val od = otakudesu?.takeIf { enabled("od") } ?: return@io emptyList()
        val items = od.search(query)
        remember(if (includeMature) items else visible(items))
    }

    private suspend fun <T> io(block: suspend () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/** Finds an episode on one catalogue; the argument filters or refuses the stream it found. */
private typealias CatalogueLookup = suspend (suspend (EpisodeStream) -> EpisodeStream?) -> EpisodeStream?

private val ROMAN_SEASON = mapOf("ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6)
private val SEASON_PATTERNS = listOf(
    Regex("""\s+season\s+(\d+)$""", RegexOption.IGNORE_CASE),
    Regex("""\s+(\d+)(?:st|nd|rd|th)\s+season$""", RegexOption.IGNORE_CASE),
    Regex("""\s+s(\d+)$""", RegexOption.IGNORE_CASE),
)

private fun withoutSiteSuffix(title: String): String = title.replace("&#8211;", "-").trim()
    .replace(Regex("""\s*\(episode[^)]*\)""", RegexOption.IGNORE_CASE), "")
    .replace(Regex("""\s+(subtitle indonesia|sub indo)$""", RegexOption.IGNORE_CASE), "")
    .trim()

/** The title without site suffixes, split into its base name and season number (1 when none is written). */
private fun splitSeason(title: String): Pair<String, Int> {
    val t = withoutSiteSuffix(title)
    for (re in SEASON_PATTERNS) {
        val m = re.find(t) ?: continue
        return t.substring(0, m.range.first).trim() to (m.groupValues[1].toIntOrNull() ?: 1)
    }
    val last = t.substringAfterLast(' ')
    ROMAN_SEASON[last.lowercase()]?.let { n -> if (' ' in t) return t.dropLast(last.length).trim() to n }
    return t to 1
}

/**
 * Key that matches one show across catalogues: Kuramanime writes "II" or "2nd Season" where Otakudesu writes
 * "Season 2", and Otakudesu adds "(Episode 1 – 12) Subtitle Indonesia". Different seasons keep different keys.
 */
fun matchKey(title: String): String {
    val (base, season) = splitSeason(title)
    return base.lowercase().filter { it.isLetterOrDigit() } + if (season > 1) "s$season" else ""
}

private val BRACKETED_NAME = Regex("""(?<=\S)\s*\[([^\[\]]+)\]$""")
private val BRACKETED_EDITION = Regex("""\d+|(dub|sub)\b.*|(the )?(movie|film|ova|ona|specials?|season|part|live action|recap|uncensored|uncut|bd)[\s\divx]*|\d+(st|nd|rd|th) season""", RegexOption.IGNORE_CASE)

/**
 * The title and the second name some catalogues put after it in brackets: Animekompi writes "Toki wo Kakeru Shoujo [The
 * Girl Who Leapt Through Time]" where the others stop at the first name. Brackets naming another edition or a part stay.
 */
private fun splitNames(title: String): Pair<String, String?> {
    val t = withoutSiteSuffix(title)
    val brackets = BRACKETED_NAME.find(t) ?: return t to null
    val second = brackets.groupValues[1].trim()
    return if (BRACKETED_EDITION.matches(second)) t to null else t.substring(0, brackets.range.first) to second
}

/** [matchKey] for the stream lookup. Kept apart because community lists store [matchKey] as an id. */
fun lookupKey(title: String): String = matchKey(splitNames(title).first)

/** What to type into another catalogue's search: the base name, since site search misses "II" or "2nd Season". */
fun searchQuery(title: String): String = splitSeason(title).first

/**
 * [searchQuery] plus its spellings around a colon. Site search compares text literally and the catalogues disagree:
 * Otakudesu lists the first season as "Re: Zero", every other one and Animekompi as "Re:Zero". Hyphens inside a word
 * differ the same way ("Kaguya-hime" and "Kaguya Hime"), and so do typographic dashes and quotes.
 */
fun searchQueries(title: String): List<String> {
    val query = searchQuery(splitNames(title).first)
    return listOf(
        query,
        query.replace(Regex(""":\s+"""), ":"),
        query.replace(Regex(""":(?=\S)"""), ": "),
        query.replace(Regex("""(?<=\p{L})-(?=\p{L})"""), " "),
        query.replace('–', '-').replace('’', '\''),
    ).distinct()
}

/**
 * Searches that can find [title] elsewhere, each with the keys that settle a hit. A second name counts only together
 * with the first: either one is searched and the other is the hit's title, so a namesake is never taken for the show.
 */
fun titleLookups(title: String): List<Pair<String, Set<String>>> {
    val key = lookupKey(title)
    val second = splitNames(title).second
    val secondKey = second?.let { matchKey(it) }.orEmpty()
    val lookups = searchQueries(title).map { it to setOf(key, secondKey).filterTo(HashSet()) { k -> k.isNotBlank() } }
    return if (second == null || secondKey.isBlank()) lookups else lookups + (second to setOf(key))
}
