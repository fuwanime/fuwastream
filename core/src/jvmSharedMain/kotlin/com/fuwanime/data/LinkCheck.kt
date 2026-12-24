package com.fuwanime.data

import com.fuwanime.data.remote.AnimeApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Asks a video link for its first two bytes with the headers the player sends. Catalogues keep listing files that were
 * deleted or that refuse this device, so a link counts as playable only when its host really answers with media.
 */
class LinkCheck(client: OkHttpClient, private val akBase: () -> String?) {
    // The app's interceptors add JSON headers that a video host must not see.
    private val client = client.newBuilder().apply { interceptors().clear() }.callTimeout(TIMEOUT_S, TimeUnit.SECONDS).build()

    suspend fun opens(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).header("Range", "bytes=0-1").build()
            val headers = streamHeaders(request.url, AnimeApiService.USER_AGENT, akBase())
            val withHeaders = request.newBuilder().apply { headers.forEach { (k, v) -> header(k, v) } }.build()
            client.newCall(withHeaders).execute().use { r ->
                val type = r.header("Content-Type").orEmpty().lowercase()
                r.isSuccessful && "text/html" !in type && "application/json" !in type
            }
        }.getOrDefault(false)
    }

    private companion object {
        const val TIMEOUT_S = 5L
    }
}
