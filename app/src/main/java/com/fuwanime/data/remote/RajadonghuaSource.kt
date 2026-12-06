package com.fuwanime.data.remote

import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.data.EpisodeStream
import com.fuwanime.data.StreamSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

const val RJD_PREFIX = "rjd:"

fun isRajadonghuaId(id: String): Boolean = id.startsWith(RJD_PREFIX)

/**
 * Encodes identity as rjd:<slug> for a title and rjd:<slug>:<number>:<episodeUuid> for an episode.
 * The UUID is what the site's stream endpoint keys on; the number keeps the row readable offline.
 */
object RajadonghuaId {
    fun anime(slug: String): String = "$RJD_PREFIX$slug"

    fun episode(slug: String, number: String, episodeUuid: String): String = "$RJD_PREFIX$slug:$number:$episodeUuid"

    /** slug, episode number and episode UUID (null for a title id). */
    fun parts(id: String): Triple<String, String?, String?>? {
        if (!isRajadonghuaId(id)) return null
        val body = id.removePrefix(RJD_PREFIX)
        val chunks = body.split(':')
        val slug = chunks.firstOrNull().orEmpty()
        if (slug.isBlank()) return null
        return when (chunks.size) {
            1 -> Triple(slug, null, null)
            3 -> Triple(slug, chunks[1], chunks[2])
            else -> null
        }
    }
}

data class RjdAnimePage(val items: List<Anime>, val hasMore: Boolean)

/**
 * Raja Donghua (rajadonghua.com) donghua-only source. The public pages are server-rendered, but their
 * own `api.js`/`nonton.js` drive the catalog, search, episode list and player through `/api/v1`.
 * Those endpoints are the scrape target (verified 2026-11-28):
 * - Catalog: GET /api/v1/donghua?limit=48&page=N&type=donghua&sort=popular|latest|rating|title
 *   → {data[], pagination{page,total_pages}}. `type=donghua` is also what the site's own filter sends.
 * - Search: GET /api/v1/search?q=…&limit=48 → {data[]}; results can mix anime, so donghua is kept only.
 * - Detail: GET /api/v1/donghua/<slug> → full record; the SSR page's `.watch-title`/`.watch-desc`/
 *   `.watch-genres`/`.watch-poster img` remain as a parse fallback if the API is unavailable.
 * - Episodes: GET /api/v1/donghua/<slug>/episodes?limit=200&page=N → paginated {data[]}.
 * - Stream: GET /api/v1/episode/<episodeUuid>/stream → {data{video_url,qualities[]}} (403 for VIP-only).
 * Stream URLs are root-relative and token-signed; they are made absolute against [base].
 */
class RajadonghuaSource(
    private val client: OkHttpClient,
    private val mature: suspend () -> Boolean = { false },
    /** Current base URL: the compiled [BASE] unless a validated remote override is supplied (and for tests). */
    private val base: () -> String = { BASE },
) {

    private suspend fun get(url: String, accept: String = "application/json"): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", UA)
            .header("Accept", accept)
            .header("Referer", "${base()}/")
            .build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Rajadonghua HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    val currentBase: String get() = base()

    private suspend fun getJson(path: String): JSONObject = runCatching { JSONObject(get("${base()}$path")) }
        .getOrElse { throw IOException("Rajadonghua malformed response", it) }

    suspend fun browse(order: String = "popular", page: Int = 1): RjdAnimePage {
        val sort = when (order.lowercase(Locale.ROOT)) {
            "latest" -> "latest"
            "rating" -> "rating"
            "title", "alphabet" -> "title"
            else -> "popular"
        }
        val json = getJson("/api/v1/donghua?limit=$PAGE_SIZE&page=$page&type=donghua&sort=$sort")
        val items = parseGrid(json.optJSONArray("data"))
        val totalPages = json.optJSONObject("pagination")?.optInt("total_pages", 0) ?: 0
        return RjdAnimePage(items, page < totalPages)
    }

    suspend fun latest(page: Int = 1): RjdAnimePage = browse("latest", page)

    suspend fun search(query: String): List<Anime> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val json = getJson("/api/v1/search?q=" + URLEncoder.encode(q, "UTF-8") + "&limit=$PAGE_SIZE&type=donghua")
        return parseGrid(json.optJSONArray("data")).filter { it.type.equals("DONGHUA", true) }
    }

    suspend fun detail(animeId: String): Anime {
        val slug = RajadonghuaId.parts(animeId)?.first ?: throw IOException("Invalid Rajadonghua id")
        val json = runCatching { getJson("/api/v1/donghua/$slug") }.getOrNull()
        val data = json?.optJSONObject("data")
        return if (data != null) parseDetail(data, slug) else parseDetailHtml(get("${base()}/nonton/donghua/$slug/", "text/html"), slug)
    }

    suspend fun episodes(animeId: String): List<Episode> {
        val slug = RajadonghuaId.parts(animeId)?.first ?: throw IOException("Invalid Rajadonghua id")
        val out = LinkedHashMap<String, Episode>()
        for (page in 1..MAX_EPISODE_PAGES) {
            val json = try {
                getJson("/api/v1/donghua/$slug/episodes?limit=$EPISODE_PAGE_SIZE&page=$page")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (page == 1) throw e else break
            }
            val arr = json.optJSONArray("data")
            if (arr == null || arr.length() == 0) break
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val uuid = e.optString("id")
                val number = e.opt("episode_number")?.toString()?.removeSuffix(".0").orEmpty()
                if (uuid.isBlank() || number.isBlank()) continue
                out.putIfAbsent(
                    number,
                    Episode(
                        id = RajadonghuaId.episode(slug, number, uuid),
                        number = number,
                        title = e.optString("title").takeUnless { it == "null" }.orEmpty().ifBlank { "Episode $number" },
                        releaseDate = e.optString("released_at").takeUnless { it == "null" }.orEmpty(),
                        views = e.optLong("view_count"),
                    ),
                )
            }
            val totalPages = json.optJSONObject("pagination")?.optInt("total_pages", 1) ?: 1
            if (page >= totalPages) break
        }
        return out.values.toList()
    }

    suspend fun stream(episodeId: String): EpisodeStream {
        val (_, number, uuid) = RajadonghuaId.parts(episodeId) ?: throw IOException("Invalid Rajadonghua id")
        val realUuid = uuid ?: throw IOException("Missing Rajadonghua episode id")
        val json = getJson("/api/v1/episode/$realUuid/stream")
        val data = json.optJSONObject("data") ?: throw IOException("Rajadonghua stream empty")
        val sources = ArrayList<StreamSource>()
        val qualities = data.optJSONArray("qualities").orEmptyJsonArray()
        for (i in 0 until qualities.length()) {
            val q = qualities.optJSONObject(i) ?: continue
            val url = absolute(q.optString("url"))
            if (url.isBlank()) continue
            val label = q.optString("label").ifBlank { q.optInt("height", 0).takeIf { it > 0 }?.let { "${it}p" }.orEmpty() }
            sources += StreamSource(url = url, quality = label.ifBlank { "Auto" }, server = SERVER)
        }
        // video_url repeats the default quality; append it only when the list did not carry it.
        val primary = absolute(data.optString("video_url"))
        if (primary.isNotBlank() && sources.none { it.url == primary }) {
            sources += StreamSource(url = primary, quality = "Auto", server = SERVER)
        }
        val ep = Episode(
            id = episodeId,
            number = number.orEmpty(),
            title = data.optString("title").ifBlank { "Episode ${number.orEmpty()}" },
        )
        return EpisodeStream(ep, sources.sortedByDescending { it.height }.distinctBy { it.url })
    }

    // --- Parsing ---

    private fun parseGrid(arr: JSONArray?): List<Anime> {
        val a = arr ?: return emptyList()
        val out = ArrayList<Anime>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val slug = o.optString("slug")
            if (slug.isBlank()) continue
            if (!o.optString("type").ifBlank { "donghua" }.equals("donghua", true)) continue
            val poster = absolute(o.optString("poster"))
            out += Anime(
                id = RajadonghuaId.anime(slug),
                title = clean(o.optString("title")).ifBlank { slug.replace('-', ' ') },
                poster = poster,
                cover = poster,
                type = TYPE,
                year = o.optInt("year", 0).takeIf { it > 0 }?.toString().orEmpty(),
                status = status(o.optString("status")),
                views = o.optLong("view_count"),
                genres = genreList(o.optJSONArray("genres")),
            )
        }
        return out.distinctBy { it.id }
    }

    private fun parseDetail(o: JSONObject, slug: String): Anime {
        val poster = absolute(o.optString("poster").ifBlank { o.optString("banner") })
        val alt = (0 until (o.optJSONArray("alternative_titles")?.length() ?: 0))
            .mapNotNull { o.optJSONArray("alternative_titles")?.optString(it)?.takeIf { t -> t.isNotBlank() } }
        val genres = genreList(o.optJSONArray("genres")).toMutableList()
        // Region tag: donghua is Chinese animation; the type chip already says DONGHUA.
        if (genres.none { it.equals(REGION_TAG, true) }) genres += REGION_TAG
        // age_rating is mostly blank on this catalog, but when it says 18+/R the adult facet should see it.
        val age = o.optString("age_rating").trim()
        if (age.isNotBlank()) genres += age
        return Anime(
            id = RajadonghuaId.anime(slug),
            title = clean(o.optString("title")).ifBlank { slug.replace('-', ' ') },
            synopsis = o.optString("synopsis_id").ifBlank { o.optString("synopsis") },
            alternativeTitles = alt.joinToString(", "),
            poster = poster,
            cover = absolute(o.optString("banner")).ifBlank { poster },
            type = TYPE,
            year = o.optInt("release_year", 0).takeIf { it > 0 }?.toString().orEmpty(),
            status = status(o.optString("status")),
            views = o.optLong("view_count"),
            favorites = o.optLong("rating_count"),
            studio = o.optString("studio"),
            genres = genres,
        )
    }

    /** Fallback when the detail API fails: the server-rendered watch page still carries the fields. */
    private fun parseDetailHtml(html: String, slug: String): Anime {
        val title = tagText(html, "watch-title").ifBlank { slug.replace('-', ' ') }
        val synopsis = tagText(html, "watch-desc")
        val poster = Regex("""<div class="watch-poster"><img src="([^"]+)"""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1).orEmpty()
        val genres = Regex("""<a href="/search/\?genre=[^"]*" class="genre-tag">([^<]+)</a>""", RegexOption.IGNORE_CASE)
            .findAll(html).map { clean(it.groupValues[1]) }.filter { it.isNotBlank() }.toMutableList()
        if (genres.none { it.equals(REGION_TAG, true) }) genres += REGION_TAG
        // The meta div holds rating · status · episode count · year · type; spans inside mean the
        // generic tag matcher stops at the first </span>, so capture the whole block here.
        val meta = Regex("""<div[^>]*class="watch-meta"[^>]*>(.*?)</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(html)?.groupValues?.get(1)?.let(::clean).orEmpty()
        val metaParts = meta.split('·').map { it.trim() }
        return Anime(
            id = RajadonghuaId.anime(slug),
            title = title,
            synopsis = synopsis,
            poster = absolute(poster),
            cover = absolute(poster),
            type = TYPE,
            status = status(metaParts.getOrElse(1) { "" }),
            year = Regex("""(19|20)\d{2}""").find(meta)?.value.orEmpty(),
            genres = genres,
        )
    }

    private fun tagText(html: String, cssClass: String): String {
        val raw = Regex("""<[a-z0-9]+[^>]*class="$cssClass"[^>]*>(.*?)</[a-z0-9]+>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(html)?.groupValues?.get(1).orEmpty()
        return clean(raw)
    }

    private fun genreList(arr: JSONArray?): List<String> {
        val a = arr ?: return emptyList()
        return (0 until a.length()).mapNotNull { i -> a.optString(i).takeIf { it.isNotBlank() }?.let(::clean) }
            .filter { it.isNotEmpty() }.distinct()
    }

    private fun status(raw: String): String = when (raw.trim().lowercase(Locale.ROOT)) {
        "ongoing", "airing" -> "ONGOING"
        "completed", "finished" -> "COMPLETED"
        "upcoming" -> "UPCOMING"
        else -> raw.trim()
    }

    private fun clean(s: String): String = s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ").trim()

    /** Stream URLs come back root-relative (`/media/...`); posters may be too. */
    private fun absolute(raw: String): String {
        val url = raw.trim()
        if (url.isBlank()) return ""
        return when {
            url.startsWith("http://") || url.startsWith("https://") -> url
            url.startsWith("/") -> "${base()}$url"
            else -> "${base()}/$url"
        }
    }

    private fun JSONArray?.orEmptyJsonArray(): JSONArray = this ?: JSONArray("[]")

    companion object {
        const val BASE = "https://rajadonghua.com"
        const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
        const val SERVER = "Raja Donghua"
        const val TYPE = "DONGHUA"
        const val REGION_TAG = "Donghua"
        private const val PAGE_SIZE = 48
        private const val EPISODE_PAGE_SIZE = 200
        /** 200 episodes per page; 20 pages already covers 4 000 episodes. */
        private const val MAX_EPISODE_PAGES = 20
    }
}
