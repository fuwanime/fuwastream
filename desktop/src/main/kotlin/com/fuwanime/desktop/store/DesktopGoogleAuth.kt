package com.fuwanime.desktop.store

import com.fuwanime.data.account.CORE_ACCOUNT_SERVER_URL
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val GOOGLE_LOGIN_TIMEOUT_MS = 180_000L

private val CALLBACK_HTML = """
<!doctype html>
<html lang="id">
<head>
  <meta charset="utf-8">
  <title>FuwaStream</title>
  <style>
    body { margin:0; min-height:100vh; display:flex; align-items:center; justify-content:center;
           background:#0B0A0F; color:#F5F3F8; font-family:system-ui,-apple-system,sans-serif; }
    .card { max-width:380px; background:#14121B; border:1px solid #282436; border-radius:14px; padding:24px; text-align:center; }
    h1 { font-size:20px; margin:0 0 8px; }
    p { font-size:14px; color:#B8B0C6; margin:0; line-height:1.5; }
  </style>
</head>
<body>
  <div class="card">
    <h1>Login Google berhasil</h1>
    <p>Kamu boleh menutup tab ini dan kembali ke aplikasi FuwaStream Desktop.</p>
  </div>
</body>
</html>
""".trimIndent().toByteArray(StandardCharsets.UTF_8)

/**
 * Starts an ephemeral localhost callback server, opens the system browser to FuwaStream's
 * Google OAuth start endpoint, and suspends until the one-time exchange code arrives.
 */
suspend fun awaitDesktopGoogleLoginCode(
    deviceName: String,
    openBrowser: (String) -> Unit,
    serverUrl: String = CORE_ACCOUNT_SERVER_URL,
): String? = withContext(Dispatchers.IO) {
    val deferred = CompletableDeferred<String?>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    try {
        val port = server.address.port
        server.createContext("/callback") { exchange ->
            val query = exchange.requestURI.rawQuery.orEmpty()
            val code = query.split("&")
                .mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx > 0) part.substring(0, idx) to part.substring(idx + 1) else null
                }
                .firstOrNull { it.first == "code" }
                ?.second
                ?.takeIf { it.isNotBlank() }

            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.sendResponseHeaders(200, CALLBACK_HTML.size.toLong())
            exchange.responseBody.use { it.write(CALLBACK_HTML) }
            deferred.complete(code)
        }
        server.start()

        val encodedDevice = URLEncoder.encode(deviceName, StandardCharsets.UTF_8)
        val startUrl = "${serverUrl.trimEnd('/')}/api/v1/auth/google/start?platform=desktop&port=$port&deviceName=$encodedDevice"
        openBrowser(startUrl)

        withTimeoutOrNull(GOOGLE_LOGIN_TIMEOUT_MS) { deferred.await() }
    } finally {
        runCatching { server.stop(1) }
    }
}
