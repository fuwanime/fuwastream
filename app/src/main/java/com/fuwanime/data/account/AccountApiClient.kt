package com.fuwanime.data.account

import android.os.Build
import com.fuwanime.data.comments.CommentAck
import com.fuwanime.data.comments.CommentDto
import com.fuwanime.data.comments.CommentsPage
import com.fuwanime.data.comments.PostCommentRequest
import com.fuwanime.data.comments.ReportCommentRequest
import com.fuwanime.data.community.ActivityPage
import com.fuwanime.data.community.CommunityAck
import com.fuwanime.data.community.CommunityList
import com.fuwanime.data.community.CommunityListResponse
import com.fuwanime.data.community.CommunityPage
import com.fuwanime.data.community.CreateListRequest
import com.fuwanime.data.community.FollowPage
import com.fuwanime.data.community.FollowResponse
import com.fuwanime.data.community.LikeResponse
import com.fuwanime.data.community.ListAnalytics
import com.fuwanime.data.community.PICKS_SORT_TRENDING
import com.fuwanime.data.community.ProfileSettingsRequest
import com.fuwanime.data.community.ProfileSettingsResponse
import com.fuwanime.data.community.PublicProfile
import com.fuwanime.data.community.PublicProfileResponse
import com.fuwanime.data.community.ReplaceItemsRequest
import com.fuwanime.data.community.ReportListRequest
import com.fuwanime.data.community.SaveResponse
import com.fuwanime.data.community.UpdateListRequest
import com.squareup.moshi.Moshi
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route

sealed interface AccountResult<out T> {
    data class Ok<T>(val data: T) : AccountResult<T>
    data class Error(val code: Int, val message: String) : AccountResult<Nothing>
}

class AccountApiClient(
    baseHttpClient: OkHttpClient,
    private val authStore: AccountAuthStore,
    private val moshi: Moshi = Moshi.Builder().build(),
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val refreshLock = Any()

    private val registerAdapter = moshi.adapter(RegisterRequest::class.java)
    private val loginAdapter = moshi.adapter(LoginRequest::class.java)
    private val googleExchangeAdapter = moshi.adapter(GoogleExchangeRequest::class.java)
    private val refreshReqAdapter = moshi.adapter(RefreshRequest::class.java)
    private val authRespAdapter = moshi.adapter(AuthResponse::class.java)
    private val refreshRespAdapter = moshi.adapter(RefreshResponse::class.java)
    private val sessionsAdapter = moshi.adapter(SessionsResponse::class.java)
    private val pushReqAdapter = moshi.adapter(SyncPushRequest::class.java)
    private val pushRespAdapter = moshi.adapter(SyncPushResponse::class.java)
    private val pullRespAdapter = moshi.adapter(SyncPullResponse::class.java)
    private val changePwAdapter = moshi.adapter(ChangePasswordRequest::class.java)
    private val changeUsernameAdapter = moshi.adapter(ChangeUsernameRequest::class.java)
    private val changeUsernameRespAdapter = moshi.adapter(ChangeUsernameResponse::class.java)
    private val avatarUploadAdapter = moshi.adapter(AvatarUploadRequest::class.java)
    private val avatarUploadRespAdapter = moshi.adapter(AvatarUploadResponse::class.java)
    private val avatarRemoveRespAdapter = moshi.adapter(AvatarRemoveResponse::class.java)
    private val pwConfirmAdapter = moshi.adapter(PasswordConfirmRequest::class.java)
    private val recoveryRespAdapter = moshi.adapter(RecoveryCodeResponse::class.java)
    private val resetReqAdapter = moshi.adapter(ResetPasswordRequest::class.java)
    private val resetRespAdapter = moshi.adapter(ResetPasswordResponse::class.java)
    private val commentsPageAdapter = moshi.adapter(CommentsPage::class.java)
    private val postCommentAdapter = moshi.adapter(PostCommentRequest::class.java)
    private val commentDtoAdapter = moshi.adapter(CommentDto::class.java)
    private val commentAckAdapter = moshi.adapter(CommentAck::class.java)
    private val reportCommentAdapter = moshi.adapter(ReportCommentRequest::class.java)
    private val communityPageAdapter = moshi.adapter(CommunityPage::class.java)
    private val communityListResponseAdapter = moshi.adapter(CommunityListResponse::class.java)
    private val createListAdapter = moshi.adapter(CreateListRequest::class.java)
    private val updateListAdapter = moshi.adapter(UpdateListRequest::class.java)
    private val replaceItemsAdapter = moshi.adapter(ReplaceItemsRequest::class.java)
    private val likeResponseAdapter = moshi.adapter(LikeResponse::class.java)
    private val saveResponseAdapter = moshi.adapter(SaveResponse::class.java)
    private val communityAckAdapter = moshi.adapter(CommunityAck::class.java)
    private val reportListAdapter = moshi.adapter(ReportListRequest::class.java)
    private val publicProfileAdapter = moshi.adapter(PublicProfileResponse::class.java)
    private val profileSettingsAdapter = moshi.adapter(ProfileSettingsResponse::class.java)
    private val profileSettingsRequestAdapter = moshi.adapter(ProfileSettingsRequest::class.java)
    private val followResponseAdapter = moshi.adapter(FollowResponse::class.java)
    private val followPageAdapter = moshi.adapter(FollowPage::class.java)
    private val activityPageAdapter = moshi.adapter(ActivityPage::class.java)
    private val watchBoardAdapter = moshi.adapter(com.fuwanime.data.leaderboard.WatchLeaderboardResponse::class.java)
    private val watchRefreshAdapter = moshi.adapter(com.fuwanime.data.leaderboard.WatchRefreshResponse::class.java)
    private val leaderboardSettingsAdapter = moshi.adapter(com.fuwanime.data.leaderboard.LeaderboardSettings::class.java)
    private val listAnalyticsAdapter = moshi.adapter(ListAnalytics::class.java)
    private val errAdapter = moshi.adapter(ApiErrorResponse::class.java)

    private val rawClient: OkHttpClient = baseHttpClient.newBuilder().build()

    private val authedClient: OkHttpClient = baseHttpClient.newBuilder()
        .authenticator(TokenAuthenticator())
        .build()

    private fun baseUrl(overrideUrl: String? = null): String {
        val raw = overrideUrl ?: authStore.current()?.serverUrl ?: DEFAULT_ACCOUNT_SERVER_URL
        return raw.trimEnd('/')
    }

    /** Current account server base URL (no trailing slash), e.g. to resolve relative avatar paths. */
    fun serverBaseUrl(): String = baseUrl()

    private fun deviceName(): String {
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
        val manufacturer = Build.MANUFACTURER?.takeIf { it.isNotBlank() } ?: ""
        return if (manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true)) {
            "$manufacturer $model"
        } else {
            model
        }.take(80)
    }

    suspend fun register(
        username: String,
        email: String?,
        password: String,
        serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL,
    ): AccountResult<AuthResponse> = withContext(Dispatchers.IO) {
        val body = registerAdapter.toJson(
            RegisterRequest(
                username = username,
                email = email?.trim()?.takeIf { it.isNotEmpty() },
                password = password,
                deviceName = deviceName(),
            ),
        ).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(serverUrl)}/api/v1/auth/register")
            .post(body)
            .build()
        execute(rawClient, req, authRespAdapter)
    }

    suspend fun login(
        identifier: String,
        password: String,
        serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL,
    ): AccountResult<AuthResponse> = withContext(Dispatchers.IO) {
        val body = loginAdapter.toJson(
            LoginRequest(identifier = identifier, password = password, deviceName = deviceName()),
        ).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(serverUrl)}/api/v1/auth/login")
            .post(body)
            .build()
        execute(rawClient, req, authRespAdapter)
    }

    fun googleStartUrl(serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL): String {
        val encoded = java.net.URLEncoder.encode(deviceName(), "UTF-8")
        return "${baseUrl(serverUrl)}/api/v1/auth/google/start?platform=android&deviceName=$encoded"
    }

    suspend fun exchangeGoogleCode(
        code: String,
        serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL,
    ): AccountResult<AuthResponse> = withContext(Dispatchers.IO) {
        val body = googleExchangeAdapter.toJson(
            GoogleExchangeRequest(code = code, deviceName = deviceName()),
        ).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(serverUrl)}/api/v1/auth/google/exchange")
            .post(body)
            .build()
        execute(rawClient, req, authRespAdapter)
    }

    suspend fun logout(): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Ok(Unit)
        val body = refreshReqAdapter.toJson(RefreshRequest(auth.refreshToken)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/auth/logout")
            .post(body)
            .build()
        runCatching { rawClient.newCall(req).execute().close() }
        authStore.clear()
        AccountResult.Ok(Unit)
    }

    suspend fun sessions(): AccountResult<List<SessionInfo>> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/auth/sessions")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .get()
            .build()
        when (val res = execute(authedClient, req, sessionsAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.sessions)
            is AccountResult.Error -> res
        }
    }

    suspend fun revokeSession(sessionId: String): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/auth/sessions/$sessionId")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .delete()
            .build()
        runCatching {
            authedClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) AccountResult.Ok(Unit)
                else AccountResult.Error(resp.code, parseError(resp))
            }
        }.getOrElse { AccountResult.Error(0, it.message ?: "Network error") }
    }

    suspend fun changePassword(currentPassword: String, newPassword: String): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val body = changePwAdapter.toJson(ChangePasswordRequest(currentPassword, newPassword)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/auth/change-password")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        runCatching {
            authedClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) AccountResult.Ok(Unit)
                else AccountResult.Error(resp.code, parseError(resp))
            }
        }.getOrElse { AccountResult.Error(0, it.message ?: "Network error") }
    }

    suspend fun changeUsername(newUsername: String): AccountResult<AccountUser> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val body = changeUsernameAdapter.toJson(ChangeUsernameRequest(newUsername)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/auth/username")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        when (val res = execute(authedClient, req, changeUsernameRespAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.user)
            is AccountResult.Error -> res
        }
    }

    suspend fun uploadAvatar(mime: String, base64: String): AccountResult<String?> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val body = avatarUploadAdapter.toJson(AvatarUploadRequest(mime, base64)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/profile/avatar")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        when (val res = execute(authedClient, req, avatarUploadRespAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.avatarUrl)
            is AccountResult.Error -> res
        }
    }

    suspend fun deleteAvatar(): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/profile/avatar")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .delete()
            .build()
        when (val res = execute(authedClient, req, avatarRemoveRespAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(Unit)
            is AccountResult.Error -> res
        }
    }

    suspend fun regenerateRecoveryCode(password: String): AccountResult<String> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val body = pwConfirmAdapter.toJson(PasswordConfirmRequest(password)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/auth/recovery-code/regenerate")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        when (val res = execute(authedClient, req, recoveryRespAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.recoveryCode)
            is AccountResult.Error -> res
        }
    }

    suspend fun resetPassword(
        identifier: String,
        recoveryCode: String,
        newPassword: String,
        serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL,
    ): AccountResult<String> = withContext(Dispatchers.IO) {
        val body = resetReqAdapter.toJson(
            ResetPasswordRequest(identifier = identifier, recoveryCode = recoveryCode, newPassword = newPassword),
        ).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(serverUrl)}/api/v1/auth/reset-password")
            .post(body)
            .build()
        when (val res = execute(rawClient, req, resetRespAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.recoveryCode)
            is AccountResult.Error -> res
        }
    }

    suspend fun deleteAccount(password: String): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val body = pwConfirmAdapter.toJson(PasswordConfirmRequest(password)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/auth/account")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .delete(body)
            .build()
        runCatching {
            authedClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    authStore.clear()
                    AccountResult.Ok(Unit)
                } else {
                    AccountResult.Error(resp.code, parseError(resp))
                }
            }
        }.getOrElse { AccountResult.Error(0, it.message ?: "Network error") }
    }

    suspend fun pushSync(items: List<SyncItemDto>): AccountResult<SyncPushResponse> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val body = pushReqAdapter.toJson(SyncPushRequest(items)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/sync/push")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        execute(authedClient, req, pushRespAdapter)
    }

    suspend fun pullSync(since: Long, limit: Int = 500): AccountResult<SyncPullResponse> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/sync/pull?since=$since&limit=$limit")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .get()
            .build()
        execute(authedClient, req, pullRespAdapter)
    }

    /** Thread comments on a public list; when signed in the token lets the server mark own comments with `mine`. */
    suspend fun listComments(
        kind: String,
        key: String,
        cursor: String? = null,
        limit: Int = 30,
    ): AccountResult<CommentsPage> = withContext(Dispatchers.IO) {
        val auth = authStore.current()
        val query = buildString {
            append("kind=").append(queryParam(kind))
            append("&key=").append(queryParam(key))
            append("&limit=").append(limit)
            if (!cursor.isNullOrBlank()) append("&cursor=").append(queryParam(cursor))
        }
        val req = Request.Builder()
            .url("${baseUrl(auth?.serverUrl)}/api/v1/comments?$query")
            .apply { if (auth != null) header("Authorization", "Bearer ${auth.accessToken}") }
            .get()
            .build()
        execute(if (auth != null) authedClient else rawClient, req, commentsPageAdapter)
    }

    suspend fun postComment(kind: String, key: String, body: String, parentId: String? = null): AccountResult<CommentDto> =
        withContext(Dispatchers.IO) {
            val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
            val payload = postCommentAdapter.toJson(PostCommentRequest(kind, key, body.trim(), parentId)).toRequestBody(jsonMediaType)
            val req = Request.Builder()
                .url("${baseUrl(auth.serverUrl)}/api/v1/comments")
                .header("Authorization", "Bearer ${auth.accessToken}")
                .post(payload)
                .build()
            execute(authedClient, req, commentDtoAdapter)
        }

    suspend fun deleteComment(id: String): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/comments/${queryParam(id)}")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .delete()
            .build()
        when (val res = execute(authedClient, req, commentAckAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(Unit)
            is AccountResult.Error -> res
        }
    }

    suspend fun reportComment(id: String): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val payload = reportCommentAdapter.toJson(ReportCommentRequest(null)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl(auth.serverUrl)}/api/v1/comments/${queryParam(id)}/report")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(payload)
            .build()
        when (val res = execute(authedClient, req, commentAckAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(Unit)
            is AccountResult.Error -> res
        }
    }

    private fun queryParam(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    private fun communityBase(): String = authStore.current()?.serverUrl ?: DEFAULT_ACCOUNT_SERVER_URL

    private fun communityUrl(path: String, params: Map<String, String?> = emptyMap()): HttpUrl {
        val builder = (communityBase().trimEnd('/') + path).toHttpUrl().newBuilder()
        for ((key, value) in params) {
            if (!value.isNullOrBlank()) builder.addQueryParameter(key, value)
        }
        return builder.build()
    }

    private fun Request.Builder.optionalAuth(): Request.Builder = apply {
        authStore.current()?.let { header("Authorization", "Bearer ${it.accessToken}") }
    }

    /** Public Fuwa Picks feed; sends the viewer token when signed in so `liked`/`saved` are filled. */
    suspend fun communityFeed(
        sort: String = PICKS_SORT_TRENDING,
        category: String? = null,
        mediaType: String? = null,
        query: String? = null,
        cursor: String? = null,
        limit: Int = 20,
    ): AccountResult<CommunityPage> = withContext(Dispatchers.IO) {
        val url = communityUrl(
            "/api/v1/community/lists",
            mapOf(
                "sort" to sort,
                "category" to category,
                "mediaType" to mediaType,
                "q" to query,
                "cursor" to cursor,
                "limit" to limit.toString(),
            ),
        )
        val req = Request.Builder().url(url).optionalAuth().get().build()
        execute(if (authStore.current() != null) authedClient else rawClient, req, communityPageAdapter)
    }

    /** Public detail by slug; private/hidden lists resolve only with the owner's token. */
    suspend fun communityDetail(slug: String): AccountResult<CommunityList> = withContext(Dispatchers.IO) {
        val url = (communityBase().trimEnd('/') + "/api/v1/community/lists").toHttpUrl().newBuilder()
            .addPathSegment(slug).build()
        val req = Request.Builder().url(url).optionalAuth().get().build()
        when (val res = execute(if (authStore.current() != null) authedClient else rawClient, req, communityListResponseAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.list)
            is AccountResult.Error -> res
        }
    }

    suspend fun publishCommunityList(request: CreateListRequest): AccountResult<CommunityList> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val body = createListAdapter.toJson(request).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${communityBase().trimEnd('/')}/api/v1/community/lists")
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        when (val res = execute(authedClient, req, communityListResponseAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.list)
            is AccountResult.Error -> res
        }
    }

    suspend fun updateCommunityList(id: String, request: UpdateListRequest): AccountResult<CommunityList> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = (communityBase().trimEnd('/') + "/api/v1/community/lists").toHttpUrl().newBuilder()
            .addPathSegment(id).build()
        val body = updateListAdapter.toJson(request).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        when (val res = execute(authedClient, req, communityListResponseAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.list)
            is AccountResult.Error -> res
        }
    }

    suspend fun replaceCommunityListItems(id: String, request: ReplaceItemsRequest): AccountResult<CommunityList> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = (communityBase().trimEnd('/') + "/api/v1/community/lists").toHttpUrl().newBuilder()
            .addPathSegment(id).addPathSegment("items").build()
        val body = replaceItemsAdapter.toJson(request).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        when (val res = execute(authedClient, req, communityListResponseAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.list)
            is AccountResult.Error -> res
        }
    }

    suspend fun deleteCommunityList(id: String): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = (communityBase().trimEnd('/') + "/api/v1/community/lists").toHttpUrl().newBuilder()
            .addPathSegment(id).build()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${auth.accessToken}")
            .delete()
            .build()
        when (val res = execute(authedClient, req, communityAckAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(Unit)
            is AccountResult.Error -> res
        }
    }

    suspend fun likeCommunityList(id: String, like: Boolean): AccountResult<LikeResponse> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = (communityBase().trimEnd('/') + "/api/v1/community/lists").toHttpUrl().newBuilder()
            .addPathSegment(id).addPathSegment("like").build()
        val builder = Request.Builder().url(url).header("Authorization", "Bearer ${auth.accessToken}")
        val req = (if (like) builder.post(EMPTY_BODY) else builder.delete()).build()
        execute(authedClient, req, likeResponseAdapter)
    }

    suspend fun saveCommunityList(id: String, save: Boolean): AccountResult<SaveResponse> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = (communityBase().trimEnd('/') + "/api/v1/community/lists").toHttpUrl().newBuilder()
            .addPathSegment(id).addPathSegment("save").build()
        val builder = Request.Builder().url(url).header("Authorization", "Bearer ${auth.accessToken}")
        val req = (if (save) builder.post(EMPTY_BODY) else builder.delete()).build()
        execute(authedClient, req, saveResponseAdapter)
    }

    suspend fun reportCommunityList(id: String, request: ReportListRequest): AccountResult<Unit> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = (communityBase().trimEnd('/') + "/api/v1/community/lists").toHttpUrl().newBuilder()
            .addPathSegment(id).addPathSegment("report").build()
        val body = reportListAdapter.toJson(request).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${auth.accessToken}")
            .post(body)
            .build()
        when (val res = execute(authedClient, req, communityAckAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(Unit)
            is AccountResult.Error -> res
        }
    }

    suspend fun communityMyLists(cursor: String? = null, limit: Int = 20): AccountResult<CommunityPage> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = communityUrl("/api/v1/community/me/lists", mapOf("cursor" to cursor, "limit" to limit.toString()))
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${auth.accessToken}")
            .get()
            .build()
        execute(authedClient, req, communityPageAdapter)
    }

    suspend fun communitySavedLists(cursor: String? = null, limit: Int = 20): AccountResult<CommunityPage> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = communityUrl("/api/v1/community/me/saved", mapOf("cursor" to cursor, "limit" to limit.toString()))
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${auth.accessToken}")
            .get()
            .build()
        execute(authedClient, req, communityPageAdapter)
    }

    private fun communityUserUrl(path: String, vararg segments: String): HttpUrl =
        (communityBase().trimEnd('/') + path).toHttpUrl().newBuilder().apply {
            segments.forEach { addPathSegment(it) }
        }.build()

    suspend fun communityProfile(username: String): AccountResult<PublicProfile> = withContext(Dispatchers.IO) {
        val url = communityUserUrl("/api/v1/community/profiles", username)
        val req = Request.Builder().url(url).optionalAuth().get().build()
        when (val res = execute(if (authStore.current() != null) authedClient else rawClient, req, publicProfileAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.profile)
            is AccountResult.Error -> res
        }
    }

    suspend fun communityMyProfileSettings(): AccountResult<com.fuwanime.data.community.ProfileSettings> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = communityUrl("/api/v1/community/me/profile")
        val req = Request.Builder().url(url).header("Authorization", "Bearer ${auth.accessToken}").get().build()
        when (val res = execute(authedClient, req, profileSettingsAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.profile)
            is AccountResult.Error -> res
        }
    }

    suspend fun updateCommunityProfileSettings(request: ProfileSettingsRequest): AccountResult<com.fuwanime.data.community.ProfileSettings> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = communityUrl("/api/v1/community/profiles/me")
        val body = profileSettingsRequestAdapter.toJson(request).toRequestBody(jsonMediaType)
        val req = Request.Builder().url(url).header("Authorization", "Bearer ${auth.accessToken}").post(body).build()
        when (val res = execute(authedClient, req, profileSettingsAdapter)) {
            is AccountResult.Ok -> AccountResult.Ok(res.data.profile)
            is AccountResult.Error -> res
        }
    }

    suspend fun followCommunityProfile(username: String, follow: Boolean): AccountResult<FollowResponse> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = communityUserUrl("/api/v1/community/profiles", username, "follow")
        val builder = Request.Builder().url(url).header("Authorization", "Bearer ${auth.accessToken}")
        val req = (if (follow) builder.post(EMPTY_BODY) else builder.delete()).build()
        execute(authedClient, req, followResponseAdapter)
    }

    suspend fun communityFollows(username: String, kind: String, cursor: String? = null, limit: Int = 20): AccountResult<FollowPage> = withContext(Dispatchers.IO) {
        val url = communityUserUrl("/api/v1/community/profiles", username, kind).newBuilder()
        url.addQueryParameter("limit", limit.toString())
        if (!cursor.isNullOrBlank()) url.addQueryParameter("cursor", cursor)
        val req = Request.Builder().url(url.build()).optionalAuth().get().build()
        execute(if (authStore.current() != null) authedClient else rawClient, req, followPageAdapter)
    }

    suspend fun communityActivityFeed(scope: String, cursor: String? = null, limit: Int = 20): AccountResult<ActivityPage> = withContext(Dispatchers.IO) {
        val url = communityUrl(
            "/api/v1/community/feed",
            mapOf("scope" to scope, "cursor" to cursor, "limit" to limit.toString()),
        )
        val req = Request.Builder().url(url).optionalAuth().get().build()
        execute(if (authStore.current() != null) authedClient else rawClient, req, activityPageAdapter)
    }

    suspend fun communityListAnalytics(id: String): AccountResult<ListAnalytics> = withContext(Dispatchers.IO) {
        val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
        val url = communityUserUrl("/api/v1/community/lists", id, "analytics")
        val req = Request.Builder().url(url).header("Authorization", "Bearer ${auth.accessToken}").get().build()
        execute(authedClient, req, listAnalyticsAdapter)
    }

    /** Community watch leaderboard; [board] is "time" or "streak". Works signed out (no standing). */
    suspend fun watchLeaderboard(board: com.fuwanime.data.leaderboard.WatchBoard): AccountResult<com.fuwanime.data.leaderboard.WatchLeaderboardResponse> =
        withContext(Dispatchers.IO) {
            val auth = authStore.current()
            val url = "${baseUrl(auth?.serverUrl)}/api/v1/community/leaderboard/watch?board=${board.wire}"
            val req = Request.Builder().url(url).optionalAuth().get().build()
            execute(if (auth != null) authedClient else rawClient, req, watchBoardAdapter)
        }

    /** Recomputes the caller's totals from their synced days and returns both standings. */
    suspend fun refreshWatchLeaderboard(): AccountResult<com.fuwanime.data.leaderboard.WatchRefreshResponse> =
        withContext(Dispatchers.IO) {
            val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
            val req = Request.Builder()
                .url("${baseUrl(auth.serverUrl)}/api/v1/community/leaderboard/watch/refresh")
                .header("Authorization", "Bearer ${auth.accessToken}")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            execute(authedClient, req, watchRefreshAdapter)
        }

    suspend fun leaderboardSettings(): AccountResult<com.fuwanime.data.leaderboard.LeaderboardSettings> =
        withContext(Dispatchers.IO) {
            val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
            val req = Request.Builder()
                .url("${baseUrl(auth.serverUrl)}/api/v1/community/leaderboard/watch/settings")
                .header("Authorization", "Bearer ${auth.accessToken}")
                .get()
                .build()
            execute(authedClient, req, leaderboardSettingsAdapter)
        }

    suspend fun setLeaderboardOptOut(optOut: Boolean): AccountResult<com.fuwanime.data.leaderboard.LeaderboardSettings> =
        withContext(Dispatchers.IO) {
            val auth = authStore.current() ?: return@withContext AccountResult.Error(401, "Not logged in")
            val body = leaderboardSettingsAdapter.toJson(
                com.fuwanime.data.leaderboard.LeaderboardSettings(optOut = optOut)
            ).toRequestBody(jsonMediaType)
            val req = Request.Builder()
                .url("${baseUrl(auth.serverUrl)}/api/v1/community/leaderboard/watch/settings")
                .header("Authorization", "Bearer ${auth.accessToken}")
                .post(body)
                .build()
            execute(authedClient, req, leaderboardSettingsAdapter)
        }

    private companion object {
        val EMPTY_BODY = ByteArray(0).toRequestBody(null)
    }

    private fun <T> execute(
        client: OkHttpClient,
        request: Request,
        adapter: com.squareup.moshi.JsonAdapter<T>,
    ): AccountResult<T> {
        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return AccountResult.Error(resp.code, parseError(resp))
                }
                val raw = resp.body?.string() ?: return AccountResult.Error(resp.code, "Empty response")
                val parsed = adapter.fromJson(raw) ?: return AccountResult.Error(resp.code, "Invalid JSON")
                AccountResult.Ok(parsed)
            }
        } catch (e: IOException) {
            AccountResult.Error(0, e.message ?: "Network error")
        }
    }

    private fun parseError(resp: Response): String {
        val raw = runCatching { resp.body?.string() }.getOrNull() ?: return "HTTP ${resp.code}"
        val err = runCatching { errAdapter.fromJson(raw) }.getOrNull()
        return err?.message ?: err?.error ?: "HTTP ${resp.code}"
    }

    private inner class TokenAuthenticator : Authenticator {
        override fun authenticate(route: Route?, response: Response): Request? {
            if (responseCount(response) >= 2) return null
            val auth = authStore.current() ?: return null
            val failedToken = response.request.header("Authorization")?.removePrefix("Bearer ")?.trim()

            synchronized(refreshLock) {
                val latest = authStore.current() ?: return null
                if (latest.accessToken != failedToken) {
                    return response.request.newBuilder()
                        .header("Authorization", "Bearer ${latest.accessToken}")
                        .build()
                }
                val body = refreshReqAdapter.toJson(RefreshRequest(latest.refreshToken)).toRequestBody(jsonMediaType)
                val refreshReq = Request.Builder()
                    .url("${baseUrl(latest.serverUrl)}/api/v1/auth/refresh")
                    .post(body)
                    .build()
                val refreshed = runCatching {
                    rawClient.newCall(refreshReq).execute().use { r ->
                        if (!r.isSuccessful) return@use null
                        r.body?.string()?.let { refreshRespAdapter.fromJson(it) }
                    }
                }.getOrNull()

                if (refreshed == null) {
                    authStore.clear()
                    return null
                }
                authStore.updateTokens(refreshed.accessToken, refreshed.refreshToken)
                return response.request.newBuilder()
                    .header("Authorization", "Bearer ${refreshed.accessToken}")
                    .build()
            }
        }

        private fun responseCount(response: Response): Int {
            var count = 1
            var prior = response.priorResponse
            while (prior != null) {
                count++
                prior = prior.priorResponse
            }
            return count
        }
    }
}

