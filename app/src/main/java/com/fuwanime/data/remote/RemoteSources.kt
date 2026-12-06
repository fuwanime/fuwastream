package com.fuwanime.data.remote

import com.squareup.moshi.Moshi
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** What this app understands of the maintainers' `sources.json`. Data only: URLs and flags, never code. */
internal const val SOURCES_SCHEMA = 1
internal const val SOURCES_MAX_BYTES = 64 * 1024
internal const val SOURCES_URL = "https://raw.githubusercontent.com/fuwanime/fuwastream/main/sources.json"
private const val TTL_MS = 6L * 60 * 60 * 1000

/** One source's remote entry. [host] is a validated bare DNS name (no scheme, port or path), or null for the compiled one. */
data class RemoteSource(val enabled: Boolean = true, val minVersionCode: Long = 0, val host: String? = null)

class RemoteSources(private val entries: Map<String, RemoteSource> = emptyMap()) {
    /** On unless the file says otherwise or this build is older than the entry's `minVersionCode`. Unknown ids stay on. */
    fun isEnabled(id: String, versionCode: Long): Boolean =
        entries[id]?.let { it.enabled && versionCode >= it.minVersionCode } ?: true

    /** Validated replacement host for [id], or null to keep the compiled one. */
    fun host(id: String): String? = entries[id]?.host

    companion object { val EMPTY = RemoteSources() }
}

private val HOST_RE = Regex("""[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+""")
private val URL_RE = Regex("""https://([^/:@?#\\\s]+)(:443)?/?""", RegexOption.IGNORE_CASE)
// shortcut: a small list of common multi-part public suffixes, not the full Public Suffix List; extend it if a maintainer needs another.
private val PUBLIC_SUFFIXES = "co.uk org.uk ac.uk com.br com.au co.jp co.in co.id or.id ac.id my.id web.id go.id sch.id net.id biz.id github.io gitlab.io pages.dev vercel.app netlify.app workers.dev herokuapp.com blogspot.com".split(' ').toSet() // one string: these are not hosts the app contacts
private val BAD_SUFFIXES = listOf("localhost", "local", "internal", "intranet", "lan", "home", "corp", "test", "invalid", "example", "onion", "arpa")

/**
 * The host of a safe `baseUrl`, or null. Accepts only `https://name.tld` with an optional `:443` and `/`: no userinfo,
 * other port, path, query, fragment, IP literal (any notation: the TLD must be letters), or local-looking name.
 */
internal fun validBaseHost(raw: String): String? {
    if (raw.length > 200) return null
    val host = URL_RE.matchEntire(raw)?.groupValues?.get(1)?.lowercase() ?: return null
    if (!HOST_RE.matches(host) || host in PUBLIC_SUFFIXES) return null
    if ("https://$host/".toHttpUrlOrNull()?.host != host) return null // OkHttp must accept it as is (e.g. bad punycode)
    val tld = host.substringAfterLast('.')
    // Real TLDs are letters (or punycode); this also rules out 0x7f.1-style IP spellings that a resolver may accept.
    if (!(tld.length >= 2 && tld.all { it in 'a'..'z' } || tld.startsWith("xn--")) || tld in BAD_SUFFIXES) return null
    return host
}

/** Null when [json] is oversize, not an object, not JSON, or from a newer schema; per-field type errors drop only that field. */
internal fun parseRemoteSourcesOrNull(json: String): RemoteSources? = try {
    if (json.length > SOURCES_MAX_BYTES) null else {
        val root = Moshi.Builder().build().adapter(Map::class.java).fromJson(json) as? Map<*, *>
        val schema = (root?.get("schema") as? Double)
        val sources = root?.get("sources") as? Map<*, *> // a list or a missing object must not replace a good copy
        if (root == null || schema == null || schema != SOURCES_SCHEMA.toDouble() || sources == null) null else {
            val out = HashMap<String, RemoteSource>()
            sources.forEach { (k, v) ->
                val id = k as? String
                val e = v as? Map<*, *>
                // A typo such as "enabled":"false" would leave a source on, so the entry is ignored as a whole.
                if (id != null && e != null && out.size < 32 && (e["enabled"] ?: true) is Boolean) {
                    val min = (e["minVersionCode"] as? Double)?.takeIf { it >= 0 && it == Math.floor(it) && it < 1e12 }?.toLong() ?: 0L
                    out[id] = RemoteSource(e["enabled"] as? Boolean ?: true, min, (e["baseUrl"] as? String)?.let(::validBaseHost))
                }
            }
            RemoteSources(out)
        }
    }
} catch (e: Exception) { // malformed or hostile input must never crash the app
    null
}

fun parseRemoteSources(json: String): RemoteSources = parseRemoteSourcesOrNull(json) ?: RemoteSources.EMPTY

/**
 * Keeps the last good `sources.json` in [dir] and refreshes it at most once per 6 h with a conditional GET.
 * Every failure keeps the old copy. The kill switch is best-effort and fails open: with no usable copy (first run offline,
 * storage cleared) the compiled defaults apply, every source on, until a fetch succeeds.
 */
class RemoteSourcesStore(
    private val dir: File,
    client: OkHttpClient,
    private val url: String = SOURCES_URL,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    // Redirects are off so a response can never move the fetch to a host nobody reviewed.
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).callTimeout(10, TimeUnit.SECONDS).build()
    private val file get() = File(dir, "sources.json")
    private val etagFile get() = File(dir, "sources.json.etag")
    private val lock = Mutex()
    private val saved: RemoteSources? = try {
        file.takeIf { it.length() <= SOURCES_MAX_BYTES }?.readText()?.let(::parseRemoteSourcesOrNull)
    } catch (e: Exception) { null }
    private val _state = MutableStateFlow(saved ?: RemoteSources.EMPTY)
    val state: StateFlow<RemoteSources> = _state
    private var haveCopy = saved != null // a copy that does not parse counts as absent, so it is refetched at once

    /** Refreshes when the copy is missing, unusable or older than 6 h. Never throws (except cancellation). */
    suspend fun refresh() = lock.withLock {
        withContext(Dispatchers.IO) {
            try {
                val have = haveCopy
                if (have && clock() - file.lastModified() < TTL_MS) return@withContext
                val req = Request.Builder().url(url).apply {
                    if (have) etagFile.takeIf { it.isFile && it.length() < 256 }?.readText()?.takeIf { it.isNotBlank() }?.let { header("If-None-Match", it) }
                }.build()
                http.newCall(req).execute().use { res ->
                    when {
                        res.code == 304 && have -> file.setLastModified(clock())
                        res.code == 200 -> {
                            val body = res.body?.source()?.let { it.request(SOURCES_MAX_BYTES + 1L); it.buffer.snapshot() } ?: throw IOException("no body")
                            if (body.size > SOURCES_MAX_BYTES) throw IOException("too large")
                            val text = body.utf8()
                            val parsed = parseRemoteSourcesOrNull(text) ?: throw IOException("invalid")
                            dir.mkdirs()
                            val tmp = File(dir, "sources.json.tmp").apply { writeText(text) }
                            if (!tmp.renameTo(file)) throw IOException("rename failed") // keeps the old TTL, so the next call retries
                            haveCopy = true
                            file.setLastModified(clock())
                            val etag = res.header("ETag")
                            if (etag != null && etag.length < 256) etagFile.writeText(etag) else etagFile.delete()
                            _state.value = parsed
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { /* keep the old copy */ }
        }
    }
}

/**
 * The Referer/Origin base that belongs to [url]'s own host: [compiled] for its host (or a subdomain), [override]
 * for the remote host (or a subdomain), else null (send no header). Keeps old-host URLs working after a host move.
 */
fun refererBaseFor(url: okhttp3.HttpUrl, compiled: String, override: String?): String? {
    fun owns(base: String): Boolean {
        val h = base.toHttpUrlOrNull()?.host ?: return false
        return url.host == h || url.host.endsWith(".$h")
    }
    return when {
        owns(compiled) -> compiled
        override != null && owns(override) -> override
        else -> null
    }
}
