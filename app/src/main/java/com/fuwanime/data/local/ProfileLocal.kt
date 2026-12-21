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

/** Items (episode or chapter ids) that already counted, per owner, so each counts once in the profile statistics. */
@Entity(tableName = "counted_items", primaryKeys = ["owner", "key"])
@JsonClass(generateAdapter = true)
data class CountedEntity(val key: String, val owner: String = PROFILE_OWNER_GUEST)

/** Borders unlocked by something other than watch levels (Trakteer supporter, or kept from the old quest system). */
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

    /** Distinct episodes counted as watched for [owner]. */
    @Query("SELECT COUNT(*) FROM counted_items WHERE owner = :owner AND key LIKE 'ep:%'")
    fun observeEpisodeCount(owner: String): Flow<Int>

    /** Distinct chapters counted as read for [owner]. */
    @Query("SELECT COUNT(*) FROM counted_items WHERE owner = :owner AND key LIKE 'ch:%'")
    fun observeChapterCount(owner: String): Flow<Int>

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

    @Query("SELECT * FROM counted_items WHERE owner = :owner")
    suspend fun allCounted(owner: String): List<CountedEntity>

    @Query("SELECT * FROM unlocked_borders WHERE owner = :owner")
    suspend fun allBorders(owner: String): List<BorderEntity>

    @Upsert
    suspend fun upsertProfile(entity: ProfileEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCounted(items: List<CountedEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBorders(items: List<BorderEntity>)

    /** Wipes every owner's rows ("Hapus semua data"). */
    @Query("DELETE FROM user_profile")
    suspend fun clearProfile()

    @Query("DELETE FROM counted_items")
    suspend fun clearCounted()

    @Query("DELETE FROM unlocked_borders")
    suspend fun clearBorders()
}
