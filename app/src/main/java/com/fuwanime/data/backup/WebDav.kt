package com.fuwanime.data.backup

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.File
import java.io.IOException
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Opt-in WebDAV sync of the backup file. Everything the user entered lives in [WebDavStore] (a private file that is
 * excluded from backups and wiped with the data), never in DataStore.
 */
@JsonClass(generateAdapter = true)
data class WebDavConfig(
    val baseUrl: String = "",
    val user: String = "",
    val password: String = "",
    val folder: String = "FuwaStream",
    /** Off by default: theme, quality and folders are device-specific. */
    val syncSettings: Boolean = false,
    /** Off by default: every 12 hours, unmetered networks only. */
    val periodic: Boolean = false,
    val lastMs: Long? = null,
    val lastError: String? = null,
) {
    val configured get() = baseUrl.isNotBlank() && user.isNotBlank()
}

class WebDavStore(private val file: File) {
    private val adapter = Moshi.Builder().build().adapter(WebDavConfig::class.java)

    @Synchronized fun load(): WebDavConfig =
        runCatching { adapter.fromJson(file.readText()) }.getOrNull() ?: WebDavConfig()

    @Synchronized fun save(config: WebDavConfig) { file.writeText(adapter.toJson(config)) }

    @Synchronized fun update(block: (WebDavConfig) -> WebDavConfig): WebDavConfig = block(load()).also(::save)
}

/** [code] is one of auth, forbidden, notfound, conflict, https, redirect, toolarge, corrupt, toonew, "http:N" or "io:message"; the UI maps it to text. */
class DavException(val code: String) : Exception(code)

/** `<base>/<folder>/<name>` (the folder itself, with a trailing slash, when [name] is null); null unless [base] is an https URL. */
fun davUrl(base: String, folder: String, name: String? = null): String? {
    val url = base.trim().toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return null
    val b = url.newBuilder()
    folder.split('/').filter { it.isNotBlank() }.forEach { b.addPathSegment(it.trim()) }
    b.addPathSegment(name ?: "") // an empty segment is the trailing slash
    return b.build().toString()
}

/** An empty phone never replaces a remote file; it only merges it in. */
fun planPut(localEmpty: Boolean, remoteExists: Boolean): Boolean = !(localEmpty && remoteExists)

class RemoteBackup(val json: String, val etag: String?)

class WebDavClient(
    private val http: OkHttpClient,
    private val auth: String,
    private val folderUrl: String,
    private val fileUrl: String,
) {
    private fun request(url: String) = Request.Builder().url(url).header("Authorization", auth)

    private fun <T> call(r: Request, block: (okhttp3.Response) -> T): T = try {
        http.newCall(r).execute().use(block)
    } catch (e: IOException) {
        throw DavException("io:${e.message}")
    }

    private fun fail(code: Int): Nothing = throw DavException(
        when (code) {
            401 -> "auth"
            403 -> "forbidden"
            404 -> "notfound"
            409, 412 -> "conflict"
            // shortcut: redirects are never followed (the password must not leave the host); upgrade: follow within the same host.
            in 300..399 -> "redirect"
            else -> "http:$code"
        },
    )

    /** PROPFIND Depth 0 on the folder (body not parsed); a missing folder is created. */
    fun test() {
        val propfind = request(folderUrl).header("Depth", "0").method("PROPFIND", "".toRequestBody()).build()
        val code = call(propfind) { it.code }
        if (code == 404) mkcol() else if (code !in 200..299) fail(code)
    }

    private fun mkcol() {
        val code = call(request(folderUrl).method("MKCOL", null).build()) { it.code }
        if (code !in 200..299 && code != 405) fail(code) // 405: already exists
    }

    /** The remote file, or null when it does not exist yet. */
    fun get(): RemoteBackup? = call(request(fileUrl).get().build()) { r ->
        when {
            r.code == 404 -> null
            !r.isSuccessful -> fail(r.code)
            else -> {
                val src = r.body.source()
                if (src.request(MAX_BYTES + 1L)) throw DavException("toolarge")
                RemoteBackup(src.readUtf8(), r.header("ETag"))
            }
        }
    }

    /**
     * Guarded by `If-Match: <etag>` (or `If-None-Match: *` when [remote] is null). True = stored,
     * false = 412, someone else wrote since our GET.
     */
    fun put(json: String, remote: RemoteBackup?): Boolean {
        val b = request(fileUrl).put(json.toRequestBody(JSON_TYPE))
        when {
            remote == null -> b.header("If-None-Match", "*")
            remote.etag != null -> b.header("If-Match", remote.etag)
        }
        val code = call(b.build()) { it.code }
        return when {
            code in 200..299 -> true
            code == 412 -> false
            code == 409 && remote == null -> { mkcol(); put(json, null) } // the folder is missing
            else -> fail(code)
        }
    }

    companion object {
        const val MAX_BYTES = 20 * 1024 * 1024
        private val JSON_TYPE = "application/json".toMediaType()

        fun from(http: OkHttpClient, cfg: WebDavConfig): WebDavClient {
            val folder = davUrl(cfg.baseUrl, cfg.folder) ?: throw DavException("https")
            val file = davUrl(cfg.baseUrl, cfg.folder, BackupCodec.FILE_NAME) ?: throw DavException("https")
            return WebDavClient(http, Credentials.basic(cfg.user, cfg.password, Charsets.UTF_8), folder, file)
        }
    }
}

/**
 * GET remote, merge it into local (the existing per-row merge), PUT; once more from the GET after a 412.
 * shortcut: union merge, deletions do not propagate (a favourite removed on one phone returns from the other);
 * upgrade: tombstone list in BackupFile format 6. Returns null on success, else an error code.
 */
suspend fun syncWebDav(
    client: WebDavClient,
    localEmpty: suspend () -> Boolean,
    merge: suspend (BackupFile) -> Unit,
    snapshot: suspend () -> BackupFile,
): String? =
    try {
        var stored = false
        for (attempt in 1..2) {
            val wasEmpty = localEmpty()
            val remote = client.get()
            if (remote != null) {
                when (val r = BackupCodec.decode(remote.json)) {
                    is BackupResult.Ok -> merge(r.file)
                    BackupResult.TooNew -> throw DavException("toonew")
                    BackupResult.Corrupt -> throw DavException("corrupt")
                }
            }
            if (!planPut(wasEmpty, remote != null) || client.put(BackupCodec.encode(snapshot()), remote)) { stored = true; break }
        }
        if (stored) null else "conflict"
    } catch (e: DavException) {
        e.code
    }
