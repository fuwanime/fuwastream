package com.fuwanime.desktop.store

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fuwanime.data.account.CORE_ACCOUNT_SERVER_URL
import com.fuwanime.data.account.CoreAccountClient
import com.fuwanime.data.account.CoreAccountOutcome
import com.fuwanime.data.account.CoreSyncRecord
import com.fuwanime.data.backup.DESKTOP_SETTING_KEYS
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

sealed interface DesktopSyncStatus {
    data object Idle : DesktopSyncStatus
    data object Syncing : DesktopSyncStatus
    data class Success(val syncedAt: Long) : DesktopSyncStatus
    data class Error(val message: String) : DesktopSyncStatus
}

/**
 * Coordinates FuwaStream cloud sync on Desktop (favorites, watch history, desktop settings + tombstones).
 */
class DesktopAccountSync(
    private val store: DesktopAccountStore,
    private val client: CoreAccountClient,
    private val library: Library,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    var status by mutableStateOf<DesktopSyncStatus>(DesktopSyncStatus.Idle)
        private set

    suspend fun loginAndSync(identifier: String, password: String): CoreAccountOutcome<Unit> {
        return when (val res = client.login(identifier, password, CORE_ACCOUNT_SERVER_URL)) {
            is CoreAccountOutcome.Error -> res
            is CoreAccountOutcome.Ok -> {
                store.save(
                    DesktopAuthState(
                        user = res.data.user,
                        accessToken = res.data.accessToken,
                        refreshToken = res.data.refreshToken,
                    ),
                )
                syncNow()
                CoreAccountOutcome.Ok(Unit)
            }
        }
    }

    suspend fun registerAndSync(username: String, email: String?, password: String): CoreAccountOutcome<String?> {
        return when (val res = client.register(username, email?.takeIf { it.isNotBlank() }, password, CORE_ACCOUNT_SERVER_URL)) {
            is CoreAccountOutcome.Error -> res
            is CoreAccountOutcome.Ok -> {
                store.save(
                    DesktopAuthState(
                        user = res.data.user,
                        accessToken = res.data.accessToken,
                        refreshToken = res.data.refreshToken,
                    ),
                )
                syncNow()
                CoreAccountOutcome.Ok(res.data.recoveryCode)
            }
        }
    }

    suspend fun loginWithGoogleCode(code: String): CoreAccountOutcome<Unit> {
        return when (val res = client.exchangeGoogleCode(code, CORE_ACCOUNT_SERVER_URL)) {
            is CoreAccountOutcome.Error -> res
            is CoreAccountOutcome.Ok -> {
                store.save(
                    DesktopAuthState(
                        user = res.data.user,
                        accessToken = res.data.accessToken,
                        refreshToken = res.data.refreshToken,
                    ),
                )
                syncNow()
                CoreAccountOutcome.Ok(Unit)
            }
        }
    }

    suspend fun logout() {
        client.logout()
        status = DesktopSyncStatus.Idle
    }

    suspend fun syncNow(): CoreAccountOutcome<Long> = mutex.withLock {
        val auth = store.state ?: return@withLock CoreAccountOutcome.Error(401, "Not logged in")
        status = DesktopSyncStatus.Syncing

        val startedAt = now()
        val preFavs = library.favoriteIds
        val preHist = library.history.map { it.episodeId }.toSet()

        val localTombstones = mutableListOf<CoreSyncRecord>()
        if (auth.knownFavorites.isNotEmpty()) {
            for (id in auth.knownFavorites) {
                if (id !in preFavs) {
                    localTombstones.add(CoreSyncRecord("favorites", id, JSONObject(), startedAt, deletedAt = startedAt))
                }
            }
        }
        if (auth.knownHistory.isNotEmpty()) {
            for (epId in auth.knownHistory) {
                if (epId !in preHist) {
                    localTombstones.add(CoreSyncRecord("watch_history", epId, JSONObject(), startedAt, deletedAt = startedAt))
                }
            }
        }

        // 1. Pull remote changes
        val pulled = mutableListOf<CoreSyncRecord>()
        var since = auth.lastSyncedAt
        var serverTime = startedAt
        while (true) {
            when (val page = client.pullSync(since = since, limit = 500)) {
                is CoreAccountOutcome.Error -> {
                    status = DesktopSyncStatus.Error(page.message)
                    return@withLock page
                }
                is CoreAccountOutcome.Ok -> {
                    serverTime = page.data.serverTime
                    pulled.addAll(page.data.items)
                    if (!page.data.hasMore || page.data.items.isEmpty()) break
                    since = page.data.items.last().serverUpdatedAt ?: serverTime
                }
            }
        }

        val localTombstoneKeys = localTombstones.mapTo(HashSet()) { it.entityType to it.entityKey }
        val incomingFavs = mutableListOf<JSONObject>()
        val incomingHist = mutableListOf<JSONObject>()
        val incomingSettings = mutableListOf<JSONObject>()
        val deletedFavs = HashSet<String>()
        val deletedHist = HashSet<String>()

        for (item in pulled) {
            if (item.deletedAt != null) {
                when (item.entityType) {
                    "favorites" -> deletedFavs.add(item.entityKey)
                    "watch_history" -> deletedHist.add(item.entityKey)
                }
                continue
            }
            if ((item.entityType to item.entityKey) in localTombstoneKeys && item.clientUpdatedAt <= startedAt) {
                continue
            }
            when (item.entityType) {
                "favorites" -> incomingFavs.add(item.payload)
                "watch_history" -> incomingHist.add(item.payload)
                "settings" -> if (item.entityKey in DESKTOP_SETTING_KEYS) incomingSettings.add(item.payload)
            }
        }

        if (incomingFavs.isNotEmpty() || incomingHist.isNotEmpty() || incomingSettings.isNotEmpty() || deletedFavs.isNotEmpty() || deletedHist.isNotEmpty()) {
            library.applyCloudSync(incomingFavs, incomingHist, incomingSettings, deletedFavs, deletedHist)
        }

        // 2. Push local records + tombstones
        val toPush = mutableListOf<CoreSyncRecord>()
        for (fav in library.rawFavorites()) {
            val id = fav.optString("animeId").takeIf { it.isNotBlank() } ?: continue
            toPush.add(CoreSyncRecord("favorites", id, fav, fav.optLong("addedAt", startedAt)))
        }
        for (h in library.rawHistory()) {
            val id = h.optString("episodeId").takeIf { it.isNotBlank() } ?: continue
            toPush.add(CoreSyncRecord("watch_history", id, h, h.optLong("updatedAt", startedAt)))
        }
        val nextSettingSnaps = LinkedHashMap<String, DesktopSettingSnap>()
        for (s in library.rawSettings()) {
            val k = s.optString("key").takeIf { it in DESKTOP_SETTING_KEYS } ?: continue
            val serialized = "${s.optString("type")}:${s.optString("value")}"
            val prev = auth.settingSnapshots[k]
            val ts = if (prev != null && prev.serializedValue == serialized) prev.updatedAt else startedAt
            nextSettingSnaps[k] = DesktopSettingSnap(serialized, ts)
            toPush.add(CoreSyncRecord("settings", k, s, ts))
        }
        toPush.addAll(localTombstones)

        for (chunk in toPush.chunked(500)) {
            when (val push = client.pushSync(chunk)) {
                is CoreAccountOutcome.Error -> {
                    status = DesktopSyncStatus.Error(push.message)
                    return@withLock push
                }
                is CoreAccountOutcome.Ok -> serverTime = push.data
            }
        }

        store.updateSyncState(
            lastSyncedAt = serverTime,
            knownFavorites = library.favoriteIds,
            knownHistory = library.history.map { it.episodeId }.toSet(),
            settingSnapshots = nextSettingSnaps,
        )
        status = DesktopSyncStatus.Success(serverTime)
        CoreAccountOutcome.Ok(serverTime)
    }
}
