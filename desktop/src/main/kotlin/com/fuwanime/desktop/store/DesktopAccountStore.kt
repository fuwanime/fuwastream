package com.fuwanime.desktop.store

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fuwanime.data.account.CORE_ACCOUNT_SERVER_URL
import com.fuwanime.data.account.CoreAccountUser
import com.fuwanime.data.account.CoreTokenProvider
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.PosixFilePermissions
import org.json.JSONArray
import org.json.JSONObject

data class DesktopSettingSnap(val serializedValue: String, val updatedAt: Long)

data class DesktopAuthState(
    val user: CoreAccountUser,
    val accessToken: String,
    val refreshToken: String,
    val serverUrl: String = CORE_ACCOUNT_SERVER_URL,
    val lastSyncedAt: Long = 0L,
    val knownFavorites: Set<String> = emptySet(),
    val knownHistory: Set<String> = emptySet(),
    val settingSnapshots: Map<String, DesktopSettingSnap> = emptyMap(),
)

/**
 * Stores desktop FuwaStream account tokens and sync metadata in `account.json` (0600 on POSIX).
 */
class DesktopAccountStore(private val file: File) : CoreTokenProvider {
    var state by mutableStateOf(load())
        private set

    override fun accessToken(): String? = state?.accessToken
    override fun refreshToken(): String? = state?.refreshToken
    override fun serverUrl(): String = state?.serverUrl ?: CORE_ACCOUNT_SERVER_URL

    @Synchronized
    fun save(next: DesktopAuthState) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(encode(next), Charsets.UTF_8)
        runCatching {
            Files.setPosixFilePermissions(tmp.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
        runCatching { Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING) }
            .onFailure { Files.move(tmp.toPath(), file.toPath(), REPLACE_EXISTING) }
        state = next
    }

    @Synchronized
    override fun updateTokens(accessToken: String, refreshToken: String) {
        val cur = state ?: return
        save(cur.copy(accessToken = accessToken, refreshToken = refreshToken))
    }

    @Synchronized
    fun updateSyncState(
        lastSyncedAt: Long,
        knownFavorites: Set<String>,
        knownHistory: Set<String>,
        settingSnapshots: Map<String, DesktopSettingSnap>,
    ) {
        val cur = state ?: return
        save(
            cur.copy(
                lastSyncedAt = lastSyncedAt,
                knownFavorites = knownFavorites,
                knownHistory = knownHistory,
                settingSnapshots = settingSnapshots,
            ),
        )
    }

    @Synchronized
    override fun clearAuth() {
        runCatching { if (file.exists()) file.delete() }
        state = null
    }

    private fun load(): DesktopAuthState? = runCatching {
        if (!file.exists()) return null
        val j = JSONObject(file.readText(Charsets.UTF_8))
        val u = j.getJSONObject("user")
        val favs = j.optJSONArray("knownFavorites")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
        val hist = j.optJSONArray("knownHistory")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
        val snapsObj = j.optJSONObject("settingSnapshots")
        val snaps = LinkedHashMap<String, DesktopSettingSnap>()
        if (snapsObj != null) {
            for (k in snapsObj.keys()) {
                val o = snapsObj.optJSONObject(k) ?: continue
                snaps[k] = DesktopSettingSnap(o.optString("v"), o.optLong("t"))
            }
        }
        DesktopAuthState(
            user = CoreAccountUser(
                id = u.getString("id"),
                username = u.getString("username"),
                email = if (u.isNull("email")) null else u.optString("email").takeIf { it.isNotBlank() },
                createdAt = u.optLong("createdAt"),
            ),
            accessToken = j.getString("accessToken"),
            refreshToken = j.getString("refreshToken"),
            serverUrl = j.optString("serverUrl", CORE_ACCOUNT_SERVER_URL),
            lastSyncedAt = j.optLong("lastSyncedAt", 0L),
            knownFavorites = favs,
            knownHistory = hist,
            settingSnapshots = snaps,
        )
    }.getOrNull()

    private fun encode(s: DesktopAuthState): String {
        val snaps = JSONObject()
        s.settingSnapshots.forEach { (k, v) ->
            snaps.put(k, JSONObject().put("v", v.serializedValue).put("t", v.updatedAt))
        }
        return JSONObject()
            .put(
                "user",
                JSONObject()
                    .put("id", s.user.id)
                    .put("username", s.user.username)
                    .put("email", s.user.email ?: JSONObject.NULL)
                    .put("createdAt", s.user.createdAt),
            )
            .put("accessToken", s.accessToken)
            .put("refreshToken", s.refreshToken)
            .put("serverUrl", s.serverUrl)
            .put("lastSyncedAt", s.lastSyncedAt)
            .put("knownFavorites", JSONArray(s.knownFavorites.toList()))
            .put("knownHistory", JSONArray(s.knownHistory.toList()))
            .put("settingSnapshots", snaps)
            .toString()
    }
}
