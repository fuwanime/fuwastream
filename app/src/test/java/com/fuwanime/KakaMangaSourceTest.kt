package com.fuwanime

import com.fuwanime.data.manga.KakaMangaSource
import com.fuwanime.data.manga.MangaStatus
import com.fuwanime.data.manga.mangaImageReferer
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The legacy KakaManga fixtures are SYNTHETIC (written from the parser's own selectors). The MangaGoku
 * fixtures below are trimmed captures of the live markup taken with curl: the family now serves from
 * www.mangagoku.com (Next.js), and katamanga/kakamanga/nelomanga only redirect there.
 */
class KakaMangaSourceTest {
    private val source = KakaMangaSource(OkHttpClient())
    private val base = "https://www.mangagoku.com"

    private val listHtml = """
        <div class="story_item"><a href="$base/manga/some-title"><img src="https://img.example.test/c1.jpg"></a>
        <h3 class="story_name"><a href="$base/manga/some-title" title="Some Title">Some Title</a></h3></div>
        <div class="story_item"><span>Manhwa</span><a href="/manga/second-title"><img data-src="/covers/2.jpg"></a>
        <h3><a href="/manga/second-title">Second &amp; Title</a></h3></div>
        <div class="story_item"><a href="/manga/list"><h3><a>Not a title</a></h3></a></div>
    """.trimIndent()

    @Test fun parseListMapsIdsTitlesCoversAndTypes() {
        val list = source.parseList(listHtml, base)
        assertEquals(listOf("kk:some-title|$base", "kk:second-title|$base"), list.map { it.id })
        assertEquals(listOf("Some Title", "Second & Title"), list.map { it.title })
        assertEquals(listOf("https://img.example.test/c1.jpg", "$base/covers/2.jpg"), list.map { it.coverUrl })
        assertEquals(listOf(null, "Manhwa"), list.map { it.type })
    }

    @Test fun parseListFallsBackToTitledLinks() {
        val list = source.parseList("""<a href="/manga/linked-one" title="Linked One">x</a>""", base)
        assertEquals(listOf("Linked One"), list.map { it.title })
    }

    @Test fun parseSearchUsesTheListParser() {
        assertEquals(source.parseList(listHtml, base), source.parseSearch(listHtml, base))
    }

    @Test fun parseDetailMapsTitleStatusGenresAuthorAndAltTitles() {
        val html = """
            <html><head><meta property="og:image" content="https://img.example.test/og.jpg"></head><body>
            <div class="manga-info-pic"><img src="/cover.jpg"></div>
            <ul class="manga-info-text">
              <li><h1>Some Title</h1></li>
              <li><span>Alternative :</span> Alt One; Alt Two</li>
              <li><span>Author(s) :</span><a href="/author/a">Jane Doe</a><a href="/author/b">John Roe</a></li>
              <li><span>Status :</span> Ongoing</li>
              <li><span>Genres :</span><a href="/genre/action">Action</a><a href="/genre/drama">Drama</a></li>
            </ul>
            <div id="noidungm">A short <b>synopsis</b>.</div>
            <script>{"genre":["Action","Manhwa"]}</script>
            </body></html>
        """.trimIndent()
        val m = source.parseDetail(html, "some-title", base)
        assertEquals("kk:some-title|$base", m.id)
        assertEquals("Some Title", m.title)
        assertEquals("$base/cover.jpg", m.coverUrl)
        assertEquals(MangaStatus.ONGOING, m.status)
        assertEquals(listOf("Action", "Drama"), m.tags)
        assertEquals("Jane Doe, John Roe", m.author)
        assertEquals(listOf("Alt One", "Alt Two"), m.altTitles)
        assertEquals("Manhwa", m.type)
        assertEquals("A short synopsis.", m.description)
    }

    @Test fun parseChaptersApiMapsNumbersSlugsAndDates() {
        val json = """{"success":true,"data":{"chapters":[
            {"chapter_slug":"chapter-2","chapter_name":"Chapter 2: Second","chapter_num":2,"updated_at":"2025-10-26T06:14:51.000000Z"},
            {"chapter_slug":"chapter-1-5","chapter_name":"Chapter 1.5","chapter_num":1.5,"updated_at":""},
            {"chapter_slug":"","chapter_name":"No slug","chapter_num":9}
        ]}}"""
        val list = source.parseChaptersApi(json, "some-title", base)
        assertEquals(listOf("2", "1.5"), list.map { it.number })
        assertEquals(listOf("kk:some-title|$base|chapter-2", "kk:some-title|$base|chapter-1-5"), list.map { it.id })
        assertEquals(listOf("Second", null), list.map { it.title })
        assertEquals(1_761_459_291_000L, list.first().publishAt)
        assertEquals(0L, list.last().publishAt)
    }

    @Test fun parseChaptersApiRejectsFailureAndGarbage() {
        assertTrue(source.parseChaptersApi("""{"success":false}""", "s", base).isEmpty())
        assertTrue(source.parseChaptersApi("""{"success":true,"data":{}}""", "s", base).isEmpty())
        assertTrue(source.parseChaptersApi("<html>nope", "s", base).isEmpty())
    }

    @Test fun parseChaptersHtmlMapsRowsAndTimes() {
        val html = """
            <div class="row"><span><a href="$base/manga/some-title/chapter-2">Chapter 2</a></span><span title="2025-10-26T06:14:51Z">x</span></div>
            <div class="row"><span><a href="/manga/some-title/chapter-1">Chapter 1</a></span><span title="2 days ago">x</span></div>
        """.trimIndent()
        val list = source.parseChaptersHtml(html, "some-title", base)
        assertEquals(listOf("2", "1"), list.map { it.number })
        assertEquals(listOf("kk:some-title|$base|chapter-2", "kk:some-title|$base|chapter-1"), list.map { it.id })
        assertEquals(1_761_459_291_000L, list.first().publishAt)
        assertTrue(list.last().publishAt > 0)
    }

    @Test fun parsePagesKeepsReadingOrderAndDropsLogos() {
        val html = """
            <div class="container-chapter-reader">
              <img src="https://cdn.example.test/p1.jpg"><img data-src="/p2.webp"><img src="https://cdn.example.test/logo.png">
              <img src="https://cdn.example.test/p1.jpg">
            </div>
            <footer>x</footer>
        """.trimIndent()
        assertEquals(listOf("https://cdn.example.test/p1.jpg", "https://www.mangagoku.com/p2.webp"), source.parsePages(html))
    }

    @Test fun garbledHtmlReturnsEmpty() {
        for (html in listOf("", "<html><body>x", "}{ \u0000")) {
            assertTrue(source.parseList(html, base).isEmpty())
            assertTrue(source.parseChaptersHtml(html, "s", base).isEmpty())
            assertTrue(source.parsePages(html).isEmpty())
        }
    }

    @Test fun aCloudflareChallengePageIsRejectedNotParsed() = runBlocking {
        var challenge = true
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            // Longer than the 300-character floor, so only the "Just a moment" marker can reject it.
            val body = if (challenge) "<html><title>Just a moment...</title>" + " ".repeat(400) + "</html>"
            else "$listHtml<!--${" ".repeat(400)}-->"
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        val s = KakaMangaSource(client)
        assertTrue(s.search("Some Title").isEmpty())
        assertTrue("every mirror was tried", calls > 1)
        challenge = false
        assertEquals("Some Title", s.search("Some Title").first().title)
    }

    // ---------- MangaGoku (live markup, trimmed) ----------

    /** Card markup: the cover <img> precedes the titled anchor, so the parser must look backwards. */
    private val gokuListHtml = """
        <div class="group relative flex flex-col gap-1.5"><div class="relative aspect-[2/3] w-full overflow-hidden rounded-[4px] bg-stone-800"><div class="relative h-full w-full overflow-hidden"><img src="https://img-r1.2xstorage.com/thumb/hanpan.webp" alt="Hanpan" loading="lazy"/></div><div class="absolute left-1.5 top-1.5"><span class="rounded-[3px] bg-black/80 px-1.5 py-[2px] font-mono text-[9px] font-semibold text-white">Ch 75</span></div><h3 class="line-clamp-2 text-[12px] font-normal leading-[1.28] text-[var(--foreground)]"><a href="/manga/hanpan" title="Hanpan" class="after:absolute after:inset-0 after:content-[&#x27;&#x27;]">Hanpan</a></h3></div></div>
        <div class="group relative flex flex-col gap-1.5"><div class="relative aspect-[2/3] w-full overflow-hidden rounded-[4px] bg-stone-800"><div class="relative h-full w-full overflow-hidden"><img src="https://img-r1.2xstorage.com/thumb/eternal-covenant.webp" alt="Eternal Covenant" loading="lazy"/></div><h3 class="line-clamp-2"><a href="/manga/eternal-covenant" title="Eternal Covenant">Eternal Covenant</a></h3></div></div>
    """.trimIndent()

    @Test fun gokuListMapsTitledAnchorsAndTheirCovers() {
        val list = source.parseMangaGokuList(gokuListHtml, base)
        assertEquals(listOf("kk:hanpan|$base", "kk:eternal-covenant|$base"), list.map { it.id })
        assertEquals(listOf("Hanpan", "Eternal Covenant"), list.map { it.title })
        assertEquals(
            listOf("https://img-r1.2xstorage.com/thumb/hanpan.webp", "https://img-r1.2xstorage.com/thumb/eternal-covenant.webp"),
            list.map { it.coverUrl },
        )
    }

    @Test fun parseListPrefersTheMangaGokuShape() {
        assertEquals(source.parseMangaGokuList(gokuListHtml, base), source.parseList(gokuListHtml, base))
    }

    @Test fun gokuDetailReadsTheDetailsPanelAndJsonLdSynopsis() {
        val html = """
            <html><head><meta property="og:image" content="https://img-r1.2xstorage.com/thumb/some-title.webp">
            <meta property="og:description" content="Read Some Title latest chapter full, read free manga online!"></head><body>
            <h1>Some Title</h1>
            <span class="inline-flex items-center rounded border bg-black/40 px-2.5 py-0.5 text-xs font-bold border-[#038CFC] text-[#38a8ff]">Manhwa</span>
            <a href="/genre/martial-arts" class="max-w-full rounded border border-white/10 bg-white/10 px-2.5 py-0.5 text-[11px] font-semibold text-white/65">Martial arts</a><a href="/genre/action" class="max-w-full rounded border border-white/10 bg-white/10 px-2.5 py-0.5 text-[11px] font-semibold text-white/65">Action</a>
            <a href="/genre/drama" class="block truncate px-2 py-1.5 text-sm text-[var(--muted-foreground)]">Drama</a>
            <span class="shrink-0 pt-px font-mono text-[10px] font-bold uppercase tracking-[0.1em] text-white/45">Authors</span><span class="min-w-0 break-words text-right text-[13px] font-semibold text-white/90">Seong-Uk Gi, Namsarang</span>
            <span class="shrink-0 pt-px font-mono text-[10px] font-bold uppercase tracking-[0.1em] text-white/45">Status</span><span class="min-w-0 break-words text-right text-[13px] font-semibold text-white/90">Ongoing</span>
            <script type="application/ld+json">{"@type":"Book","name":"Some Title","description":"A life that has begun anew.\n\n(Source: KakaoPage, translated)"}</script>
            </body></html>
        """.trimIndent()
        val m = source.parseDetail(html, "some-title", base)
        assertEquals("Some Title", m.title)
        assertEquals(MangaStatus.ONGOING, m.status)
        assertEquals("Seong-Uk Gi, Namsarang", m.author)
        assertEquals("Manhwa", m.type)
        // The sidebar's "Drama" link must not leak in: only the chip-classed anchors are tags.
        assertEquals(listOf("Martial arts", "Action"), m.tags)
        assertEquals("A life that has begun anew.\n\n(Source: KakaoPage, translated)", m.description)
        assertEquals("https://img-r1.2xstorage.com/thumb/some-title.webp", m.coverUrl)
    }

    @Test fun gokuReaderKeepsPageOrderAndSkipsThumbnails() {
        val html = """
            <link rel="preload" as="image" href="https://img-r1.2xstorage.com/some-title/1/0.webp"/>
            <img src="https://img-r1.2xstorage.com/some-title/1/0.webp" alt="page 1"/>
            <img src="https://img-r1.2xstorage.com/some-title/1/1.webp" alt="page 2"/>
            <img src="https://img-r1.2xstorage.com/some-title/1/2.webp" alt="page 3"/>
            <img src="https://img-r1.2xstorage.com/thumb/other-title.webp" alt="recommended"/>
        """.trimIndent()
        assertEquals(
            listOf(
                "https://img-r1.2xstorage.com/some-title/1/0.webp",
                "https://img-r1.2xstorage.com/some-title/1/1.webp",
                "https://img-r1.2xstorage.com/some-title/1/2.webp",
            ),
            source.parsePages(html),
        )
    }

    @Test fun gokuImageCdnRequestsCarryAReferer() {
        val url = "https://img-r1.2xstorage.com/some-title/1/0.webp".toHttpUrl()
        assertEquals(mapOf("Referer" to "$base/"), source.requestHeaders(url))
        assertTrue(source.requestHeaders("https://www.mangagoku.com/manga/x".toHttpUrl()).isEmpty())
        assertEquals("$base/", mangaImageReferer(url.toString()))
        assertTrue(source.hosts.contains("2xstorage.com"))
    }
}
