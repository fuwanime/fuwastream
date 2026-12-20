package com.fuwanime.ui.explore

import com.fuwanime.data.Anime
import com.fuwanime.data.SortOrder
import com.fuwanime.data.isMatureAnimeGenre
import com.fuwanime.data.manga.Manga
import com.fuwanime.data.manga.cleanGenreName
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** Every selected genre must be present (AND). "Isekai" also matches a synopsis that mentions it. */
fun matchesGenres(anime: Anime, genres: Set<String>): Boolean = genres.all { g ->
    anime.genres.any { it.equals(g, ignoreCase = true) } || (g.equals("Isekai", true) && anime.synopsis.contains("isekai", true))
}

/** Manga variant of [matchesGenres], comparing cleaned tag names. */
fun matchesGenres(manga: Manga, genres: Set<String>): Boolean =
    genres.all { g -> manga.tags.any { cleanGenreName(it).equals(cleanGenreName(g), ignoreCase = true) } }

/** Explicit manga tags ("Adult", "Mature", "Smut", "Hentai", …) that the 18+ filter keys on. */
fun Manga.hasMatureTag(): Boolean = tags.any(::isMatureAnimeGenre)

/**
 * One random title from the loaded results. [avoidId] is the previous pick: it is skipped while another
 * title exists, so tapping Random twice never lands on the same anime (the pool shrinks fast with genre tags).
 */
fun pickRandom(results: List<Anime>, random: Random = Random.Default, avoidId: String? = null): Anime? {
    if (results.isEmpty()) return null
    if (results.size == 1) return results[0]
    val pool = if (avoidId == null) results else results.filter { it.id != avoidId }.ifEmpty { results }
    return pool[random.nextInt(pool.size)]
}

/** Jelajah header offset after the grid scrolled by [scrolledPx] (negative = content moved up): 0 shown, -[headerPx] hidden. */
fun headerOffsetAfterScroll(offsetPx: Float, scrolledPx: Float, headerPx: Float): Float =
    (offsetPx + scrolledPx).coerceIn(-headerPx, 0f)

/** Saved filters store the query separately; this JSON carries only the kind/genre/status/type/sort/age state. */
fun ExploreFilters.toJson(): String = JSONObject()
    .put("kind", kind.name)
    .put("genres", JSONArray(genres.toList()))
    .put("status", status.name)
    .put("type", type.name)
    .put("sort", sort.name)
    .toString()

/** Tolerant restore: unknown or missing values fall back to the defaults instead of failing the apply. */
fun exploreFiltersFromJson(json: String, query: String): ExploreFilters = runCatching {
    val obj = JSONObject(json)
    val genres = obj.optJSONArray("genres")?.let { arr ->
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { g -> g.isNotBlank() } }.toSet()
    }.orEmpty()
    ExploreFilters(
        query = query,
        kind = runCatching { SearchKind.valueOf(obj.optString("kind")) }.getOrDefault(SearchKind.ANIME),
        genres = genres,
        status = runCatching { StatusFilter.valueOf(obj.optString("status")) }.getOrDefault(StatusFilter.ALL),
        type = runCatching { TypeFilter.valueOf(obj.optString("type")) }.getOrDefault(TypeFilter.ALL),
        sort = runCatching { SortOrder.valueOf(obj.optString("sort")) }.getOrDefault(SortOrder.POPULAR),
    )
}.getOrDefault(ExploreFilters(query = query))
