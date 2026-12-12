package com.fuwanime.data.core

/** Reference html/json readers for Otakudesu (the Rust port in otakudesu.rs mirrors every regex); reached through [KotlinCore]. */
internal object OtakudesuKotlin {
    private val DOT = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)

    // Last-known values, used only when the inline script cannot be read.
    private const val FALLBACK_NONCE_ACTION = "aa1208d27f29ca340c92c66d1926f13f"
    private const val FALLBACK_EMBED_ACTION = "2a3505c93b0035d3f455df82bf976b84"

    private fun clean(s: String): String = s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#8217;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ").trim()

    fun hasNext(html: String): Boolean = Regex("""class="next page-numbers"""").containsMatchIn(html)

    private fun status(raw: String): String = when (raw.trim().lowercase()) {
        "ongoing" -> "ONGOING"
        "completed" -> "COMPLETED"
        else -> raw.trim()
    }

    private fun slugOf(href: String): String? = Regex("""/anime/([^/"?#]+)""").find(href)?.groupValues?.get(1)

    fun cards(html: String, status: String): List<OdCard> = html.split("""<div class="detpost">""").drop(1).mapNotNull { chunk ->
        val slug = slugOf(chunk) ?: return@mapNotNull null
        val poster = Regex("""<img[^>]+src="([^"]+)"""").find(chunk)?.groupValues?.get(1).orEmpty()
        val title = clean(Regex("""<h2 class="jdlflm">(.*?)</h2>""", DOT).find(chunk)?.groupValues?.get(1).orEmpty())
        OdCard(id = "od:$slug", title = title.ifBlank { slug }, poster = poster, status = status, genres = emptyList())
    }.distinctBy { it.id }

    fun searchCards(html: String): List<OdCard> = html.split("<li").drop(1).mapNotNull { chunk ->
        val link = Regex("""<h2>\s*<a href="([^"]+)"[^>]*>(.*?)</a>""", DOT).find(chunk) ?: return@mapNotNull null
        val slug = slugOf(link.groupValues[1]) ?: return@mapNotNull null
        val poster = Regex("""<img[^>]+src="([^"]+)"""").find(chunk)?.groupValues?.get(1).orEmpty()
        val genres = Regex("""<b>Genres</b>(.*?)</div>""", DOT).find(chunk)?.groupValues?.get(1).orEmpty()
        val state = Regex("""<b>Status</b>\s*:\s*([^<]+)""", DOT).find(chunk)?.groupValues?.get(1).orEmpty()
        OdCard(
            id = "od:$slug",
            // Search appends the status in brackets: "Title (Ongoing)".
            title = clean(link.groupValues[2]).replace(Regex("""\s*\((Ongoing|Completed|Drop)\)$""", RegexOption.IGNORE_CASE), ""),
            poster = poster, status = status(state),
            genres = Regex("""<a [^>]*>([^<]+)</a>""").findAll(genres).map { clean(it.groupValues[1]) }.toList(),
        )
    }.distinctBy { it.id }

    private fun info(html: String, label: String): String =
        Regex("""<b>$label\s*</b>\s*:\s*(.*?)</span>""", DOT).find(html)?.groupValues?.get(1).orEmpty()

    fun detail(html: String, slug: String): OdDetail {
        val title = clean(Regex("""<div class="jdlrx">\s*<h1[^>]*>(.*?)</h1>""", DOT).find(html)?.groupValues?.get(1).orEmpty())
            .replace(Regex("""\s*Subtitle Indonesia$""", RegexOption.IGNORE_CASE), "")
            .ifBlank { clean(info(html, "Judul")) }.ifBlank { slug }
        val poster = Regex("""<div class="fotoanime">.*?<img[^>]+src="([^"]+)"""", DOT).find(html)?.groupValues?.get(1).orEmpty()
        val synopsis = Regex("""<div class="sinopc">(.*?)</div>""", DOT).find(html)?.groupValues?.get(1).orEmpty()
            .let { s -> Regex("""<p[^>]*>(.*?)</p>""", DOT).findAll(s).map { clean(it.groupValues[1]) }.filter { it.isNotEmpty() }.joinToString("\n\n") }
        return OdDetail(
            title = title,
            synopsis = synopsis,
            alternativeTitles = clean(info(html, "Japanese")),
            poster = poster,
            type = clean(info(html, "Tipe")),
            year = Regex("""(\d{4})""").find(clean(info(html, "Tanggal Rilis")))?.value.orEmpty(),
            status = status(clean(info(html, "Status"))),
            studio = clean(info(html, "Studio")),
            genres = Regex("""<a [^>]*>([^<]+)</a>""").findAll(info(html, "Genre")).map { clean(it.groupValues[1]) }.toList(),
        )
    }

    fun episodeNumber(text: String): String? = Regex("""Episode\s+(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)

    fun episodes(html: String, animeSlug: String): List<OdEpisode> {
        val blocks = html.split("""<div class="episodelist">""").drop(1)
        val block = (blocks.firstOrNull { "Episode List" in it } ?: blocks.firstOrNull { "/episode/" in it }).orEmpty().substringBefore("</ul>")
        val rows = Regex("""<li>(.*?)</li>""", DOT).findAll(block).mapNotNull { li ->
            val link = Regex("""<a href="[^"]*/episode/([^/"?#]+)/?"[^>]*>(.*?)</a>""", DOT).find(li.groupValues[1]) ?: return@mapNotNull null
            val title = clean(link.groupValues[2])
            OdEpisode(
                id = "od:$animeSlug:${link.groupValues[1]}",
                number = episodeNumber(title).orEmpty(),
                title = title,
                releaseDate = clean(Regex("""<span class="zeebr">(.*?)</span>""", DOT).find(li.groupValues[1])?.groupValues?.get(1).orEmpty()),
            )
        }.toList()
        // A movie page has one unnumbered row; give it episode 1 so fallback matching and history work.
        return if (rows.size == 1 && rows[0].number.isBlank()) listOf(rows[0].copy(number = "1")) else rows
    }

    fun episodeTitle(html: String): String = clean(Regex("""<h1 class="posttl">(.*?)</h1>""", DOT).find(html)?.groupValues?.get(1).orEmpty())

    fun mirrors(html: String): List<OdMirror> {
        val block = html.substringAfter("""class="mirrorstream"""", "")
        return Regex("""<a[^>]*data-content="([^"]+)"[^>]*>([^<]*)</a>""", DOT).findAll(block).mapNotNull { m ->
            val json = decodeBase64(m.groupValues[1]) ?: return@mapNotNull null
            val id = Regex(""""id"\s*:\s*"?(\d+)""").find(json)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
            val index = Regex(""""i"\s*:\s*"?(\d+)""").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            val q = Regex(""""q"\s*:\s*"([^"]*)"""").find(json)?.groupValues?.get(1).orEmpty()
            OdMirror(clean(m.groupValues[2]), id, index, q)
        }.toList()
    }

    fun actions(html: String): OdActions {
        val hash = """["']([0-9a-f]{32})["']"""
        val embed = Regex("""nonce\s*:[^{}]*?action\s*:\s*$hash""").find(html)?.groupValues?.get(1)
        val all = Regex("""action\s*:\s*$hash""").findAll(html).map { it.groupValues[1] }.toList()
        val nonce = Regex("""data\s*:\s*\{\s*action\s*:\s*$hash\s*\}""").find(html)?.groupValues?.get(1)
            ?: all.firstOrNull { it != embed }
        return OdActions(nonce ?: FALLBACK_NONCE_ACTION, embed ?: FALLBACK_EMBED_ACTION)
    }

    fun jsonData(json: String): String? = Regex(""""data"\s*:\s*"([^"]*)"""").find(json)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }

    private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    /** Base64 as android.util.Base64.DEFAULT reads it (whitespace skipped, padding optional), in plain Kotlin so JVM tests need no Android. */
    fun decodeBase64(s: String): String? {
        val out = java.io.ByteArrayOutputStream()
        var acc = 0
        var n = 0 // data characters in the current group of four
        var pad = 0 // '=' seen; a group can only be closed by padding after 2 or 3 of them
        for (c in s) {
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') continue
            if (c == '=') {
                pad = when {
                    n == 2 && pad == 0 -> 1
                    (n == 2 && pad == 1) || (n == 3 && pad == 0) -> 2
                    else -> return null
                }
                continue
            }
            val v = B64.indexOf(c)
            if (v < 0 || pad > 0) return null
            acc = (acc shl 6) or v
            if (++n == 4) {
                out.write(acc shr 16)
                out.write(acc shr 8)
                out.write(acc)
                n = 0
            }
        }
        when {
            n == 0 -> {}
            n == 2 && pad != 1 -> out.write(acc shr 4)
            n == 3 && pad != 1 -> {
                out.write(acc shr 10)
                out.write(acc shr 2)
            }
            else -> return null
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    fun iframeSrc(html: String): String? = Regex("""<iframe[^>]+src="([^"]+)"""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.replace("&amp;", "&")

    fun desustreamVideo(html: String): String? =
        Regex("""const videoURL\s*=\s*"([^"]+)"""").find(html)?.groupValues?.get(1)
            ?: Regex("""file\s*:\s*"([^"]+\.mp4[^"]*)"""").find(html)?.groupValues?.get(1)

    fun downloads(html: String): List<OdDownload> {
        val block = html.substringAfter("""class="download"""", "")
        val rows = Regex("""<li>(.*?)</li>""", DOT).findAll(block).mapNotNull { li ->
            val row = li.groupValues[1]
            val m = Regex("""<strong>\s*(Mp4|MKV)\s*(\d{3,4}p)\s*</strong>""", DOT).find(row) ?: return@mapNotNull null
            val href = Regex("""<a href="([^"]+)"[^>]*>\s*(?:Pdrain|Pixeldrain)\s*</a>""", DOT).find(row)?.groupValues?.get(1) ?: return@mapNotNull null
            m.groupValues[1].equals("mp4", ignoreCase = true) to OdDownload(m.groupValues[2], href.replace("&amp;", "&"))
        }.toList()
        // An MKV row counts only for a quality with no Mp4 row (some episodes have 1080p only as MKV).
        return rows.filter { (mp4, r) -> mp4 || rows.none { it.first && it.second.quality == r.quality } }.map { it.second }
    }
}
