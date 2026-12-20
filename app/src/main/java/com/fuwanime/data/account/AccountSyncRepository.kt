package com.fuwanime.data.account

import com.fuwanime.data.backup.BackupCodec
import com.fuwanime.data.backup.BackupFile
import com.fuwanime.data.backup.BackupRepository
import com.fuwanime.data.backup.SettingEntry
import com.fuwanime.data.local.BorderEntity
import com.fuwanime.data.local.CollectionItemEntity
import com.fuwanime.data.local.CollectionListEntity
import com.fuwanime.data.local.ContentPreferenceEntity
import com.fuwanime.data.local.CountedEntity
import com.fuwanime.data.local.FavoriteEntity
import com.fuwanime.data.local.MangaFavoriteEntity
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.NovelProgressEntity
import com.fuwanime.data.local.PlaybackBookmarkEntity
import com.fuwanime.data.local.ProfileEntity
import com.fuwanime.data.local.QuestEntity
import com.fuwanime.data.local.profileOwnerFor
import com.fuwanime.data.local.SavedSearchFilterEntity
import com.fuwanime.data.local.WatchDailyEntity
import com.fuwanime.data.local.WatchHistoryEntity
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SyncState {
    data object Idle : SyncState
    data object Syncing : SyncState
    data class Success(val syncedAt: Long) : SyncState
    data class Error(val message: String) : SyncState
}

/**
 * Coordinates FuwaStream account authentication and incremental cloud sync
 * against [AccountApiClient], reusing [BackupRepository] for Room + DataStore snapshots and merges.
 */
class AccountSyncRepository(
    private val authStore: AccountAuthStore,
    private val api: AccountApiClient,
    private val backupRepository: BackupRepository,
    private val moshi: Moshi = Moshi.Builder().build(),
) {
    private val syncMutex = Mutex()
    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    private val favoriteAdapter = moshi.adapter(FavoriteEntity::class.java)
    private val historyAdapter = moshi.adapter(WatchHistoryEntity::class.java)
    private val dailyAdapter = moshi.adapter(WatchDailyEntity::class.java)
    private val mangaFavAdapter = moshi.adapter(MangaFavoriteEntity::class.java)
    private val mangaHistAdapter = moshi.adapter(MangaHistoryEntity::class.java)
    private val prefAdapter = moshi.adapter(ContentPreferenceEntity::class.java)
    private val profileAdapter = moshi.adapter(ProfileEntity::class.java)
    private val questAdapter = moshi.adapter(QuestEntity::class.java)
    private val countedAdapter = moshi.adapter(CountedEntity::class.java)
    private val borderAdapter = moshi.adapter(BorderEntity::class.java)
    private val collListAdapter = moshi.adapter(CollectionListEntity::class.java)
    private val collItemAdapter = moshi.adapter(CollectionItemEntity::class.java)
    private val filterAdapter = moshi.adapter(SavedSearchFilterEntity::class.java)
    private val bookmarkAdapter = moshi.adapter(PlaybackBookmarkEntity::class.java)
    private val novelAdapter = moshi.adapter(NovelProgressEntity::class.java)
    private val settingAdapter = moshi.adapter(SettingEntry::class.java)

    suspend fun loginAndSync(
        identifier: String,
        password: String,
        serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL,
    ): AccountResult<AccountUser> {
        return when (val res = api.login(identifier, password, serverUrl)) {
            is AccountResult.Error -> res
            is AccountResult.Ok -> {
                authStore.save(
                    AccountAuthState(
                        user = res.data.user,
                        accessToken = res.data.accessToken,
                        refreshToken = res.data.refreshToken,
                        serverUrl = serverUrl,
                        lastSyncedAt = 0L,
                    ),
                )
                syncNow()
                AccountResult.Ok(res.data.user)
            }
        }
    }

    suspend fun registerAndSync(
        username: String,
        email: String?,
        password: String,
        serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL,
    ): AccountResult<AuthResponse> {
        return when (val res = api.register(username, email, password, serverUrl)) {
            is AccountResult.Error -> res
            is AccountResult.Ok -> {
                authStore.save(
                    AccountAuthState(
                        user = res.data.user,
                        accessToken = res.data.accessToken,
                        refreshToken = res.data.refreshToken,
                        serverUrl = serverUrl,
                        lastSyncedAt = 0L,
                    ),
                )
                syncNow()
                AccountResult.Ok(res.data)
            }
        }
    }

    suspend fun loginWithGoogleCode(
        code: String,
        serverUrl: String = DEFAULT_ACCOUNT_SERVER_URL,
    ): AccountResult<AccountUser> {
        return when (val res = api.exchangeGoogleCode(code, serverUrl)) {
            is AccountResult.Error -> res
            is AccountResult.Ok -> {
                authStore.save(
                    AccountAuthState(
                        user = res.data.user,
                        accessToken = res.data.accessToken,
                        refreshToken = res.data.refreshToken,
                        serverUrl = serverUrl,
                        lastSyncedAt = 0L,
                    ),
                )
                syncNow()
                AccountResult.Ok(res.data.user)
            }
        }
    }

    suspend fun logout(): AccountResult<Unit> {
        val res = api.logout()
        _syncState.value = SyncState.Idle
        return res
    }

    suspend fun deleteAccount(password: String): AccountResult<Unit> {
        val res = api.deleteAccount(password)
        if (res is AccountResult.Ok) _syncState.value = SyncState.Idle
        return res
    }

    suspend fun syncNow(): AccountResult<Long> = syncMutex.withLock {
        val auth = authStore.current() ?: return@withLock AccountResult.Error(401, "Not logged in")
        _syncState.value = SyncState.Syncing
        // Levelling rows are scoped per account: only this account's profile is read, merged and pushed, so the
        // device's guest profile never overwrites (or is uploaded as) the account's progress.
        val owner = profileOwnerFor(auth.user.id)

        val syncStartedAt = System.currentTimeMillis()
        val preBackup = backupRepository.currentBackup(owner)
        val preKeys = AccountSyncDiff.extractDeletableKeys(preBackup)
        val localTombstones = AccountSyncDiff.computeLocalTombstones(
            previousKnownKeys = auth.knownKeys,
            currentKeys = preKeys,
            now = syncStartedAt,
        )

        // 1. Pull remote changes since lastSyncedAt; the first sync of an account pulls from the beginning so its
        // cloud profile lands in its own rows (an install updated from the shared-profile version included).
        val pulled = mutableListOf<SyncItemDto>()
        var since = if (auth.profileCloudSynced) auth.lastSyncedAt else 0L
        var serverTime = syncStartedAt
        while (true) {
            when (val pull = api.pullSync(since = since, limit = 500)) {
                is AccountResult.Error -> {
                    _syncState.value = SyncState.Error(pull.message)
                    return@withLock pull
                }
                is AccountResult.Ok -> {
                    serverTime = pull.data.serverTime
                    pulled.addAll(pull.data.items)
                    if (!pull.data.hasMore || pull.data.items.isEmpty()) break
                    since = pull.data.items.last().serverUpdatedAt ?: serverTime
                }
            }
        }

        val (rawActivePulled, remoteTombstones) = AccountSyncDiff.partitionPulledItems(pulled)
        val localTombstoneKeys = localTombstones.mapTo(HashSet()) { it.entityType to it.entityKey }
        val activePulled = rawActivePulled.filterNot {
            (it.entityType to it.entityKey) in localTombstoneKeys && it.clientUpdatedAt <= syncStartedAt
        }
        if (activePulled.isNotEmpty()) {
            val remoteFile = itemsToBackupFile(activePulled, serverTime)
            backupRepository.restore(remoteFile, owner)
        }
        if (remoteTombstones.isNotEmpty()) {
            backupRepository.deleteSyncedEntities(remoteTombstones)
        }

        // 2. Push local snapshot + local tombstones (batched in chunks of 500)
        val postBackup = backupRepository.currentBackup(owner)
        val settingSnapshots = AccountSyncDiff.resolveSettingTimestamps(
            currentSettings = postBackup.settings,
            previousSnapshots = auth.settingSnapshots,
            now = syncStartedAt,
        )
        val localItems = backupFileToItems(postBackup, settingSnapshots) + localTombstones
        for (chunk in localItems.chunked(500)) {
            when (val push = api.pushSync(chunk)) {
                is AccountResult.Error -> {
                    _syncState.value = SyncState.Error(push.message)
                    return@withLock push
                }
                is AccountResult.Ok -> {
                    serverTime = push.data.serverTime
                }
            }
        }

        val postKeys = AccountSyncDiff.extractDeletableKeys(postBackup)
        authStore.updateSyncMetadata(
            timestamp = serverTime,
            knownKeys = postKeys,
            settingSnapshots = settingSnapshots,
        )
        _syncState.value = SyncState.Success(serverTime)
        AccountResult.Ok(serverTime)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> toMap(adapter: JsonAdapter<T>, value: T): Map<String, Any?> =
        (adapter.toJsonValue(value) as? Map<String, Any?>).orEmpty()

    private fun backupFileToItems(
        file: BackupFile,
        settingSnapshots: Map<String, SettingSyncSnapshot>,
    ): List<SyncItemDto> {
        val now = file.createdAt
        val out = ArrayList<SyncItemDto>(128)

        file.favorites.forEach { f ->
            out.add(SyncItemDto("favorites", f.animeId, toMap(favoriteAdapter, f), f.addedAt))
        }
        file.history.forEach { h ->
            out.add(SyncItemDto("watch_history", h.episodeId, toMap(historyAdapter, h), h.updatedAt))
        }
        file.watchDaily.forEach { d ->
            out.add(SyncItemDto("watch_daily", d.day.toString(), toMap(dailyAdapter, d), now))
        }
        file.mangaFavorites.forEach { m ->
            out.add(SyncItemDto("manga_favorite", m.mangaId, toMap(mangaFavAdapter, m), m.addedAt))
        }
        file.mangaHistory.forEach { m ->
            out.add(SyncItemDto("manga_history", m.chapterId, toMap(mangaHistAdapter, m), m.updatedAt))
        }
        file.contentPreferences.forEach { p ->
            out.add(SyncItemDto("content_preferences", p.key, toMap(prefAdapter, p), p.updatedAt))
        }
        file.profile?.let { p ->
            out.add(SyncItemDto("user_profile", "profile", toMap(profileAdapter, p), now))
        }
        file.quests.forEach { q ->
            out.add(SyncItemDto("quest_progress", q.id, toMap(questAdapter, q), now))
        }
        file.countedItems.forEach { c ->
            out.add(SyncItemDto("counted_items", c.key, toMap(countedAdapter, c), now))
        }
        file.borders.forEach { b ->
            out.add(SyncItemDto("unlocked_borders", b.id, toMap(borderAdapter, b), now))
        }
        file.collectionLists.forEach { l ->
            out.add(SyncItemDto("collection_lists", l.name, toMap(collListAdapter, l), l.createdAt))
        }
        file.collectionItems.forEach { i ->
            out.add(SyncItemDto("collection_items", "${i.listId}:${i.mediaType}:${i.contentId}", toMap(collItemAdapter, i), i.addedAt))
        }
        file.savedSearchFilters.forEach { s ->
            out.add(SyncItemDto("saved_search_filters", s.name, toMap(filterAdapter, s), s.createdAt))
        }
        file.playbackBookmarks.forEach { b ->
            out.add(SyncItemDto("playback_bookmarks", "${b.episodeId}:${b.positionMs}", toMap(bookmarkAdapter, b), b.createdAt))
        }
        file.novelProgress.forEach { n ->
            out.add(SyncItemDto("novel_progress", n.slug, toMap(novelAdapter, n), n.updatedAt))
        }
        file.settings.forEach { s ->
            val ts = settingSnapshots[s.key]?.updatedAt ?: now
            out.add(SyncItemDto("settings", s.key, toMap(settingAdapter, s), ts))
        }
        return out
    }

    private fun itemsToBackupFile(items: List<SyncItemDto>, createdAt: Long): BackupFile {
        val favorites = mutableListOf<FavoriteEntity>()
        val history = mutableListOf<WatchHistoryEntity>()
        val watchDaily = mutableListOf<WatchDailyEntity>()
        val mangaFavorites = mutableListOf<MangaFavoriteEntity>()
        val mangaHistory = mutableListOf<MangaHistoryEntity>()
        val contentPreferences = mutableListOf<ContentPreferenceEntity>()
        var profile: ProfileEntity? = null
        val quests = mutableListOf<QuestEntity>()
        val countedItems = mutableListOf<CountedEntity>()
        val borders = mutableListOf<BorderEntity>()
        val collectionLists = mutableListOf<CollectionListEntity>()
        val collectionItems = mutableListOf<CollectionItemEntity>()
        val savedSearchFilters = mutableListOf<SavedSearchFilterEntity>()
        val playbackBookmarks = mutableListOf<PlaybackBookmarkEntity>()
        val novelProgress = mutableListOf<NovelProgressEntity>()
        val settings = mutableListOf<SettingEntry>()

        for (item in items) {
            if (item.deletedAt != null) continue
            runCatching {
                when (item.entityType) {
                    "favorites" -> favoriteAdapter.fromJsonValue(item.payload)?.let(favorites::add)
                    "watch_history" -> historyAdapter.fromJsonValue(item.payload)?.let(history::add)
                    "watch_daily" -> dailyAdapter.fromJsonValue(item.payload)?.let(watchDaily::add)
                    "manga_favorite" -> mangaFavAdapter.fromJsonValue(item.payload)?.let(mangaFavorites::add)
                    "manga_history" -> mangaHistAdapter.fromJsonValue(item.payload)?.let(mangaHistory::add)
                    "content_preferences" -> prefAdapter.fromJsonValue(item.payload)?.let(contentPreferences::add)
                    "user_profile" -> profileAdapter.fromJsonValue(item.payload)?.let { profile = it }
                    "quest_progress" -> questAdapter.fromJsonValue(item.payload)?.let(quests::add)
                    "counted_items" -> countedAdapter.fromJsonValue(item.payload)?.let(countedItems::add)
                    "unlocked_borders" -> borderAdapter.fromJsonValue(item.payload)?.let(borders::add)
                    "collection_lists" -> collListAdapter.fromJsonValue(item.payload)?.let(collectionLists::add)
                    "collection_items" -> collItemAdapter.fromJsonValue(item.payload)?.let(collectionItems::add)
                    "saved_search_filters" -> filterAdapter.fromJsonValue(item.payload)?.let(savedSearchFilters::add)
                    "playback_bookmarks" -> bookmarkAdapter.fromJsonValue(item.payload)?.let(playbackBookmarks::add)
                    "novel_progress" -> novelAdapter.fromJsonValue(item.payload)?.let(novelProgress::add)
                    "settings" -> settingAdapter.fromJsonValue(item.payload)?.let(settings::add)
                }
            }
        }

        return BackupFile(
            format = BackupCodec.FORMAT,
            app = BackupCodec.APP,
            createdAt = createdAt,
            favorites = favorites,
            history = history,
            watchDaily = watchDaily,
            searches = emptyList(),
            settings = settings,
            mangaFavorites = mangaFavorites,
            mangaHistory = mangaHistory,
            contentPreferences = contentPreferences,
            collectionLists = collectionLists,
            collectionItems = collectionItems,
            savedSearchFilters = savedSearchFilters,
            playbackBookmarks = playbackBookmarks,
            novelProgress = novelProgress,
            profile = profile,
            quests = quests,
            countedItems = countedItems,
            borders = borders,
        )
    }
}

