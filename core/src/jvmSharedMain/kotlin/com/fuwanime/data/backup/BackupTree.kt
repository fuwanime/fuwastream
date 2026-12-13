package com.fuwanime.data.backup

import com.fuwanime.data.core.HeaderStatus
import com.fuwanime.data.core.NativeCore
import org.json.JSONArray
import org.json.JSONObject

/** Setting keys the desktop app reads from and writes to a backup; every other key passes through untouched. */
val DESKTOP_SETTING_KEYS = setOf("quality_mode", "preferred_quality", "source_order", "auto_play_next", "hide_mature")

sealed interface TreeResult {
    data class Ok(val tree: BackupTree) : TreeResult
    /** Written by a newer app version; refused the same way Android refuses it. */
    data object TooNew : TreeResult
    data object Invalid : TreeResult
}

/**
 * A backup file as a JSON tree, for an app that understands only some of its sections (desktop has no manga,
 * collections or profile). Sections it does not touch are kept as they were, so a file that goes
 * Android -> desktop -> Android loses nothing.
 */
class BackupTree private constructor(private val root: JSONObject) {

    /** A top-level list such as "favorites" or "history"; empty when the file has none. */
    fun list(name: String): JSONArray = root.optJSONArray(name) ?: JSONArray()

    fun replaceList(name: String, value: JSONArray): BackupTree = copy().also { it.root.put(name, value) }

    /** Values of [keys] whose stored type is one the apps accept for that key; anything else is left out. */
    fun settings(keys: Set<String>): Map<String, String> = buildMap {
        val entries = list("settings")
        for (i in 0 until entries.length()) {
            val e = entries.optJSONObject(i) ?: continue
            val key = e.optString("key")
            val type = e.optString("type")
            val value = e.opt("value")?.takeIf { it != JSONObject.NULL } ?: continue
            if (key in keys && NativeCore.bridge.settingTypeAccepted(key, type)) put(key, value.toString())
        }
    }

    /** Sets each given key to its (type, value); entries for other keys stay exactly as they were. */
    fun withSettings(values: Map<String, Pair<String, String>>): BackupTree {
        // A refused value must not erase the one already in the file.
        val accepted = values.filter { (key, tv) -> NativeCore.bridge.settingTypeAccepted(key, tv.first) }
        val kept = JSONArray()
        val entries = list("settings")
        for (i in 0 until entries.length()) {
            val e = entries.opt(i)
            if (e !is JSONObject || e.optString("key") !in accepted) kept.put(e)
        }
        for ((key, tv) in accepted) kept.put(JSONObject().put("key", key).put("type", tv.first).put("value", tv.second))
        return replaceList("settings", kept)
    }

    /** A top-level object such as an app's own block; null when absent. */
    fun obj(name: String): JSONObject? = root.optJSONObject(name)

    fun replaceObj(name: String, value: JSONObject): BackupTree = copy().also { it.root.put(name, value) }

    /** The file without [name]: for a block that must not travel in an exported backup. */
    fun without(name: String): BackupTree = copy().also { it.root.remove(name) }

    /** Every top-level name, so a caller can copy the sections it does not understand. */
    fun names(): Set<String> = root.keys().asSequence().toSet()

    fun raw(name: String): Any? = root.opt(name)

    fun replaceRaw(name: String, value: Any?): BackupTree = copy().also { it.root.put(name, value) }

    fun toJson(): String = root.toString()

    private fun copy() = BackupTree(JSONObject(root.toString()))

    companion object {
        const val FORMAT = 5
        const val APP = "fuwanime"

        fun parse(json: String): TreeResult = when (NativeCore.bridge.backupHeaderStatus(json)) {
            HeaderStatus.TOO_NEW -> TreeResult.TooNew
            HeaderStatus.READABLE -> runCatching { TreeResult.Ok(BackupTree(JSONObject(json))) }.getOrDefault(TreeResult.Invalid)
            else -> TreeResult.Invalid
        }

        /** A file with only the sections Android requires, all empty: what a desktop that never imported starts from. */
        fun empty(createdAt: Long): BackupTree = BackupTree(
            JSONObject()
                .put("format", FORMAT).put("app", APP).put("createdAt", createdAt)
                .put("favorites", JSONArray()).put("history", JSONArray())
                .put("watchDaily", JSONArray()).put("searches", JSONArray()).put("settings", JSONArray()),
        )
    }
}
