package com.fuwanime.desktop.store

import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.data.account.CoreAccountUser
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopAccountSyncTest {

    @Test
    fun accountStore_persistsAndClearsTokensAndSyncMeta() {
        val dir = Files.createTempDirectory("fuwa-acc-test").toFile()
        val file = dir.resolve("account.json")
        val store = DesktopAccountStore(file)
        assertNull(store.state)

        store.save(
            DesktopAuthState(
                user = CoreAccountUser("u1", "andra", "andra@example.com", 1000L),
                accessToken = "acc-1",
                refreshToken = "ref-1",
            ),
        )
        store.updateSyncState(
            lastSyncedAt = 5000L,
            knownFavorites = setOf("anime-1"),
            knownHistory = setOf("ep-1"),
            settingSnapshots = mapOf("hide_mature" to DesktopSettingSnap("boolean:true", 2000L)),
        )

        val reloaded = DesktopAccountStore(file)
        assertEquals("andra", reloaded.state?.user?.username)
        assertEquals(5000L, reloaded.state?.lastSyncedAt)
        assertEquals(setOf("anime-1"), reloaded.state?.knownFavorites)
        assertEquals(2000L, reloaded.state?.settingSnapshots?.get("hide_mature")?.updatedAt)

        reloaded.clearAuth()
        assertNull(reloaded.state)
        assertTrue(!file.exists())
        dir.deleteRecursively()
    }

    @Test
    fun libraryApplyCloudSync_mergesAndAppliesTombstones() {
        val dir = Files.createTempDirectory("fuwa-lib-sync").toFile()
        val lib = Library(StateStore(dir.resolve("state.json")), now = { 1000L })
        lib.toggleFavorite(Anime(id = "a1", title = "One"))
        lib.toggleFavorite(Anime(id = "a2", title = "Two"))
        lib.saveProgress(Anime(id = "a1", title = "One"), Episode(id = "ep1", number = "1", title = "Ep 1"), 10_000L, 100_000L)

        val incomingFav = JSONObject().put("animeId", "a3").put("title", "Three").put("addedAt", 2000L)
        val incomingHist = JSONObject()
            .put("episodeId", "ep1").put("animeId", "a1").put("animeTitle", "One")
            .put("episodeNumber", "1").put("episodeTitle", "Ep 1")
            .put("positionMs", 50_000L).put("durationMs", 100_000L).put("updatedAt", 3000L)
        val incomingSetting = JSONObject().put("key", "hide_mature").put("type", "boolean").put("value", "false")

        lib.applyCloudSync(
            favorites = listOf(incomingFav),
            history = listOf(incomingHist),
            settings = listOf(incomingSetting),
            deletedFavorites = setOf("a2"),
            deletedHistory = emptySet(),
        )

        assertEquals(setOf("a1", "a3"), lib.favoriteIds)
        assertEquals(50_000L, lib.historyOf("ep1")?.positionMs)
        assertEquals(false, lib.hideMature)
        dir.deleteRecursively()
    }
}
