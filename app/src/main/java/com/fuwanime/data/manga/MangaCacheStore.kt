package com.fuwanime.data.manga

import com.fuwanime.data.local.MangaCacheDao
import com.fuwanime.data.local.MangaChapterCacheEntity
import com.fuwanime.data.local.MangaSourceLinkEntity
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

private const val DAY_MS = 24 * 60 * 60 * 1000L

/** Stale-while-revalidate windows and caps for the Room cache (ms and row counts). */
internal object MangaCachePolicy {
    const val LINK_MISS_TTL = DAY_MS
    const val LINK_MAX_AGE = 90 * DAY_MS
    const val CHAPTERS_FRESH = 10 * 60 * 1000L
    const val CHAPTERS_MAX_AGE = 7 * DAY_MS
    const val MAX_JSON_CHARS = 400_000 // chars, not bytes: CJK titles are 3 bytes each and a Room row must stay under 2 MB
    const val MAX_TITLES = 300
    const val MAX_LISTS = 300
}

internal sealed interface LinkDecision {
    /** Matched before: use [id] now (an empty list later drops the link). */
    data class Use(val id: String) : LinkDecision
    /** Searched lately and found nothing: do not search again yet. */
    data object SkipMiss : LinkDecision
    data object Search : LinkDecision
}

internal fun linkDecision(link: MangaSourceLinkEntity?, now: Long): LinkDecision {
    if (link == null) return LinkDecision.Search
    val age = now - link.foundAt
    val id = link.foundId
    return when {
        id != null && age in 0..MangaCachePolicy.LINK_MAX_AGE -> LinkDecision.Use(id)
        id == null && age in 0..MangaCachePolicy.LINK_MISS_TTL -> LinkDecision.SkipMiss
        else -> LinkDecision.Search
    }
}

/** Chapters younger than this need no network. */
internal fun chaptersFresh(fetchedAt: Long, now: Long) = now - fetchedAt in 0..MangaCachePolicy.CHAPTERS_FRESH

/** Chapters up to this age may be shown while a refresh runs. */
internal fun chaptersUsable(fetchedAt: Long, now: Long) = now - fetchedAt in 0..MangaCachePolicy.CHAPTERS_MAX_AGE

interface MangaCacheStore {
    suspend fun link(mangaId: String, source: String): MangaSourceLinkEntity?
    suspend fun putLink(e: MangaSourceLinkEntity)
    suspend fun deleteLink(mangaId: String, source: String)
    suspend fun chapters(sourceMangaId: String): MangaChapterCacheEntity?
    suspend fun putChapters(e: MangaChapterCacheEntity)
    suspend fun forget(mangaId: String)
    suspend fun prune(now: Long)
}

class RoomMangaCacheStore(private val dao: MangaCacheDao) : MangaCacheStore {
    override suspend fun link(mangaId: String, source: String) = dao.link(mangaId, source)
    override suspend fun putLink(e: MangaSourceLinkEntity) = dao.putLink(e)
    override suspend fun deleteLink(mangaId: String, source: String) = dao.deleteLink(mangaId, source)
    override suspend fun chapters(sourceMangaId: String) = dao.chapters(sourceMangaId)
    override suspend fun putChapters(e: MangaChapterCacheEntity) = dao.putChapters(e)
    override suspend fun forget(mangaId: String) = dao.forget(mangaId)
    override suspend fun prune(now: Long) {
        dao.pruneLinks(now - MangaCachePolicy.LINK_MAX_AGE, MangaCachePolicy.MAX_TITLES)
        dao.pruneChapters(now - MangaCachePolicy.CHAPTERS_MAX_AGE, MangaCachePolicy.MAX_LISTS)
    }
}

private val chapterListAdapter = Moshi.Builder().build()
    .adapter<List<MangaChapter>>(Types.newParameterizedType(List::class.java, MangaChapter::class.java))

/** Null when the list is too big for one Room row. */
internal fun encodeChapters(list: List<MangaChapter>): String? =
    chapterListAdapter.toJson(list).takeIf { it.length <= MangaCachePolicy.MAX_JSON_CHARS }

internal fun decodeChapters(json: String): List<MangaChapter>? = runCatching { chapterListAdapter.fromJson(json) }.getOrNull()

/** A source answered 404/410 for a stored link: the title is gone or renamed. Unlike a timeout or offline failure. */
internal fun Throwable.isGone(): Boolean =
    (this is retrofit2.HttpException && (code() == 404 || code() == 410)) || message?.contains(Regex("HTTP (404|410)\\b")) == true
