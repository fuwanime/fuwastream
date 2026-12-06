package com.fuwanime.data.manga

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The six production sources in registry order, built with an inert client (nothing is requested). */
internal fun testSources(enabled: (String) -> Boolean = { true }): MangaSources {
    val client = OkHttpClient()
    return MangaSources(
        listOf(
            ShinigamiSource(ShinigamiApi.create(client)), KomikuSource(client), WebtoonSource(client),
            KakaMangaSource(client), MangaParkSource(client), RawkumaSource(client),
        ),
        enabled,
    )
}

class MangaSourcesTest {
    @Test fun idsAreUniqueAndMatchTheLegacyPrefixes() {
        val ids = testSources().all.map { it.id }
        assertEquals(ids.distinct(), ids)
        assertEquals(listOf(SH_PREFIX, KM_PREFIX, WT_PREFIX, KK_PREFIX, MP_PREFIX, RK_PREFIX), ids.map { "$it:" })
        assertEquals(MANGA_SOURCE_IDS, ids)
    }

    @Test fun rankFollowsRegistryOrderAndMatchesSourceRank() {
        val s = testSources()
        val ranks = listOf("sh:1", "km:1", "wt:1", "kk:1", "mp:1", "rk:1").map(s::rank)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), ranks)
        listOf("sh:1", "km:1", "wt:1", "kk:1", "mp:1", "rk:1", "zz:1").forEach { assertEquals(s.rank(it), sourceRank(it)) }
        assertTrue(s.rank("rk:1") < s.rank("zz:1"))
    }

    @Test fun unknownPrefixHasNoSource() {
        assertNull(testSources().forId("zz:1"))
        assertNull(testSources().forId("sh"))
    }

    @Test fun forIdRoutesByPrefix() {
        val s = testSources()
        assertEquals("sh", s.forId("sh:abc")?.id)
        assertEquals("rk", s.forId("rk:abc|ch-1")?.id)
    }

    @Test fun aDisabledSourceIsNotListedButStillResolves() {
        val s = testSources(enabled = { it != "km" })
        assertFalse(s.list.any { it.id == "km" })
        assertEquals(5, s.list.size)
        assertNotNull(s.forId("km:slug"))
        assertFalse(s.isEnabled("km"))
        assertTrue(s.isEnabled("sh"))
    }

    @Test fun rawkumaIsNotOfferedForManhwaOrManhua() {
        val rk = testSources().forId("rk:1")!!
        fun manga(type: String?) = Manga("sh:1", "T", null, "", emptyList(), MangaStatus.ONGOING, null, null, type = type)
        assertTrue(rk.accepts(manga(null)))
        assertTrue(rk.accepts(manga("Manga")))
        assertFalse(rk.accepts(manga("Manhwa")))
        assertFalse(rk.accepts(manga("manhua")))
        assertTrue(testSources().forId("sh:1")!!.accepts(manga("Manhwa")))
    }

    @Test fun dohDomainsAreShinigamiKomikuAndRawkumaOnly() {
        val d = testSources().dohDomains
        assertTrue(listOf("shngm.io", "shinigami.io", "komiku.org", "komiku.to", "rawkuma.net", "rawkuma.com").all { it in d })
        assertFalse("mangapark.cc" in d)
        assertFalse("comix.ws" in d)
    }

    @Test fun requestHeadersComeFromTheOwningSource() {
        val s = testSources()
        fun headers(url: String) = s.all.firstNotNullOfOrNull { it.requestHeaders(url.toHttpUrl()).takeIf(Map<String, String>::isNotEmpty) }
        assertEquals("application/json", headers("https://api.shinigami.io/v1/manga")?.get("Accept"))
        assertTrue(headers("https://api.shinigami.io/v1/manga")!!.getValue("User-Agent").startsWith("Mozilla/5.0"))
        assertEquals(WT_REFERER, headers("https://webtoon-phinf.pstatic.net/x.jpg")?.get("Referer"))
        assertNull(headers("https://komiku.org/x"))
    }
}
