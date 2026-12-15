package com.fuwanime.data.account

import com.fuwanime.data.backup.BackupFile
import com.fuwanime.data.backup.SettingEntry

/**
 * Pure diffing helpers for tombstone sync and per-key settings timestamps.
 */
object AccountSyncDiff {

    val DELETABLE_ENTITY_TYPES: Set<String> = setOf(
        "favorites",
        "watch_history",
        "manga_favorite",
        "manga_history",
        "collection_lists",
        "collection_items",
        "saved_search_filters",
        "playback_bookmarks",
    )

    fun extractDeletableKeys(file: BackupFile): Map<String, List<String>> = mapOf(
        "favorites" to file.favorites.map { it.animeId },
        "watch_history" to file.history.map { it.episodeId },
        "manga_favorite" to file.mangaFavorites.map { it.mangaId },
        "manga_history" to file.mangaHistory.map { it.chapterId },
        "collection_lists" to file.collectionLists.map { it.name },
        "collection_items" to file.collectionItems.map { "${it.listId}:${it.mediaType}:${it.contentId}" },
        "saved_search_filters" to file.savedSearchFilters.map { it.name },
        "playback_bookmarks" to file.playbackBookmarks.map { "${it.episodeId}:${it.positionMs}" },
    )

    /**
     * Any key that existed in [previousKnownKeys] after the last sync and is now absent from
     * [currentKeys] was deleted locally and becomes a tombstone for the server.
     */
    fun computeLocalTombstones(
        previousKnownKeys: Map<String, List<String>>,
        currentKeys: Map<String, List<String>>,
        now: Long,
    ): List<SyncItemDto> {
        if (previousKnownKeys.isEmpty()) return emptyList()
        val tombstones = mutableListOf<SyncItemDto>()
        for (entityType in DELETABLE_ENTITY_TYPES) {
            val prev = previousKnownKeys[entityType].orEmpty()
            if (prev.isEmpty()) continue
            val currentSet = currentKeys[entityType].orEmpty().toHashSet()
            for (key in prev) {
                if (key !in currentSet) {
                    tombstones.add(
                        SyncItemDto(
                            entityType = entityType,
                            entityKey = key,
                            payload = emptyMap(),
                            clientUpdatedAt = now,
                            deletedAt = now,
                        ),
                    )
                }
            }
        }
        return tombstones
    }

    /**
     * Returns the stable [clientUpdatedAt] for each setting key: unchanged settings retain their
     * previous timestamp so they never overwrite newer edits from another device.
     */
    fun resolveSettingTimestamps(
        currentSettings: List<SettingEntry>,
        previousSnapshots: Map<String, SettingSyncSnapshot>,
        now: Long,
    ): Map<String, SettingSyncSnapshot> {
        val out = LinkedHashMap<String, SettingSyncSnapshot>(currentSettings.size)
        for (entry in currentSettings) {
            val serialized = "${entry.type}:${entry.value}"
            val prev = previousSnapshots[entry.key]
            val ts = if (prev != null && prev.serializedValue == serialized) prev.updatedAt else now
            out[entry.key] = SettingSyncSnapshot(serializedValue = serialized, updatedAt = ts)
        }
        return out
    }

    /**
     * Splits pulled remote items into active records (to restore) and remote tombstones (to delete).
     */
    fun partitionPulledItems(items: List<SyncItemDto>): Pair<List<SyncItemDto>, List<Pair<String, String>>> {
        val active = mutableListOf<SyncItemDto>()
        val deleted = mutableListOf<Pair<String, String>>()
        for (item in items) {
            if (item.deletedAt != null && item.entityType in DELETABLE_ENTITY_TYPES) {
                deleted.add(item.entityType to item.entityKey)
            } else if (item.deletedAt == null) {
                active.add(item)
            }
        }
        return active to deleted
    }
}
