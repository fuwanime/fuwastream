package com.fuwanime.data.remote

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CI guard for the file maintainers edit by hand: it must parse, and every key must be a real source id. */
class SourcesJsonFileTest {
    private val ids = setOf("sh", "km", "wt", "kk", "mp", "rk", "kr", "ak", "rj", "od", "nv")

    @Test fun committedFileParsesAndUsesRegistryIds() {
        val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "sources.json") }.first { it.isFile }
        val text = file.readText()
        assertTrue(text.length < SOURCES_MAX_BYTES)
        assertNotNull(parseRemoteSourcesOrNull(text))
        val entries = com.squareup.moshi.Moshi.Builder().build().adapter(Map::class.java).fromJson(text)!!["sources"] as Map<*, *>
        assertEquals(ids, entries.keys)
        entries.values.forEach { e ->
            e as Map<*, *>
            assertTrue(setOf("enabled", "minVersionCode", "baseUrl").containsAll(e.keys))
            assertTrue(e["enabled"] is Boolean)
        }
        val r = parseRemoteSources(text)
        ids.forEach { assertTrue(it, r.isEnabled(it, 0)); assertEquals(null, r.host(it)) }
    }
}
