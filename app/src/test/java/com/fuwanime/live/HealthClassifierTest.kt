package com.fuwanime.live

import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthClassifierTest {
    private val page = HttpProbe(code = 200, bodyLength = 50_000)

    @Test fun nonEmptyResultIsOkEvenIfAnEarlierMirrorWasBlocked() =
        assertEquals(Health.OK, classifyHealth(HttpProbe(403, 10), null, emptyResult = false))

    @Test fun reachablePageWithEmptyParseIsBroken() =
        assertEquals(Health.BROKEN, classifyHealth(page, null, emptyResult = true))

    @Test fun cloudflareChallengePageIsBlocked() =
        assertEquals(Health.BLOCKED, classifyHealth(page.copy(challenge = true), null, emptyResult = true))

    @Test fun statusesThatMeanBlockedAreBlocked() {
        for (code in listOf(403, 429, 503)) {
            assertEquals(Health.BLOCKED, classifyHealth(HttpProbe(code, 900), IOException("HTTP $code"), emptyResult = true))
        }
    }

    @Test fun shortOkBodyIsBlocked() =
        assertEquals(Health.BLOCKED, classifyHealth(HttpProbe(200, 100), null, emptyResult = true))

    @Test fun emptyJsonAnswerIsBrokenNotBlocked() =
        assertEquals(Health.BROKEN, classifyHealth(HttpProbe(200, 25, json = true), null, emptyResult = true))

    @Test fun detailIsOneShortInertLine() {
        val out = sanitizeDetail("bad\r\n@alice `x` a|b " + "z".repeat(500))
        assertEquals(false, out.any { it in "\r\n@`|" })
        assertEquals(true, out.length <= 200)
        assertEquals("", sanitizeDetail(null))
    }

    @Test fun crossHostRedirectWithEmptyBodyIsBlocked() =
        assertEquals(Health.BLOCKED, classifyHealth(HttpProbe(200, 0, crossHostRedirect = true), null, emptyResult = true))

    @Test fun timeoutWithoutResponseIsError() =
        assertEquals(Health.ERROR, classifyHealth(null, SocketTimeoutException("t"), emptyResult = true))

    @Test fun serverErrorIsErrorButNotFoundIsBroken() {
        assertEquals(Health.ERROR, classifyHealth(HttpProbe(500, 900), IOException("HTTP 500"), emptyResult = true))
        assertEquals(Health.BROKEN, classifyHealth(HttpProbe(404, 900), IOException("HTTP 404"), emptyResult = true))
    }

    @Test fun neverSentARequestAndEmptyIsBroken() =
        assertEquals(Health.BROKEN, classifyHealth(null, null, emptyResult = true))
}
