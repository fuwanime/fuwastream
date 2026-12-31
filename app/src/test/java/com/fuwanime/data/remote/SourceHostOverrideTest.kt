package com.fuwanime.data.remote

import com.fuwanime.data.manga.KomikuSource
import com.fuwanime.data.manga.MangaParkSource
import com.fuwanime.data.manga.MangaSources
import com.fuwanime.data.manga.RawkumaSource
import com.fuwanime.data.manga.SH_API_HOST
import com.fuwanime.data.manga.ShinigamiApi
import com.fuwanime.data.manga.ShinigamiSource
import com.fuwanime.data.manga.testSources
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceHostOverrideTest {
    private val client = OkHttpClient()

    @Test fun rawkumaParsesTitlesServedFromTheOverrideHostOnly() {
        val s = RawkumaSource(client, remoteHost = { "new-raw.example.org" })
        // Nuxt markup: /series/ cards, chapterRowV11 rows. The host-override contract is unchanged.
        val html = """<article class="card"><a href="https://new-raw.example.org/series/one-piece" class="title mangaLink">One Piece</a></article>"""
        assertEquals("rk:one-piece", s.parseSearch(html).single().id)
        // A link on another host (including the old one) is not trusted once the base moved.
        assertTrue(s.parseSearch(html.replace("new-raw.example.org", "rawkuma.net")).isEmpty())
        assertTrue(s.parseSearch(html.replace("new-raw.example.org", "new-raw.example.org.evil.io")).isEmpty())
        assertTrue("new-raw.example.org" in s.dohHosts)
        val chap = """<div class="chapterRowV11"><a href="https://new-raw.example.org/series/x/chapter/1.9" class="chapterMainLink">Chapter 1.9</a></div>"""
        assertEquals(1, s.parseChapters(chap, "x").size)
    }

    @Test fun mangaParkParsesListItemsFromTheOverrideHost() {
        val s = MangaParkSource(client) { "park.example.org" }
        val ld = """{"@type":"ListItem","position":1,"url":"https://park.example.org/manga/northern-duke","name":"Northern Duke"}"""
        assertEquals("mp:northern-duke", s.parseSearch(ld).single().id)
        assertTrue(s.parseSearch(ld.replace("park.example.org", "mangapark.cc")).isEmpty())
    }

    @Test fun komikuAndShinigamiDohFollowTheOverride() {
        assertTrue("k.example.org" in KomikuSource(client) { "k.example.org" }.dohHosts)
        val sh = ShinigamiSource(ShinigamiApi.create(client)) { "api.moved.example.org" }
        assertTrue("api.moved.example.org" in sh.dohHosts)
        assertTrue(sh.requestHeaders("https://api.moved.example.org/v1/manga".toHttpUrl()).isNotEmpty())
        assertTrue(sh.requestHeaders("https://$SH_API_HOST/v1/manga".toHttpUrl()).isEmpty())
        assertTrue(ShinigamiSource(ShinigamiApi.create(client)).requestHeaders("https://$SH_API_HOST/x".toHttpUrl()).isNotEmpty())
    }

    @Test fun registryPredicateFollowsTheRemoteFlag() {
        val remote = parseRemoteSources("""{"schema":1,"sources":{"mp":{"enabled":false},"rk":{"minVersionCode":50}}}""")
        val s = MangaSources(testSources().all) { remote.isEnabled(it, 42) }
        assertEquals(listOf("sh", "km", "wt", "kk"), s.list.map { it.id })
        assertFalse(s.isEnabled("mp"))
        assertEquals("mp", s.forId("mp:slug")?.id)
    }
}
