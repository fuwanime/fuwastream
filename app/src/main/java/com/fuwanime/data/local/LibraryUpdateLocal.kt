package com.fuwanime.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.fuwanime.util.epochDay
import java.util.TimeZone
import kotlinx.coroutines.flow.Flow

/**
 * One new episode or chapter found by an update worker. [id] is "ANIME:<episodeId or animeId:number>" or
 * "MANGA:<chapterId>"; [label] is the number as shown ("12.5"). Derived from update checks, so not backed up.
 */
@Entity(tableName = "library_update")
data class LibraryUpdateEntity(
    @PrimaryKey val id: String,
    val mediaType: String,
    val contentId: String,
    val title: String,
    val poster: String,
    val label: String,
    val number: Double,
    val foundAt: Long,
    val seen: Boolean,
)

@Dao
interface LibraryUpdateDao {
    @Query("SELECT * FROM library_update ORDER BY foundAt DESC")
    fun observeAll(): Flow<List<LibraryUpdateEntity>>

    @Query("SELECT COUNT(*) FROM library_update WHERE seen = 0")
    fun observeUnseenCount(): Flow<Int>

    /** Rows discovered after [since]; the daily digest reads this instead of hitting the network. */
    @Query("SELECT * FROM library_update WHERE foundAt > :since ORDER BY foundAt DESC")
    suspend fun since(since: Long): List<LibraryUpdateEntity>

    /** IGNORE so a row found again keeps its seen flag. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(rows: List<LibraryUpdateEntity>)

    @Query("DELETE FROM library_update WHERE id NOT IN (SELECT id FROM library_update ORDER BY foundAt DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Query("UPDATE library_update SET seen = 1 WHERE seen = 0")
    suspend fun markAllSeen()

    @Query("DELETE FROM library_update")
    suspend fun clear()
}

/** [rows] (newest first) grouped by local day (the key is the epoch day), newest day first. */
fun groupUpdatesByDay(rows: List<LibraryUpdateEntity>, tz: TimeZone = TimeZone.getDefault()): List<Pair<Int, List<LibraryUpdateEntity>>> =
    rows.groupBy { epochDay(it.foundAt, tz) }.entries.sortedByDescending { it.key }.map { it.key to it.value }
