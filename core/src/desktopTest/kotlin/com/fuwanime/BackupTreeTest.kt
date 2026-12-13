package com.fuwanime

import com.fuwanime.data.backup.BackupTree
import com.fuwanime.data.backup.DESKTOP_SETTING_KEYS
import com.fuwanime.data.backup.TreeResult
import com.fuwanime.data.isNewerRelease
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTreeTest {
    private val android = javaClass.getResource("/backup/android-v5.json")!!.readText()
    private fun tree(json: String = android) = (BackupTree.parse(json) as TreeResult.Ok).tree

    private val desktopOwned = setOf("history", "favorites", "settings")

    @Test fun roundTripKeepsEverySectionDesktopDoesNotOwn() {
        val out = tree().replaceList("history", JSONArray()).replaceList("favorites", JSONArray()).toJson()
        val before = JSONObject(android)
        val after = JSONObject(out)
        assertEquals(before.keySet(), after.keySet())
        for (key in before.keySet() - desktopOwned) assertTrue(key, before.get(key).toString() == after.get(key).toString())
        assertEquals(0, after.getJSONArray("history").length())
    }

    /** A Long above 2^53 must not pass through a Double on the way. */
    @Test fun bigNumbersSurviveExactly() =
        assertTrue(tree().toJson().contains("9007199254740993"))

    @Test fun newerFormatIsTooNew() =
        assertEquals(TreeResult.TooNew, BackupTree.parse(android.replaceFirst("\"format\":5", "\"format\":6")))

    @Test fun garbageAndForeignFilesAreInvalid() {
        assertEquals(TreeResult.Invalid, BackupTree.parse("not json"))
        assertEquals(TreeResult.Invalid, BackupTree.parse("""{"format":5,"app":"other"}"""))
        assertEquals(TreeResult.Invalid, BackupTree.parse(""))
    }

    @Test fun settingsReadOnlyDesktopKeys() =
        assertEquals(
            mapOf("source_order" to "ak,od,kr", "preferred_quality" to "720", "hide_mature" to "true"),
            tree().settings(DESKTOP_SETTING_KEYS),
        )

    @Test fun settingWithWrongTypeIsLeftOut() {
        val bad = android.replace("""{"key":"source_order","type":"string","value":"ak,od,kr"}""", """{"key":"source_order","type":"int","value":"3"}""")
        assertFalse("source_order" in tree(bad).settings(DESKTOP_SETTING_KEYS))
    }

    @Test fun withSettingsLeavesOtherKeysAlone() {
        val out = tree().withSettings(mapOf("source_order" to ("string" to "kr,od,ak")))
        assertEquals("kr,od,ak", out.settings(DESKTOP_SETTING_KEYS)["source_order"])
        assertEquals("720", out.settings(DESKTOP_SETTING_KEYS)["preferred_quality"])
        assertTrue(out.toJson().contains("\"manga_brightness\""))
        assertTrue(out.toJson().contains("\"theme_mode\""))
    }

    @Test fun withSettingsRefusesWrongType() =
        assertEquals("ak,od,kr", tree().withSettings(mapOf("source_order" to ("int" to "3"))).settings(DESKTOP_SETTING_KEYS)["source_order"])

    @Test fun oddSettingEntriesNeitherCrashNorVanish() {
        val odd = android.replace("\"settings\":[", "\"settings\":[7,{\"key\":\"auto_play_next\",\"type\":\"boolean\",\"value\":true},")
        val t = tree(odd)
        assertEquals("true", t.settings(setOf("auto_play_next"))["auto_play_next"])
        assertTrue(JSONObject(t.withSettings(mapOf("hide_mature" to ("boolean" to "false"))).toJson()).getJSONArray("settings").get(0) == 7)
    }

    @Test fun emptyTreeIsReadableAndHasNoForeignSections() {
        val empty = BackupTree.empty(createdAt = 1L)
        assertTrue(BackupTree.parse(empty.toJson()) is TreeResult.Ok)
        assertEquals(setOf("format", "app", "createdAt", "favorites", "history", "watchDaily", "searches", "settings"), JSONObject(empty.toJson()).keySet())
    }

    @Test fun versionCompareMovedIntact() {
        assertTrue(isNewerRelease("v3.8.0", "v3.7.2"))
        assertFalse(isNewerRelease("v3.7.2", "v3.7.2"))
        assertFalse(isNewerRelease("v3.7.1", "v3.7.2"))
    }
}
