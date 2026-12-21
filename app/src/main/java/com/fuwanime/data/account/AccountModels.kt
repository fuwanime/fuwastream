package com.fuwanime.data.account

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AccountUser(
    val id: String,
    val username: String,
    val email: String? = null,
    val createdAt: Long,
    /** Epoch ms when the 7-day rename cooldown ends, or null when the username has never been changed. */
    val usernameNextChangeAt: Long? = null,
)

@JsonClass(generateAdapter = true)
data class ChangeUsernameRequest(val username: String)

@JsonClass(generateAdapter = true)
data class ChangeUsernameResponse(val user: AccountUser)

@JsonClass(generateAdapter = true)
data class AvatarUploadRequest(val mime: String, val data: String)

@JsonClass(generateAdapter = true)
data class AvatarUploadResponse(val avatarUrl: String? = null)

@JsonClass(generateAdapter = true)
data class AvatarRemoveResponse(val ok: Boolean = false)

@JsonClass(generateAdapter = true)
data class SettingSyncSnapshot(
    val serializedValue: String,
    val updatedAt: Long,
)

@JsonClass(generateAdapter = true)
data class AccountAuthState(
    val user: AccountUser,
    val accessToken: String,
    val refreshToken: String,
    val serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL,
    val lastSyncedAt: Long = 0L,
    val knownKeys: Map<String, List<String>> = emptyMap(),
    val settingSnapshots: Map<String, SettingSyncSnapshot> = emptyMap(),
    /** True once the account's cloud profile (XP, quests, borders) has been pulled into its own local rows. */
    val profileCloudSynced: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class RegisterRequest(
    val username: String,
    val email: String? = null,
    val password: String,
    val deviceName: String,
)

@JsonClass(generateAdapter = true)
data class LoginRequest(
    val identifier: String,
    val password: String,
    val deviceName: String,
)

@JsonClass(generateAdapter = true)
data class GoogleExchangeRequest(
    val code: String,
    val deviceName: String,
)

@JsonClass(generateAdapter = true)
data class RefreshRequest(
    val refreshToken: String,
)

@JsonClass(generateAdapter = true)
data class AuthResponse(
    val user: AccountUser,
    val accessToken: String,
    val refreshToken: String,
    val recoveryCode: String? = null,
)

@JsonClass(generateAdapter = true)
data class ChangePasswordRequest(
    val currentPassword: String,
    val newPassword: String,
)

@JsonClass(generateAdapter = true)
data class PasswordConfirmRequest(
    val password: String,
)

@JsonClass(generateAdapter = true)
data class RecoveryCodeResponse(
    val recoveryCode: String,
)

@JsonClass(generateAdapter = true)
data class ResetPasswordRequest(
    val identifier: String,
    val recoveryCode: String,
    val newPassword: String,
)

@JsonClass(generateAdapter = true)
data class ResetPasswordResponse(
    val ok: Boolean,
    val recoveryCode: String,
)

@JsonClass(generateAdapter = true)
data class RefreshResponse(
    val accessToken: String,
    val refreshToken: String,
)

@JsonClass(generateAdapter = true)
data class SessionInfo(
    val id: String,
    val deviceName: String,
    val lastActiveAt: Long,
    val createdAt: Long,
    val current: Boolean,
)

@JsonClass(generateAdapter = true)
data class SessionsResponse(
    val sessions: List<SessionInfo>,
)

@JsonClass(generateAdapter = true)
data class SyncItemDto(
    val entityType: String,
    val entityKey: String,
    val payload: Map<String, Any?>,
    val clientUpdatedAt: Long,
    val serverUpdatedAt: Long? = null,
    val deletedAt: Long? = null,
)

@JsonClass(generateAdapter = true)
data class SyncPushRequest(
    val items: List<SyncItemDto>,
)

@JsonClass(generateAdapter = true)
data class SyncPushResponse(
    val serverTime: Long,
    val acceptedCount: Int,
)

@JsonClass(generateAdapter = true)
data class SyncPullResponse(
    val serverTime: Long,
    val hasMore: Boolean,
    val items: List<SyncItemDto>,
)

@JsonClass(generateAdapter = true)
data class ApiErrorResponse(
    val error: String? = null,
    val message: String? = null,
)

const val DEFAULT_ACCOUNT_SERVER_URL = "https://api.fuwanime.cyou"

