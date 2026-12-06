package com.fuwanime.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.flow.Flow

/** Last-read chapter of one light novel, so "Lanjut baca" can jump straight back in. */
@Entity(tableName = "novel_progress")
@JsonClass(generateAdapter = true)
data class NovelProgressEntity(
    @PrimaryKey val slug: String,
    val title: String,
    val cover: String = "",
    val chapterNumber: Int,
    val chapterTitle: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Dao
interface NovelProgressDao {
    @Query("SELECT * FROM novel_progress ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<NovelProgressEntity>>

    @Query("SELECT * FROM novel_progress WHERE slug = :slug")
    fun observe(slug: String): Flow<NovelProgressEntity?>

    @Upsert
    suspend fun upsert(entity: NovelProgressEntity)

    @Query("DELETE FROM novel_progress WHERE slug = :slug")
    suspend fun delete(slug: String)

    @Upsert
    suspend fun upsertAll(entities: List<NovelProgressEntity>)

    @Query("SELECT * FROM novel_progress")
    suspend fun all(): List<NovelProgressEntity>
}
