package com.fuwanime

import com.fuwanime.data.manga.MangaStatus
import com.fuwanime.data.manga.RawkumaSource
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Markup captured from the live site (rawkuma.net, Nuxt rebuild).
 *
 * The site moved from a WordPress theme to a Nuxt app in late 2026: /manga/<slug>/ now 301s to
 * /series/<slug>, /latest-update/ is a 404, the chapter list lost `data-chapter-number`, the
 * reader lost `<section data-image-data>`, and search moved off admin-ajax to /search?q=.
 * These fixtures pin the new shapes so a future redesign fails here instead of in the daily
 * source-health check.
 */
class RawkumaNuxtTest {
    private val source = RawkumaSource(OkHttpClient())

    // ---------- search: /search?q= results ----------

    private val searchHtml = """
        <div class="catalogGrid">
          <article class="card">
            <a href="/series/one-piece" title="One Piece" class="mangaLink">
              <div class="cover"><img src="https://cdn.rawkuma.com/cover/01a2ae0b.jpg" alt="One Piece cover" loading="lazy"></div>
            </a>
            <div class="cardBody">
              <a href="/series/one-piece" title="One Piece" class="title mangaLink shortTitle">One Piece</a>
              <div class="cardMeta chapterMeta"><span class="latestChapter">Chapter 1202</span></div>
            </div>
          </article>
        </div>
    """.trimIndent()

    @Test fun searchReadsTheNuxtSeriesCards() {
        val results = source.parseSearch(searchHtml)
        val one = results.first { it.id == "rk:one-piece" }
        assertEquals("One Piece", one.title)
        assertEquals("https://cdn.rawkuma.com/cover/01a2ae0b.jpg", one.coverUrl)
        assertEquals(MangaStatus.UNKNOWN, one.status)
        assertEquals("Manga", one.type)
    }

    @Test fun searchDoesNotInventTitlesFromNavigationLinks() {
        // /series/ links appear in the header too; only card anchors carry the title text.
        val html = """
            <header><a href="/series/one-piece" class="logo">Home</a></header>
            <div class="catalogGrid"><article class="card">
              <a href="/series/one-piece" title="One Piece" class="title mangaLink">One Piece</a>
            </article></div>
        """.trimIndent()
        val results = source.parseSearch(html)
        assertEquals(1, results.size)
        assertEquals("rk:one-piece", results.single().id)
    }

    // ---------- detail: schema-org @graph ----------

    private val detailHtml = """
        <script type="application/ld+json" data-nuxt-schema-org="true">
        {"@context":"https://schema.org","@graph":[
          {"@id":"https://rawkuma.net/#website","@type":"WebSite","name":"Rawkuma"},
          {"@id":"https://rawkuma.net/series/one-piece#/schema/comic-series/1","@type":"ComicSeries",
           "description":"As a child, Monkey D. Luffy was inspired to become a pirate.",
           "name":"One Piece",
           "alternateName":["Đảo Hải Tặc","ワンピース"],
           "author":[{"@type":"Person","name":"ODA Eiichiro"}],
           "genre":["Action","Adventure","Drama","Comedy","Fantasy","Shounen"],
           "isCompleted":false,"creativeWorkStatus":"Ongoing","datePublished":"1997"}
        ]}
        </script>
    """.trimIndent()

    @Test fun detailReadsTheSeriesNodeInsideTheSchemaGraph() {
        val manga = source.parseDetail(detailHtml, "one-piece")
        assertEquals("rk:one-piece", manga.id)
        assertEquals("One Piece", manga.title)
        assertEquals("ODA Eiichiro", manga.author)
        assertTrue(manga.tags.contains("Shounen"))
        assertTrue(manga.altTitles.contains("ワンピース"))
        assertEquals(MangaStatus.ONGOING, manga.status)
    }

    // ---------- chapters: chapterRowV11 rows ----------

    private val chaptersHtml = """
        <div id="v11ChapterList">
          <div class="chapterRowV11"><span class="chapterReadDot">○</span>
            <a href="/series/one-piece/chapter/1202" class="chapterMainLink">Chapter 1202</a>
            <span class="chapterViews">11,105 views</span></div>
          <div class="chapterRowV11"><span class="chapterReadDot">○</span>
            <a href="/series/one-piece/chapter/1201.5" class="chapterMainLink">Chapter 1201.5</a></div>
        </div>
    """.trimIndent()

    @Test fun chaptersComeFromTheNuxtChapterRows() {
        val chapters = source.parseChapters(chaptersHtml, "one-piece")
        assertEquals(listOf("1202", "1201.5"), chapters.map { it.number })
        assertEquals("rk:one-piece|1202", chapters.first().id)
        assertEquals("ja", chapters.first().language)
        assertEquals("Rawkuma", chapters.first().group)
    }

    // ---------- pages: readerPage images ----------

    private val readerHtml = """
        <div class="readerArtFrame" data-align="center">
          <div class="readerPages" style="gap:8px;">
            <div class="activeReaderPage readerPageBox">
              <img class="fitWidth readerPage" src="https://cdn.rawkuma.com/o/one-piece-raw/1202/1.jpg" alt="One Piece Chapter 1202 page 1">
            </div>
            <div class="readerPageBox">
              <img class="fitWidth readerPage" src="https://cdn.rawkuma.com/o/one-piece-raw/1202/2.jpg" alt="One Piece Chapter 1202 page 2">
            </div>
          </div>
        </div>
        <img src="https://cdn.rawkuma.com/cover/01a2ae0b.jpg" alt="cover">
    """.trimIndent()

    @Test fun pagesReadTheReaderImagesAndIgnoreTheCover() {
        val pages = source.parsePages(readerHtml)
        assertEquals(
            listOf(
                "https://cdn.rawkuma.com/o/one-piece-raw/1202/1.jpg",
                "https://cdn.rawkuma.com/o/one-piece-raw/1202/2.jpg",
            ),
            pages,
        )
    }

    // ---------- catalogue listing ----------

    @Test fun browseReadsTheLibraryCards() {
        val html = """
            <div class="catalogGrid">
              <article class="card">
                <a href="/series/solo-leveling" title="Solo Leveling" class="mangaLink">
                  <div class="cover"><img src="https://cdn.rawkuma.com/cover/sl.jpg" alt="Solo Leveling cover"></div>
                </a>
                <div class="cardBody"><a href="/series/solo-leveling" class="title mangaLink">Solo Leveling</a>
                  <p class="font-normal text-xs">Ongoing</p></div>
              </article>
            </div>
        """.trimIndent()
        val list = source.parseList(html)
        assertEquals("rk:solo-leveling", list.single().id)
        assertEquals("Solo Leveling", list.single().title)
        assertEquals("https://cdn.rawkuma.com/cover/sl.jpg", list.single().coverUrl)
        assertEquals(MangaStatus.ONGOING, list.single().status)
    }

    @Test fun unknownChapterNumberFallsBackToNull() {
        val html = """<div class="chapterRowV11"><a href="/series/x/chapter/" class="chapterMainLink">Chapter</a></div>"""
        val chapters = source.parseChapters(html, "x")
        // The href has no chapter segment, so the row is skipped rather than emitted with a blank id.
        assertTrue(chapters.isEmpty())
    }
}
