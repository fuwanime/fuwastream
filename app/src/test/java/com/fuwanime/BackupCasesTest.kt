package com.fuwanime

import com.fuwanime.data.core.CoreBridge
import com.fuwanime.data.core.HeaderStatus
import com.fuwanime.data.core.KeyStamp
import com.fuwanime.data.core.KotlinCore
import com.fuwanime.data.core.NativeCore
import com.fuwanime.data.core.ProfileRow
import com.fuwanime.data.core.QuestRow
import com.squareup.moshi.Moshi
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The json files in rust/fuwa-core/tests/backup_cases are also run by `cargo test`; Kotlin is the reference behaviour. */
@Suppress("UNCHECKED_CAST")
private object BackupCases {
    private fun load(name: String) = Moshi.Builder().build().adapter(Any::class.java)
        .fromJson(File("../rust/fuwa-core/tests/backup_cases/$name.json").readText()) as Map<String, Any?>

    val header = load("header")["cases"] as List<Map<String, String>>
    val settings = load("settings")
    private val merge = load("merge")

    private fun stamps(v: Any?) = (v as List<List<Any>>).map { KeyStamp(it[0] as String, (it[1] as Double).toLong()) }
    private fun indices(v: Any?) = (v as List<Double>).map { it.toInt() }
    private fun profile(v: Any?) = (v as Map<String, Any?>?)?.let { ProfileRow(it["name"] as String, (it["xp"] as Double).toLong(), it["border"] as String?) }
    private fun quests(v: Any?) = (v as List<Map<String, Any?>>).map { QuestRow(it["id"] as String, (it["progress"] as Double).toInt(), (it["claimed"] as Double).toInt()) }

    fun check(core: CoreBridge) {
        for (c in header) {
            val want = when (c["expected"]) { "readable" -> HeaderStatus.READABLE; "tooNew" -> HeaderStatus.TOO_NEW; else -> HeaderStatus.CORRUPT }
            assertEquals("header ${c["json"]}", want, core.backupHeaderStatus(c["json"]!!))
        }
        for (c in settings["backed"] as List<Map<String, Any>>) assertEquals("backed ${c["key"]}", c["expected"], core.isBackedUpSetting(c["key"] as String))
        for (c in settings["types"] as List<Map<String, Any>>) {
            assertEquals("type ${c["key"]} ${c["type"]}", c["expected"], core.settingTypeAccepted(c["key"] as String, c["type"] as String))
        }
        for (c in settings["write"] as List<Map<String, Boolean>>) {
            assertEquals("write $c", c["expected"], core.shouldWriteBackup(c["localEmpty"]!!, c["fileExists"]!!, c["folderAdopted"]!!))
        }
        for (c in merge["newer"] as List<Map<String, Any?>>) assertEquals("newer $c", indices(c["expected"]), core.newerIndices(stamps(c["local"]), stamps(c["backup"])))
        for (c in merge["missing"] as List<Map<String, Any?>>) {
            assertEquals("missing $c", indices(c["expected"]), core.missingIndices(c["local"] as List<String>, c["backup"] as List<String>))
        }
        for (c in merge["profile"] as List<Map<String, Any?>>) assertEquals("profile $c", profile(c["expected"]), core.mergeProfile(profile(c["local"]), profile(c["backup"])))
        for (c in merge["quests"] as List<Map<String, Any?>>) {
            val backup = c["backup"] as List<Map<String, Any?>>
            val caps = backup.map { (it["cap"] as Double).toInt() }
            assertEquals("quests $c", quests(c["expected"]), core.mergeQuests(quests(c["local"]), quests(backup), caps))
        }
    }
}

class BackupCasesTest {
    @Test fun tableHasEnoughCases() = assertTrue(BackupCases.header.size >= 20)

    @Test fun kotlinMatchesTable() = BackupCases.check(KotlinCore)

    @Test fun activeBridgeMatchesTable() = BackupCases.check(NativeCore.bridge)
}

/** Runs only when the host library loaded (build.yml builds it); `Assume` skips it otherwise. */
class BackupParityTest {
    @Test fun rustMatchesKotlin() {
        val cause = runCatching { Class.forName("com.fuwanime.data.core.RustCore").getField("INSTANCE").get(null) as CoreBridge }
            .mapCatching { it.version() }.exceptionOrNull()
        assumeTrue("host Rust library not loaded: ${cause?.stackTraceToString()?.take(1500)}", NativeCore.available)
        BackupCases.check(NativeCore.bridge)
    }
}
