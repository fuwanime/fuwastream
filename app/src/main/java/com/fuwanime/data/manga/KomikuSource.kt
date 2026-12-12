package com.fuwanime.data.manga

import com.fuwanime.util.runSuspendCatching
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

// Komiku (komiku.org): ~8000 Indonesian titles incl. classics and seinen/horror. HTML pages, read with small regexes.
// Ids: "km:<slug>" for titles, "km:/<chapter-path>/" for chapters.
const val KM_PREFIX = "km:"

fun isKomikuId(id: String): Boolean = id.startsWith(KM_PREFIX)

private val ENTITY = Regex("&#(x[0-9a-fA-F]+|\\d+);", RegexOption.IGNORE_CASE)

private val BR = Regex("(?i)\\s*<br\\s*/?>\\s*")

/**
 * Plain text from an HTML fragment (source synopses): `<br>` becomes a line break, other tags are dropped, common
 * entities decoded, spaces collapsed within each line and at most one blank line kept.
 */
fun htmlText(s: String): String = s.replace(BR, "\n").replace(Regex("<[^>]+>"), "")
    .replace(ENTITY) { m ->
        val v = m.groupValues[1]
        val code = if (v[0] in "xX") v.drop(1).toIntOrNull(16) else v.toIntOrNull()
        // Code points above U+FFFF need a surrogate pair; an invalid one stays as written.
        if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
    }
    .replace("&rsquo;", "\u2019").replace("&lsquo;", "\u2018").replace("&ldquo;", "\u201C").replace("&rdquo;", "\u201D")
    .replace("&hellip;", "\u2026").replace("&ndash;", "\u2013").replace("&mdash;", "\u2014").replace("&apos;", "'")
    .replace("&amp;", "&").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
    .lines().joinToString("\n") { it.replace(Regex("[ \\t]+"), " ").trim() }
    .replace(Regex("\n{3,}"), "\n\n").trim()

/** [htmlText] on one line, for titles, labels and genres. */
fun htmlLine(s: String): String = htmlText(s).replace(Regex("\\s+"), " ")

private fun slugOf(href: String): String? = Regex("/manga/([^/]+)/?").find(href)?.groupValues?.get(1)

/** Komiku's genre slug for a genre name: "Slice of Life" -> "slice-of-life". */
fun komikuGenreSlug(name: String): String = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

/** A list page from api.komiku.org (popular, latest, search): title, slug and cover per card. */
fun parseKomikuList(html: String): List<Manga> =
    Regex("""<div class="bge">.*?<a href="([^"]+)".*?<img[^>]+src="([^"]+)".*?<h3>\s*(.*?)\s*</h3>""", RegexOption.DOT_MATCHES_ALL)
        .findAll(html)
        .mapNotNull { m ->
            val slug = slugOf(m.groupValues[1]) ?: return@mapNotNull null
            Manga(
                id = KM_PREFIX + slug,
                title = htmlLine(m.groupValues[3]),
                coverUrl = htmlLine(m.groupValues[2]),
                description = "",
                tags = emptyList(),
                status = MangaStatus.UNKNOWN,
                year = null,
                author = null,
            )
        }
        .distinctBy { it.id }
        .toList()

private fun infoRow(html: String, label: String): String? =
    Regex("""<td>$label:</td><td[^>]*>(.*?)</td>""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1)?.let(::htmlText)?.ifBlank { null }

fun parseKomikuDetail(html: String, slug: String): Manga {
    val title = infoRow(html, "Judul")
        ?: Regex("""<meta property="og:title" content="(?:Komik )?([^"]+)"""").find(html)?.groupValues?.get(1)?.let(::htmlText)
        ?: slug
    return Manga(
        id = KM_PREFIX + slug,
        title = title,
        coverUrl = Regex("""<meta property="og:image" content="([^"]+)"""").find(html)?.groupValues?.get(1)?.substringBefore('?'),
        description = Regex("""<p class="desc"[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1)?.let(::htmlText).orEmpty(),
        tags = dedupeGenreNames(Regex("""<li class="genre">.*?<span>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL).findAll(html).map { htmlLine(it.groupValues[1]) }.asIterable()),
        status = when (infoRow(html, "Status")?.lowercase()) {
            "ongoing" -> MangaStatus.ONGOING
            "end", "completed", "tamat" -> MangaStatus.COMPLETED
            else -> MangaStatus.UNKNOWN
        },
        year = null,
        author = infoRow(html, "Author"),
        type = infoRow(html, "Tipe"),
        altTitles = infoRow(html, "Judul Alternatif")?.split(',', '/')?.map { it.trim() }?.filter { it.isNotEmpty() && it != title }.orEmpty(),
    )
}

/** The chapter table of a title page, newest first as Komiku lists it. Page counts are only known when read; 1 marks "readable". */
fun parseKomikuChapters(html: String): List<MangaChapter> {
    val date = SimpleDateFormat("dd/MM/yyyy", Locale.US)
    return Regex("""<td class="judulseries">.*?<a href="(/[^"]+)"[^>]*>.*?<b>(.*?)</b>.*?<td class="tanggalseries">\s*([^<]*?)\s*</td>""", RegexOption.DOT_MATCHES_ALL)
        .findAll(html)
        .map { m ->
            val label = htmlLine(m.groupValues[2])
            MangaChapter(
                id = KM_PREFIX + m.groupValues[1],
                number = Regex("""(\d+(?:\.\d+)?)""").find(label)?.groupValues?.get(1)?.trimStart('0')?.ifEmpty { "0" },
                title = label.takeUnless { Regex("""^Chapter\s+[\d.]+$""").matches(it) },
                language = "id",
                group = "Komiku",
                pages = 1,
                externalUrl = null,
                publishAt = runSuspendCatching { date.parse(m.groupValues[3])!!.time }.getOrDefault(0L),
            )
        }
        .toList()
}

private val LAZY_SRC = Regex("""\sdata-src="([^"]+)"""")
private val PLAIN_SRC = Regex("""\ssrc="([^"]+)"""")

/** Page images of a chapter, without Komiku's own promo banners. */
fun parseKomikuPages(html: String): List<String> {
    val start = html.indexOf("id=\"Baca_Komik\"").takeIf { it >= 0 } ?: 0
    // Pages may be lazy (data-src) and served from another image host; only uploaded pages count, not banners.
    return Regex("""<img[^>]*>""").findAll(html, start)
        .mapNotNull { tag -> (LAZY_SRC.find(tag.value) ?: PLAIN_SRC.find(tag.value))?.groupValues?.get(1) }
        .map(::htmlLine)
        .filter { it.startsWith("https://") && "/upload" in it }
        .distinct()
        .toList()
}

/** [remoteHost]: validated replacement site host from the remote sources file (the api.komiku.org list host stays compiled). */
class KomikuSource(private val client: OkHttpClient, private val remoteHost: () -> String? = { null }) : MangaSource {
    override val id = "km"
    override val hosts = listOf("komiku.org", "komiku.to")
    override val dohHosts get() = hosts + listOfNotNull(remoteHost())
    private val site get() = "https://${remoteHost() ?: "komiku.org"}"
    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("Komiku HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    /** [order]: "meta_value_num" (popular) or "modified" (latest). 10 titles per page. */
    suspend fun browse(order: String, page: Int = 1, tipe: String? = null, genre: String? = null): MangaPage {
        val path = if (page <= 1) "manga/" else "manga/page/$page/"
        val items = parseKomikuList(get("$API$path?orderby=$order" + (tipe?.let { "&tipe=$it" } ?: "") + (genre?.let { "&genre=${komikuGenreSlug(it)}" } ?: "")))
        return MangaPage(items, if (items.isEmpty()) 0 else Int.MAX_VALUE, (page - 1) * 10)
    }

    suspend fun search(query: String): List<Manga> =
        parseKomikuList(get("$API?post_type=manga&s=" + java.net.URLEncoder.encode(query.trim(), "UTF-8")))

    override suspend fun detail(id: String): Manga {
        val slug = id.removePrefix(KM_PREFIX)
        return parseKomikuDetail(get("$site/manga/$slug/"), slug)
    }

    override suspend fun chapters(id: String): List<MangaChapter> =
        pickChapters(parseKomikuChapters(get("$site/manga/${id.removePrefix(KM_PREFIX)}/")), "id")

    override suspend fun pages(chapterId: String): List<String> = parseKomikuPages(get(site + chapterId.removePrefix(KM_PREFIX)))

    /** The Komiku entry for a title (tries each name), matched by normalised title. */
    override suspend fun find(names: List<String>): Manga? {
        return firstHit(names, 3) { name -> search(name).firstOrNull { sameTitle(name, it.title, emptyList()) } }
    }

    private companion object {
        const val API = "https://api.komiku.org/"
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"
    }
}
