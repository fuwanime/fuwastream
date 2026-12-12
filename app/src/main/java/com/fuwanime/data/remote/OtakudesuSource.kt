package com.fuwanime.data.remote

import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.data.EpisodeStream
import com.fuwanime.data.StreamSource
import com.fuwanime.data.core.NativeCore
import com.fuwanime.data.core.OdCard
import com.fuwanime.data.core.OdDownload
import com.fuwanime.data.core.OdMirror
import com.fuwanime.data.remote.hosts.VideoHosts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

const val OD_PREFIX = "od:"

fun isOtakudesuId(id: String): Boolean = id.startsWith(OD_PREFIX)

/** Encodes identity as od:<animeSlug> for a title and od:<animeSlug>:<episodeSlug> for an episode. */
object OtakudesuId {
    fun anime(slug: String): String = "$OD_PREFIX$slug"
    fun episode(slug: String, episodeSlug: String): String = "$OD_PREFIX$slug:$episodeSlug"

    fun parts(id: String): Pair<String, String?>? {
        if (!isOtakudesuId(id)) return null
        val body = id.removePrefix(OD_PREFIX)
        val i = body.indexOf(':')
        val slug = if (i < 0) body else body.substring(0, i)
        if (slug.isBlank()) return null
        return slug to if (i < 0) null else body.substring(i + 1)
    }
}

data class OdAnimePage(val items: List<Anime>, val hasMore: Boolean)

/**
 * Otakudesu (WordPress, server-rendered; verified 2026-12-10). No JSON API, so pages are read with regexes.
 * - Listings: /ongoing-anime/[page/N/], /complete-anime/[page/N/]. Search: /?s=<q>&post_type=anime (max 12 hits).
 * - Detail: /anime/<slug>/ carries the info block and the "Episode List" block (newest first).
 * - Stream: /episode/<slug>/ lists mirrors in `.mirrorstream` as base64 JSON {id,i,q}. The embed html comes from
 *   two admin-ajax calls (nonce, then mirror) whose `action` hashes rotate, so they are read from the page's inline
 *   script. Playable without JS: desustream pages (mp4 in the html), pixeldrain download rows and packed-JS players.
 */
class OtakudesuSource(
    client: OkHttpClient,
    private val base: () -> String = { BASE },
) {
    // callTimeout bounds every blocking mirror call so stream() cannot hang the player spinner.
    private val client = client.newBuilder().callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS).build()
    private val noRedirect = this.client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    val currentBase: String get() = base()

    private fun request(url: String, referer: String = base() + "/") =
        Request.Builder().url(url).header("User-Agent", UA).header("Referer", referer)

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(request(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Otakudesu HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    private suspend fun post(url: String, fields: Map<String, String>, referer: String): String = withContext(Dispatchers.IO) {
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        client.newCall(request(url, referer).post(body).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Otakudesu HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    /** Blocking fetch for the shared host resolvers; null on any failure. */
    private fun fetchText(url: String): String? = runCatching {
        client.newCall(request(url).build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }.getOrNull()

    /** [order] "complete" reads the finished list, anything else the ongoing one. */
    suspend fun browse(order: String = "ongoing", page: Int = 1): OdAnimePage {
        val complete = order.equals("complete", true)
        val path = if (complete) "complete-anime" else "ongoing-anime"
        val html = get("${base()}/$path/" + if (page > 1) "page/$page/" else "")
        return OdAnimePage(OtakudesuParse.cards(html, if (complete) "COMPLETED" else "ONGOING"), OtakudesuParse.hasNext(html))
    }

    suspend fun latest(page: Int = 1): OdAnimePage = browse("ongoing", page)

    suspend fun search(query: String): List<Anime> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return OtakudesuParse.searchCards(get("${base()}/?s=" + URLEncoder.encode(q, "UTF-8") + "&post_type=anime"))
    }

    suspend fun detail(animeId: String): Anime {
        val slug = OtakudesuId.parts(animeId)?.first ?: throw IOException("Invalid Otakudesu id")
        return OtakudesuParse.detail(get("${base()}/anime/$slug/"), slug)
    }

    /** Newest first, like the site's own list. */
    suspend fun episodes(animeId: String): List<Episode> {
        val slug = OtakudesuId.parts(animeId)?.first ?: throw IOException("Invalid Otakudesu id")
        return OtakudesuParse.episodes(get("${base()}/anime/$slug/"), slug)
    }

    suspend fun stream(episodeId: String): EpisodeStream {
        val epSlug = OtakudesuId.parts(episodeId)?.second ?: throw IOException("Missing Otakudesu episode slug")
        val pageUrl = "${base()}/episode/$epSlug/"
        val html = get(pageUrl)
        val sources = coroutineScope {
            val streamed = async { streamedSources(html, pageUrl) }
            val downloaded = async { downloadSources(html) }
            streamed.await() + downloaded.await()
        }
        val title = OtakudesuParse.episodeTitle(html)
        val episode = Episode(
            id = episodeId,
            number = OtakudesuParse.episodeNumber(title) ?: OtakudesuParse.episodeNumber(epSlug.replace('-', ' ')).orEmpty(),
            title = title.ifBlank { epSlug },
        )
        return EpisodeStream(episode, sources.sortedByDescending { it.height }.distinctBy { it.url })
    }

    /** Mirrors through the admin-ajax flow: one nonce call, then every wanted mirror concurrently. */
    private suspend fun streamedSources(html: String, pageUrl: String): List<StreamSource> {
        val mirrors = OtakudesuParse.mirrors(html).filter { it.label.lowercase() in SUPPORTED }
            .sortedWith(compareBy({ SUPPORTED.indexOf(it.label.lowercase()) }, { -(it.quality.removeSuffix("p").toIntOrNull() ?: 0) }))
            .take(MAX_MIRRORS)
        if (mirrors.isEmpty()) return emptyList()
        val (nonceAction, embedAction) = OtakudesuParse.actions(html)
        val ajax = "${base()}/wp-admin/admin-ajax.php"
        val nonce = runCatching { OtakudesuParse.jsonData(post(ajax, mapOf("action" to nonceAction), pageUrl)) }.getOrNull()
            ?: return emptyList()
        return coroutineScope {
            mirrors.map { m ->
                async {
                    runCatching {
                        val fields = mapOf("id" to m.id.toString(), "i" to m.index.toString(), "q" to m.quality, "nonce" to nonce, "action" to embedAction)
                        val embed = OtakudesuParse.jsonData(post(ajax, fields, pageUrl))?.let(OtakudesuParse::decodeBase64)
                        val src = embed?.let(OtakudesuParse::iframeSrc)
                        if (src == null) emptyList() else withContext(Dispatchers.IO) { resolveEmbed(src, m.label, m.quality) }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten()
        }
    }

    private fun resolveEmbed(src: String, name: String, quality: String): List<StreamSource> {
        val server = "OD $name"
        if ("/dstream/" in src) {
            val url = fetchText(src)?.let(OtakudesuParse::desustreamVideo) ?: return emptyList()
            return listOf(StreamSource(url, Regex("""(1080|720|480|360)p""").find(url.substringAfterLast('/'))?.value ?: quality, server))
        }
        return VideoHosts.resolve(src, "$server $quality", ::fetchText).map { it.copy(server = server) }
    }

    /** 720p/1080p Pixeldrain download rows: the desustream link answers 302 to the pixeldrain page. */
    private suspend fun downloadSources(html: String): List<StreamSource> = coroutineScope {
        OtakudesuParse.downloads(html).filter { it.quality == "1080p" || it.quality == "720p" }.map { row ->
            async(Dispatchers.IO) {
                runCatching {
                    val target = noRedirect.newCall(request(row.href).build()).execute().use { it.header("Location") } ?: row.href
                    if ("pixeldrain.com" in target) StreamSource(VideoHosts.pixeldrainDirect(target), row.quality, "OD Pixeldrain") else null
                }.getOrNull()
            }
        }.awaitAll().filterNotNull()
    }

    companion object {
        const val BASE = "https://otakudesu.blog"
        const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
        private const val CALL_TIMEOUT_S = 10L
        private const val MAX_MIRRORS = 8

        /** Mirror labels worth resolving, best first; mega/blogs/ondesu2hd/filedon need JS or give IP-bound urls. */
        private val SUPPORTED = listOf("odcdn", "odstream", "vidhide", "pdrain", "pixeldrain")
    }
}

/** Pure html/json readers, kept apart from the network so fixtures can test them directly; the work is done by the core (Rust, else Kotlin). */
object OtakudesuParse {
    private val core get() = NativeCore.bridge

    fun hasNext(html: String): Boolean = core.odHasNext(html)

    private fun toAnime(c: OdCard) = Anime(id = c.id, title = c.title, poster = c.poster, cover = c.poster, status = c.status, genres = c.genres)

    /** Ongoing/complete listing cards (`div.detpost`); [status] comes from the listing, cards do not carry it. */
    fun cards(html: String, status: String): List<Anime> = core.odCards(html, status).map(::toAnime)

    /** Search results (`ul.chivsrc > li`): poster, title link, Genres and Status rows. */
    fun searchCards(html: String): List<Anime> = core.odSearchCards(html).map(::toAnime)

    fun detail(html: String, slug: String): Anime = core.odDetail(html, slug).let {
        Anime(
            id = OtakudesuId.anime(slug), title = it.title, synopsis = it.synopsis, alternativeTitles = it.alternativeTitles,
            poster = it.poster, cover = it.poster, type = it.type, year = it.year, status = it.status, studio = it.studio, genres = it.genres,
        )
    }

    fun episodeNumber(text: String): String? = core.odEpisodeNumber(text)

    /** Rows of the "Episode List" block (not Batch / Lengkap), as listed: newest first. */
    fun episodes(html: String, animeSlug: String): List<Episode> =
        core.odEpisodes(html, animeSlug).map { Episode(id = it.id, number = it.number, title = it.title, releaseDate = it.releaseDate) }

    fun episodeTitle(html: String): String = core.odEpisodeTitle(html)

    /** `.mirrorstream` anchors: label text plus base64 JSON {"id":..,"i":..,"q":".."} in data-content. */
    fun mirrors(html: String): List<OdMirror> = core.odMirrors(html)

    /** (nonce action, embed action) from the episode page's inline script; hard-coded values only as a fallback. */
    fun actions(html: String): Pair<String, String> = core.odActions(html).let { it.nonceAction to it.embedAction }

    fun jsonData(json: String): String? = core.odJsonData(json)

    fun decodeBase64(s: String): String? = core.odDecodeBase64(s)

    fun iframeSrc(html: String): String? = core.odIframeSrc(html)

    /** desustream player pages: odcdn keeps `const videoURL = "...mp4"`, odstream a playerjs `file:"...mp4"`. */
    fun desustreamVideo(html: String): String? = core.odDesustreamVideo(html)

    /** Mp4 (else MKV) download rows that offer Pixeldrain ("Pdrain"): quality plus the link to follow. */
    fun downloads(html: String): List<OdDownload> = core.odDownloads(html)
}
