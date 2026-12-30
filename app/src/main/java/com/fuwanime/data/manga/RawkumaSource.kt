package com.fuwanime.data.manga

import com.fuwanime.util.runSuspendCatching
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

// Rawkuma (rawkuma.net): raw Japanese manga catalogue. Server-rendered WordPress pages,
// detail + chapter list in HTML, chapter images on cdn.rawkuma.com.
// Ids: "rk:<slug>" for titles, "rk:<slug>|<chapter-slug>" for chapters.
const val RK_PREFIX = "rk:"

fun isRawkumaId(id: String): Boolean = id.startsWith(RK_PREFIX)

class RawkumaSource(
    private val client: OkHttpClient,
    /** "Konten dewasa" setting: while off, Rawkuma's own listing hides explicit genres. */
    private val mature: suspend () -> Boolean = { true },
    /** Validated replacement host from the remote sources file, or null for the compiled one. */
    private val remoteHost: () -> String? = { null },
) : MangaSource {
    override val id = "rk"
    override val hosts = listOf("rawkuma.net", "rawkuma.com")
    override val dohHosts get() = hosts + listOfNotNull(remoteHost())

    /** Raw Japanese manga: never offered for Manhwa/Manhua (unknown type still passes). */
    override fun accepts(manga: Manga) =
        manga.type == null || (!manga.type.equals("Manhwa", ignoreCase = true) && !manga.type.equals("Manhua", ignoreCase = true))

    private val base get() = "https://${remoteHost() ?: "rawkuma.net"}"
    private val moshi = com.squareup.moshi.Moshi.Builder().build()
    private val mapAdapter = moshi.adapter(Map::class.java)

    private suspend fun get(url: String, referer: String = "$base/"): String? = runSuspendCatching {
        val req = Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Referer", referer)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        body(req)
    }.getOrNull()?.takeIf { it.length > 300 && "Just a moment" !in it }

    private suspend fun body(req: Request): String? {
        val call = client.newCall(req)
        call.timeout().timeout(NETWORK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        return call.cancellable { res -> if (!res.isSuccessful) null else res.body?.string() }
    }

    suspend fun browse(page: Int = 1): MangaPage {
        val pageNum = page.coerceAtLeast(1)
        // /latest-update/ now answers 404; the catalogue is the /library/ page.
        val html = get("$base/library/?page=$pageNum${matureQuery()}", "$base/library/")
            ?: return MangaPage(emptyList(), 0, 0)
        val items = parseList(html)
        return MangaPage(items, items.size, (pageNum - 1) * 24)
    }

    suspend fun search(query: String): List<Manga> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        // The site moved search from the WordPress admin-ajax endpoint to a server-rendered
        // /search?q= page; the nonce the old path needed is no longer emitted on /library/.
        val html = get("$base/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}", "$base/library/")
            ?: return emptyList()
        return parseSearch(html)
    }

    override suspend fun find(names: List<String>): Manga? {
        firstHit(names, 4) { name -> search(name).firstOrNull { sameTitle(name, it.title, it.altTitles) } }?.let { return it }
        for (name in names.filter { it.isNotBlank() }.distinct().take(2)) {
            val slug = slugify(name)
            if (slug.isBlank()) continue
            val m = runSuspendCatching { detail(idFor(slug)) }.getOrNull()
            if (m != null && sameTitle(name, m.title, m.altTitles)) return m
        }
        return null
    }

    override suspend fun detail(id: String): Manga {
        val slug = slugOf(id)
        if (slug.isBlank()) throw IllegalStateException("Manga not found")
        val html = get("$base/series/$slug") ?: throw IllegalStateException("Manga not found")
        return parseDetail(html, slug)
    }

    override suspend fun chapters(id: String): List<MangaChapter> {
        val slug = slugOf(id)
        if (slug.isBlank()) return emptyList()
        val html = get("$base/series/$slug") ?: return emptyList()
        return pickChapters(parseChapters(html, slug), "ja")
    }

    override suspend fun pages(chapterId: String): List<String> {
        val raw = chapterId.removePrefix(RK_PREFIX)
        val slug = raw.substringBefore('|').trim()
        val chapterSlug = raw.substringAfter('|', "").trim().trim('/')
        if (slug.isBlank() || chapterSlug.isBlank()) return emptyList()
        val html = get("$base/series/$slug/chapter/$chapterSlug", "$base/series/$slug") ?: return emptyList()
        return parsePages(html)
    }

    internal fun parseList(html: String): List<Manga> {
        val out = LinkedHashMap<String, Manga>()
        // Nuxt cards: <article class="card"><a href="/series/<slug>"><img src=... alt="X cover"></a>
        // <a class="title mangaLink" href="/series/<slug>">X</a>. Old /manga/ + <h1> markup is gone.
        val titleRe = Regex("""(?s)<a[^>]+href="(?:${Regex.escape(base)})?/series/([^"/]+)[^"]*"[^>]*class="[^"]*\btitle\b[^"]*"[^>]*>(.*?)</a>""")
        for (m in titleRe.findAll(html)) {
            val slug = m.groupValues[1]
            // Nuxt alt text is "<title> cover"; the anchor text is the clean title, so drop a
            // trailing " cover" if the fallback picked the alt up.
            val title = htmlLine(m.groupValues[2]).replace(Regex("""\s+cover$""", RegexOption.IGNORE_CASE), "").trim()
            if (title.isBlank() || slug in out) continue
            // The old theme put the status line above the title anchor; the Nuxt card puts it in
            // .cardBody below it, so look both ways and take the nearest match.
            val after = html.substring(m.range.last + 1, (m.range.last + 1 + 1_500).coerceAtMost(html.length))
            val before = html.substring((m.range.first - 6_000).coerceAtLeast(0), m.range.first)
            val statusText = Regex(""">\s*(Ongoing|Completed|Hiatus|Cancelled)\s*<""", RegexOption.IGNORE_CASE)
                .find(after)?.groupValues?.get(1)
                ?: Regex(""">\s*(Ongoing|Completed|Hiatus|Cancelled)\s*<""", RegexOption.IGNORE_CASE)
                    .findAll(before).lastOrNull()?.groupValues?.get(1)
            out[slug] = Manga(
                id = idFor(slug),
                title = title,
                coverUrl = coverBefore(html, m.range.first, title),
                description = "",
                tags = emptyList(),
                status = statusOf(statusText),
                year = null,
                author = null,
                type = "Manga",
            )
        }
        return out.values.toList()
    }

    internal fun parseSearch(html: String): List<Manga> {
        val out = LinkedHashMap<String, Manga>()
        // Nuxt search results use the same card markup as the catalogue: /series/<slug> links and
        // an <a class="title mangaLink"> anchor; there is no <h3> heading any more.
        val linkRe = Regex("""(?s)<a[^>]+href="(?:${Regex.escape(base)})?/series/([^"/]+)[^"]*"[^>]*>(.*?)</a>""")
        for (m in linkRe.findAll(html)) {
            val slug = m.groupValues[1]
            if (slug in setOf("series", "genre", "library")) continue
            val block = m.groupValues[2]
            val rawTitle = Regex("""(?s)<h3[^>]*>(.*?)</h3>""").find(block)?.groupValues?.get(1)?.let(::htmlLine)
                ?: Regex("""<img[^>]+alt="([^"]+)"""", RegexOption.IGNORE_CASE).find(block)
                    ?.groupValues?.get(1)?.let(::htmlLine)
                ?: htmlLine(block).takeIf { it.isNotBlank() }
                ?: continue
            // Nuxt card alt text is "<title> cover"; strip the suffix whichever path produced it.
            val title = rawTitle.replace(Regex("""\s+cover$""", RegexOption.IGNORE_CASE), "").trim()
            if (title.isBlank() || slug in out) continue
            val cover = Regex("""<img[^>]+>""").find(block)?.value?.let(::imgSrc)?.let(::absUrl)
                ?: Regex("""<img[^>]+src="(https://cdn\.rawkuma\.com/[^"]+)"""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.get(1)
            out[slug] = Manga(
                id = idFor(slug),
                title = title,
                coverUrl = cover,
                description = "",
                tags = emptyList(),
                status = MangaStatus.UNKNOWN,
                year = null,
                author = null,
                type = "Manga",
            )
        }
        return out.values.toList()
    }

    internal fun parseDetail(html: String, slug: String): Manga {
        val book = bookJsonLd(html)
        val title = jsonText(book?.get("name"))?.let(::htmlLine)?.takeIf { it.isNotBlank() }
            ?: Regex("""(?s)<h1[^>]*>(.*?)</h1>""").findAll(html)
                .map { htmlLine(it.groupValues[1]) }
                .lastOrNull { it.isNotBlank() && !it.equals("Last Updates", ignoreCase = true) }
            ?: slug.replace('-', ' ').replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ENGLISH) else it.toString() }
        val cover = imageUrl(book?.get("image"))?.let(::absUrl)
            ?: imageWithClass(html, "wp-post-image")
        val description = jsonText(book?.get("description"))?.let(::htmlText)?.trim().orEmpty()
            .ifBlank {
                Regex("""(?s)itemprop="description"[^>]*>(.*?)</div>""").find(html)
                    ?.groupValues?.get(1)?.let(::htmlText)?.trim().orEmpty()
            }
        val jsonGenres = jsonStrings(book?.get("genre"))
        val genres = dedupeGenreNames(
            if (jsonGenres.isNotEmpty()) jsonGenres
            else Regex("""(?s)itemprop="genre"[^>]*>\s*<span[^>]*>(.*?)</span>""").findAll(html)
                .map { htmlLine(it.groupValues[1]) }.toList(),
        )
        val completed = book?.get("isCompleted") == true
        val status = if (completed) MangaStatus.COMPLETED else statusOf(jsonText(book?.get("creativeWorkStatus")))
        val year = yearOf(jsonText(book?.get("datePublished")) ?: jsonText(book?.get("dateCreated")))
        val authors = when (val raw = book?.get("author")) {
            is List<*> -> raw.mapNotNull(::jsonText)
            else -> listOfNotNull(jsonText(raw))
        }
        val alts = jsonStrings(book?.get("alternateName"))
            .filterNot { it.equals(title, ignoreCase = true) }
            .distinct()
        return Manga(
            id = idFor(slug),
            title = title,
            coverUrl = cover,
            description = description,
            tags = genres,
            status = status,
            year = year,
            author = authors.joinToString().ifBlank { null },
            altTitles = alts,
            type = typeFromHtml(html) ?: "Manga",
        )
    }

    internal fun parseChapters(html: String, slug: String): List<MangaChapter> {
        // Nuxt chapter rows no longer carry data-chapter-number: each row is a
        // <div class="chapterRowV11"> holding <a href="/series/<slug>/chapter/<n>">Chapter <n></a>.
        val starts = Regex("""class="[^"]*chapterRowV11[^"]*"""").findAll(html).toList()
        val out = ArrayList<MangaChapter>(starts.size)
        for ((i, m) in starts.withIndex()) {
            val end = starts.getOrNull(i + 1)?.range?.first ?: minOf(html.length, m.range.first + 5_000)
            val block = html.substring(m.range.first, end)
            val href = Regex("""href="((?:${Regex.escape(base)})?/series/[^"/]+/chapter/[^"]+)""")
                .find(block)?.groupValues?.get(1)?.trim() ?: continue
            val chapterSlug = href.trimEnd('/').substringAfterLast('/')
            val label = Regex("""class="[^"]*chapterMainLink[^"]*"[^>]*>\s*Chapter\s*([^<]*)<""")
                .find(block)?.groupValues?.get(1)?.trim()
            val number = Regex("""^chapter-(.+)$""").find(chapterSlug)?.groupValues?.get(1)?.trim()
                ?: label?.let { Regex("""^([0-9]+(?:\.[0-9]+)?)""").find(it)?.groupValues?.get(1) }
            val chapterTitle = label?.replace(Regex("""^[0-9]+(?:\.[0-9]+)*\s*[:\-–]?\s*"""), "")?.trim()
                ?.takeIf { it.isNotBlank() }
            val time = Regex("""<time[^>]*datetime="([^"]+)"""").find(block)?.groupValues?.get(1)
            out += MangaChapter(
                id = "$RK_PREFIX$slug|$chapterSlug",
                number = number?.ifBlank { null },
                title = chapterTitle,
                language = "ja",
                group = "Rawkuma",
                pages = 1,
                externalUrl = null,
                publishAt = parseIsoDate(time),
            )
        }
        return out.distinctBy { it.id }
    }

    internal fun parsePages(html: String): List<String> {
        // The reader used to wrap pages in <section data-image-data>; the Nuxt reader puts them in
        // <img class="fitWidth readerPage"> inside .readerPages, so match that class first and fall
        // back to the whole document.
        val section = Regex("""(?s)<div[^>]+class="[^"]*readerPages[^"]*"[^>]*>(.*?)</div>\s*</div>""")
            .find(html)?.groupValues?.get(1)
            ?: Regex("""(?s)<section[^>]+data-image-data[^>]*>(.*?)</section>""")
                .find(html)?.groupValues?.get(1)
            ?: html
        val images = Regex("""<img[^>]+>""").findAll(section).mapNotNull { imgSrc(it.value) }
            .map(::absUrl)
            .filter { "cdn.rawkuma.com" in it }
            .filter { Regex("""\.(jpg|jpeg|png|webp)(\?|$)""", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            .distinct().toList()
        if (images.isNotEmpty()) return images
        return Regex("""https://cdn\.rawkuma\.com/[^"'\s\\<>]+\.(?:jpg|jpeg|png|webp)""", RegexOption.IGNORE_CASE)
            .findAll(html).map { it.value }.distinct().toList()
    }

    private suspend fun matureQuery(): String =
        if (mature()) "" else "&genre_exclude=adult,smut,ecchi,mature,hentai"

    @Suppress("UNCHECKED_CAST")
    private fun bookJsonLd(html: String): Map<String, Any?>? {
        // Nuxt emits one schema-org graph; the series node is an entry of @graph, not the root.
        val scripts = Regex("""(?s)<script type="application/ld\+json"[^>]*>(.*?)</script>""").findAll(html)
        for (m in scripts) {
            val parsed = runSuspendCatching { mapAdapter.fromJson(m.groupValues[1].trim()) as? Map<*, *> }.getOrNull()
                ?: continue
            val root = parsed.entries.associate { it.key.toString() to it.value }
            val nodes = (root["@graph"] as? List<*>)?.mapNotNull { it as? Map<*, *> }?.map { n ->
                n.entries.associate { e -> e.key.toString() to e.value }
            } ?: listOf(root)
            for (node in nodes) {
                val types = when (val t = node["@type"]) {
                    is List<*> -> t.mapNotNull { it?.toString() }
                    is String -> listOf(t)
                    else -> emptyList()
                }
                if (types.any { it == "Book" || it == "ComicSeries" }) return node
            }
        }
        return null
    }

    private fun jsonText(value: Any?): String? = when (value) {
        is String -> value
        is Map<*, *> -> (value["name"] ?: value["url"])?.toString()
        is List<*> -> value.firstNotNullOfOrNull(::jsonText)
        else -> null
    }

    private fun jsonStrings(value: Any?): List<String> = when (value) {
        is String -> value.split(',')
        is List<*> -> value.mapNotNull { if (it is String) it else null }
        else -> emptyList()
    }.map { it.trim() }.filter { it.isNotBlank() }

    private fun imageUrl(value: Any?): String? = when (value) {
        is String -> value
        is Map<*, *> -> (value["url"] ?: value["contentUrl"])?.toString()
        is List<*> -> value.firstNotNullOfOrNull(::imageUrl)
        else -> null
    }

    private fun imageWithClass(html: String, className: String): String? =
        Regex("""<img[^>]*>""").findAll(html)
            .firstOrNull { className in it.value }
            ?.value?.let(::imgSrc)?.let(::absUrl)

    private fun coverBefore(html: String, end: Int, title: String): String? {
        val start = (end - 6_000).coerceAtLeast(0)
        val window = html.substring(start, end)
        val tags = Regex("""<img[^>]+>""").findAll(window).toList()
        val match = tags.lastOrNull { tag ->
            val alt = Regex("""alt="([^"]*)"""", RegexOption.IGNORE_CASE).find(tag.value)?.groupValues?.get(1)
            alt != null && htmlLine(alt).equals(title, ignoreCase = true)
        } ?: tags.lastOrNull { "wp-content/uploads" in it.value || "cdn.rawkuma.com" in it.value }
        return match?.value?.let(::imgSrc)?.let(::absUrl)
    }

    private fun typeFromHtml(html: String): String? =
        Regex("""(?s)<span[^>]*>\s*Type\s*</span>.{0,300}?<p[^>]*>\s*(Manga|Manhwa|Manhua)\s*</p>""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
            ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ENGLISH) else it.toString() }

    private fun statusOf(raw: String?): MangaStatus = when {
        raw == null -> MangaStatus.UNKNOWN
        raw.contains("ongoing", true) || raw.contains("releasing", true) -> MangaStatus.ONGOING
        raw.contains("completed", true) || raw.contains("finished", true) -> MangaStatus.COMPLETED
        raw.contains("hiatus", true) -> MangaStatus.HIATUS
        raw.contains("cancel", true) || raw.contains("discontinu", true) -> MangaStatus.CANCELLED
        else -> MangaStatus.UNKNOWN
    }

    private fun yearOf(raw: String?): Int? =
        Regex("""\b(?:19|20)\d{2}\b""").find(raw.orEmpty())?.value?.toIntOrNull()

    private fun parseIsoDate(raw: String?): Long {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd",
        )
        for (pattern in patterns) {
            val parsed = runSuspendCatching {
                SimpleDateFormat(pattern, Locale.ENGLISH).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return 0L
    }

    private fun imgSrc(tag: String): String? =
        Regex("""\sdata-src="([^"]+)"""").find(tag)?.groupValues?.get(1)
            ?: Regex("""\ssrc="([^"]+)"""").find(tag)?.groupValues?.get(1)

    private fun absUrl(url: String): String = when {
        url.startsWith("//") -> "https:$url"
        url.startsWith("http") -> url
        url.startsWith("/") -> base + url
        else -> "$base/$url"
    }

    private fun idFor(slug: String) = "$RK_PREFIX$slug"

    private fun slugOf(id: String) = id.removePrefix(RK_PREFIX).substringBefore('|').trim()

    private fun slugify(name: String): String = name.lowercase(Locale.ENGLISH)
        .replace(Regex("[^a-z0-9]+"), "-").trim('-')

    private companion object {
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"
        const val NETWORK_TIMEOUT_MS = 6_000L
    }
}
