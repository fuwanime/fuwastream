package com.fuwanime.data.sync

import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.ui.player.PRERESOLVE_MIN_PROGRESS
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** The user's current entry for a title on AniList. */
data class RemoteEntry(val progress: Int, val status: String?)

/** One progress write: set [mediaId]'s list entry to [progress] episodes, marking it completed when the last one is reached. */
data class AniListUpdate(val mediaId: Int, val progress: Int, val completed: Boolean = false)

const val MAX_ALIASES_PER_REQUEST = 10
const val MIN_REQUEST_GAP_MS = 2_500L
private const val LOGIN_WINDOW_MS = 3 * 60_000L

/** The token from `fuwastream://anilist#access_token=...`; null for a missing token, an error fragment or another URI. */
fun parseAniListRedirect(uri: String): String? {
    if (!uri.startsWith("fuwastream://anilist")) return null
    val fragment = uri.substringAfter('#', "")
    if (fragment.isEmpty()) return null
    val params = fragment.split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
    if ("error" in params) return null
    return params["access_token"]?.takeIf { it.isNotBlank() }
}

/** A redirect only counts shortly after the user tapped Connect; the fragment carries no state to check. */
fun pendingLoginValid(now: Long, startedAt: Long) = startedAt > 0 && now - startedAt in 0..LOGIN_WINDOW_MS

fun chunkUpdates(updates: List<AniListUpdate>): List<List<AniListUpdate>> = updates.chunked(MAX_ALIASES_PER_REQUEST)

fun buildBatchMutation(updates: List<AniListUpdate>): String = updates.withIndex().joinToString(" ", "mutation{", "}") { (i, u) ->
    "m$i:SaveMediaListEntry(mediaId:${u.mediaId},progress:${u.progress}${if (u.completed) ",status:COMPLETED" else ""}){id}"
}

/** Remote statuses that COMPLETED may replace; anything else (REPEATING, PAUSED, DROPPED, COMPLETED) is the user's choice. */
private val OPEN_STATUSES = setOf("CURRENT", "PLANNING")

/**
 * Highest watched episode (>= the pre-resolve threshold) per mapped anime that is ahead of what was already pushed.
 * [ids] maps a local anime id to (AniList id, total episodes if known); unmapped titles are skipped, as are episode
 * numbers that are not a plain integer inside 1..total. Progress never goes down: a title is skipped unless the local
 * episode is higher than both [pushed] and the [remote] progress.
 */
fun pendingUpdates(
    rows: List<WatchHistoryEntity>,
    ids: Map<String, Pair<Int, Int?>>,
    pushed: Map<Int, Int>,
    remote: Map<Int, RemoteEntry> = emptyMap(),
): List<AniListUpdate> =
    rows.filter { it.progress >= PRERESOLVE_MIN_PROGRESS }.groupBy { it.animeId }.mapNotNull { (animeId, watched) ->
        val (mediaId, total) = ids[animeId] ?: return@mapNotNull null
        val top = watched.mapNotNull { it.episodeNumber.trim().toIntOrNull() }.filter { it >= 1 && (total == null || it <= total) }.maxOrNull()
            ?: return@mapNotNull null
        val known = remote[mediaId]
        if (top <= maxOf(pushed[mediaId] ?: 0, known?.progress ?: 0)) null
        else AniListUpdate(mediaId, top, completed = total != null && top >= total && (known?.status == null || known.status in OPEN_STATUSES))
    }.sortedBy { it.mediaId }

/** Keeps at least [gapMs] between calls; one instance is shared by every request so the AniList rate limit holds. */
class SpacedLimiter(
    private val gapMs: Long = MIN_REQUEST_GAP_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) {
    private val lock = Mutex()
    private var last: Long? = null

    suspend fun await() = lock.withLock {
        last?.let { l -> (l + gapMs - clock()).takeIf { it > 0 }?.let { sleep(it) } }
        last = clock()
    }
}

@JsonClass(generateAdapter = true)
data class AniListAuth(
    val token: String? = null,
    val userId: Int = 0,
    val userName: String? = null,
    /** AniList media id -> highest progress already sent. */
    val pushed: Map<String, Int> = emptyMap(),
    /** When Connect was last tapped; 0 when no login is pending. */
    val loginStartedAt: Long = 0,
)

/** Token file in filesDir; excluded from backup and deleted by "Hapus semua data". */
class AniListAuthStore(private val file: File) {
    private val adapter = Moshi.Builder().build().adapter(AniListAuth::class.java)

    @Synchronized fun load(): AniListAuth =
        runCatching { adapter.fromJson(file.readText()) }.getOrNull() ?: AniListAuth()

    @Synchronized fun save(auth: AniListAuth) {
        file.parentFile?.mkdirs()
        file.writeText(adapter.toJson(auth))
    }

    @Synchronized fun clear() { file.delete() }
}

sealed interface PushResult {
    data class Ok(val confirmed: Set<Int>) : PushResult
    data object RateLimited : PushResult
    data object Unauthorized : PushResult
    data object Failed : PushResult
}

/** The two AniList GraphQL calls sync needs. Never logs the token. */
class AniListClient(private val http: OkHttpClient, private val endpoint: String = "https://graphql.anilist.co/") {
    private val mapAdapter = Moshi.Builder().build().adapter(Map::class.java)
    private val json = "application/json".toMediaType()

    private fun call(token: String, query: String): okhttp3.Response = http.newCall(
        Request.Builder().url(endpoint.toHttpUrl())
            .header("Authorization", "Bearer $token").header("Accept", "application/json")
            .post(mapAdapter.toJson(mapOf("query" to query)).toRequestBody(json)).build(),
    ).execute()

    @Suppress("UNCHECKED_CAST")
    private fun Map<*, *>.child(key: String) = this[key] as? Map<String, Any?>

    /** (user id, name) of the token's owner, or null when the token is not accepted or the call failed. */
    suspend fun viewer(token: String): Pair<Int, String>? = withContext(Dispatchers.IO) {
        runCatching {
            call(token, "query{Viewer{id name}}").use { r ->
                if (!r.isSuccessful) return@use null
                val v = mapAdapter.fromJson(r.body.string())?.child("data")?.child("Viewer") ?: return@use null
                ((v["id"] as? Double)?.toInt() ?: return@use null) to (v["name"] as? String ?: return@use null)
            }
        }.getOrNull()
    }

    /** The user's whole anime list as media id -> entry, or null when the call failed. */
    suspend fun list(token: String, userId: Int): Map<Int, RemoteEntry>? = withContext(Dispatchers.IO) {
        runCatching {
            call(token, "query{MediaListCollection(userId:$userId,type:ANIME){lists{entries{mediaId progress status}}}}").use { r ->
                if (!r.isSuccessful) return@use null
                val lists = mapAdapter.fromJson(r.body.string())?.child("data")?.child("MediaListCollection")?.get("lists") as? List<*>
                    ?: return@use null
                lists.filterIsInstance<Map<*, *>>().flatMap { it["entries"] as? List<*> ?: emptyList<Any>() }.filterIsInstance<Map<*, *>>()
                    .mapNotNull { e ->
                        val id = (e["mediaId"] as? Double)?.toInt() ?: return@mapNotNull null
                        id to RemoteEntry((e["progress"] as? Double)?.toInt() ?: 0, e["status"] as? String)
                    }.toMap()
            }
        }.getOrNull()
    }

    /** Sends [updates] (at most [MAX_ALIASES_PER_REQUEST]) as one aliased mutation. */
    suspend fun push(token: String, updates: List<AniListUpdate>): PushResult = withContext(Dispatchers.IO) {
        runCatching {
            call(token, buildBatchMutation(updates)).use { r ->
                val body = r.body.string()
                when {
                    r.code == 429 -> PushResult.RateLimited
                    r.code == 401 || (r.code == 400 && "Invalid token" in body) -> PushResult.Unauthorized
                    !r.isSuccessful -> PushResult.Failed
                    else -> {
                        val data = mapAdapter.fromJson(body)?.child("data")
                        PushResult.Ok(updates.withIndex().filter { (i, _) -> data?.get("m$i") != null }.map { it.value.mediaId }.toSet())
                    }
                }
            }
        }.getOrDefault(PushResult.Failed)
    }
}

/**
 * Opt-in, push-only AniList progress sync. Hidden unless [clientId] is set at build time. [incognito] is the hook
 * for the incognito setting (R6-9): while it returns true nothing is queued or sent.
 */
class AniListSync(
    val clientId: String,
    private val store: AniListAuthStore,
    private val client: AniListClient,
    private val history: suspend () -> List<WatchHistoryEntity>,
    /** Local anime id -> (AniList id, total episodes) for linked titles only. */
    private val link: suspend (String) -> Pair<Int, Int?>?,
    private val schedule: () -> Unit,
    private val cancel: () -> Unit,
    private val incognito: suspend () -> Boolean = { false },
    private val now: () -> Long = System::currentTimeMillis,
    private val limiter: SpacedLimiter = SpacedLimiter(),
) {
    val enabled get() = clientId.isNotBlank()

    private val _account = MutableStateFlow(store.load().takeIf { it.token != null }?.userName)
    /** Name of the connected AniList user, or null. */
    val account: StateFlow<String?> = _account

    /** Re-reads the file, e.g. after "Hapus semua data" deleted it. */
    fun reload() { _account.value = store.load().takeIf { it.token != null }?.userName }

    /** Marks a login as pending and returns the page to open in the browser. */
    fun startLogin(): String {
        store.save(store.load().copy(loginStartedAt = now()))
        return "https://anilist.co/api/v2/oauth/authorize?client_id=$clientId&response_type=token"
    }

    /** Handles the redirect URI; true when a token was validated and saved. */
    suspend fun onRedirect(uri: String): Boolean {
        val auth = store.load()
        if (!enabled || !pendingLoginValid(now(), auth.loginStartedAt)) return false
        store.save(auth.copy(loginStartedAt = 0)) // one-shot: a second redirect, forged or not, finds no pending login
        val token = parseAniListRedirect(uri) ?: return false
        val (id, name) = client.viewer(token) ?: return false
        store.save(AniListAuth(token = token, userId = id, userName = name))
        _account.value = name
        schedule()
        return true
    }

    fun logout() {
        cancel()
        store.clear()
        _account.value = null
    }

    /** Called after an episode counts as watched; the worker collapses bursts. */
    suspend fun requestPush() {
        if (enabled && _account.value != null && !incognito()) schedule()
    }

    /** Sends everything not yet pushed. Returns false when the worker should retry later. */
    suspend fun pushPending(): Boolean {
        val token = store.load().token ?: return true
        if (incognito()) return true
        val rows = history()
        val ids = rows.map { it.animeId }.distinct().mapNotNull { id -> link(id)?.let { id to it } }.toMap()
        var ok = true
        val auth0 = store.load()
        val pushed = auth0.pushed.mapKeys { it.key.toInt() }
        var updates = pendingUpdates(rows, ids, pushed)
        if (updates.any { it.mediaId !in pushed }) {
            // First time for these titles: never lower what the account already has (watched elsewhere, status set by hand).
            limiter.await()
            val remote = client.list(token, auth0.userId) ?: return false
            val next = pendingUpdates(rows, ids, pushed, remote)
            val seeds = updates.filter { u -> u.mediaId !in pushed && next.none { it.mediaId == u.mediaId } }
                .mapNotNull { u -> remote[u.mediaId]?.let { u.mediaId.toString() to it.progress } }.toMap()
            if (seeds.isNotEmpty()) store.load().takeIf { it.token != null }?.let { store.save(it.copy(pushed = it.pushed + seeds)) }
            updates = next
        }
        for (chunk in chunkUpdates(updates)) {
            limiter.await()
            when (val r = client.push(token, chunk)) {
                is PushResult.Ok -> {
                    val auth = store.load()
                    if (auth.token == null) return true // logged out meanwhile
                    store.save(auth.copy(pushed = auth.pushed + chunk.filter { it.mediaId in r.confirmed }.associate { it.mediaId.toString() to it.progress }))
                    if (r.confirmed.size < chunk.size) ok = false
                }
                PushResult.Unauthorized -> { logout(); return true }
                PushResult.RateLimited, PushResult.Failed -> return false
            }
        }
        return ok
    }
}
