package com.fuwanime.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.flow.Flow

/** Levelling rows belong to a scope: the device's guest profile, or one signed-in account. */
const val PROFILE_OWNER_GUEST = "guest"

/** Owner key for levelling rows: "guest" when signed out, "acc:<userId>" for a signed-in account. */
fun profileOwnerFor(accountUserId: String?): String =
    accountUserId?.takeIf { it.isNotBlank() }?.let { "acc:$it" } ?: PROFILE_OWNER_GUEST

/** One profile row per owner. An empty [name] means "show the default name". */
@Entity(tableName = "user_profile", primaryKeys = ["owner"])
@JsonClass(generateAdapter = true)
data class ProfileEntity(val name: String, val xp: Long, val equippedBorder: String?, val owner: String = PROFILE_OWNER_GUEST)

/** Progress of one quest per owner. Progress itself lives here only; the profile row keeps no quest counters. */
@Entity(tableName = "quest_progress", primaryKeys = ["owner", "id"])
@JsonClass(generateAdapter = true)
data class QuestEntity(val id: String, val progress: Int, val claimed: Int, val owner: String = PROFILE_OWNER_GUEST)

/** Items (episode or chapter ids) that already counted towards a quest per owner, so each counts once. */
@Entity(tableName = "counted_items", primaryKeys = ["owner", "key"])
@JsonClass(generateAdapter = true)
data class CountedEntity(val key: String, val owner: String = PROFILE_OWNER_GUEST)

@Entity(tableName = "unlocked_borders", primaryKeys = ["owner", "id"])
@JsonClass(generateAdapter = true)
data class BorderEntity(val id: String, val owner: String = PROFILE_OWNER_GUEST)

@Dao
interface ProfileDao {
    @Query("SELECT * FROM user_profile WHERE owner = :owner")
    fun observeProfile(owner: String): Flow<ProfileEntity?>

    @Query("INSERT OR IGNORE INTO user_profile(owner, name, xp, equippedBorder) VALUES(:owner, '', 0, NULL)")
    suspend fun ensureProfile(owner: String)

    @Query("SELECT xp FROM user_profile WHERE owner = :owner")
    suspend fun xp(owner: String): Long?

    @Query("UPDATE user_profile SET name = :name WHERE owner = :owner")
    suspend fun setName(owner: String, name: String)

    @Query("UPDATE user_profile SET xp = xp + :amount WHERE owner = :owner")
    suspend fun addXp(owner: String, amount: Long)

    @Query("UPDATE user_profile SET equippedBorder = :id WHERE owner = :owner")
    suspend fun setEquippedBorder(owner: String, id: String?)

    @Query("SELECT * FROM quest_progress WHERE owner = :owner")
    fun observeQuests(owner: String): Flow<List<QuestEntity>>

    @Query("INSERT OR IGNORE INTO quest_progress(owner, id, progress, claimed) VALUES(:owner, :id, 0, 0)")
    suspend fun ensureQuest(owner: String, id: String)

    /** Adds [by] to the quest, never past [cap]; a claimed quest stays frozen. */
    @Query("UPDATE quest_progress SET progress = MIN(progress + :by, :cap) WHERE owner = :owner AND id = :id AND claimed = 0")
    suspend fun bumpQuest(owner: String, id: String, by: Int, cap: Int)

    /** Returns the number of changed rows: 1 only for the first claim of a finished quest. */
    @Query("UPDATE quest_progress SET claimed = 1 WHERE owner = :owner AND id = :id AND claimed = 0 AND progress >= :target")
    suspend fun markClaimed(owner: String, id: String, target: Int): Int

    /** Returns -1 when [item] was already counted. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markCounted(item: CountedEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun grantBorder(border: BorderEntity)

    @Query("SELECT id FROM unlocked_borders WHERE owner = :owner")
    fun observeBorders(owner: String): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM unlocked_borders WHERE owner = :owner AND id = :id")
    suspend fun hasBorder(owner: String, id: String): Int

    @Query("SELECT * FROM user_profile WHERE owner = :owner")
    suspend fun profile(owner: String): ProfileEntity?

    @Query("SELECT * FROM quest_progress WHERE owner = :owner")
    suspend fun quests(owner: String): List<QuestEntity>

    @Query("SELECT * FROM counted_items WHERE owner = :owner")
    suspend fun allCounted(owner: String): List<CountedEntity>

    @Query("SELECT * FROM unlocked_borders WHERE owner = :owner")
    suspend fun allBorders(owner: String): List<BorderEntity>

    @Upsert
    suspend fun upsertProfile(entity: ProfileEntity)

    @Upsert
    suspend fun upsertQuests(entities: List<QuestEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCounted(items: List<CountedEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBorders(items: List<BorderEntity>)

    /** Wipes every owner's rows ("Hapus semua data"). */
    @Query("DELETE FROM user_profile")
    suspend fun clearProfile()

    @Query("DELETE FROM quest_progress")
    suspend fun clearQuests()

    @Query("DELETE FROM counted_items")
    suspend fun clearCounted()

    @Query("DELETE FROM unlocked_borders")
    suspend fun clearBorders()
}
