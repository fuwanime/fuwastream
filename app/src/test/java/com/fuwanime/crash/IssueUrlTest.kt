package com.fuwanime.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IssueUrlTest {
    private val extra = listOf("Version" to "2.14.0 (42014000)", "Device" to "Google Pixel")

    @Test fun shortReportKeptWhole() {
        val l = IssueUrl.build("Crash & burn", "line1\nline2", extra)
        assertTrue(l.url.startsWith("https://github.com/fuwanime/fuwastream/issues/new?"))
        assertFalse(l.truncated)
        assertTrue("line1%0Aline2" in l.url)
        assertTrue("Crash%20%26%20burn" in l.url)
        assertEquals(1, Regex("[?&]title=").findAll(l.url).count())
        assertEquals(1, Regex("[?&]body=").findAll(l.url).count())
    }

    @Test fun hugeReportTruncatedWithMarkerAndFullTextKept() {
        val body = "é & é ".repeat(20_000)
        val l = IssueUrl.build("t", body, extra)
        assertTrue(l.url.length <= ISSUE_URL_MAX)
        assertTrue(l.truncated)
        assertTrue(java.net.URLEncoder.encode(ISSUE_TRUNCATED_MARKER, "UTF-8").replace("+", "%20") in l.url)
        assertTrue(l.fullBody.endsWith(body))
        assertEquals(1, Regex("[?&]body=").findAll(l.url).count())
    }

    @Test fun truncationClosesCodeFence() {
        val l = IssueUrl.build("t", "```\n" + "x\n".repeat(20_000), extra, "\n```")
        val dec = { u: String -> java.net.URLDecoder.decode(u.substringAfter("body="), "UTF-8") }
        assertTrue(l.truncated)
        assertTrue(l.url.length <= ISSUE_URL_MAX)
        assertTrue(dec(l.url).endsWith(ISSUE_TRUNCATED_MARKER + "\n```"))
        assertTrue(l.fullBody.endsWith("\n```"))
        assertTrue(dec(IssueUrl.build("t", "```\nshort", extra, "\n```").url).endsWith("short\n```"))
    }
}
