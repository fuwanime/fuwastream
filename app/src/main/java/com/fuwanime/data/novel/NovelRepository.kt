package com.fuwanime.data.novel

import com.fuwanime.data.IncognitoGate
import com.fuwanime.data.NeverIncognito
import com.fuwanime.data.shouldRecord
import com.fuwanime.data.local.NovelProgressDao
import com.fuwanime.data.local.NovelProgressEntity
import kotlinx.coroutines.flow.Flow
import okhttp3.OkHttpClient

/** Bridges the light-novel scraper to local progress storage. */
class NovelRepository(
    client: OkHttpClient,
    private val progressDao: NovelProgressDao,
    base: () -> String = { NovelSource.BASE },
    /** Maintainer kill switch ("nv"): a disabled source lists nothing; chapters already open still load. */
    private val enabled: () -> Boolean = { true },
    private val incognito: IncognitoGate = NeverIncognito,
) {

    private val source = NovelSource(client, base)

    suspend fun browse(page: Int = 1): List<Novel> = if (enabled()) source.browse(page) else emptyList()
    suspend fun search(query: String): List<Novel> = if (enabled()) source.search(query) else emptyList()
    suspend fun detail(slug: String): Novel = source.detail(slug)
    suspend fun chapters(slug: String): List<NovelChapter> = source.chapters(slug)
    suspend fun chapterText(slug: String, number: Int): String = source.chapterText(slug, number)

    val progress: Flow<List<NovelProgressEntity>> = progressDao.observeAll()
    fun progressFor(slug: String): Flow<NovelProgressEntity?> = progressDao.observe(slug)

    suspend fun saveProgress(novel: Novel, chapter: NovelChapter) {
        if (!shouldRecord(incognito())) return
        progressDao.upsert(
            NovelProgressEntity(
                slug = novel.slug,
                title = novel.title,
                cover = novel.cover,
                chapterNumber = chapter.number,
                chapterTitle = chapter.title,
            ),
        )
    }

    suspend fun removeProgress(slug: String) = progressDao.delete(slug)
}
