package com.fuwanime.desktop.store

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fuwanime.data.Anime
import com.fuwanime.data.DEFAULT_SOURCE_ORDER
import com.fuwanime.data.Episode
import com.fuwanime.data.backup.BackupTree
import com.fuwanime.data.backup.DESKTOP_SETTING_KEYS
import com.fuwanime.data.backup.TreeResult
import com.fuwanime.data.sourceOrder
import org.json.JSONArray
import org.json.JSONObject

/** One watched episode, with Android's field names so a backup carries it both ways. */
data class HistoryRow(
    val episodeId: String, val animeId: String, val animeTitle: String, val animePoster: String, val animeCover: String,
    val episodeNumber: String, val episodeTitle: String, val positionMs: Long, val durationMs: Long, val updatedAt: Long,
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    /** Same threshold as Android: the last 8% is credits. */
    val isFinished: Boolean get() = durationMs > 0 && positionMs >= durationMs * 0.92
}

data class FavoriteRow(val animeId: String, val title: String, val poster: String, val type: String, val year: String, val addedAt: Long)

enum class ImportResult { Done, TooNew, Invalid }

const val QUALITY_BEST = 1080
val QUALITY_CHOICES = listOf(1080, 720, 480, 360)
val LANGUAGES = listOf("", "id", "en", "ms", "zh-CN")

/**
 * History, favorites and settings, observable by the screens and saved on every change.
 * Sections of an imported backup that desktop does not use (manga, collections, profile, …) stay in the file as they are.
 */
class Library(private val store: StateStore, private val now: () -> Long = System::currentTimeMillis) {
    var tree by mutableStateOf(store.load())
        private set

    /** Local mutations (history, favorites, settings, import) notify the sync coordinator for auto sync. */
    var onChanged: (() -> Unit)? = null

    /** The screens always get the new state; a failed write (full disk, locked file) is retried by the next change. */
    private fun commit(next: BackupTree) {
        tree = next
        runCatching { store.save(next) }
        onChanged?.invoke()
    }

    // ---- history ----
    val history: List<HistoryRow>
        get() = tree.list("history").objects().mapNotNull { it.toHistory() }.sortedByDescending { it.updatedAt }

    fun historyOf(episodeId: String): HistoryRow? = history.firstOrNull { it.episodeId == episodeId }

    /** The newest unfinished episode per title: what "continue watching" offers. */
    fun continueWatching(limit: Int = 6): List<HistoryRow> =
        history.distinctBy { it.animeId }.filterNot { it.isFinished }.take(limit)

    fun watchedIds(animeId: String): Set<String> = history.filter { it.animeId == animeId && it.isFinished }.map { it.episodeId }.toSet()

    fun saveProgress(anime: Anime, episode: Episode, positionMs: Long, durationMs: Long) {
        if (durationMs <= 0) return
        val row = JSONObject()
            .put("episodeId", episode.id).put("animeId", anime.id).put("animeTitle", anime.title)
            .put("animePoster", anime.poster).put("animeCover", anime.cover)
            .put("episodeNumber", episode.number).put("episodeTitle", episode.title).put("episodeThumbnail", episode.thumbnail)
            .put("positionMs", positionMs).put("durationMs", durationMs).put("updatedAt", now())
        commit(tree.replaceList("history", tree.list("history").without("episodeId", episode.id).put(row)))
    }

    fun removeHistory(episodeId: String) = commit(tree.replaceList("history", tree.list("history").without("episodeId", episodeId)))
    fun clearHistory() = commit(tree.replaceList("history", JSONArray()))

    // ---- favorites ----
    val favorites: List<FavoriteRow>
        get() = tree.list("favorites").objects().mapNotNull { o ->
            val id = o.optString("animeId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            FavoriteRow(id, o.optString("title"), o.optString("poster"), o.optString("type"), o.optString("year"), o.optLong("addedAt"))
        }.sortedByDescending { it.addedAt }

    val favoriteIds: Set<String> get() = favorites.map { it.animeId }.toSet()

    fun toggleFavorite(anime: Anime) {
        val list = tree.list("favorites")
        val next = if (anime.id in favoriteIds) list.without("animeId", anime.id) else list.put(
            JSONObject().put("animeId", anime.id).put("title", anime.title).put("poster", anime.poster).put("cover", anime.cover)
                .put("type", anime.type).put("status", anime.status).put("year", anime.year).put("genres", anime.genres.joinToString(","))
                .put("addedAt", now()).put("collectionStatus", "PLANNED"),
        )
        commit(tree.replaceList("favorites", next))
    }

    fun removeFavorite(animeId: String) = commit(tree.replaceList("favorites", tree.list("favorites").without("animeId", animeId)))

    // ---- settings (the keys Android also understands) ----
    private val settings: Map<String, String> get() = tree.settings(DESKTOP_SETTING_KEYS)
    private fun set(key: String, type: String, value: String) = commit(tree.withSettings(mapOf(key to (type to value))))

    val hideMature: Boolean get() = settings["hide_mature"]?.toBooleanStrictOrNull() ?: true
    fun setHideMature(on: Boolean) = set("hide_mature", "boolean", on.toString())

    val autoPlayNext: Boolean get() = settings["auto_play_next"]?.toBooleanStrictOrNull() ?: true
    fun setAutoPlayNext(on: Boolean) = set("auto_play_next", "boolean", on.toString())

    val order: List<String> get() = sourceOrder(settings["source_order"])
    fun setOrder(order: List<String>) = set("source_order", "string", order.joinToString(","))
    fun resetOrder() = setOrder(DEFAULT_SOURCE_ORDER)

    /** The height playback aims for: the best there is unless the user picked a fixed one. */
    val preferredQuality: Int
        get() = if (settings["quality_mode"] == "manual") settings["preferred_quality"]?.toIntOrNull() ?: QUALITY_BEST else QUALITY_BEST

    fun setPreferredQuality(height: Int) {
        val best = height >= QUALITY_BEST
        commit(tree.withSettings(mapOf("quality_mode" to ("string" to if (best) "best" else "manual"), "preferred_quality" to ("int" to height.toString()))))
    }

    // ---- desktop-only block (never exported) ----
    /** "" follows the system; otherwise a language tag from [LANGUAGES]. */
    val language: String get() = tree.obj(DESKTOP)?.optString("language").orEmpty()
    fun setLanguage(tag: String) = commit(tree.replaceObj(DESKTOP, (tree.obj(DESKTOP) ?: JSONObject()).put("language", tag)))

    // ---- cloud sync ----
    fun rawFavorites(): List<JSONObject> = tree.list("favorites").objects()
    fun rawHistory(): List<JSONObject> = tree.list("history").objects()
    fun rawSettings(): List<JSONObject> = tree.list("settings").objects()

    /** Merges cloud records and removes remote tombstones in one atomic save. */
    fun applyCloudSync(
        favorites: List<JSONObject>,
        history: List<JSONObject>,
        settings: List<JSONObject>,
        deletedFavorites: Set<String>,
        deletedHistory: Set<String>,
    ) {
        var next = tree
        if (history.isNotEmpty() || deletedHistory.isNotEmpty()) {
            var merged = if (history.isNotEmpty()) {
                mergeBy("episodeId", next.list("history"), JSONArray(history)) { a, b ->
                    if (b.optLong("updatedAt") > a.optLong("updatedAt")) b else a
                }
            } else next.list("history")
            if (deletedHistory.isNotEmpty()) {
                merged = JSONArray().also { out ->
                    for (o in merged.objects()) if (o.optString("episodeId") !in deletedHistory) out.put(o)
                }
            }
            next = next.replaceList("history", merged)
        }
        if (favorites.isNotEmpty() || deletedFavorites.isNotEmpty()) {
            var merged = if (favorites.isNotEmpty()) {
                mergeBy("animeId", next.list("favorites"), JSONArray(favorites)) { a, _ -> a }
            } else next.list("favorites")
            if (deletedFavorites.isNotEmpty()) {
                merged = JSONArray().also { out ->
                    for (o in merged.objects()) if (o.optString("animeId") !in deletedFavorites) out.put(o)
                }
            }
            next = next.replaceList("favorites", merged)
        }
        if (settings.isNotEmpty()) {
            next = next.replaceList("settings", mergeBy("key", next.list("settings"), JSONArray(settings)) { _, theirs -> theirs })
        }
        commit(next)
    }

    // ---- backup ----
    /** A file Android can restore: everything except desktop's own block. */
    fun exportJson(): String = tree.without(DESKTOP).replaceRaw("createdAt", now()).toJson()

    /**
     * Merges a backup into this computer's state: per episode the newer progress wins, favorites are united,
     * the file's settings win key by key, and sections desktop does not use are taken from the file.
     */
    fun importJson(json: String): ImportResult {
        val incoming = when (val r = BackupTree.parse(json)) {
            is TreeResult.Ok -> r.tree
            TreeResult.TooNew -> return ImportResult.TooNew
            TreeResult.Invalid -> return ImportResult.Invalid
        }
        var next = tree
        for (name in incoming.names() - OWN_SECTIONS) next = next.replaceRaw(name, incoming.raw(name))
        next = next.replaceList("history", mergeBy("episodeId", tree.list("history"), incoming.list("history")) { a, b -> if (b.optLong("updatedAt") > a.optLong("updatedAt")) b else a })
        next = next.replaceList("favorites", mergeBy("animeId", tree.list("favorites"), incoming.list("favorites")) { a, _ -> a })
        // Per key: what the file says wins, what only this computer has stays.
        next = next.replaceList("settings", mergeBy("key", tree.list("settings"), incoming.list("settings")) { _, theirs -> theirs })
        commit(next)
        return ImportResult.Done
    }

    private companion object {
        const val DESKTOP = "desktop"
        val OWN_SECTIONS = setOf("history", "favorites", "settings", "format", "app", "createdAt", DESKTOP)
    }
}

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

private fun JSONArray.without(key: String, value: String): JSONArray =
    JSONArray().also { out -> for (i in 0 until length()) { val e = opt(i); if (e !is JSONObject || e.optString(key) != value) out.put(e) } }

/** Union of two lists of objects by [key]; [pick] chooses when both have the same key. Entries without the key are dropped. */
private fun mergeBy(key: String, mine: JSONArray, theirs: JSONArray, pick: (JSONObject, JSONObject) -> JSONObject): JSONArray {
    val out = LinkedHashMap<String, JSONObject>()
    for (o in mine.objects()) o.optString(key).takeIf { it.isNotBlank() }?.let { out[it] = o }
    for (o in theirs.objects()) o.optString(key).takeIf { it.isNotBlank() }?.let { k -> out[k] = out[k]?.let { pick(it, o) } ?: o }
    return JSONArray().also { arr -> out.values.forEach(arr::put) }
}

private fun JSONObject.toHistory(): HistoryRow? {
    val id = optString("episodeId").takeIf { it.isNotBlank() } ?: return null
    return HistoryRow(
        id, optString("animeId"), optString("animeTitle"), optString("animePoster"), optString("animeCover"),
        optString("episodeNumber"), optString("episodeTitle"), optLong("positionMs"), optLong("durationMs"), optLong("updatedAt"),
    )
}
