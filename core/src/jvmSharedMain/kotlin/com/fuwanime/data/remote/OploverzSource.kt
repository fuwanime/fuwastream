package com.fuwanime.data.remote

import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.data.EpisodeStream
import com.fuwanime.data.StreamSource
import com.fuwanime.data.remote.hosts.VideoHosts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

const val OPL_PREFIX = "opl:"

fun isOploverzId(id: String): Boolean = id.startsWith(OPL_PREFIX)

/**
 * Encodes identity as opl:<slug> for a series and opl:<slug>:<number> for an episode. The site's
 * episode URL is /series/<slug>/episode/<number>, so the number is what has to travel in the id.
 */
object OploverzId {
    fun anime(slug: String): String = "$OPL_PREFIX$slug"
    fun episode(slug: String, number: String): String = "$OPL_PREFIX$slug:$number"

    fun parts(id: String): Pair<String, String?>? {
        if (!isOploverzId(id)) return null
        val body = id.removePrefix(OPL_PREFIX)
        val i = body.indexOf(':')
        val slug = if (i < 0) body else body.substring(0, i)
        if (slug.isBlank()) return null
        return slug to if (i < 0) null else body.substring(i + 1)
    }
}

data class OplAnimePage(val items: List<Anime>, val hasMore: Boolean)

/**
 * Oploverz (oploverz.mov / oploverz.xin) — the only Indonesian catalogue found that still serves
 * 1080p for recent episodes. Structure verified 2026-12-24:
 * - The site is a Nuxt SPA whose episode pages embed a plain JS payload. `streamUrl:[{source:"Nonton
 *   Online 1080p",url:"https://filedon.co/embed/<id>"}]` is the playable list; older episodes carry
 *   480p/720p/1080p, the newest carry a single "HD" entry (1080p).
 * - filedon.co embed pages are Inertia; the signed R2 mp4 sits in div#app[data-page], which
 *   [VideoHosts.parseFiledon] already resolves (verified: 1080p, 720p and 480p all answer 206).
 * - Series page: /series/<slug> — the Nuxt payload has title, description, genres, status, poster
 *   and the episode ids (episodes:[{id:46450,episodeNumber:"24"}]).
 * - The public JSON API at backapi.oploverz.ac answers `/api/series?q=<query>&page=N&perPage=10`
 *   (catalogue + search) and `/api/series/<slug>` + `/api/series/<slug>/episodes`.
 *   The site's own pages carry the same data, so the HTML path is the fallback.
 */
class OploverzSource(
    private val client: OkHttpClient,
    /** Current site base: the compiled [BASE] unless a validated remote override is supplied. */
    private val base: () -> String = { BASE },
) {
    val currentBase: String get() = base()

    private suspend fun get(url: String, referer: String? = null, accept: String = "text/html,application/xhtml+xml"): String =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept", accept)
                .apply { if (referer != null) header("Referer", referer) }
                .build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException("Oploverz HTTP ${r.code}")
                r.body?.string().orEmpty()
            }
        }

    private suspend fun getJson(url: String): JSONObject {
        val text = get(url, referer = "$API/", accept = "application/json")
        return runCatching { JSONObject(text) }.getOrElse { throw IOException("Oploverz malformed response", it) }
    }

    // ---------------------------------------------------------------- browse / search

    suspend fun browse(order: String = "latest", page: Int = 1): OplAnimePage {
        val json = getJson("$API/api/series?page=$page&perPage=$PAGE_SIZE")
        val items = parseApiList(json.optJSONArray("data"))
        val meta = json.optJSONObject("meta")
        val lastPage = meta?.optInt("lastPage", 1) ?: 1
        return OplAnimePage(items, page < lastPage)
    }

    suspend fun latest(page: Int = 1): OplAnimePage = browse("latest", page)

    suspend fun search(query: String): List<Anime> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val json = getJson("$API/api/series?q=" + URLEncoder.encode(q, "UTF-8") + "&perPage=$PAGE_SIZE")
        return parseApiList(json.optJSONArray("data"))
    }

    // ---------------------------------------------------------------- detail / episodes

    suspend fun detail(animeId: String): Anime {
        val slug = OploverzId.parts(animeId)?.first ?: throw IOException("Invalid Oploverz id")
        val fromApi = runCatching {
            parseSeries(getJson("$API/api/series/$slug").optJSONObject("data"), slug)
        }.getOrNull()
        if (fromApi != null) return fromApi
        // Fallback: the series page carries the same record in its Nuxt payload.
        val html = get("${base()}/series/$slug/")
        return parseSeriesPayload(html, slug) ?: throw IOException("Oploverz series not found: $slug")
    }

    suspend fun episodes(animeId: String): List<Episode> {
        val slug = OploverzId.parts(animeId)?.first ?: throw IOException("Invalid Oploverz id")
        val fromApi = runCatching {
            val arr = getJson("$API/api/series/$slug/episodes?perPage=200").optJSONArray("data")
            parseEpisodesApi(arr, slug)
        }.getOrNull()
        if (!fromApi.isNullOrEmpty()) return fromApi
        val html = get("${base()}/series/$slug/")
        return parseEpisodeIds(html, slug)
    }

    // ---------------------------------------------------------------- stream

    suspend fun stream(episodeId: String): EpisodeStream {
        val (slug, number) = OploverzId.parts(episodeId) ?: throw IOException("Invalid Oploverz id")
        val epNumber = number ?: throw IOException("Missing Oploverz episode number")
        val html = get("${base()}/series/$slug/episode/$epNumber/")
        val entry = parseEpisodePayload(html) ?: throw IOException("Oploverz episode payload missing")

        val sources = ArrayList<StreamSource>()
        // Preferred: the episode's own stream list carries a quality per entry.
        for (s in entry.streams) {
            val quality = VideoHosts.quality(s.label, s.url)
            val resolved = resolveEmbed(s.url)
            resolved.forEach { url -> sources += StreamSource(url, quality, "Oploverz $quality") }
        }
        // Download rows: filedon/viking links per quality, also playable once resolved.
        for (d in entry.downloads) {
            val resolved = resolveEmbed(d.url)
            resolved.forEach { url -> sources += StreamSource(url, d.quality, "Oploverz ${d.quality}") }
        }
        val ep = Episode(
            id = episodeId,
            number = entry.number,
            title = "Episode ${entry.number}",
            releaseDate = entry.releasedAt,
        )
        return EpisodeStream(ep, sources.distinctBy { it.url }.sortedByDescending { it.height })
    }

    /** Resolves one embed to a direct mp4; empty when the host is unknown or blocked. */
    private suspend fun resolveEmbed(url: String): List<String> {
        if (url.isBlank()) return emptyList()
        // filedon pages need their own embed URL; the /view/ link resolves the same mp4.
        val normalized = url.replace("filedon.co/view/", "filedon.co/embed/")
        val fetched = runCatching { get(normalized, referer = "https://filedon.co/") }.getOrNull() ?: return emptyList()
        return runCatching {
            VideoHosts.resolve(normalized, "Auto", { fetched }).map { it.url }
        }.getOrDefault(emptyList())
    }

    // ---------------------------------------------------------------- parsing

    private fun parseApiList(arr: JSONArray?): List<Anime> {
        val a = arr ?: return emptyList()
        val out = ArrayList<Anime>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val slug = o.optString("slug")
            if (slug.isBlank()) continue
            out += parseSeries(o, slug)
        }
        return out.distinctBy { it.id }
    }

    private fun parseSeries(o: JSONObject?, slug: String): Anime {
        val d = o ?: return Anime(id = OploverzId.anime(slug), title = slug.replace('-', ' '))
        val poster = d.optString("poster")
        return Anime(
            id = OploverzId.anime(slug),
            title = clean(d.optString("title")).ifBlank { slug.replace('-', ' ') },
            synopsis = clean(d.optString("description")),
            alternativeTitles = d.optString("japaneseTitle"),
            poster = poster,
            cover = poster,
            type = d.optString("releaseType").ifBlank { "TV" },
            year = d.optString("releaseDate").take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty(),
            status = status(d.optString("status")),
            genres = genres(d.optJSONArray("genres")),
            studio = d.optJSONObject("studio")?.optString("name").orEmpty(),
        )
    }

    private fun parseEpisodesApi(arr: JSONArray?, slug: String): List<Episode> {
        val a = arr ?: return emptyList()
        val out = ArrayList<Episode>(a.length())
        for (i in 0 until a.length()) {
            val e = a.optJSONObject(i) ?: continue
            val number = e.optString("episodeNumber").ifBlank { e.optInt("episodeNumber", 0).toString() }
            if (number.isBlank() || number == "0") continue
            out += Episode(
                id = OploverzId.episode(slug, number),
                number = number,
                title = "Episode $number",
                releaseDate = e.optString("releasedAt").ifBlank { e.optString("createdAt") },
            )
        }
        return out
    }

    /** Episode ids inside the series page's Nuxt payload: episodes:[{id:46450,episodeNumber:"24",…}] */
    internal fun parseEpisodeIds(html: String, slug: String): List<Episode> {
        val block = Regex("""episodes:\[(.*?)\]\s*,\s*(?:seriesId|totalEpisodes|status)""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.getOrNull(1) ?: return emptyList()
        val out = ArrayList<Episode>()
        for (m in Regex("""\{id:\d+,episodeNumber:"([^"]+)"""").findAll(block)) {
            val number = m.groupValues[1]
            out += Episode(id = OploverzId.episode(slug, number), number = number, title = "Episode $number")
        }
        return out
    }

    internal fun parseSeriesPayload(html: String, slug: String): Anime? {
        val block = Regex("""series:\{(.*?)\},episodes:\[""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.getOrNull(1)
            ?: return null
        val title = Regex("""title:"((?:[^"\\]|\\.)*)"""").find(block)?.groupValues?.getOrNull(1) ?: return null
        val desc = Regex("""description:"((?:[^"\\]|\\.)*)"""").find(block)?.groupValues?.getOrNull(1).orEmpty()
        val poster = Regex("""poster:"([^"]+)"""").find(block)?.groupValues?.getOrNull(1).orEmpty()
        val statusRaw = Regex("""status:"([^"]+)"""").find(block)?.groupValues?.getOrNull(1).orEmpty()
        val releaseType = Regex("""releaseType:"([^"]+)"""").find(block)?.groupValues?.getOrNull(1).orEmpty()
        val releaseDate = Regex("""releaseDate:"([^"]+)"""").find(block)?.groupValues?.getOrNull(1).orEmpty()
        val genresBlock = Regex("""genres:\[(.*?)\],""").find(block)?.groupValues?.getOrNull(1).orEmpty()
        val genres = Regex("""name:"([^"]+)"""").findAll(genresBlock).map { it.groupValues[1] }.toList()
        return Anime(
            id = OploverzId.anime(slug),
            title = clean(title).ifBlank { slug.replace('-', ' ') },
            synopsis = clean(unescapeJs(desc)),
            poster = poster,
            cover = poster,
            type = releaseType.ifBlank { "TV" },
            year = releaseDate.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty(),
            status = status(statusRaw),
            genres = genres,
        )
    }

    internal fun parseEpisodePayloadForTest(html: String) = parseEpisodePayload(html)
    internal fun parseSeriesPayloadForTest(html: String, slug: String) = parseSeriesPayload(html, slug)
    internal fun parseEpisodeIdsForTest(html: String, slug: String) = parseEpisodeIds(html, slug)

    internal data class PayloadStream(val label: String, val url: String)
    internal data class PayloadDownload(val quality: String, val url: String)
    internal data class EpisodePayload(
        val number: String,
        val releasedAt: String,
        val streams: List<PayloadStream>,
        val downloads: List<PayloadDownload>,
    )

    /** Reads the episode page's Nuxt payload: streamUrl[], downloadUrl[] and episodeNumber. */
    internal fun parseEpisodePayload(html: String): EpisodePayload? {
        val num = Regex("""episodeNumber:"([^"]+)"""").find(html)?.groupValues?.getOrNull(1) ?: return null
        val released = Regex("""releasedAt:"([^"]+)"""").find(html)?.groupValues?.getOrNull(1).orEmpty()
        val streamsBlock = Regex("""streamUrl:\[(.*?)\],subbed""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.getOrNull(1).orEmpty()
        val streams = Regex("""\{source:"([^"]+)",url:"([^"]+)"\}""").findAll(streamsBlock)
            .map { PayloadStream(clean(it.groupValues[1]), it.groupValues[2]) }.toList()
        val downloadsBlock = Regex("""downloadUrl:\[(.*?)\],episodeNumber""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.getOrNull(1).orEmpty()
        val downloads = ArrayList<PayloadDownload>()
        // resolutions:[{quality:"1080p",download_links:[{host:"FILEDON",url:"…"}]}]
        val resRe = Regex("""\{quality:"([^"]+)",download_links:\[(.*?)\]\}""", RegexOption.DOT_MATCHES_ALL)
        for (m in resRe.findAll(downloadsBlock)) {
            val quality = m.groupValues[1]
            for (l in Regex("""\{host:"[^"]*",url:"([^"]+)"\}""").findAll(m.groupValues[2])) {
                downloads += PayloadDownload(quality, l.groupValues[1])
            }
        }
        return EpisodePayload(num, released, streams, downloads)
    }

    private fun genres(arr: JSONArray?): List<String> {
        val a = arr ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }
                ?: a.optString(i).takeIf { it.isNotBlank() }
        }.map(::clean).filter { it.isNotEmpty() }.distinct()
    }

    private fun status(raw: String): String = when (raw.trim().lowercase(Locale.ROOT)) {
        "ongoing", "airing" -> "ONGOING"
        "completed", "finished" -> "COMPLETED"
        "upcoming" -> "UPCOMING"
        else -> raw.trim()
    }

    private fun clean(s: String): String = unescapeJs(s)
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ").trim()

    private fun unescapeJs(s: String): String = s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\/", "/")

    companion object {
        const val BASE = "https://oploverz.mov"
        const val API = "https://backapi.oploverz.ac"
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
        private const val PAGE_SIZE = 12
    }
}
