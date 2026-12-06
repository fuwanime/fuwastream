package com.fuwanime.data.manga

import okhttp3.Cache
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/** The manga client: [base] plus a disk cache whose freshness we set ourselves (most sources send no usable headers). */
fun mangaCacheClient(base: OkHttpClient, cache: Cache?): OkHttpClient =
    base.newBuilder().cache(cache).addNetworkInterceptor(MangaStore).build()

private val SEARCH_PARAMS = listOf("q", "s", "query", "keyword", "search")
private val READER_PATH = Regex("""chapter-\d|-ch-\d|/read/|/viewer|chapter/detail""")
private val CHALLENGE_MARKERS = listOf("Just a moment", "cf-chl", "_cf_chl", "challenge-platform", "Attention Required")
private const val MIN_BODY_BYTES = 300

/**
 * Seconds a response may be reused, or null when it must never be stored: user-typed search (the cache journal keeps
 * URLs, so typed text would be written to disk) and chapter page lists (signed or rotating URLs).
 * shortcut: deny-list by URL shape, a new source with an unusual reader URL must be added here.
 */
fun mangaTtlSeconds(url: HttpUrl): Int? = when {
    SEARCH_PARAMS.any { url.queryParameter(it) != null } || "search" in url.encodedPath || "admin-ajax" in url.encodedPath -> null
    READER_PATH.containsMatchIn(url.encodedPath) -> null
    "chapter" in url.encodedPath || "detail" in url.encodedPath || "/manga/" in url.encodedPath -> 180
    else -> 120
}

/** True for a 200 that is really a Cloudflare challenge or an empty stub; the sources guard the same markers. */
private fun Response.looksLikeChallenge(): Boolean {
    val head = peekBody(2048).string()
    return head.length < MIN_BODY_BYTES || CHALLENGE_MARKERS.any { it in head }
}

/** Rewrites Cache-Control. 4xx/5xx, Cloudflare challenges (header or 200 body), stubs and non-GETs are never stored. */
object MangaStore : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val ttl = mangaTtlSeconds(request.url)
        val store = ttl != null && request.method == "GET" && response.code == 200 && response.header("cf-mitigated") == null &&
            !response.looksLikeChallenge()
        return response.newBuilder()
            .header("Cache-Control", if (store) "public, max-age=$ttl" else "no-store")
            .removeHeader("Pragma")
            .removeHeader("Expires")
            .removeHeader("Vary")
            .build()
    }
}
