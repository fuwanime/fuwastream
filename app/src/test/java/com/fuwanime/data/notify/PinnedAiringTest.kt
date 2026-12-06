package com.fuwanime.data.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinnedAiringTest {
    private val now = 1_000_000_000L
    private val hour = 60 * 60_000L

    @Test fun unknownTimeIsRejected() {
        assertEquals(PinPlan.Unknown, planPin(null, now))
        assertEquals(PinPlan.Unknown, planPin(0L, now))
    }

    @Test fun pastAiringIsRejected() {
        assertEquals(PinPlan.Past, planPin(now - 1, now))
        assertEquals(PinPlan.Past, planPin(now, now))
    }

    @Test fun postsNowInsideTheLeadWindow() {
        assertEquals(PinPlan.PostNow, planPin(now + 10 * 60_000L, now))
        assertEquals(PinPlan.PostNow, planPin(now + hour, now))
    }

    @Test fun waitsUntilTheLeadWindowOpens() {
        assertEquals(PinPlan.Wait(30 * 60_000L), planPin(now + hour + 30 * 60_000L, now))
    }

    @Test fun codecRoundTripsAndReplaceKeepsOnlyTheNewPin() {
        val first = PinnedAiring("a1", "One\tPiece", 3, now + hour)
        val second = PinnedAiring("b2", "Two", 7, now + 2 * hour)
        assertEquals(first.copy(title = "One Piece"), decodePin(encodePin(first)))
        // One DataStore value holds the pin, so writing the second one replaces the first.
        assertEquals(second, decodePin(encodePin(second)))
    }

    @Test fun malformedPinDecodesToNull() {
        assertNull(decodePin(null))
        assertNull(decodePin(""))
        assertNull(decodePin("a\tb\tnotanumber\t5"))
        assertNull(decodePin("a\tb\t3"))
    }
}
