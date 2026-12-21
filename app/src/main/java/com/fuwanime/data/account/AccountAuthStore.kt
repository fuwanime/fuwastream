package com.fuwanime.data.account

import com.squareup.moshi.Moshi
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists the FuwaStream account session in [file] (inside app filesDir, excluded from backups).
 */
class AccountAuthStore(
    private val file: File,
    moshi: Moshi = Moshi.Builder().build(),
) {
    private val adapter = moshi.adapter(AccountAuthState::class.java)
    private val lock = Any()
    private val _state = MutableStateFlow(readFromDisk())

    val state: StateFlow<AccountAuthState?> = _state.asStateFlow()

    fun current(): AccountAuthState? = _state.value

    fun save(auth: AccountAuthState) {
        synchronized(lock) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(adapter.toJson(auth), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            _state.value = auth
        }
    }

    fun updateTokens(accessToken: String, refreshToken: String) {
        synchronized(lock) {
            val cur = _state.value ?: return
            save(cur.copy(accessToken = accessToken, refreshToken = refreshToken))
        }
    }

    fun updateLastSyncedAt(timestamp: Long) {
        synchronized(lock) {
            val cur = _state.value ?: return
            save(cur.copy(lastSyncedAt = timestamp))
        }
    }

    /** Replaces the cached account details, e.g. after a username change. */
    fun updateUser(user: AccountUser) {
        synchronized(lock) {
            val cur = _state.value ?: return
            save(cur.copy(user = user))
        }
    }

    fun updateSyncMetadata(
        timestamp: Long,
        knownKeys: Map<String, List<String>>,
        settingSnapshots: Map<String, SettingSyncSnapshot>,
    ) {
        synchronized(lock) {
            val cur = _state.value ?: return
            save(
                cur.copy(
                    lastSyncedAt = timestamp,
                    knownKeys = knownKeys,
                    settingSnapshots = settingSnapshots,
                    profileCloudSynced = true,
                ),
            )
        }
    }

    fun clear() {
        synchronized(lock) {
            if (file.exists()) file.delete()
            _state.value = null
        }
    }

    fun reload() {
        synchronized(lock) {
            _state.value = readFromDisk()
        }
    }

    private fun readFromDisk(): AccountAuthState? = runCatching {
        if (!file.exists()) return null
        adapter.fromJson(file.readText(Charsets.UTF_8))
    }.getOrNull()
}

