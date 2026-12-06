package com.fuwanime.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSourcesParserTest {
    private fun file(entry: String, schema: String = "1") = """{"schema":$schema,"sources":{"sh":$entry}}"""

    @Test fun validFileAppliesFlagsAndHost() {
        val r = parseRemoteSources("""{"schema":1,"sources":{"mp":{"enabled":false},"sh":{"baseUrl":"https://API.New-Host.io/","minVersionCode":42000000},"zz":{"x":1}},"extra":[1]}""")
        assertFalse(r.isEnabled("mp", 99))
        assertTrue(r.isEnabled("sh", 42000000))
        assertFalse(r.isEnabled("sh", 41999999))
        assertEquals("api.new-host.io", r.host("sh"))
        assertNull(r.host("mp"))
        assertTrue(r.isEnabled("unknown", 0))
    }

    @Test fun newerSchemaIsIgnoredWholesale() {
        assertNull(parseRemoteSourcesOrNull(file("""{"enabled":false}""", "2")))
        assertTrue(parseRemoteSources(file("""{"enabled":false}""", "2")).isEnabled("sh", 1))
    }

    @Test fun invalidBaseUrlsAreDroppedButOtherFieldsKept() {
        val bad = listOf(
            "http://api.example-host.io", "https://1.2.3.4", "https://127.0.0.1/", "https://2130706433", "https://0x7f.0.0.0x1",
            "https://[::1]", "https://[::1]:443", "https://localhost", "https://printer.local", "https://db.internal", "https://u:p@x.io",
            "https://x.io:8443", "https://x.io/path", "https://x.io/?q=1", "https://x.io#f", "https://x.io\\@evil.com", "https://x.io@evil.com",
            "https://x.io.", "https://-x.io", "https://x..io", "https://x", "https://x.io:443:1", " https://x.io", "https://x.io ", "ftp://x.io",
            "//x.io", "x.io", "", "https://" + "a".repeat(190) + ".io", "https://x.io/\u0000", "https://xn.io/%2e",
        )
        for (u in bad) {
            val r = parseRemoteSources(file("""{"enabled":false,"baseUrl":${quote(u)}}"""))
            assertNull(u, r.host("sh"))
            assertFalse(u, r.isEnabled("sh", 1))
        }
        assertEquals("x.io", validBaseHost("https://x.io"))
        assertEquals("x.io", validBaseHost("https://x.io:443/"))
        assertEquals("xn--abc.id", validBaseHost("https://xn--abc.id"))
    }

    @Test fun aNonBooleanEnabledIgnoresTheEntryAndSourcesMustBeAnObject() {
        assertTrue(parseRemoteSources(file("""{"enabled":"false"}""")).isEnabled("sh", 1))
        assertNull(parseRemoteSources(file("""{"enabled":0,"baseUrl":"https://x.io"}""")).host("sh"))
        assertNull(parseRemoteSourcesOrNull("""{"schema":1,"sources":[]}"""))
        assertNull(parseRemoteSourcesOrNull("""{"schema":1}"""))
    }

    @Test fun overridesEqualToAPublicSuffixAreRejected() {
        for (h in listOf("co.uk", "com.br", "or.id", "ac.id", "my.id", "github.io")) assertNull(h, validBaseHost("https://$h"))
        assertEquals("a.co.uk", validBaseHost("https://a.co.uk"))
        assertEquals("a.my.id", validBaseHost("https://a.my.id"))
    }

    @Test fun wrongTypesNeverThrowAndDropOnlyThatField() {
        val r = parseRemoteSources(file("""{"enabled":"false","minVersionCode":"9","baseUrl":5}"""))
        assertTrue(r.isEnabled("sh", 0))
        assertNull(r.host("sh"))
        assertTrue(parseRemoteSources(file("""{"minVersionCode":-5}""")).isEnabled("sh", 0))
        assertTrue(parseRemoteSources(file("""{"minVersionCode":1.5}""")).isEnabled("sh", 1))
        for (j in listOf("""{"schema":1,"sources":[1,2]}""", """{"schema":1,"sources":{"sh":7,"mp":null}}""", """{"schema":"1"}""", """{"sources":{}}""")) parseRemoteSources(j)
    }

    @Test fun garbageGivesEmptyDefaults() {
        val deep = "[".repeat(5000)
        for (j in listOf("", "   ", "not json", "[]", "null", "{", deep, "{\"schema\":1,\"sources\":" + deep, "\u0000\u0001", "{\"schema\":1}\u0000")) {
            val r = parseRemoteSources(j)
            assertTrue(j.take(20), r.isEnabled("sh", 0))
            assertNull(j.take(20), r.host("sh"))
        }
        val big = """{"schema":1,"sources":{"sh":{"enabled":false}},"pad":"${"x".repeat(65 * 1024)}"}"""
        assertNull(parseRemoteSourcesOrNull(big))
        assertTrue(parseRemoteSources(big).isEnabled("sh", 0))
    }

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\u0000", "\\u0000") + "\""
}
