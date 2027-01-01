package com.fuwanime.desktop

import com.fuwanime.data.Anime
import com.fuwanime.data.Episode
import com.fuwanime.desktop.store.ImportResult
import com.fuwanime.desktop.store.Library
import com.fuwanime.desktop.store.StateStore
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryStoreTest {
    private val dir: File = Files.createTempDirectory("fuwa-state").toFile()
    private val file = File(dir, "state.json")
    private var clock = 1_000L
    private fun library() = Library(StateStore(file) { clock }) { clock }
    private val frieren = Anime("od:frieren", "Sousou no Frieren", poster = "https://img.test/f.jpg", type = "TV", year = "2026", genres = listOf("Fantasy", "Drama"))
    private val ep7 = Episode("od:frieren-7", "7", "")
    private val android = """{"format":5,"app":"fuwanime","createdAt":5,
        "favorites":[{"animeId":"kr:op","title":"One Piece","poster":"","cover":"","type":"TV","status":"ONGOING","year":"1999","genres":"Action","addedAt":50,"collectionStatus":"WATCHING"}],
        "history":[{"episodeId":"od:frieren-7","animeId":"od:frieren","animeTitle":"Sousou no Frieren","animePoster":"","animeCover":"","episodeNumber":"7","episodeTitle":"","episodeThumbnail":"","positionMs":900000,"durationMs":1430000,"updatedAt":9000}],
        "watchDaily":[{"epochDay":20435,"seconds":1200}],"searches":[],
        "settings":[{"key":"source_order","type":"string","value":"ak,od,kr"},{"key":"theme_mode","type":"string","value":"dark"}],
        "mangaHistory":[{"mangaId":"mdx:abc","chapterId":"c9","page":12,"updatedAt":9007199254740993}],
        "profile":{"xp":1234}}"""

    @Test fun missingFileIsEmptyState() {
        val lib = library()
        assertTrue(lib.history.isEmpty()); assertTrue(lib.favorites.isEmpty())
        assertTrue(lib.hideMature); assertTrue(lib.autoPlayNext); assertEquals(listOf("opl", "od", "kr", "ak", "ab"), lib.order); assertEquals(1080, lib.preferredQuality)
    }

    @Test fun progressSurvivesARestart() {
        library().saveProgress(frieren, ep7, 760_000, 1_430_000)
        val row = library().history.single()
        assertEquals("od:frieren-7", row.episodeId); assertEquals(760_000L, row.positionMs); assertEquals("Sousou no Frieren", row.animeTitle)
        assertEquals(listOf(row), library().continueWatching())
    }

    @Test fun savingAgainReplacesTheRowAndFinishedLeavesContinueWatching() {
        val lib = library()
        lib.saveProgress(frieren, ep7, 100_000, 1_430_000); clock = 2_000
        lib.saveProgress(frieren, ep7, 1_400_000, 1_430_000)
        assertEquals(1, lib.history.size)
        assertTrue(lib.continueWatching().isEmpty())
        assertEquals(setOf("od:frieren-7"), lib.watchedIds("od:frieren"))
    }

    @Test fun unknownDurationIsNotSaved() {
        val lib = library(); lib.saveProgress(frieren, ep7, 5_000, 0)
        assertTrue(lib.history.isEmpty())
    }

    @Test fun saveIsAtomic() {
        library().saveProgress(frieren, ep7, 760_000, 1_430_000)
        // A crash mid-write leaves a stray temp file; the real file must still be the last complete save.
        File(file.path + ".tmp").writeText("{\"format\":5,\"app\":\"fuwanime\",\"hist")
        assertEquals(760_000L, library().history.single().positionMs)
    }

    @Test fun corruptStateFallsBackToBackupCopy() {
        val lib = library()
        lib.saveProgress(frieren, ep7, 100_000, 1_430_000); clock = 2_000
        lib.saveProgress(frieren, ep7, 200_000, 1_430_000)
        file.writeText("garbage{{{")
        assertEquals(100_000L, library().history.single().positionMs)
    }

    @Test fun corruptStateWithoutACopyStartsEmptyAndDoesNotCrash() {
        dir.mkdirs(); file.writeText("garbage")
        assertTrue(library().history.isEmpty())
    }

    @Test fun favoriteTogglesAndUsesAndroidFields() {
        val lib = library()
        lib.toggleFavorite(frieren)
        assertEquals(setOf("od:frieren"), lib.favoriteIds)
        val stored = JSONObject(lib.exportJson()).getJSONArray("favorites").getJSONObject(0)
        assertEquals("Fantasy,Drama", stored.getString("genres")); assertEquals("PLANNED", stored.getString("collectionStatus"))
        lib.toggleFavorite(frieren)
        assertTrue(lib.favoriteIds.isEmpty())
    }

    @Test fun settingsRoundTrip() {
        val lib = library()
        lib.setHideMature(false); lib.setAutoPlayNext(false); lib.setOrder(listOf("ak", "kr", "od")); lib.setPreferredQuality(480); lib.setLanguage("en")
        val again = library()
        assertFalse(again.hideMature); assertFalse(again.autoPlayNext); assertEquals(listOf("ak", "kr", "od", "opl", "ab"), again.order)
        assertEquals(480, again.preferredQuality); assertEquals("en", again.language)
        again.setPreferredQuality(1080); assertEquals(1080, library().preferredQuality)
        again.resetOrder(); assertEquals(listOf("opl", "od", "kr", "ak", "ab"), library().order)
    }

    @Test fun importRejectsNewerFormat() {
        val lib = library(); lib.saveProgress(frieren, ep7, 760_000, 1_430_000)
        val before = file.readText()
        assertEquals(ImportResult.TooNew, lib.importJson(android.replaceFirst("\"format\":5", "\"format\":6")))
        assertEquals(ImportResult.Invalid, lib.importJson("not a backup"))
        assertEquals(before, file.readText())
    }

    @Test fun importMergesNewerProgressAndKeepsLocalFavorites() {
        val lib = library()
        lib.toggleFavorite(frieren)
        clock = 20_000; lib.saveProgress(frieren, ep7, 1_000_000, 1_430_000) // newer than the file's 9000
        assertEquals(ImportResult.Done, lib.importJson(android))
        assertEquals(1_000_000L, lib.history.single().positionMs)
        assertEquals(setOf("od:frieren", "kr:op"), lib.favoriteIds)
        assertEquals(listOf("ak", "od", "kr", "opl", "ab"), lib.order)
    }

    @Test fun importTakesTheFilesProgressWhenItIsNewer() {
        val lib = library()
        clock = 100; lib.saveProgress(frieren, ep7, 5_000, 1_430_000)
        lib.importJson(android)
        assertEquals(900_000L, lib.history.single().positionMs)
    }

    @Test fun exportKeepsAndroidOnlySections() {
        val lib = library()
        lib.importJson(android); lib.setLanguage("en"); lib.setHideMature(false)
        clock = 77
        val out = JSONObject(lib.exportJson())
        val src = JSONObject(android)
        for (name in listOf("watchDaily", "mangaHistory", "profile", "searches")) assertEquals(name, src.get(name).toString(), out.get(name).toString())
        assertTrue(lib.exportJson().contains("9007199254740993"))
        assertTrue(out.getJSONArray("settings").toString().contains("theme_mode"))
        assertFalse(out.has("desktop")); assertEquals(5, out.getInt("format")); assertEquals("fuwanime", out.getString("app")); assertEquals(77L, out.getLong("createdAt"))
    }

    @Test fun exportFromFreshDesktopHasOnlyDesktopSections() {
        val lib = library(); lib.toggleFavorite(frieren)
        assertEquals(setOf("format", "app", "createdAt", "favorites", "history", "watchDaily", "searches", "settings"), JSONObject(lib.exportJson()).keySet())
    }

    @Test fun importKeepsLocalSettingsTheFileDoesNotMention() {
        val lib = library()
        lib.setPreferredQuality(480); lib.setHideMature(false)
        lib.importJson(android) // the file has source_order and theme_mode only
        assertEquals(480, lib.preferredQuality); assertFalse(lib.hideMature); assertEquals(listOf("ak", "od", "kr", "opl", "ab"), lib.order)
    }

    @Test fun stateFromANewerVersionIsSetAsideNotOverwritten() {
        dir.mkdirs()
        val newer = android.replaceFirst("\"format\":5", "\"format\":6")
        file.writeText(newer)
        val lib = library()
        assertTrue(lib.history.isEmpty())
        lib.toggleFavorite(frieren)
        assertEquals(newer, File(file.path + ".newer").readText())
    }

    @Test fun aWriteThatFailsDoesNotThrowAndKeepsTheStateInMemory() {
        // The parent "folder" is a plain file, so nothing can be written under it.
        val blocker = File(dir, "blocker").apply { writeText("x") }
        val lib = Library(StateStore(File(blocker, "state.json")) { clock }) { clock }
        lib.saveProgress(frieren, ep7, 760_000, 1_430_000)
        assertEquals(760_000L, lib.history.single().positionMs)
    }

    @Test fun clearAndRemove() {
        val lib = library()
        lib.saveProgress(frieren, ep7, 760_000, 1_430_000); lib.toggleFavorite(frieren)
        lib.removeHistory("od:frieren-7"); assertNull(lib.historyOf("od:frieren-7"))
        lib.saveProgress(frieren, ep7, 760_000, 1_430_000); lib.clearHistory(); assertTrue(lib.history.isEmpty())
        lib.removeFavorite("od:frieren"); assertTrue(lib.favorites.isEmpty())
    }
}
