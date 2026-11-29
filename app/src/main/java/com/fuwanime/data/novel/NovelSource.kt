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
class NovelSource(private val client: OkHttpClient) {

    private suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(BASE + path).header("User-Agent", UA)
            .header("Accept-Language", "id,en;q=0.8").build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IOException("HTTP ${res.code} untuk $path")
            body
        }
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
            synopsis = strip(firstMatch(html, """class="summary-text"[^>]*>(.*?)</""")),
            genres = (firstMatch(html, """class="novel-genre-tags"[^>]*>(.*?)</""") ?: "")
                .split(',', '|')
                .map { strip(it).trim() }
                .filter { it.isNotEmpty() },
            status = strip(firstMatch(html, """class="[^"]*status[^"]*"[^>]*>(.*?)</""")),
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
            val json = runCatching { get("/novel/$slug/chapters?from=$from&to=$to") }.getOrNull() ?: break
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
            val window = html.substring(m.range.first, minOf(html.length, m.range.first + 900))
            out += Novel(
                slug = slug,
                title = strip(firstMatch(window, """class="(?:new-title|card-heading)[^"]*"[^>]*>(.*?)</"""))
                    .ifBlank { slug.replace('-', ' ') },
                cover = abs(firstMatch(window, """src="(/static/covers/[^"]+)"""")),
                synopsis = strip(firstMatch(window, """class="[^"]*card-synopsis[^"]*"[^>]*>(.*?)</""")),
                genres = strip(firstMatch(window, """class="[^"]*card-genres[^"]*"[^>]*>(.*?)</"""))
                    .split(',').map { it.trim() }.filter { it.isNotEmpty() },
            )
        }
        return out
    }

    private fun abs(path: String?): String =
        if (path.isNullOrBlank()) "" else if (path.startsWith("http")) path else BASE + path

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
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&hellip;", "…")

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    companion object {
        const val BASE = "https://ranahnovel.com"
        private const val UA = "Mozilla/5.0 (Linux; Android 10)"
        private val SLUG = Regex("""href="/novel/([^/"?]+)"""")
    }
}
