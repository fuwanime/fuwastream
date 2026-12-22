package com.fuwanime.data.community

import android.content.Context
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types

@JsonClass(generateAdapter = true)
data class PublishedRef(val id: String, val slug: String)

/** JSON codec for the local-list → published-list map (SharedPreferences value, testable off-device). */
object PublishedListsCodec {
    private val type = Types.newParameterizedType(Map::class.java, String::class.java, PublishedRef::class.java)
    private val adapter = Moshi.Builder().build().adapter<Map<String, PublishedRef>>(type)

    fun encode(map: Map<Long, PublishedRef>): String =
        adapter.toJson(map.mapKeys { (key, _) -> key.toString() })

    fun decode(raw: String?): Map<Long, PublishedRef> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            adapter.fromJson(raw).orEmpty()
                .mapNotNull { (key, value) -> key.toLongOrNull()?.let { it to value } }
                .toMap()
        }.getOrDefault(emptyMap())
    }
}

/** Device-local memory of which local collection list was published as which community list. */
class PublishedListsStore(context: Context) {
    private val prefs = context.getSharedPreferences("community_published", Context.MODE_PRIVATE)

    fun get(localListId: Long): PublishedRef? = all()[localListId]

    fun all(): Map<Long, PublishedRef> = PublishedListsCodec.decode(prefs.getString(KEY, null))

    fun put(localListId: Long, ref: PublishedRef) {
        val map = all().toMutableMap()
        map[localListId] = ref
        prefs.edit().putString(KEY, PublishedListsCodec.encode(map)).apply()
    }

    fun remove(localListId: Long) {
        val map = all().toMutableMap()
        if (map.remove(localListId) != null) {
            prefs.edit().putString(KEY, PublishedListsCodec.encode(map)).apply()
        }
    }

    private companion object {
        const val KEY = "published_refs"
    }
}
