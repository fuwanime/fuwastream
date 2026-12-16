package com.fuwanime.data.account

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

const val CORE_ACCOUNT_SERVER_URL = "https://api.fuwanime.cyou"

data class CoreAccountUser(
    val id: String,
    val username: String,
    val email: String? = null,
    val createdAt: Long,
)

data class CoreAuthResult(
    val user: CoreAccountUser,
    val accessToken: String,
    val refreshToken: String,
    val recoveryCode: String? = null,
)

data class CoreSyncRecord(
    val entityType: String,
    val entityKey: String,
    val payload: JSONObject,
    val clientUpdatedAt: Long,
    val serverUpdatedAt: Long? = null,
    val deletedAt: Long? = null,
)

data class CoreSyncPullPage(
    val serverTime: Long,
    val hasMore: Boolean,
    val items: List<CoreSyncRecord>,
)

sealed interface CoreAccountOutcome<out T> {
    data class Ok<T>(val data: T) : CoreAccountOutcome<T>
    data class Error(val code: Int, val message: String) : CoreAccountOutcome<Nothing>
}

interface CoreTokenProvider {
    fun accessToken(): String?
    fun refreshToken(): String?
    fun serverUrl(): String
    fun updateTokens(accessToken: String, refreshToken: String)
    fun clearAuth()
}

/**
 * Shared OkHttp + org.json client for the FuwaStream Account API (usable on Desktop & JVM).
 */
class CoreAccountClient(
    private val httpClient: OkHttpClient,
    private val tokens: CoreTokenProvider,
    private val deviceName: String = "Desktop",
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val refreshLock = Any()

    suspend fun register(
        username: String,
        email: String?,
        password: String,
        serverUrl: String = CORE_ACCOUNT_SERVER_URL,
    ): CoreAccountOutcome<CoreAuthResult> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("username", username)
            .put("password", password)
            .put("deviceName", deviceName)
        if (!email.isNullOrBlank()) body.put("email", email.trim())
        postJson("${serverUrl.trimEnd('/')}/api/v1/auth/register", body, auth = false) { parseAuth(it) }
    }

    suspend fun login(
        identifier: String,
        password: String,
        serverUrl: String = CORE_ACCOUNT_SERVER_URL,
    ): CoreAccountOutcome<CoreAuthResult> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("identifier", identifier)
            .put("password", password)
            .put("deviceName", deviceName)
        postJson("${serverUrl.trimEnd('/')}/api/v1/auth/login", body, auth = false) { parseAuth(it) }
    }

    suspend fun exchangeGoogleCode(
        code: String,
        serverUrl: String = CORE_ACCOUNT_SERVER_URL,
    ): CoreAccountOutcome<CoreAuthResult> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("code", code)
            .put("deviceName", deviceName)
        postJson("${serverUrl.trimEnd('/')}/api/v1/auth/google/exchange", body, auth = false) { parseAuth(it) }
    }

    suspend fun logout(): CoreAccountOutcome<Unit> = withContext(Dispatchers.IO) {
        val rt = tokens.refreshToken()
        if (rt != null) {
            val body = JSONObject().put("refreshToken", rt)
            runCatching {
                val req = Request.Builder()
                    .url("${tokens.serverUrl().trimEnd('/')}/api/v1/auth/logout")
                    .post(body.toString().toRequestBody(jsonType))
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
        tokens.clearAuth()
        CoreAccountOutcome.Ok(Unit)
    }

    suspend fun pushSync(items: List<CoreSyncRecord>): CoreAccountOutcome<Long> = withContext(Dispatchers.IO) {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject()
                .put("entityType", item.entityType)
                .put("entityKey", item.entityKey)
                .put("payload", item.payload)
                .put("clientUpdatedAt", item.clientUpdatedAt)
            if (item.deletedAt != null) obj.put("deletedAt", item.deletedAt)
            arr.put(obj)
        }
        val body = JSONObject().put("items", arr)
        postJson("${tokens.serverUrl().trimEnd('/')}/api/v1/sync/push", body, auth = true) {
            it.optLong("serverTime", System.currentTimeMillis())
        }
    }

    suspend fun pullSync(since: Long, limit: Int = 500): CoreAccountOutcome<CoreSyncPullPage> = withContext(Dispatchers.IO) {
        getJson("${tokens.serverUrl().trimEnd('/')}/api/v1/sync/pull?since=$since&limit=$limit", auth = true) { json ->
            val arr = json.optJSONArray("items") ?: JSONArray()
            val list = ArrayList<CoreSyncRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    CoreSyncRecord(
                        entityType = o.optString("entityType"),
                        entityKey = o.optString("entityKey"),
                        payload = o.optJSONObject("payload") ?: JSONObject(),
                        clientUpdatedAt = o.optLong("clientUpdatedAt"),
                        serverUpdatedAt = if (o.isNull("serverUpdatedAt")) null else o.optLong("serverUpdatedAt"),
                        deletedAt = if (o.isNull("deletedAt")) null else o.optLong("deletedAt"),
                    ),
                )
            }
            CoreSyncPullPage(
                serverTime = json.optLong("serverTime", System.currentTimeMillis()),
                hasMore = json.optBoolean("hasMore", false),
                items = list,
            )
        }
    }

    private fun <T> postJson(url: String, body: JSONObject, auth: Boolean, parse: (JSONObject) -> T): CoreAccountOutcome<T> {
        val reqBody = body.toString().toRequestBody(jsonType)
        return executeWithRefresh(auth, parse) { token ->
            Request.Builder().url(url).post(reqBody).apply {
                if (token != null) header("Authorization", "Bearer $token")
            }.build()
        }
    }

    private fun <T> getJson(url: String, auth: Boolean, parse: (JSONObject) -> T): CoreAccountOutcome<T> =
        executeWithRefresh(auth, parse) { token ->
            Request.Builder().url(url).get().apply {
                if (token != null) header("Authorization", "Bearer $token")
            }.build()
        }

    private fun <T> executeWithRefresh(
        auth: Boolean,
        parse: (JSONObject) -> T,
        buildReq: (String?) -> Request,
    ): CoreAccountOutcome<T> {
        val token = if (auth) tokens.accessToken() ?: return CoreAccountOutcome.Error(401, "Not logged in") else null
        return try {
            httpClient.newCall(buildReq(token)).execute().use { resp ->
                if (auth && resp.code == 401) {
                    val refreshed = tryRefresh(token) ?: return CoreAccountOutcome.Error(401, "Session expired")
                    httpClient.newCall(buildReq(refreshed)).execute().use { retry ->
                        parseResponse(retry.code, retry.isSuccessful, retry.body?.string(), parse)
                    }
                } else {
                    parseResponse(resp.code, resp.isSuccessful, resp.body?.string(), parse)
                }
            }
        } catch (e: IOException) {
            CoreAccountOutcome.Error(0, e.message ?: "Network error")
        }
    }

    private fun <T> parseResponse(
        code: Int,
        ok: Boolean,
        raw: String?,
        parse: (JSONObject) -> T,
    ): CoreAccountOutcome<T> {
        if (!ok) {
            val msg = runCatching { JSONObject(raw.orEmpty()) }.getOrNull()
                ?.let { it.optString("message").ifBlank { it.optString("error") } }
                ?.takeIf { it.isNotBlank() }
                ?: "HTTP $code"
            return CoreAccountOutcome.Error(code, msg)
        }
        val json = runCatching { JSONObject(raw.orEmpty()) }.getOrNull()
            ?: return CoreAccountOutcome.Error(code, "Invalid JSON")
        return CoreAccountOutcome.Ok(parse(json))
    }

    private fun tryRefresh(failedAccessToken: String?): String? = synchronized(refreshLock) {
        val latest = tokens.accessToken()
        if (latest != null && latest != failedAccessToken) return latest
        val rt = tokens.refreshToken() ?: return null
        val body = JSONObject().put("refreshToken", rt).toString().toRequestBody(jsonType)
        val req = Request.Builder()
            .url("${tokens.serverUrl().trimEnd('/')}/api/v1/auth/refresh")
            .post(body)
            .build()
        val parsed = runCatching {
            httpClient.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val j = JSONObject(r.body?.string().orEmpty())
                val a = j.optString("accessToken")
                val ref = j.optString("refreshToken")
                if (a.isNotBlank() && ref.isNotBlank()) a to ref else null
            }
        }.getOrNull()
        if (parsed == null) {
            tokens.clearAuth()
            return null
        }
        tokens.updateTokens(parsed.first, parsed.second)
        parsed.first
    }

    private fun parseAuth(j: JSONObject): CoreAuthResult {
        val u = j.getJSONObject("user")
        return CoreAuthResult(
            user = CoreAccountUser(
                id = u.getString("id"),
                username = u.getString("username"),
                email = if (u.isNull("email")) null else u.optString("email").takeIf { it.isNotBlank() },
                createdAt = u.optLong("createdAt"),
            ),
            accessToken = j.getString("accessToken"),
            refreshToken = j.getString("refreshToken"),
            recoveryCode = j.optString("recoveryCode").takeIf { it.isNotBlank() },
        )
    }
}
