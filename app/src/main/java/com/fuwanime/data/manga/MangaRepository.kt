package com.fuwanime.data.manga

import com.fuwanime.R
import com.fuwanime.util.UiText
import com.fuwanime.util.UiTextException
import com.fuwanime.util.runSuspendCatching
import com.fuwanime.data.local.MangaChapterCacheEntity
import com.fuwanime.data.local.MangaSourceLinkEntity
import com.fuwanime.data.isMatureAnimeGenre
import com.fuwanime.util.BoundedCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** RELEVANCE only makes sense together with a title query. */
enum class MangaOrder { POPULAR, LATEST, RELEVANCE }

data class MangaPage(val items: List<Manga>, val total: Int, val offset: Int)

/** One page of a single source for the Explore source chips; [hasMore] says another page may follow. */
data class SourcePage(val items: List<Manga>, val hasMore: Boolean)

/** Rawkuma is searched by title, or browsed only under the explicit Manga chip. */
internal fun shouldUseRawkuma(query: String, type: MangaType?, hasGenreFilter: Boolean): Boolean =
    type != MangaType.MANHWA && type != MangaType.MANHUA &&
        (query.isNotBlank() || (type == MangaType.MANGA && !hasGenreFilter))

class MangaRepository(
    private val appLanguage: () -> String,
    private val now: () -> Long = System::currentTimeMillis,
    /** Indonesian source; ids starting with "sh:" are routed there. */
    shinigami: ShinigamiSource? = null,
    /** Indonesian source (large archive of older titles); ids starting with "km:". */
    komiku: KomikuSource? = null,
    /** Official source (originals + canvas in id/en); ids starting with "wt:". */
    webtoon: WebtoonSource? = null,
    /** English source (MangaKakalot/KakaManga network); ids start with "kk:". */
    kakaManga: KakaMangaSource? = null,
    /** English source (MangaPark); ids start with "mp:". */
    mangaPark: MangaParkSource? = null,
    /** Raw Japanese manga source; ids start with "rk:". */
    rawkuma: RawkumaSource? = null,
    /** Routing and merge registry; defaults to the typed sources above in rank order. */
    private val sources: MangaSources = MangaSources(listOfNotNull(shinigami, komiku, webtoon, kakaManga, mangaPark, rawkuma)),
    /** "Konten dewasa" setting: explicit genres stay out of the genre sheet while it is off. */
    private val mature: suspend () -> Boolean = { false },
    /** The manga HTTP cache; emptied by user refresh and retry so they reach the network. */
    private val httpCache: okhttp3.Cache? = null,
    /** Owns shared in-flight requests, so a caller that leaves does not cancel them for the others. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    /** Room-backed source links and chapter lists that survive a restart; null keeps everything in memory. */
    private val store: MangaCacheStore? = null,
    /** Called once per source call (lookup, chapters, pages) with the source id; feeds the local "Status sumber" screen. */
    private val onOutcome: suspend (sourceId: String, success: Boolean) -> Unit = { _, _ -> },
    /** While false, failures say nothing about the source and are not recorded. */
    private val isOnline: () -> Boolean = { true },
) {
    // The typed sources below read as null while the maintainers' kill switch has a source off, so browse and search skip it.
    private val shinigamiSrc = shinigami
    private val komikuSrc = komiku
    private val webtoonSrc = webtoon
    private val kakaMangaSrc = kakaManga
    private val mangaParkSrc = mangaPark
    private val rawkumaSrc = rawkuma
    private fun <T : MangaSource> T?.ifOn(): T? = this?.takeIf { sources.isEnabled(it.id) }
    private val shinigami: ShinigamiSource? get() = shinigamiSrc.ifOn()
    private val komiku: KomikuSource? get() = komikuSrc.ifOn()
    private val webtoon: WebtoonSource? get() = webtoonSrc.ifOn()
    private val kakaManga: KakaMangaSource? get() = kakaMangaSrc.ifOn()
    private val mangaPark: MangaParkSource? get() = mangaParkSrc.ifOn()
    private val rawkuma: RawkumaSource? get() = rawkumaSrc.ifOn()

    /** False when the maintainers switched the source owning [anyId] off; stored chapters of it still open from disk. */
    fun isSourceEnabled(anyId: String): Boolean = sources.forId(anyId)?.let { sources.isEnabled(it.id) } ?: true
    private val findFlight = Coalescer<String, Manga?>(scope)
    private val mergedFlight = Coalescer<String, List<MangaChapter>>(scope)
    private val detailFlight = Coalescer<String, Manga>(scope)
    private val chaptersFlight = Coalescer<String, List<MangaChapter>>(scope)
    private val pagesFlight = Coalescer<String, List<String>>(scope)
    private val mergedCache = BoundedCache<String, List<MangaChapter>>(24)
    private val ownChapterCache = BoundedCache<String, List<MangaChapter>>(24)
    private val pruned = AtomicBoolean(false)
    @Volatile private var releaseCache: Pair<Long, List<MangaRelease>>? = null

    /** Hide explicit titles while the 18+ switch is on. */
    private suspend fun visible(list: List<Manga>): List<Manga> =
        if (mature()) list else list.filterNot { m -> m.tags.any(::isMatureAnimeGenre) }

    /** English listing backed by MangaPark and MangaKakalot (no Comix). */
    suspend fun browse(
        order: MangaOrder,
        tagIds: List<String> = emptyList(),
        offset: Int = 0,
        type: MangaType? = null,
    ): MangaPage {
        // No native tag/status filter on MP/KK; return general listings and let UI degrade gracefully.
        val pageNum = (offset / PAGE_SIZE).coerceAtLeast(0) + 1
        // Rawkuma joins only the explicit Manga chip; its listing carries no genres to filter by.
        val useRawkuma = shouldUseRawkuma("", type, tagIds.isNotEmpty())
        val items = coroutineScope {
            val english = async { browseEnglish(pageNum, order) }
            val raw = async { if (useRawkuma) browseRawkuma(pageNum) else emptyList() }
            dedupeByTitle(english.await() + raw.await())
        }
        val total = if (items.size >= PAGE_SIZE / 2) offset + items.size + PAGE_SIZE else offset + items.size
        return MangaPage(visible(items), total, offset)
    }

    /**
     * Title search over every source, as the list grows (see [growingSearch]); one slow source never holds back the
     * others. Never throws: a source that fails, times out or is off adds nothing. Later pages come from
     * [searchIndonesiaPaged], the only paged search. [ranked]: the source ids to ask; when several have a title, its
     * entry comes from the first of them.
     */
    fun searchFlow(query: String, type: MangaType? = null, ranked: List<String> = SEARCH_RANK): Flow<MangaSearchProgress> {
        val q = query.trim()
        val more = AtomicBoolean(false)
        fun hits(timeoutMs: Long, search: suspend () -> List<Manga>?): suspend () -> List<Manga> =
            { visible(withTimeoutOrNull(timeoutMs) { search() }.orEmpty()) }
        val searches = mapOf(
            "sh" to hits(ID_TIMEOUT_MS) { shinigami?.browse(null, q)?.also { more.set(it.items.isNotEmpty() && it.total > PAGE_SIZE) }?.items },
            "km" to hits(ID_TIMEOUT_MS) { komiku?.search(q) },
            "wt" to hits(ID_TIMEOUT_MS) { webtoon?.search(q) },
            "kk" to hits(EN_TIMEOUT_MS) { kakaManga?.search(q) },
            "mp" to hits(EN_TIMEOUT_MS) { mangaPark?.search(q) },
            "rk" to hits(RAWKUMA_TIMEOUT_MS) { if (shouldUseRawkuma(q, type, hasGenreFilter = false)) rawkuma?.search(q) else null },
        )
        return growingSearch(ranked.mapNotNull(searches::get)).map { it.copy(hasMore = more.get()) }.flowOn(Dispatchers.Default)
    }

    private suspend fun browseRawkuma(page: Int): List<Manga> = try {
        withTimeoutOrNull(RAWKUMA_TIMEOUT_MS) { rawkuma?.browse(page)?.items.orEmpty() }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun searchEnglish(query: String): List<Manga> = coroutineScope {
        val mp = async { runSuspendCatching { withTimeoutOrNull(EN_TIMEOUT_MS) { mangaPark?.search(query).orEmpty() } }.getOrNull().orEmpty() }
        val kk = async { runSuspendCatching { withTimeoutOrNull(EN_TIMEOUT_MS) { kakaManga?.search(query).orEmpty() } }.getOrNull().orEmpty() }
        dedupeByTitle(mp.await() + kk.await())
    }

    private suspend fun browseEnglish(page: Int, order: MangaOrder): List<Manga> = coroutineScope {
        val mp = async { runSuspendCatching { withTimeoutOrNull(EN_TIMEOUT_MS) { mangaPark?.browse(page)?.items.orEmpty() } }.getOrNull().orEmpty() }
        val kk = async { runSuspendCatching { withTimeoutOrNull(EN_TIMEOUT_MS) { kakaManga?.browse(page, order)?.items.orEmpty() } }.getOrNull().orEmpty() }
        dedupeByTitle(orderEnglishSources(order, mp.await(), kk.await()))
    }

    /** Popular Indonesian titles (Shinigami). */
    suspend fun popularIndonesia(page: Int = 1, type: MangaType? = null): MangaPage =
        shinigami?.browse("popularity", null, page, type?.slug)?.let { it.copy(items = visible(it.items)) }
            ?: MangaPage(emptyList(), 0, 0)

    /** Shinigami, Komiku and Webtoon search results for [query]; empty when a source is off or fails. */
    suspend fun searchIndonesia(query: String): List<Manga> = coroutineScope {
        suspend fun <T> quiet(block: suspend () -> List<T>): List<T> =
            runSuspendCatching { withTimeoutOrNull(ID_TIMEOUT_MS) { block() } }.getOrNull().orEmpty()
        val shinigamiHits = async { quiet { shinigami?.browse(null, query)?.items.orEmpty() } }
        val komikuHits = async { quiet { komiku?.search(query).orEmpty() } }
        val webtoonHits = async { quiet { webtoon?.search(query).orEmpty() } }
        shinigamiHits.await() + komikuHits.await() + webtoonHits.await()
    }.let { visible(it) }

    /** Paged Indonesian search (Shinigami supports pages); Komiku/Webtoon included on page 1. */
    suspend fun searchIndonesiaPaged(query: String, page: Int = 1): MangaPage = coroutineScope {
        suspend fun <T> quiet(block: suspend () -> List<T>): List<T> =
            runSuspendCatching { withTimeoutOrNull(ID_TIMEOUT_MS) { block() } }.getOrNull().orEmpty()
        val shinigamiPage = async {
            runSuspendCatching { withTimeoutOrNull(ID_TIMEOUT_MS) { shinigami?.browse(null, query, page) } }.getOrNull()
        }
        val komikuHits = async { if (page == 1) quiet { komiku?.search(query).orEmpty() } else emptyList() }
        val webtoonHits = async { if (page == 1) quiet { webtoon?.search(query).orEmpty() } else emptyList() }
        val sh = shinigamiPage.await()
        val items = (sh?.items.orEmpty() + komikuHits.await() + webtoonHits.await()).distinctBy { it.id }
        val shTotal = sh?.total ?: 0
        val shHasMore = sh != null && sh.items.isNotEmpty() && page * PAGE_SIZE < shTotal
        val total = when {
            shHasMore -> (page * PAGE_SIZE) + 1
            page == 1 -> items.size
            else -> (page - 1) * PAGE_SIZE + (sh?.items?.size ?: 0)
        }
        MangaPage(visible(items), total, (page - 1) * PAGE_SIZE)
    }

    /** Popular English titles from MangaPark & MangaKakalot (compat name kept for callers). */
    suspend fun popularComix(page: Int = 1, type: MangaType? = null): MangaPage {
        val items = runSuspendCatching { withTimeoutOrNull(EN_TIMEOUT_MS) { browseEnglish(page, MangaOrder.POPULAR) } }.getOrNull().orEmpty()
        val total = if (items.size >= PAGE_SIZE / 2) Int.MAX_VALUE else items.size
        return MangaPage(visible(items), total, (page - 1) * PAGE_SIZE)
    }

    /** Popular Komiku titles; [page] is 1-based, 10 per page. */
    suspend fun popularKomiku(page: Int = 1, type: MangaType? = null, genre: String? = null): MangaPage =
        komiku?.browse("meta_value_num", page, type?.slug, genre)?.let { it.copy(items = visible(it.items)) }
            ?: MangaPage(emptyList(), 0, 0)

    fun language(): String = appLanguage()

    /** Ids of the enabled sources, in rank order; Explore shows one chip for each. */
    fun exploreSourceIds(): List<String> = sources.list.map { it.id }

    /**
     * One page (1-based) of exactly one source, for the Explore source chips. A blank [query] browses the source's
     * popular/latest listing, otherwise it searches it. Never throws: a source that fails or times out gives an empty page.
     * WEBTOON has no listing, so it answers searches only.
     */
    suspend fun browseSource(
        sourceId: String,
        page: Int,
        query: String = "",
        type: MangaType? = null,
        genre: String? = null,
        order: MangaOrder = MangaOrder.POPULAR,
    ): SourcePage {
        val q = query.trim()
        val pageNum = page.coerceAtLeast(1)
        suspend fun <T> guarded(timeoutMs: Long, fallback: T, block: suspend () -> T): T =
            runSuspendCatching { withTimeoutOrNull(timeoutMs) { block() } }.getOrNull() ?: fallback
        val none = SourcePage(emptyList(), false)
        // Searches have no paging on most sources: page 1 carries everything, later pages are empty.
        suspend fun searchPage(items: List<Manga>) = if (pageNum == 1) SourcePage(visible(items), false) else none
        return when (sourceId) {
            "sh" -> {
                val s = shinigami ?: return none
                val p = guarded(ID_TIMEOUT_MS, null) {
                    if (q.isBlank()) s.browse("popularity", null, pageNum, type?.slug) else s.browse(null, q, pageNum)
                } ?: return none
                SourcePage(visible(p.items), p.items.isNotEmpty() && p.offset + p.items.size < p.total)
            }
            "km" -> {
                val s = komiku ?: return none
                if (q.isNotBlank()) return searchPage(guarded(ID_TIMEOUT_MS, emptyList()) { s.search(q) })
                val p = guarded(ID_TIMEOUT_MS, null) { s.browse("meta_value_num", pageNum, type?.slug, genre) } ?: return none
                SourcePage(visible(p.items), p.items.isNotEmpty())
            }
            "wt" -> {
                val s = webtoon ?: return none
                if (q.isBlank()) none else searchPage(guarded(ID_TIMEOUT_MS, emptyList()) { s.search(q) })
            }
            "kk" -> {
                val s = kakaManga ?: return none
                if (q.isNotBlank()) return searchPage(guarded(EN_TIMEOUT_MS, emptyList()) { s.search(q) })
                val p = guarded(EN_TIMEOUT_MS, null) { s.browse(pageNum, order) } ?: return none
                SourcePage(visible(p.items), p.items.isNotEmpty())
            }
            "mp" -> {
                val s = mangaPark ?: return none
                if (q.isNotBlank()) return searchPage(guarded(EN_TIMEOUT_MS, emptyList()) { s.search(q) })
                val p = guarded(EN_TIMEOUT_MS, null) { s.browse(pageNum) } ?: return none
                SourcePage(visible(p.items), p.items.isNotEmpty())
            }
            "rk" -> {
                val s = rawkuma ?: return none
                // Rawkuma is raw Japanese manga: it never fills Manhwa/Manhua.
                if (type == MangaType.MANHWA || type == MangaType.MANHUA) return none
                if (q.isNotBlank()) return searchPage(guarded(RAWKUMA_TIMEOUT_MS, emptyList()) { s.search(q) })
                val p = guarded(RAWKUMA_TIMEOUT_MS, null) { s.browse(pageNum) } ?: return none
                SourcePage(visible(p.items), p.items.isNotEmpty())
            }
            else -> none
        }
    }

    /** A MangaPark/MangaKakalot entry for a title (tries each name), or null. */
    suspend fun findOnComix(names: List<String>): Manga? = findEnglish(names)

    private suspend fun findEnglish(names: List<String>): Manga? {
        for (name in names.filter { it.isNotBlank() }.distinct().take(3)) {
            val hits = runSuspendCatching { searchEnglish(name) }.getOrNull().orEmpty()
            val hit = hits.firstOrNull { sameTitle(name, it.title, it.altTitles) } ?: hits.firstOrNull()
            if (hit != null && names.any { sameTitle(it, hit.title, hit.altTitles) }) return hit
        }
        return runSuspendCatching { mangaPark?.find(names) }.getOrNull() ?: runSuspendCatching { kakaManga?.find(names) }.getOrNull()
    }

    /** The first source that has a title by one of [names]. Never throws. */
    suspend fun findAnywhere(names: List<String>): Manga? {
        suspend fun look(block: suspend () -> Manga?) = runSuspendCatching { withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { block() } }.getOrNull()
        // MangaPark and KakaManga are covered by findEnglish (search first, then direct lookup).
        return look { findEnglish(names) }
            ?: sources.list.filter { it.id != "mp" && it.id != "kk" }.firstNotNullOfOrNull { s -> look { s.find(names) } }
    }

    /** Every chapter of [manga] on every source, all languages. Fails only if every source fails. */
    suspend fun mergedChapters(manga: Manga): List<MangaChapter> =
        mergedCache[manga.id] ?: mergedFlight.get(manga.id) { mergedChaptersFlow(manga).last().chapters }

    /**
     * The merge as it grows: the opened source first, then each other source as its lookup and chapters arrive.
     * The last emission is what [mergedChapters] returns; throws if the opened source failed and nothing was found.
     */
    fun mergedChaptersFlow(manga: Manga): Flow<MergeProgress> {
        mergedCache[manga.id]?.let { return flowOf(MergeProgress(it, 1, 1)) }
        return flow {
            val names = listOf(manga.title) + manga.altTitles.filter { n -> n.count(Char::isLetterOrDigit) >= 5 }
            val knownIds = ConcurrentHashMap.newKeySet<String>().apply { add(manga.id) }
            val asked = sources.list.filter { it.accepts(manga) && !manga.id.startsWith("${it.id}:") }
            val prefixes = asked.map { "${it.id}:" }
            if (store != null && !pruned.get()) scope.launch { runSuspendCatching { store.prune(now()) }.onSuccess { pruned.set(true) } }
            // Stale-while-revalidate: show the lists remembered from an earlier run at once, the real merge follows.
            storedParts(manga.id, prefixes)?.let { emit(MergeProgress(it, 0, 1 + asked.size)) }
            // A lookup that threw or timed out (429, offline) must not pin a partial merge; one that found nothing may.
            val threw = AtomicBoolean(false)
            fun other(source: MangaSource): suspend () -> List<MangaChapter> = {
                val prefix = "${source.id}:"
                val decision = store?.let { runSuspendCatching { linkDecision(it.link(manga.id, prefix), now()) }.getOrNull() } ?: LinkDecision.Search
                val id = when (decision) {
                    is LinkDecision.Use -> decision.id
                    LinkDecision.SkipMiss -> null
                    LinkDecision.Search -> {
                        // Shared per source+title, so Detail and Reader do not each send their own lookup burst.
                        // null = timed out, Result failure = threw: neither is stored as "no match".
                        val r = withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { runSuspendCatching { findFlight.get("$prefix${manga.id}") { tracked(source.id, LOOKUP_TIMEOUT_MS) { source.find(names) } } } }
                        if (r == null || r.isFailure) threw.set(true)
                        val m = r?.getOrNull()
                        if (r != null && r.isSuccess) {
                            runSuspendCatching { store?.putLink(MangaSourceLinkEntity(manga.id, prefix, m?.id, now())) }
                        }
                        m?.id
                    }
                }
                if (id == null) emptyList() else {
                    knownIds += id
                    val r = runSuspendCatching { withTimeoutOrNull(OTHER_CHAPTERS_TIMEOUT_MS) { chapters(id) } }
                    // A linked title that now answers empty, or is gone (404), was a wrong or removed match; a timeout or
                    // an offline failure says nothing about the link.
                    if (decision is LinkDecision.Use && (r.getOrNull()?.isEmpty() == true || r.exceptionOrNull()?.isGone() == true)) {
                        runSuspendCatching { store?.deleteLink(manga.id, prefix) }
                    }
                    r.getOrThrow().orEmpty()
                }
            }
            val others = asked.map(::other)
            val primary: suspend () -> List<MangaChapter> = {
                ownChapterCache[manga.id] ?: (withTimeoutOrNull(PRIMARY_CHAPTERS_TIMEOUT_MS) { chapters(manga.id) }
                    ?: throw java.io.IOException("Chapters unavailable")).also { if (it.isNotEmpty()) ownChapterCache[manga.id] = it }
            }
            var last: MergeProgress? = null
            emitAll(progressiveMerge(primary, others).onEach { last = it })
            val done = checkNotNull(last)
            if (done.chapters.isNotEmpty()) { if (!threw.get()) mergedCache[manga.id] = done.chapters; return@flow }
            // Nothing yet: actively discover alternatives by title.
            val altNames = (listOf(manga.title) + manga.altTitles).filter { it.isNotBlank() }.distinct()
            val alts = findAlternatives(altNames, manga).filter { it.id !in knownIds }
            if (alts.isNotEmpty()) {
                val extra = coroutineScope {
                    alts.map { m -> async { runSuspendCatching { withTimeoutOrNull(OTHER_CHAPTERS_TIMEOUT_MS) { chapters(m.id) }.orEmpty() } } }
                        .awaitAll().flatMap { it.getOrDefault(emptyList()) }
                }
                if (extra.isNotEmpty()) {
                    if (!threw.get()) mergedCache[manga.id] = extra
                    emit(MergeProgress(extra, done.total, done.total))
                    return@flow
                }
            }
            done.primaryError?.let { throw it }
            if (!threw.get()) mergedCache[manga.id] = done.chapters
        }
    }

    /** Remembered lists of [mangaId] and its linked sources, for the first paint; null when there is nothing. */
    private suspend fun storedParts(mangaId: String, prefixes: List<String>): List<MangaChapter>? {
        val st = store ?: return null
        return runSuspendCatching { withContext(Dispatchers.Default) {
            val ids = listOf(mangaId) + prefixes.mapNotNull { (linkDecision(st.link(mangaId, it), now()) as? LinkDecision.Use)?.id }
            ids.flatMap { id -> st.chapters(id)?.takeIf { chaptersUsable(it.fetchedAt, now()) }?.let { decodeChapters(it.json) }.orEmpty() }
        } }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun clearHttpCache() { runCatching { httpCache?.evictAll() } }

    /** Forgets what is known about [mangaId]; returns once the stored copy is gone, so a retry cannot read it back. */
    suspend fun clearMerged(mangaId: String) {
        clearHttpCache()
        store?.let { runSuspendCatching { it.forget(mangaId) } }
        mergedCache.remove(mangaId)
        ownChapterCache.remove(mangaId)
    }

    /** The merged list when it is already known, so a reopened title shows at once. */
    fun cachedMerged(mangaId: String): List<MangaChapter>? = mergedCache[mangaId]

    private suspend fun findAlternatives(names: List<String>, manga: Manga): List<Manga> = coroutineScope {
        val lookups = sources.list.filter { it.accepts(manga) }
        if (lookups.isEmpty()) return@coroutineScope emptyList()
        lookups.map { s -> async { runSuspendCatching { withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { s.find(names) } }.getOrNull() } }
            .awaitAll().filterNotNull().distinctBy { it.id }
    }

    /** The source owning [anyId]; a killed one is never contacted (downloaded pages open before this is reached). */
    private fun liveSource(anyId: String): MangaSource {
        val s = sources.forId(anyId) ?: throw mangaNotFound()
        if (!sources.isEnabled(s.id)) throw UiTextException(UiText(R.string.manga_source_disabled))
        return s
    }

    suspend fun detail(id: String): Manga = detailFlight.get(id) { loadDetail(id) }

    private suspend fun loadDetail(id: String): Manga {
        return liveSource(id).detail(id)
    }

    /** Stored list of any usable age, never touches the network; null when nothing usable is stored. */
    suspend fun cachedChapters(id: String): List<MangaChapter>? {
        val st = store ?: return null
        return runSuspendCatching { st.chapters(id) }.getOrNull()
            ?.takeIf { chaptersUsable(it.fetchedAt, now()) }?.let { decodeChapters(it.json) }
    }

    /** [fresh] skips the "stored list is recent" shortcut, for callers that look for a chapter that may be new. */
    suspend fun chapters(id: String, fresh: Boolean = false): List<MangaChapter> =
        chaptersFlight.get(if (fresh) "$id#fresh" else id) { cachedOrLoad(id, fresh) }

    /** Fresh stored list: no network. Otherwise fetch and store; if the fetch throws, a stored list of any usable age beats an error. */
    private suspend fun cachedOrLoad(id: String, fresh: Boolean): List<MangaChapter> {
        val st = store ?: return loadChapters(id)
        val saved = runSuspendCatching { st.chapters(id) }.getOrNull()?.takeIf { chaptersUsable(it.fetchedAt, now()) }
        val savedList = saved?.let { decodeChapters(it.json) }
        if (!fresh && saved != null && savedList != null && chaptersFresh(saved.fetchedAt, now())) return savedList
        val loaded = runSuspendCatching { loadChapters(id) }.getOrElse { e -> return savedList ?: throw e }
        if (loaded.isNotEmpty()) encodeChapters(loaded)?.let { runSuspendCatching { st.putChapters(MangaChapterCacheEntity(id, it, now())) } }
        return loaded
    }

    private suspend fun loadChapters(id: String): List<MangaChapter> {
        return sources.forId(id)?.let { liveSource(id).let { s -> tracked(s.id, PRIMARY_CHAPTERS_TIMEOUT_MS) { s.chapters(id) } } }.orEmpty()
    }

    /** Release feed (best-effort). Comix removed; returns cached/empty if unavailable. */
    suspend fun latestOngoingChapters(limit: Int = 100): List<MangaRelease> {
        val cached = releaseCache?.takeIf { now() - it.first < RELEASES_TTL_MS }
        if (cached != null) return cached.second
        // No Comix feed; keep notifications non-fatal.
        val releases = emptyList<MangaRelease>()
        releaseCache = now() to releases
        return releases
    }

    suspend fun pages(chapterId: String, dataSaver: Boolean = false, forceRefresh: Boolean = false): List<String> =
        if (forceRefresh) loadPages(chapterId) else pagesFlight.get(chapterId) { loadPages(chapterId) }

    private suspend fun loadPages(chapterId: String): List<String> {
        return sources.forId(chapterId)
            ?.let { liveSource(chapterId).let { s -> tracked(s.id) { s.pages(chapterId) } } }
            .orEmpty()
            .filter { it.isNotBlank() }
    }

    /**
     * Loads pages for [chapterId]; if the primary source fails or returns empty (e.g. 502/timeout),
     * automatically tries alternate sources in [knownChapters] that carry the same chapter number.
     */
    suspend fun pagesWithFallback(
        mangaId: String,
        chapterId: String,
        knownChapters: List<MangaChapter> = emptyList(),
        /** True when the title was opened from one Explore source chip: never read the chapter from another source. */
        sameSourceOnly: Boolean = false,
    ): List<String> {
        val primaryErr = try {
            val direct = pages(chapterId)
            if (direct.isNotEmpty()) return direct
            java.io.IOException("No readable pages for $chapterId")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        if (sameSourceOnly) throw primaryErr
        val pool = (knownChapters + mergedCache[mangaId].orEmpty() + ownChapterCache[mangaId].orEmpty()).distinctBy { it.id }
        val target = pool.firstOrNull { it.id == chapterId }
        val targetNum = target?.let(::numberKey) ?: throw primaryErr
        val primaryPrefix = chapterId.substringBefore(':', "")
        val alts = pool.filter { c ->
            c.id != chapterId &&
                c.externalUrl == null &&
                c.pages > 0 &&
                c.id.substringBefore(':', "") != primaryPrefix &&
                numberKey(c) == targetNum
        }
        for (alt in alts) {
            val loaded = try {
                pages(alt.id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (loaded.isNotEmpty()) return loaded
        }
        throw primaryErr
    }

    /** Aggregated genre list from all anime/manga sources used by FuwaStream (deduped, cleaned). */
    suspend fun tags(): List<MangaTag> = mangaGenresFromAllSources()
        .filter { mature() || !isMatureAnimeGenre(it) }
        .map { name -> MangaTag(id = name, name = name, group = "genre") }

    /**
     * Runs a source call and reports its outcome in [scope], off the caller's path (see [sourceOutcome]). A call longer than
     * [timeoutMs] is cut and counts as a failure; the caller sees an IOException unless it was cancelled from outside.
     */
    private suspend fun <T> tracked(sourceId: String, timeoutMs: Long? = null, block: suspend () -> T): T {
        val r = try {
            Result.success(if (timeoutMs == null) block() else withTimeout(timeoutMs) { block() })
        } catch (e: TimeoutCancellationException) {
            report(sourceId, Result.failure<T>(e))
            if (!currentCoroutineContext().isActive) throw e
            throw java.io.IOException("Source timed out", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
        report(sourceId, r)
        return r.getOrThrow()
    }

    private fun report(sourceId: String, r: Result<*>) {
        val ok = sourceOutcome(r, isOnline()) ?: return
        scope.launch { runSuspendCatching { onOutcome(sourceId, ok) } }
    }

    private companion object {
        /** English first, then raw Japanese, so a title keeps its translated entry. */
        val SEARCH_RANK = listOf("mp", "kk", "rk", "sh", "km", "wt")
        const val PAGE_SIZE = 30
        const val LOOKUP_TIMEOUT_MS = 8_000L
        /** Indonesian sources answer fast or not at all; don't let one hold the others' results back. */
        const val ID_TIMEOUT_MS = 8_000L
        const val OTHER_CHAPTERS_TIMEOUT_MS = 15_000L
        const val PRIMARY_CHAPTERS_TIMEOUT_MS = 20_000L
        const val EN_TIMEOUT_MS = 20_000L
        /** Cloudflare sometimes stalls Rawkuma; never hold the other sources' results for it. */
        const val RAWKUMA_TIMEOUT_MS = 12_000L
        const val RELEASES_TTL_MS = 30 * 60_000L
    }
}

/**
 * What one source call says about the source: true worked, false broke, null says nothing. Offline or an unresolvable host
 * is the phone, not the source; an empty chapter or page list means the parser broke; a search with no hit is neutral.
 */
internal fun sourceOutcome(r: Result<Any?>, online: Boolean): Boolean? {
    r.exceptionOrNull()?.let { return if (!online || it is java.net.UnknownHostException) null else false }
    val v = r.getOrNull()
    return when {
        v == null -> null
        v is Collection<*> && v.isEmpty() -> false
        else -> true
    }
}
