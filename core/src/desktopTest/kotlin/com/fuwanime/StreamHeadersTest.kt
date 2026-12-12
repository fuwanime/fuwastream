package com.fuwanime

import com.fuwanime.data.remote.AnimekompiSource
import com.fuwanime.data.streamHeaders
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamHeadersTest {
    private val ua = "TestAgent/1"

    @Test fun animekompiProxyGetsRefererAndOrigin() {
        val base = "https://ak.example.org"
        assertEquals(
            mapOf("User-Agent" to ua, "Referer" to "$base/", "Origin" to base),
            streamHeaders("$base/api/episodes/stream?id=1".toHttpUrl(), ua, base),
        )
    }

    @Test fun otherHostsGetOnlyUserAgent() =
        assertEquals(mapOf("User-Agent" to ua), streamHeaders("https://pixeldrain.com/api/file/abc".toHttpUrl(), ua, "https://ak.example.org"))

    @Test fun nullOverrideFallsBackToBundledBase() {
        val base = AnimekompiSource.BASE
        assertEquals(
            mapOf("User-Agent" to ua, "Referer" to "$base/", "Origin" to base),
            streamHeaders("$base/api/episodes/stream?id=1".toHttpUrl(), ua, null),
        )
    }
}
