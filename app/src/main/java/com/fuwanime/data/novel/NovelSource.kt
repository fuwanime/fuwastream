package com.fuwanime.data.novel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Small HTML scraper for ranahnovel.com (Indonesian light novels, text chapters).
 * The catalogue/search pages share a card shape; the chapter page puts the prose in
 * `.chapter-content`. Everything is best-effort — a missing element yields an empty field
 * rather than throwing, so one bad page never blanks the whole list.
 */
class NovelSource(private val client: OkHttpClient, private val base: () -> String = { BASE }) {

    private suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(base() + path).header("User-Agent", UA)
            .header("Accept-Language", "id,en;q=0.8").build()
        var attempt = 0
        while (true) {
            val res = client.newCall(req).execute()
            res.use {
                val body = it.body?.string().orEmpty()
                if (it.isSuccessful) return@withContext body
                // The chapter-list walk issues ~24 requests back to back and the site starts
                // answering 429 after roughly 20; the window clears in about a minute.
                if (it.code == 429 && attempt < MAX_429_RETRIES) {
                    attempt++
                    val wait = RETRY_BASE_MS * attempt
                    Thread.sleep(wait)
                    continue
                }
                throw IOException("HTTP ${it.code} untuk $path")
            }
        }
        @Suppress("UNREACHABLE_CODE")
        ""
    }

    suspend fun browse(page: Int = 1): List<Novel> =
        parseCards(get(if (page <= 1) "/novels?sort=new" else "/novels?sort=new&page=$page"))

    suspend fun search(query: String): List<Novel> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return parseCards(get("/search?q=" + enc(q)))
    }

    suspend fun detail(slug: String): Novel {
        val html = get("/novel/$slug")
        val title = firstTagText(html, "h1").ifBlank { slug.replace('-', ' ') }
        return Novel(
            slug = slug,
            title = title,
            cover = abs(firstMatch(html, """src="(/static/covers/[^"]+)"""")),
            synopsis = strip(firstMatch(html, """class="summary-text"[^>]*>(.*?)</div>""")),
            genres = (firstMatch(html, """class="novel-genre-tags"[^>]*>(.*?)</div>""") ?: "").replace("</a>", ",")
                .split(',', '|')
                .map { strip(it).trim() }
                .filter { it.isNotEmpty() },
            status = strip(firstMatch(html, """class="[^"]*status[^"]*"[^>]*>(.*?)</""") ?: firstMatch(html, """>Status</span>\s*<span>(.*?)</span>""")),
        )
    }

    suspend fun chapters(slug: String): List<NovelChapter> {
        // The chapter list is lazy-loaded in groups of 25; the detail HTML only carries the
        // group ranges (data-to). Walk the ranges through the JSON endpoint to get every chapter.
        val html = get("/novel/$slug")
        val maxTo = Regex("""data-to="(\d+)"""").findAll(html)
            .mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: 1
        val out = LinkedHashMap<Int, String>()
        var from = 1
        while (from <= maxTo) {
            val to = from + 24
            // A failed group must not throw away the chapters already collected; get() retries a
            // 429, and anything that still fails is skipped so the rest of the list still loads.
            val json = runCatching { get("/novel/$slug/chapters?from=$from&to=$to") }.getOrNull()
            if (json == null) {
                from = to + 1
                continue
            }
            runCatching {
                val arr = org.json.JSONObject(json).optJSONArray("chapters") ?: return@runCatching
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val num = o.optInt("num", 0)
                    if (num > 0) out[num] = o.optString("title", "")
                }
            }
            from = to + 1
        }
        return out.map { (n, t) -> NovelChapter(n, t) }.sortedByDescending { it.number }
    }

    /** Chapter prose as plain text with paragraph breaks preserved. */
    suspend fun chapterText(slug: String, number: Int): String {
        val html = get("/novel/$slug/chapter-$number")
        // Prefer the real prose container; the "-source" one is the original-language fallback.
        val inner = firstMatch(html, """class="chapter-content"[^>]*>(.*?)</div>""")
            ?: firstMatch(html, """class="chapter-content chapter-source"[^>]*>(.*?)</div>""")
            ?: ""
        return toText(inner)
    }

    // ---- parsing helpers -------------------------------------------------

    private fun parseCards(html: String): List<Novel> {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<Novel>()
        for (m in SLUG.findAll(html)) {
            val slug = m.groupValues[1]
            if (!seen.add(slug)) continue
            // The title and cover sit before the link inside the card, so read the whole card when there is one.
            // A link with another novel link between it and the card start is a stray one, not this card's.
            val card = html.lastIndexOf(CARD, m.range.first).takeIf { SLUG.find(html.substring(it, m.range.first)) == null } ?: -1
            val window = if (card < 0) html.substring(m.range.first, minOf(html.length, m.range.first + 900))
            else html.substring(card, html.indexOf(CARD, card + 1).takeIf { it > 0 } ?: minOf(html.length, card + 4000))
            out += Novel(
                slug = slug,
                title = strip(firstMatch(window, """class="(?:new-title|card-heading)[^"]*"[^>]*>(.*?)</"""))
                    .ifBlank { slug.replace('-', ' ') },
                cover = abs(firstMatch(window, """src="(/static/covers/[^"]+)"""")),
                synopsis = strip(firstMatch(window, """class="[^"]*card-synopsis[^"]*"[^>]*>(.*?)</""")),
                genres = strip(firstMatch(window, """class="[^"]*card-genres[^"]*"[^>]*>(.*?)</div>""")?.replace("</a>", ","))
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() },
            )
        }
        return out
    }

    private fun abs(path: String?): String =
        if (path.isNullOrBlank()) "" else if (path.startsWith("http")) path else base() + path

    private fun firstMatch(html: String, pattern: String): String? =
        Regex(pattern, RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.getOrNull(1)

    private fun allMatches(html: String, pattern: String): List<String> =
        Regex(pattern, RegexOption.DOT_MATCHES_ALL).findAll(html).map { it.groupValues[1] }.toList()

    private fun firstTagText(html: String, tag: String): String =
        strip(firstMatch(html, "<$tag[^>]*>(.*?)</$tag>") ?: "")

    private fun strip(html: String?): String =
        (html ?: "").replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ").trim().let(::decode)

    private fun toText(html: String): String {
        val withBreaks = html
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|div|h[1-6]|li)>"), "\n\n")
        return decode(withBreaks.replace(Regex("<[^>]+>"), ""))
            .replace("\r", "")
            .lines().joinToString("\n") { it.trim() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun decode(s: String): String = s
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#34;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&hellip;", "…")

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    companion object {
        const val BASE = "https://ranahnovel.com"
        /** The site 429s after ~20 rapid requests; back off and retry rather than losing the list. */
        private const val MAX_429_RETRIES = 3
        private const val RETRY_BASE_MS = 15_000L
        private const val UA = "Mozilla/5.0 (Linux; Android 10)"
        private const val CARD = "class=\"card novel-card"
        private val SLUG = Regex("""href="/novel/([^/"?]+)"""")
    }
}
