package com.fuwanime.data.account

import com.fuwanime.data.backup.SettingEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSyncDiffTest {

    @Test
    fun computeLocalTombstones_emitsDeletedKeysOnly() {
        val prev = mapOf(
            "favorites" to listOf("a1", "a2", "a3"),
            "manga_favorite" to listOf("m1"),
        )
        val curr = mapOf(
            "favorites" to listOf("a1", "a3", "a4"),
            "manga_favorite" to emptyList(),
        )
        val tombstones = AccountSyncDiff.computeLocalTombstones(prev, curr, now = 10_000L)
        val keys = tombstones.map { it.entityType to it.entityKey }.toSet()
        assertEquals(setOf("favorites" to "a2", "manga_favorite" to "m1"), keys)
        assertTrue(tombstones.all { it.deletedAt == 10_000L && it.clientUpdatedAt == 10_000L })
    }

    @Test
    fun computeLocalTombstones_firstSyncEmitsNothing() {
        val tombstones = AccountSyncDiff.computeLocalTombstones(
            previousKnownKeys = emptyMap(),
            currentKeys = mapOf("favorites" to listOf("a1")),
            now = 5_000L,
        )
        assertTrue(tombstones.isEmpty())
    }

    @Test
    fun resolveSettingTimestamps_preservesUnchangedAndBumpsChanged() {
        val prev = mapOf(
            "theme" to SettingSyncSnapshot("string:dark", 1_000L),
            "quality" to SettingSyncSnapshot("string:720p", 1_000L),
        )
        val current = listOf(
            SettingEntry("theme", "string", "dark"),
            SettingEntry("quality", "string", "1080p"),
            SettingEntry("auto_next", "boolean", "true"),
        )
        val resolved = AccountSyncDiff.resolveSettingTimestamps(current, prev, now = 9_000L)
        assertEquals(1_000L, resolved["theme"]?.updatedAt)
        assertEquals(9_000L, resolved["quality"]?.updatedAt)
        assertEquals(9_000L, resolved["auto_next"]?.updatedAt)
    }

    @Test
    fun partitionPulledItems_separatesActiveAndDeleted() {
        val items = listOf(
            SyncItemDto("favorites", "a1", mapOf("animeId" to "a1"), clientUpdatedAt = 100L),
            SyncItemDto("favorites", "a2", emptyMap(), clientUpdatedAt = 200L, deletedAt = 200L),
            SyncItemDto("unlocked_borders", "b1", emptyMap(), clientUpdatedAt = 200L, deletedAt = 200L),
        )
        val (active, deleted) = AccountSyncDiff.partitionPulledItems(items)
        assertEquals(1, active.size)
        assertEquals("a1", active.first().entityKey)
        // unlocked_borders is append-only and not in DELETABLE_ENTITY_TYPES
        assertEquals(listOf("favorites" to "a2"), deleted)
    }
}
