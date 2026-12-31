package com.fuwanime

import com.fuwanime.data.manga.KakaMangaSource
import com.fuwanime.data.manga.MangaParkSource
import com.fuwanime.data.manga.MangaStatus
import com.fuwanime.data.manga.MangaType
import com.fuwanime.data.manga.RawkumaSource
import com.fuwanime.data.manga.isRawkumaId
import com.fuwanime.data.manga.mangaTranslateCacheKey
import com.fuwanime.data.manga.mangaTranslateSourceLanguage
import com.fuwanime.data.manga.shouldUseRawkuma
import com.fuwanime.data.manga.sourceRank
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawkumaSourceTest {
    private val client = OkHttpClient()
    private val source = RawkumaSource(client)

    // The list/search/chapter markup these tests used to pin was the WordPress theme. Rawkuma
    // rebuilt on Nuxt (late 2026) and now serves /series/ cards with chapterRowV11 rows, so the
    // live shapes are covered by RawkumaNuxtTest. What stays here is the id/type/status contract
    // that is independent of the markup.

    @Test fun idsStayRawkumaPrefixed() {
        assertTrue(isRawkumaId("rk:one-piece"))
        assertFalse(isRawkumaId("kk:one-piece"))
    }

    @Test fun detailUsesBookJsonLdMetadata() {
        val html = """
            <script type="application/ld+json">{
              "@context":"https://schema.org",
              "@type":["Book","ComicSeries"],
              "name":"Seitokai ni mo Ana wa Aru!",
              "description":"Japanese &amp; English summary",
              "image":{"@type":"ImageObject","url":"https://rawkuma.net/wp-content/uploads/cover.jpg"},
              "author":{"@type":"Person","name":"Muchimaro"},
              "genre":["Comedy","Ecchi","School Life"],
              "creativeWorkStatus":"Ongoing",
              "isCompleted":false,
              "datePublished":"2022",
              "alternateName":"Even the Student Council Has Holes!,生徒会にも穴はある!"
            }</script>
            <span>Type</span></h4><div><p>Manga</p></div>
        """.trimIndent()

        val manga = source.parseDetail(html, "seitokai-ni-mo-ana-wa-aru")
        assertEquals("rk:seitokai-ni-mo-ana-wa-aru", manga.id)
        assertEquals("Seitokai ni mo Ana wa Aru!", manga.title)
        assertEquals("Japanese & English summary", manga.description)
        assertEquals("Muchimaro", manga.author)
        assertEquals(2022, manga.year)
        assertEquals(MangaStatus.ONGOING, manga.status)
        assertEquals(listOf("Comedy", "Ecchi", "School Life"), manga.tags)
        assertTrue(manga.altTitles.contains("生徒会にも穴はある!"))
    }

    @Test fun rawkumaOnlyJoinsMangaBrowseOrTitleSearch() {
        assertFalse(shouldUseRawkuma("", null, hasGenreFilter = false))
        assertTrue(shouldUseRawkuma("", MangaType.MANGA, hasGenreFilter = false))
        assertFalse(shouldUseRawkuma("", MangaType.MANGA, hasGenreFilter = true))
        assertTrue(shouldUseRawkuma("one piece", null, hasGenreFilter = false))
        assertFalse(shouldUseRawkuma("solo leveling", MangaType.MANHWA, hasGenreFilter = false))
        assertFalse(shouldUseRawkuma("battle through", MangaType.MANHUA, hasGenreFilter = false))
    }

    @Test fun englishCardsPreserveTheirDeclaredType() {
        val kaka = """
            <div class="group relative flex flex-col">
              <img src="https://img.example/manhua.webp" alt="Saint Knight">
              <span class="uppercase">Manhua</span>
              <h3><a title="Saint Knight" href="/manga/saint-knight">Saint Knight</a></h3>
            </div>
        """.trimIndent()
        assertEquals("Manhua", KakaMangaSource(client).parseList(kaka, "https://example.com").single().type)

        val park = """
            {"@type":"ListItem","position":1,"url":"https://mangapark.cc/manga/northern-duke","name":"Northern Duke"}
            <a href="/manga/northern-duke" class="poster" title="Northern Duke"><img src="/cover.jpg"></a>
            <div class="info"><div><span class="type">Manhwa</span></div>
              <a href="/manga/northern-duke" title="Northern Duke">Northern Duke</a>
            </div>
        """.trimIndent()
        assertEquals("Manhwa", MangaParkSource(client).parseSearch(park).single().type)
    }

    @Test fun englishDetailsPreserveTheirDeclaredType() {
        val kaka = """
            <h1>Saint Knight</h1>
            <script type="application/ld+json">{"@type":"Book","genre":["Fantasy","Manhua"]}</script>
        """.trimIndent()
        assertEquals(
            "Manhua",
            KakaMangaSource(client).parseDetail(kaka, "saint-knight", "https://example.com").type,
        )

        val park = """
            <meta property="og:title" content="Northern Duke - MangaPark">
            <div><span>Type:</span><span>Manhwa</span></div>
        """.trimIndent()
        assertEquals("Manhwa", MangaParkSource(client).parseDetail(park, "northern-duke").type)
    }

    @Test fun rawSourceRanksBelowTranslatedSources() {
        assertTrue(sourceRank("mp:sample|chapter") < sourceRank("rk:sample|chapter"))
        assertTrue(sourceRank("rk:sample|chapter") < sourceRank("unknown:chapter"))
    }

    @Test fun rawkumaTranslationUsesJapaneseAndFreshCache() {
        val chapterId = "rk:sample|chapter-191.435906"

        assertEquals("ja", mangaTranslateSourceLanguage(chapterId, null))
        assertEquals("ja", mangaTranslateSourceLanguage(chapterId, "JA"))
        assertEquals("ja", mangaTranslateSourceLanguage("mp:sample|chapter", "ja-JP"))
        assertEquals("en", mangaTranslateSourceLanguage("mp:sample|chapter", "en"))
        assertEquals("en", mangaTranslateSourceLanguage("mp:sample|chapter", null))
        assertTrue(mangaTranslateCacheKey(chapterId).startsWith("ja_v4_"))
        assertEquals("v4_mp_sample|chapter", mangaTranslateCacheKey("mp:sample|chapter"))
    }
}
