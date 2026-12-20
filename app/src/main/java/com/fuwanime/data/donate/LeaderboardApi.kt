package com.fuwanime.data.donate

import com.fuwanime.data.account.AccountResult
import com.squareup.moshi.Moshi
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Public (no login) client for the Trakteer leaderboard served by the account server. */
class LeaderboardApi(
    private val http: OkHttpClient,
    private val serverUrl: () -> String,
    private val moshi: Moshi = Moshi.Builder().build(),
) {
    private val adapter = moshi.adapter(LeaderboardResponse::class.java)

    suspend fun fetch(period: String): AccountResult<LeaderboardResponse> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${serverUrl().trimEnd('/')}/api/v1/donate/leaderboard?period=$period")
            .header("Accept", "application/json")
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use AccountResult.Error(resp.code, "HTTP ${resp.code}")
                val raw = resp.body?.string() ?: return@use AccountResult.Error(resp.code, "Empty response")
                val parsed = adapter.fromJson(raw) ?: return@use AccountResult.Error(resp.code, "Invalid JSON")
                AccountResult.Ok(parsed)
            }
        } catch (e: IOException) {
            AccountResult.Error(0, e.message ?: "Network error")
        }
    }
}
