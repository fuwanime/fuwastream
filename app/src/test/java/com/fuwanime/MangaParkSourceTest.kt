package com.fuwanime

import com.fuwanime.data.manga.MangaParkSource
import com.fuwanime.data.manga.MangaStatus
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parsers run on trimmed captures of mangapark.cc (no network): resources/mangapark/search.html, detail.html,
 * chapters.html and reader.html. Scripts, menus, tracking and all but a few cards, rows and pages are stripped.
 */
class MangaParkSourceTest {
    private val source = MangaParkSource(OkHttpClient())
    private fun res(name: String) = javaClass.classLoader!!.getResource("mangapark/$name")!!.readText()

    @Test fun searchMapsIdsTitlesCoversAndTypes() {
        val list = source.parseSearch(res("search.html"))
        assertEquals(listOf("mp:one-missed-call", "mp:one-story-of-hunters", "mp:aria-one-fine-day-doujinshi"), list.map { it.id })
        assertEquals(listOf("One Missed Call", "One Story of Hunters", "Aria - One Fine Day (Doujinshi)"), list.map { it.title })
        assertTrue(list.all { it.coverUrl.orEmpty().startsWith("https://") })
        assertEquals(listOf("Manga", null, "Manga"), list.map { it.type })
    }

    @Test fun detailMapsTitleStatusGenresAuthorAndAltTitles() {
        val m = source.parseDetail(res("detail.html"), "one-missed-call")
        assertEquals("mp:one-missed-call", m.id)
        assertEquals("One Missed Call", m.title)
        assertEquals(MangaStatus.COMPLETED, m.status)
        // Only the title's own genres: the site menu links in the page must not leak in.
        assertEquals(listOf("Drama", "Horror", "Psychological", "Supernatural"), m.tags)
        assertEquals("AKIMOTO Yasushi, SHIHOU Mayumi", m.author)
        assertEquals(listOf("Chakushin Ari"), m.altTitles)
        assertEquals("Manga", m.type)
        assertTrue(m.coverUrl.orEmpty().endsWith(".webp"))
        assertTrue(m.description.contains("completed Japanese manga"))
    }

    @Test fun chaptersKeepPageOrderNumbersAndDates() {
        val list = source.parseChapters(res("chapters.html"), "one-missed-call")
        assertEquals(listOf("2", "1"), list.map { it.number })
        assertEquals("mp:one-missed-call|/read/one-missed-call/en/chapter-2", list.first().id)
        assertEquals(listOf("Part 2", "Part 1"), list.map { it.title })
        assertTrue(list.all { it.language == "en" })
        assertEquals(1_725_667_200_000L, list.first().publishAt) // Sep 07, 2024 UTC
    }

    @Test fun pagesAreAbsoluteAndInReadingOrder() {
        val pages = source.parsePages(res("reader.html"))
        assertEquals(4, pages.size)
        assertTrue(pages.all { it.startsWith("https://") })
        assertEquals(listOf("0001-001.png", "0001-002.png", "0001-003.png", "0001-004.png"), pages.map { it.substringAfterLast('/') })
    }

    @Test fun garbledAndEmptyHtmlReturnEmptyLists() {
        for (html in listOf("", "<html><body><p>nothing here", "}{ not html \u0000")) {
            assertTrue(source.parseSearch(html).isEmpty())
            assertTrue(source.parseChapters(html, "x").isEmpty())
            assertTrue(source.parsePages(html).isEmpty())
        }
    }
}
