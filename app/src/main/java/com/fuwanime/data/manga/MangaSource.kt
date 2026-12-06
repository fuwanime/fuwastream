package com.fuwanime.data.manga

import com.fuwanime.R
import com.fuwanime.util.UiText
import com.fuwanime.util.UiTextException
import okhttp3.HttpUrl

/** One manga source. The repository routes by id prefix ("$id:") and merges across sources in registry order. */
interface MangaSource {
    /** "sh" | "km" | "wt" | "kk" | "mp" | "rk". Stored chapter ids, history and downloads carry this prefix, so it never changes. */
    val id: String

    /** Domains the source contacts (shown in the privacy table, tested against it). */
    val hosts: List<String>

    /** Domains that Indonesian ISP DNS may block; resolved over HTTPS. Empty for most sources. */
    val dohHosts: List<String> get() = emptyList()

    /** Extra headers for requests to [url] (the source's API or image CDN); empty when none apply. */
    fun requestHeaders(url: HttpUrl): Map<String, String> = emptyMap()

    suspend fun find(names: List<String>): Manga?
    suspend fun detail(id: String): Manga
    suspend fun chapters(id: String): List<MangaChapter>
    suspend fun pages(chapterId: String): List<String>

    /** false = do not use this source for [manga] (Rawkuma for Manhwa/Manhua). */
    fun accepts(manga: Manga): Boolean = true
}

/** The registry. [all] order is rank order and merge order; [enabled] is a hook for a future kill switch. */
class MangaSources(val all: List<MangaSource>, private val enabled: (String) -> Boolean = { true }) {
    /** Enabled sources, in rank order. */
    val list: List<MangaSource> get() = all.filter { enabled(it.id) }

    /** The source owning [anyId] (a manga or chapter id), enabled or not, so stored chapters still resolve. */
    fun forId(anyId: String): MangaSource? = all.firstOrNull { anyId.startsWith("${it.id}:") }

    /** 0 for the first source; lower wins when several sources have the same chapter. Unknown ids rank last. */
    fun rank(anyId: String): Int = all.indexOfFirst { anyId.startsWith("${it.id}:") }.let { if (it < 0) all.size else it }

    fun isEnabled(id: String): Boolean = enabled(id)

    /** Domains for [needsDoh]: every source's DoH hosts. */
    val dohDomains: Set<String> get() = all.flatMapTo(HashSet()) { it.dohHosts }
}

internal fun mangaNotFound() = UiTextException(UiText(R.string.manga_error_not_found))
