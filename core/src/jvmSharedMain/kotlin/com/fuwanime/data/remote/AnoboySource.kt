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
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

const val AB_PREFIX = "ab:"

fun isAnoboyId(id: String): Boolean = id.startsWith(AB_PREFIX)

/** Encodes identity as ab:<series-slug> for a title and ab:<series-slug>|<episode-slug> for an episode. */
object AnoboyId {
    fun anime(slug: String): String = "$AB_PREFIX$slug"
    fun episode(seriesSlug: String, episodeSlug: String): String = "$AB_PREFIX$seriesSlug|$episodeSlug"

    fun parts(id: String): Pair<String, String?>? {
        if (!isAnoboyId(id)) return null
        val body = id.removePrefix(AB_PREFIX)
        val i = body.indexOf('|')
        val series = if (i < 0) body else body.substring(0, i)
        if (series.isBlank()) return null
        return series to if (i < 0) null else body.substring(i + 1)
    }
}

data class AbAnimePage(val items: List<Anime>, val hasMore: Boolean)

/**
 * Anoboy (anoboy.id) — WordPress, server-rendered. Its ceiling is 720p (480p/720p download rows on
 * every episode), so it is a quality *floor*, not a 1080p source. Verified 2026-12-24:
 * - Listing: / and /page/N/ — series links live under /series/<slug>/.
 * - Series: /series/<slug>/ carries the title, og:image poster and the episode links
 *   (/<slug>-episode-N-subtitle-indonesia/).
 * - Search: /?s=<q> → the same /series/<slug>/ links.
 * - Episode: /<episode-slug>/ → the player is an abyssplayer iframe (packed JS, not resolvable
 *   without a browser) plus a Download block: `<strong>720p</strong>` followed by host links.
 *   PixelDrain is the one host that answers a direct file (https://pixeldrain.com/api/file/<id>,
 *   verified 206 video/mp4), so those rows are the playable sources.
 */
class AnoboySource(
    private val client: OkHttpClient,
    /** Current base: the compiled [BASE] unless a validated remote override is supplied. */
    private val base: () -> String = { BASE },
) {
    val currentBase: String get() = base()

    private suspend fun get(url: String, referer: String? = null): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "text/html,application/xhtml+xml")
            .apply { if (referer != null) header("Referer", referer) }
            .build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Anoboy HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    suspend fun browse(page: Int = 1): AbAnimePage {
        val url = if (page <= 1) "${base()}/" else "${base()}/page/$page/"
        val html = get(url)
        val items = parseSeriesLinks(html)
        val hasMore = Regex("""href="${Regex.escape(base())}/page/${page + 1}/"""").containsMatchIn(html)
        return AbAnimePage(items, hasMore)
    }

    suspend fun latest(page: Int = 1): AbAnimePage = browse(page)

    suspend fun search(query: String): List<Anime> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val html = get("${base()}/?s=" + URLEncoder.encode(q, "UTF-8"))
        return parseSeriesLinks(html)
    }

    suspend fun detail(animeId: String): Anime {
        val slug = AnoboyId.parts(animeId)?.first ?: throw IOException("Invalid Anoboy id")
        val html = get("${base()}/series/$slug/")
        return parseSeries(html, slug)
    }

    suspend fun episodes(animeId: String): List<Episode> {
        val slug = AnoboyId.parts(animeId)?.first ?: throw IOException("Invalid Anoboy id")
        return parseEpisodes(get("${base()}/series/$slug/"), slug)
    }

    suspend fun stream(episodeId: String): EpisodeStream {
        val (seriesSlug, epSlug) = AnoboyId.parts(episodeId) ?: throw IOException("Invalid Anoboy id")
        val slug = epSlug ?: throw IOException("Missing Anoboy episode slug")
        val html = get("${base()}/$slug/")
        val number = Regex("""-episode-(\d+(?:\.\d+)?)""").find(slug)?.groupValues?.getOrNull(1).orEmpty()

        val sources = parseDownloadRows(html).map { (quality, url) ->
            StreamSource(url, quality, "Anoboy PixelDrain")
        }
        val ep = Episode(
            id = episodeId,
            number = number,
            title = "Episode ${number.ifBlank { "?" }}",
        )
        return EpisodeStream(ep, sources.distinctBy { it.url }.sortedByDescending { it.height })
    }

    // ---------------------------------------------------------------- parsing

    /**
     * The episode page's Download block: `<strong>720p</strong>` then one link per host. PixelDrain is
     * the only host there that answers a direct file without a browser, so only those rows are kept.
     */
    internal fun parseDownloadRows(html: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val rowRe = Regex("""<strong>(\d{3,4}p)</strong>(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
        for (row in rowRe.findAll(html)) {
            val quality = row.groupValues[1]
            for (l in Regex("""href="([^"]+)"[^>]*>([^<]+)</a>""").findAll(row.groupValues[2])) {
                val url = l.groupValues[1]
                if ("pixeldrain.com" in url) out += quality to VideoHosts.pixeldrainDirect(url)
            }
        }
        return out
    }

    /** Episode links on a series page, newest first. */
    internal fun parseEpisodesForTest(html: String, slug: String): List<Episode> = parseEpisodes(html, slug)

    private fun parseEpisodes(html: String, slug: String): List<Episode> {
        val out = ArrayList<Episode>()
        val re = Regex("""href="${Regex.escape(base())}/([a-z0-9-]+-episode-(\d+(?:\.\d+)?)[^"]*)/"""", RegexOption.IGNORE_CASE)
        for (m in re.findAll(html)) {
            val epSlug = m.groupValues[1]
            val number = m.groupValues[2]
            if (out.any { it.number == number }) continue
            out += Episode(id = AnoboyId.episode(slug, epSlug), number = number, title = "Episode $number")
        }
        return out.sortedByDescending { it.sortKey }
    }

    private fun parseSeriesLinks(html: String): List<Anime> {
        val out = LinkedHashMap<String, Anime>()
        val re = Regex("""href="${Regex.escape(base())}/series/([a-z0-9-]+)/"""", RegexOption.IGNORE_CASE)
        for (m in re.findAll(html)) {
            val slug = m.groupValues[1]
            if (slug in out) continue
            // The card's poster sits before the link; scan backwards for the nearest image.
            val before = html.substring(maxOf(0, m.range.first - 900), m.range.first)
            val img = Regex("""<img[^>]+(?:data-src|src)="([^"]+)"""").findAll(before).lastOrNull()?.groupValues?.get(1)
            val title = Regex("""title="([^"]+)"""").findAll(before).lastOrNull()?.groupValues?.get(1)
                ?: slug.replace('-', ' ').replaceFirstChar { it.uppercase() }
            out[slug] = Anime(
                id = AnoboyId.anime(slug),
                title = clean(title),
                poster = img.orEmpty(),
                cover = img.orEmpty(),
                type = "TV",
            )
        }
        return out.values.toList()
    }

    private fun parseSeries(html: String, slug: String): Anime {
        val title = Regex("""<h1[^>]*>(.*?)</h1>""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1)?.let(::clean)
            ?: slug.replace('-', ' ')
        val poster = Regex("""property="og:image"\s+content="([^"]+)"""").find(html)?.groupValues?.get(1).orEmpty()
        val statusRaw = Regex("""Status\s*:?\s*</[^>]+>\s*([^<]+)""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1).orEmpty()
        val genres = Regex("""href="${Regex.escape(base())}/genres/[^"]+"[^>]*>([^<]+)</a>""").findAll(html)
            .map { clean(it.groupValues[1]) }.filter { it.isNotBlank() }.distinct().toList()
        return Anime(
            id = AnoboyId.anime(slug),
            title = title,
            poster = poster,
            cover = poster,
            type = "TV",
            status = when (statusRaw.trim().lowercase(Locale.ROOT)) {
                "ongoing", "airing" -> "ONGOING"
                "completed", "finished" -> "COMPLETED"
                else -> statusRaw.trim()
            },
            genres = genres,
        )
    }

    private fun clean(s: String): String = s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ").trim()

    companion object {
        const val BASE = "https://anoboy.id"
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    }
}
