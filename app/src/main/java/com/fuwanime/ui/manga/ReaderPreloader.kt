package com.fuwanime.ui.manga

import android.content.Context
import coil3.decode.BlackholeDecoder
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.fuwanime.data.manga.mangaPageCandidates

/** Pages to warm ahead of the reader: 3 normally, 1 on low-RAM devices. */
internal fun preloadAhead(lowRam: Boolean): Int = if (lowRam) 1 else 3

/**
 * Page indices that exist in the [ahead] pages starting at `current+first`. The pager already loads `current+1`
 * (beyondViewportPageCount = 1), so it starts at 2 to avoid downloading the same page twice.
 */
internal fun preloadIndices(current: Int, pageCount: Int, ahead: Int, first: Int = 1): List<Int> =
    (current + first until current + first + ahead).filter { it in 0 until pageCount }

/** The next chapter's page list is worth fetching once the reader is within 3 pages of the end. */
internal fun shouldPrefetchNext(current: Int, pageCount: Int, hasNext: Boolean): Boolean =
    hasNext && pageCount > 0 && current >= pageCount - 3

/** Network URL of the first candidate of a logical page, or null for local files (translated or downloaded pages). */
internal fun preloadUrl(page: String): String? =
    mangaPageCandidates(page).firstOrNull()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

/** Pager mode only (webtoon relies on the lazy list cache window); keeps a sliding window of disk-only preloads; [enqueue] returns a cancel handle. */
internal class ReaderPreloader(
    private val ahead: Int,
    private val enabled: () -> Boolean,
    private val enqueue: (String) -> () -> Unit,
) {
    private val active = HashMap<Int, () -> Unit>()

    fun update(pages: List<String>, current: Int, first: Int = 2) {
        if (!enabled()) return cancelAll()
        val want = preloadIndices(current, pages.size, ahead, first).toSet()
        active.keys.filter { it !in want }.forEach { active.remove(it)?.invoke() }
        want.filter { it !in active }.forEach { i -> preloadUrl(pages[i])?.let { active[i] = enqueue(it) } }
    }

    /** Warms the first [count] pages of another chapter (not tracked, so a chapter switch does not cancel it). */
    fun warm(pages: List<String>, count: Int = 2) {
        if (!enabled()) return
        pages.take(count).mapNotNull(::preloadUrl).forEach { enqueue(it) }
    }

    fun cancelAll() {
        active.values.forEach { it() }
        active.clear()
    }
}

/** Disk-only: no memory entry (size would not match the displayed request) and no decode. */
internal fun preloadRequest(ctx: Context, url: String): ImageRequest =
    readerImageRequest(ctx, url).newBuilder()
        .memoryCachePolicy(CachePolicy.DISABLED)
        .decoderFactory(BlackholeDecoder.Factory())
        .build()
