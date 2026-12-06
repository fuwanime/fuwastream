package com.fuwanime

import com.fuwanime.data.ThrottledRelease
import com.fuwanime.data.digestMatches
import com.fuwanime.data.parseSha256Digest
import com.fuwanime.data.remote.GitHubRelease
import com.fuwanime.data.remote.GitHubApi
import com.fuwanime.ui.detail.isTrailerPlayerUrl
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateIntegrityTest {
    private val hex = "c23049ef73f48ec24c0f0f2f3c78889fe853d290c4691c7f5ad0738e70177f8d"

    @Test fun parsesDigest() {
        assertEquals(hex, parseSha256Digest("sha256:$hex"))
        assertEquals(hex, parseSha256Digest(" SHA256:${hex.uppercase()} "))
        assertNull(parseSha256Digest(null))
        assertNull(parseSha256Digest(hex))
        assertNull(parseSha256Digest("sha1:$hex"))
        assertNull(parseSha256Digest("sha256:abc"))
        assertNull(parseSha256Digest("sha256:${hex}zz"))
    }

    @Test fun comparesDigest() {
        assertTrue(digestMatches(hex, hex))
        assertTrue(digestMatches(hex, null))
        assertFalse(digestMatches(hex, "0".repeat(64)))
    }

    @Test fun assetDigestSurvivesJsonAndMissingIsNull() {
        val json = """{"tag_name":"v1","assets":[{"name":"a.apk","browser_download_url":"u","digest":"sha256:$hex"},{"name":"b.apk","browser_download_url":"u"}]}"""
        val r = GitHubApi.decode(json)!!
        assertEquals("sha256:$hex", r.assets[0].digest)
        assertNull(r.assets[1].digest)
        assertEquals("sha256:$hex", GitHubApi.decode(GitHubApi.encode(r))!!.assets[0].digest)
    }

    private class Env(var now: Long = 1_000_000L, var result: GitHubRelease? = GitHubRelease(tagName = "v2")) {
        var fetches = 0
        var saved: Pair<Long, GitHubRelease>? = null
        val throttle = ThrottledRelease(
            clock = { now },
            fetch = { fetches++; result },
            load = { saved },
            save = { at, r -> saved = at to r },
        )
    }

    @Test fun throttleFetchesOncePerHour() = runBlocking {
        val e = Env()
        assertEquals("v2", e.throttle.get()?.tagName)
        e.now += 59 * 60_000L
        e.throttle.get()
        assertEquals(1, e.fetches)
        e.now += 2 * 60_000L
        e.throttle.get()
        assertEquals(2, e.fetches)
    }

    @Test fun forceBypassesThrottle() = runBlocking {
        val e = Env()
        e.throttle.get()
        e.throttle.get(force = true)
        assertEquals(2, e.fetches)
    }

    @Test fun offlineIsNotStamped() = runBlocking {
        val e = Env(result = null)
        assertNull(e.throttle.get())
        e.result = GitHubRelease(tagName = "v3")
        assertEquals("v3", e.throttle.get()?.tagName)
        assertEquals(2, e.fetches)
    }

    private fun ok(url: String): Boolean {
        val u = java.net.URI(url)
        return isTrailerPlayerUrl(u.scheme, u.host)
    }

    @Test fun trailerHostTable() {
        listOf(
            "https://m.youtube.com/watch?v=x", "https://consent.youtube.com/", "https://WWW.YOUTUBE.COM/",
            "https://www.youtube-nocookie.com/embed/x", "https://www.dailymotion.com/embed/video/x",
            "https://rr1---sn-abc.googlevideo.com/x", "https://accounts.google.com/", "https://i.ytimg.com/x",
            "https://www.gstatic.com/x", "https://geo.dmcdn.net/x", "https://youtube.com./x",
        ).forEach { assertTrue(it, ok(it)) }
        listOf(
            "https://evilgoogle.com/", "https://notgstatic.com/", "https://xytimg.com/", "https://youtube.com.evil.net/",
            "http://www.youtube.com/", "http://youtube.com/", "intent://x#Intent;end", "https://dm.com/", "https://www.dm.com/",
        ).forEach { assertFalse(it, ok(it)) }
        assertFalse(isTrailerPlayerUrl("https", null))
    }
}
