package com.fuwanime.data

import androidx.room.withTransaction
import com.fuwanime.ui.player.PRERESOLVE_MIN_PROGRESS
import com.fuwanime.data.backup.BackupFile
import com.fuwanime.data.backup.mergeDaily
import com.fuwanime.data.backup.mergeNovelProgress
import com.fuwanime.data.backup.mergeProfile
import com.fuwanime.data.backup.mergeQuests
import com.fuwanime.data.backup.newBorders
import com.fuwanime.data.backup.newCounted
import com.fuwanime.data.local.BorderEntity
import com.fuwanime.data.local.CountedEntity
import com.fuwanime.data.local.LibraryUpdateEntity
import com.fuwanime.data.local.NovelProgressEntity
import com.fuwanime.data.local.PROFILE_OWNER_GUEST
import com.fuwanime.data.local.ProfileEntity
import com.fuwanime.data.local.QuestEntity
import com.fuwanime.data.backup.mergeHistory
import com.fuwanime.data.backup.mergeMangaHistory
import com.fuwanime.data.backup.mergePreferences
import com.fuwanime.data.backup.newMangaFavorites
import com.fuwanime.data.backup.mergeSearches
import com.fuwanime.data.backup.newFavorites
import com.fuwanime.data.local.FavoriteEntity
import com.fuwanime.data.local.FuwaDatabase
import com.fuwanime.data.local.MangaFavoriteEntity
import com.fuwanime.data.local.MangaHistoryEntity
import com.fuwanime.data.local.PlaybackBookmarkEntity
import com.fuwanime.data.local.SearchHistoryEntity
import com.fuwanime.data.local.SavedSearchFilterEntity
import com.fuwanime.data.local.WatchHistoryEntity
import com.fuwanime.data.local.WatchDailyEntity
import com.fuwanime.data.local.CollectionItemEntity
import com.fuwanime.data.local.CollectionListEntity
import com.fuwanime.data.local.CollectionStatus
import com.fuwanime.data.local.ContentPreferenceEntity
import com.fuwanime.data.local.SourceStatEntity
import com.fuwanime.util.epochDay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Everything the user owns locally: favourites, watch progress and recent searches. */
class LibraryRepository(private val db: FuwaDatabase, private val incognito: IncognitoGate = NeverIncognito) {
    /** Called after an episode reaches the watched threshold or is marked watched (AniList sync queues from here). */
    var onEpisodeWatched: suspend () -> Unit = {}

    private val favorites = db.favoriteDao()
    private val history = db.watchHistoryDao()
    private val searches = db.searchHistoryDao()
    private val daily = db.watchDailyDao()
    private val links = db.animeLinkDao()
    private val mangaFavorites = db.mangaFavoriteDao()
    private val updateDao = db.libraryUpdateDao()
    private val mangaHistory = db.mangaHistoryDao()
    private val preferences = db.contentPreferenceDao()
    private val profile = db.profileDao()

    val favoriteList: Flow<List<FavoriteEntity>> = favorites.observeAll()

    suspend fun allFavorites(): List<FavoriteEntity> = favorites.allFavorites()

    fun isFavorite(animeId: String): Flow<Boolean> = favorites.observeIsFavorite(animeId)

    suspend fun setFavorite(anime: Anime, favorite: Boolean) {
        if (favorite) {
            favorites.upsert(
                FavoriteEntity(
                    animeId = anime.id,
                    title = anime.title,
                    poster = anime.poster,
                    cover = anime.cover,
                    type = anime.type,
                    status = anime.status,
                    year = anime.displayYear,
                    genres = anime.genres.joinToString(","),
                    addedAt = System.currentTimeMillis(),
                    collectionStatus = if (history.observeForAnime(anime.id).first().isEmpty()) CollectionStatus.PLANNED.name else CollectionStatus.IN_PROGRESS.name,
                ),
            )
        } else {
            favorites.delete(anime.id)
        }
    }

    fun collectionStatus(animeId: String): Flow<CollectionStatus?> = favoriteList.map { list ->
        list.firstOrNull { it.animeId == animeId }?.collectionStatus?.let { raw -> CollectionStatus.entries.firstOrNull { it.name == raw } }
    }

    suspend fun setCollectionStatus(anime: Anime, status: CollectionStatus?) {
        if (status == null) return favorites.delete(anime.id)
        val old = favorites.allFavorites().firstOrNull { it.animeId == anime.id }
        favorites.upsert(
            FavoriteEntity(
                anime.id, anime.title, anime.poster, anime.cover, anime.type, anime.status, anime.displayYear,
                anime.genres.joinToString(","), old?.addedAt ?: System.currentTimeMillis(), status.name,
            ),
        )
    }

    val allHistory: Flow<List<WatchHistoryEntity>> = history.observeAll()

    suspend fun historyEntry(episodeId: String): WatchHistoryEntity? = history.get(episodeId)

    fun continueWatching(limit: Int = 20): Flow<List<WatchHistoryEntity>> = history.observeLatestPerAnime(limit)

    /** episodeId -> progress row, for watched badges and progress bars on the episode list. */
    fun progressFor(animeId: String): Flow<Map<String, WatchHistoryEntity>> =
        history.observeForAnime(animeId).map { rows -> rows.associateBy { it.episodeId } }

    suspend fun savedPosition(episodeId: String): Long {
        val row = history.get(episodeId) ?: return 0
        // Restarting a finished episode is more useful than resuming at the credits.
        return if (row.isFinished) 0 else row.positionMs
    }

    suspend fun saveProgress(anime: Anime, episode: Episode, positionMs: Long, durationMs: Long) {
        if (!shouldRecord(incognito())) return
        writeProgress(anime, episode, positionMs, durationMs)
    }

    /** Ungated write: automatic progress goes through [saveProgress], explicit user marks come straight here. */
    private suspend fun writeProgress(anime: Anime, episode: Episode, positionMs: Long, durationMs: Long) {
        history.upsert(
            WatchHistoryEntity(
                episodeId = episode.id,
                animeId = anime.id,
                animeTitle = anime.title,
                animePoster = anime.poster,
                animeCover = anime.backdrop,
                episodeNumber = episode.number,
                episodeTitle = episode.title,
                episodeThumbnail = episode.thumbnail,
                positionMs = positionMs.coerceAtLeast(0),
                durationMs = durationMs.coerceAtLeast(0),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        if (durationMs > 0 && positionMs.toFloat() / durationMs >= PRERESOLVE_MIN_PROGRESS) onEpisodeWatched()
    }

    /** Manual progress uses a stable synthetic duration; playback later replaces it with the real duration. */
    suspend fun markEpisode(anime: Anime, episode: Episode, watched: Boolean) {
        if (!watched) return history.deleteEpisode(episode.id)
        writeProgress(anime, episode, positionMs = 1_000, durationMs = 1_000)
    }

    suspend fun markEpisodes(anime: Anime, episodes: List<Episode>, watched: Boolean) = db.withTransaction {
        if (watched) {
            // Distinct timestamps: Lanjutkan picks the newest row per anime, and a shared
            // timestamp would surface several episodes of the same title at once.
            val ordered = episodes.sortedBy { it.sortKey }
            val now = System.currentTimeMillis()
            history.upsertAll(ordered.mapIndexed { index, episode ->
                WatchHistoryEntity(
                    episode.id, anime.id, anime.title, anime.poster, anime.backdrop,
                    episode.number, episode.title, episode.thumbnail, 1_000, 1_000,
                    now - (ordered.size - 1 - index),
                )
            })
            onEpisodeWatched()
        } else episodes.forEach { history.deleteEpisode(it.id) }
    }

    suspend fun restartEpisode(episodeId: String) {
        history.get(episodeId)?.let { history.upsert(it.copy(positionMs = 0, updatedAt = System.currentTimeMillis())) }
    }

    fun titlePreference(mediaType: String, contentId: String): Flow<ContentPreferenceEntity?> =
        preferences.observe(ContentPreferenceEntity.key(mediaType, contentId))

    fun titlePreferences(): Flow<List<ContentPreferenceEntity>> = preferences.observeAll()

    suspend fun titlePreferenceValue(mediaType: String, contentId: String): ContentPreferenceEntity? =
        preferences.get(ContentPreferenceEntity.key(mediaType, contentId))

    suspend fun updateTitlePreference(mediaType: String, contentId: String, change: (ContentPreferenceEntity) -> ContentPreferenceEntity) {
        val key = ContentPreferenceEntity.key(mediaType, contentId)
        val current = preferences.get(key) ?: ContentPreferenceEntity(key, mediaType, contentId)
        preferences.upsert(change(current).copy(key = key, mediaType = mediaType, contentId = contentId, updatedAt = System.currentTimeMillis()))
    }

    suspend fun hideAnimeFromContinue(animeId: String, hidden: Boolean = true) =
        updateTitlePreference("ANIME", animeId) { it.copy(hiddenFromContinue = hidden) }

    suspend fun hideMangaFromContinue(mangaId: String, hidden: Boolean = true) =
        updateTitlePreference("MANGA", mangaId) { it.copy(hiddenFromContinue = hidden) }

    /** Personal rating (0–10, 0 = unrated) and note; stored with the title's other preferences. */
    suspend fun setPersonal(mediaType: String, contentId: String, rating: Int, note: String) =
        updateTitlePreference(mediaType, contentId) { it.copy(personalRating = rating.coerceIn(0, 10), personalNote = note.trim()) }

    /** Local-only source reliability used by Smart Source; never uploaded. */
    suspend fun sourceStats(): List<SourceStatEntity> = db.sourceStatDao().all()

    suspend fun recordSourceOutcome(sourceKey: String, success: Boolean, startupMs: Long = 0) {
        if (sourceKey.isBlank()) return
        val dao = db.sourceStatDao()
        val now = System.currentTimeMillis()
        suspend fun bump() = if (success) dao.addSuccess(sourceKey, startupMs.coerceAtLeast(0), now) else dao.addFailure(sourceKey, now)
        if (bump() == 0) {
            dao.insertIfAbsent(SourceStatEntity(sourceKey))
            bump()
        }
    }

    val watchDaily: Flow<List<WatchDailyEntity>> = daily.observeAll()

    /** Adds [ms] of real playing time to today's total. */
    suspend fun addWatchTime(ms: Long) {
        if (shouldRecord(incognito())) daily.addWatchTime(epochDay(System.currentTimeMillis()), ms)
    }

    suspend fun removeFromHistory(animeId: String) = history.deleteAnime(animeId)
    suspend fun clearHistory() = history.clear()

    val recentSearches: Flow<List<String>> = searches.observeRecent().map { rows -> rows.map { it.query } }

    suspend fun addSearch(query: String) {
        val q = query.trim()
        if (q.length >= 2 && shouldRecord(incognito())) searches.upsert(SearchHistoryEntity(q, System.currentTimeMillis()))
    }

    suspend fun removeSearch(query: String) = searches.delete(query)
    suspend fun clearSearches() = searches.clear()

    /** Named query+filter combinations the user saved from Jelajah; applying one is handled by the UI. */
    val savedSearchFilters: Flow<List<SavedSearchFilterEntity>> = db.savedSearchFilterDao().observeAll()

    suspend fun saveSearchFilter(name: String, query: String, filterJson: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        db.savedSearchFilterDao().upsert(SavedSearchFilterEntity(name = trimmed, query = query.trim(), filterJson = filterJson))
    }

    suspend fun deleteSearchFilter(id: Long) = db.savedSearchFilterDao().delete(id)

    /** Player bookmark moments ("momen menarik"), per episode and per title. */
    private val bookmarks = db.playbackBookmarkDao()

    fun bookmarksForEpisode(episodeId: String): Flow<List<PlaybackBookmarkEntity>> = bookmarks.observeForEpisode(episodeId)

    fun bookmarksForTitle(mediaType: String, contentId: String): Flow<List<PlaybackBookmarkEntity>> =
        bookmarks.observeForTitle(mediaType, contentId)

    suspend fun addBookmark(mediaType: String, contentId: String, episodeId: String, positionMs: Long, label: String, coverUrl: String) =
        bookmarks.upsert(
            PlaybackBookmarkEntity(
                mediaType = mediaType,
                contentId = contentId,
                episodeId = episodeId,
                positionMs = positionMs.coerceAtLeast(0),
                label = label.trim(),
                coverUrl = coverUrl,
            ),
        )

    suspend fun deleteBookmark(id: Long) = bookmarks.delete(id)

    /** The Updates feed, newest first, and how many rows the user has not seen yet. */
    val updates: Flow<List<LibraryUpdateEntity>> = updateDao.observeAll()
    val unseenUpdateCount: Flow<Int> = updateDao.observeUnseenCount()

    /** Adds feed rows (a row found again keeps its seen flag) and keeps only the newest [keep]. */
    suspend fun recordUpdates(rows: List<LibraryUpdateEntity>, keep: Int = 200) {
        if (rows.isEmpty()) return
        updateDao.insertAll(rows)
        updateDao.trim(keep)
    }

    suspend fun markUpdatesSeen() = updateDao.markAllSeen()

    suspend fun clearUpdates() = updateDao.clear()

    /** Deletes every locally stored personal row; used by "Hapus semua data". */
    suspend fun clearAll() = db.withTransaction {
        favorites.clear()
        history.clear()
        searches.clear()
        daily.clear()
        links.clear()
        mangaFavorites.clear()
        mangaHistory.clear()
        preferences.clear()
        db.sourceStatDao().clear()
        db.collectionListDao().clearItems()
        db.collectionListDao().clearLists()
        db.savedSearchFilterDao().clear()
        db.mangaCacheDao().clearLinks()
        db.mangaCacheDao().clearChapters()
        updateDao.clear()
        bookmarks.clear()
        profile.clearProfile()
        profile.clearQuests()
        profile.clearCounted()
        profile.clearBorders()
    }

    data class Snapshot(
        val favorites: List<FavoriteEntity>,
        val history: List<WatchHistoryEntity>,
        val watchDaily: List<WatchDailyEntity>,
        val searches: List<SearchHistoryEntity>,
        val mangaFavorites: List<MangaFavoriteEntity>,
        val mangaHistory: List<MangaHistoryEntity>,
        val contentPreferences: List<ContentPreferenceEntity>,
        val collectionLists: List<CollectionListEntity> = emptyList(),
        val collectionItems: List<CollectionItemEntity> = emptyList(),
        val savedSearchFilters: List<SavedSearchFilterEntity> = emptyList(),
        val playbackBookmarks: List<PlaybackBookmarkEntity> = emptyList(),
        val novelProgress: List<NovelProgressEntity> = emptyList(),
        val profile: ProfileEntity? = null,
        val quests: List<QuestEntity> = emptyList(),
        val countedItems: List<CountedEntity> = emptyList(),
        val borders: List<BorderEntity> = emptyList(),
    )

    /** Everything that goes into a backup file, read in one transaction so the parts agree. [owner] picks whose levelling rows are read. */
    suspend fun snapshot(owner: String = PROFILE_OWNER_GUEST): Snapshot = db.withTransaction {
        Snapshot(
            favorites.allFavorites(), history.all(), daily.all(), searches.all(), mangaFavorites.all(), mangaHistory.all(), preferences.all(),
            db.collectionListDao().lists(), db.collectionListDao().allItems(), db.savedSearchFilterDao().all(), bookmarks.all(),
            db.novelProgressDao().all(), profile.profile(owner), profile.quests(owner), profile.allCounted(owner), profile.allBorders(owner),
        )
    }

    /** No favourites and no history: a fresh install (or a wiped one). */
    suspend fun isEmpty(): Boolean = favorites.allFavorites().isEmpty() && history.all().isEmpty() &&
        mangaFavorites.all().isEmpty() && mangaHistory.all().isEmpty()

    /** Applies remote tombstone deletions received from cloud sync. */
    suspend fun deleteSyncedEntities(tombstones: List<Pair<String, String>>) {
        if (tombstones.isEmpty()) return
        db.withTransaction {
            val listsDao = db.collectionListDao()
            val filtersDao = db.savedSearchFilterDao()
            for ((entityType, entityKey) in tombstones) {
                when (entityType) {
                    "favorites" -> favorites.delete(entityKey)
                    "watch_history" -> history.deleteEpisode(entityKey)
                    "manga_favorite" -> mangaFavorites.delete(entityKey)
                    "manga_history" -> mangaHistory.deleteChapter(entityKey)
                    "collection_lists" -> {
                        listsDao.lists().firstOrNull { it.name == entityKey }?.let { list ->
                            listsDao.deleteItems(list.id)
                            listsDao.deleteList(list.id)
                        }
                    }
                    "collection_items" -> {
                        val parts = entityKey.split(":", limit = 3)
                        val listId = parts.getOrNull(0)?.toLongOrNull()
                        val mediaType = parts.getOrNull(1)
                        val contentId = parts.getOrNull(2)
                        if (listId != null && !mediaType.isNullOrEmpty() && !contentId.isNullOrEmpty()) {
                            listsDao.deleteItem(listId, mediaType, contentId)
                        }
                    }
                    "saved_search_filters" -> {
                        filtersDao.all().filter { it.name == entityKey }.forEach { filtersDao.delete(it.id) }
                    }
                    "playback_bookmarks" -> {
                        val sep = entityKey.lastIndexOf(':')
                        if (sep > 0) {
                            val epId = entityKey.substring(0, sep)
                            val posMs = entityKey.substring(sep + 1).toLongOrNull()
                            if (posMs != null) {
                                bookmarks.all()
                                    .filter { it.episodeId == epId && it.positionMs == posMs }
                                    .forEach { bookmarks.delete(it.id) }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Merges a backup into the local data; see BackupMerge for which side wins. Levelling rows go to [owner]. */
    suspend fun restore(file: BackupFile, owner: String = PROFILE_OWNER_GUEST) = db.withTransaction {
        favorites.upsertAll(newFavorites(favorites.allFavorites(), file.favorites))
        history.upsertAll(mergeHistory(history.all(), file.history))
        daily.upsertAll(mergeDaily(daily.all(), file.watchDaily))
        searches.upsertAll(mergeSearches(searches.all(), file.searches))
        mangaFavorites.upsertAll(newMangaFavorites(mangaFavorites.all(), file.mangaFavorites))
        mangaHistory.upsertAll(mergeMangaHistory(mangaHistory.all(), file.mangaHistory))
        preferences.upsertAll(mergePreferences(preferences.all(), file.contentPreferences))
        restoreLists(file)
        restoreSavedFilters(file)
        restoreBookmarks(file)
        restoreProgress(file, owner)
    }

    /** Novel progress, XP, quests, counted items and borders for [owner]; the profile row must exist before it is merged. */
    private suspend fun restoreProgress(file: BackupFile, owner: String) {
        val novels = db.novelProgressDao()
        novels.upsertAll(mergeNovelProgress(novels.all(), file.novelProgress))
        profile.ensureProfile(owner)
        mergeProfile(profile.profile(owner), file.profile, owner)?.let { profile.upsertProfile(it) }
        profile.upsertQuests(mergeQuests(profile.quests(owner), file.quests, owner))
        profile.insertCounted(newCounted(profile.allCounted(owner), file.countedItems).map { it.copy(owner = owner) })
        profile.insertBorders(newBorders(profile.allBorders(owner), file.borders).map { it.copy(owner = owner) })
    }

    /** Same-named lists merge into the local one; new lists are inserted and their items remapped to the new id. */
    private suspend fun restoreLists(file: BackupFile) {
        if (file.collectionLists.isEmpty() && file.collectionItems.isEmpty()) return
        val dao = db.collectionListDao()
        val byName = dao.lists().associateBy { it.name }.toMutableMap()
        val idMap = HashMap<Long, Long>()
        file.collectionLists.forEach { b ->
            val local = byName[b.name]
            if (local != null) {
                idMap[b.id] = local.id
            } else {
                val newId = dao.insertList(b.copy(id = 0))
                idMap[b.id] = newId
                byName[b.name] = b.copy(id = newId)
            }
        }
        val mine = dao.allItems().mapTo(HashSet()) { Triple(it.listId, it.mediaType, it.contentId) }
        file.collectionItems.forEach { item ->
            val listId = idMap[item.listId] ?: return@forEach
            if (mine.add(Triple(listId, item.mediaType, item.contentId))) dao.upsertItem(item.copy(listId = listId))
        }
    }

    /** An identical name+query+filter already on the phone is not duplicated. */
    private suspend fun restoreSavedFilters(file: BackupFile) {
        if (file.savedSearchFilters.isEmpty()) return
        val dao = db.savedSearchFilterDao()
        val mine = dao.all().mapTo(HashSet()) { Triple(it.name, it.query, it.filterJson) }
        file.savedSearchFilters.forEach { f ->
            if (mine.add(Triple(f.name, f.query, f.filterJson))) dao.upsert(f.copy(id = 0))
        }
    }

    /** Same title/episode/position keeps the local label; new moments are added. */
    private suspend fun restoreBookmarks(file: BackupFile) {
        if (file.playbackBookmarks.isEmpty()) return
        val mine = bookmarks.all().mapTo(HashSet()) { Triple(it.contentId, it.episodeId, it.positionMs) }
        file.playbackBookmarks.forEach { b ->
            if (mine.add(Triple(b.contentId, b.episodeId, b.positionMs))) bookmarks.upsert(b.copy(id = 0))
        }
    }
}
