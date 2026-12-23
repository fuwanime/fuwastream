package com.fuwanime.data.manga

import com.fuwanime.util.runSuspendCatching
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Search hits so far. [complete] once every source has answered or run out of time; [hasMore] says another page may follow. */
data class MangaSearchProgress(val items: List<Manga>, val complete: Boolean, val hasMore: Boolean = false)

/** How long the first hits wait for other sources, so sources that answer together are shown together in rank order. */
internal const val SEARCH_SETTLE_MS = 250L

/**
 * Asks every one of [sources] (best rank first) at once and emits the list as it grows. A title keeps the place, name and cover it
 * was first shown with, and later hits go below it, so nothing moves under the user's finger. When a better ranked
 * source turns out to have a shown title, only the entry's id and details change to that source's: history and
 * favourites are stored per id, so the final ids must not depend on which source was fastest.
 * A source that throws counts as answered with no hits.
 */
internal fun growingSearch(sources: List<suspend () -> List<Manga>>, settleMs: Long = SEARCH_SETTLE_MS): Flow<MangaSearchProgress> = channelFlow {
    val answers = Channel<Pair<Int, List<Manga>>>(Channel.UNLIMITED)
    val jobs = sources.mapIndexed { rank, search -> launch { answers.send(rank to runSuspendCatching { search() }.getOrDefault(emptyList())) } }
    val hits = SearchHits()
    var left = sources.size
    while (left > 0) {
        val batch = arrayListOf(answers.receive())
        if (hits.isEmpty() && batch[0].second.isNotEmpty()) withTimeoutOrNull(settleMs) { jobs.joinAll() }
        while (true) batch += answers.tryReceive().getOrNull() ?: break
        left -= batch.size
        var changed = false
        batch.sortedBy { it.first }.forEach { (rank, items) -> items.forEach { if (hits.add(it, rank)) changed = true } }
        if (changed && left > 0) send(MangaSearchProgress(hits.toList(), complete = false))
    }
    send(MangaSearchProgress(hits.toList(), complete = true))
}

/** The list being shown, one slot per title. */
private class SearchHits {
    private val index = TitleIndex()
    private val items = ArrayList<Manga>()
    private val ranks = ArrayList<Int>()

    fun isEmpty() = items.isEmpty()
    fun toList(): List<Manga> = items.toList()

    /** True when the list changed. */
    fun add(m: Manga, rank: Int): Boolean {
        val slot = index.find(m)
        if (slot == null) {
            index.add(m, items.size)
            items += m
            ranks += rank
            return true
        }
        if (ranks[slot] <= rank) return false
        val shown = items[slot]
        items[slot] = m.copy(
            title = shown.title,
            coverUrl = shown.coverUrl ?: m.coverUrl,
            altTitles = (m.altTitles + m.title + shown.altTitles).distinct(),
        )
        ranks[slot] = rank
        index.add(m, slot)
        return true
    }
}
