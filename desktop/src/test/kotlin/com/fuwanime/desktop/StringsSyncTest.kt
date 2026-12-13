package com.fuwanime.desktop

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Desktop has no string files of its own: these prove the copies of Android's files arrive, in every language. */
class StringsSyncTest {
    private val root = File("build/androidResources")
    private val locales = listOf("values", "values-en", "values-ms", "values-zh-rCN")

    private fun value(dir: String, key: String): String? =
        File(root, dir).listFiles { f -> f.name.startsWith("strings") }.orEmpty()
            .firstNotNullOfOrNull { Regex("""<string name="$key">([^<]*)</string>""").find(it.readText())?.groupValues?.get(1) }

    @Test fun everyLanguageHasTheTopBarLabels() {
        for (dir in locales) for (key in listOf("common_tab_home", "common_tab_explore", "common_tab_schedule", "common_tab_library", "mine_settings")) {
            assertTrue("$dir/$key", !value(dir, key).isNullOrBlank())
        }
    }

    @Test fun languagesDiffer() {
        assertEquals("Beranda", value("values", "common_tab_home"))
        assertEquals(4, locales.map { value(it, "common_tab_schedule") }.toSet().size)
    }

    @Test fun onlyStringFilesAndTheAppFontAreCopied() {
        val names = root.walkTopDown().filter { it.isFile }.map { it.name }.toList()
        assertTrue(names.all { it.startsWith("strings") && it.endsWith(".xml") || it.startsWith("plus_jakarta_sans_") })
        assertEquals(4, names.count { it.endsWith(".ttf") })
        assertTrue(root.list().orEmpty().toSet() == (locales + "font").toSet())
    }
}
