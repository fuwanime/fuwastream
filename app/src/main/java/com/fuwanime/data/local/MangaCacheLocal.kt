package com.fuwanime.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** Which title on another source matches [mangaId]; a null [foundId] means "searched, no match". Derived cache. */
@Entity(tableName = "manga_source_link", primaryKeys = ["mangaId", "source"])
data class MangaSourceLinkEntity(
    val mangaId: String,
    val source: String,
    val foundId: String?,
    val foundAt: Long,
)

/** One source's chapter list as Moshi JSON. Derived cache. */
@Entity(tableName = "manga_chapter_cache")
data class MangaChapterCacheEntity(
    @PrimaryKey val sourceMangaId: String,
    val json: String,
    val fetchedAt: Long,
)

@Dao
interface MangaCacheDao {
    @Query("SELECT * FROM manga_source_link WHERE mangaId = :mangaId AND source = :source")
    suspend fun link(mangaId: String, source: String): MangaSourceLinkEntity?

    @Upsert suspend fun putLink(e: MangaSourceLinkEntity)

    @Query("DELETE FROM manga_source_link WHERE mangaId = :mangaId AND source = :source")
    suspend fun deleteLink(mangaId: String, source: String)

    @Query("SELECT * FROM manga_chapter_cache WHERE sourceMangaId = :id")
    suspend fun chapters(id: String): MangaChapterCacheEntity?

    @Upsert suspend fun putChapters(e: MangaChapterCacheEntity)

    /** Drops the title's own list and the lists of its matched sources; call before [forgetLinks]. */
    @Query("DELETE FROM manga_chapter_cache WHERE sourceMangaId = :mangaId OR sourceMangaId IN (SELECT foundId FROM manga_source_link WHERE mangaId = :mangaId)")
    suspend fun forgetChapters(mangaId: String)

    @Query("DELETE FROM manga_source_link WHERE mangaId = :mangaId")
    suspend fun forgetLinks(mangaId: String)

    @Query("DELETE FROM manga_source_link WHERE foundAt < :linkCutoff OR mangaId NOT IN (SELECT mangaId FROM manga_source_link GROUP BY mangaId ORDER BY MAX(foundAt) DESC LIMIT :maxTitles)")
    suspend fun pruneLinks(linkCutoff: Long, maxTitles: Int)

    @Query("DELETE FROM manga_chapter_cache WHERE fetchedAt < :chapterCutoff OR sourceMangaId NOT IN (SELECT sourceMangaId FROM manga_chapter_cache ORDER BY fetchedAt DESC LIMIT :maxLists)")
    suspend fun pruneChapters(chapterCutoff: Long, maxLists: Int)

    @Query("DELETE FROM manga_source_link") suspend fun clearLinks()
    @Query("DELETE FROM manga_chapter_cache") suspend fun clearChapters()
}
