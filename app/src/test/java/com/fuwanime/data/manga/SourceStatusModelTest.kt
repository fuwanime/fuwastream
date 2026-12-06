package com.fuwanime.data.manga

import com.fuwanime.data.local.SourceStatEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceStatusModelTest {
    private val now = 10 * DAY
    private fun state(stat: SourceStatEntity?, last: LastOutcome? = null, enabled: Boolean = true) =
        sourceStatusRows(listOf("sh"), listOfNotNull(stat), listOfNotNull(last?.let { "sh" to it }).toMap(), now) { enabled }.single().state

    @Test fun noRowIsUnused() = assertEquals(SourceState.UNUSED, state(null))
    @Test fun countsWithoutLastOutcomeAreOk() = assertEquals(SourceState.OK, state(SourceStatEntity("manga:sh", successes = 1, failures = 5)))
    @Test fun recentFailureIsFailedEvenWithManySuccesses() =
        assertEquals(SourceState.FAILED, state(SourceStatEntity("manga:sh", successes = 50, failures = 1), LastOutcome(false, now - 2 * HOUR)))
    @Test fun oldFailureRecovers() =
        assertEquals(SourceState.OK, state(SourceStatEntity("manga:sh", successes = 2, failures = 30), LastOutcome(false, now - 2 * DAY)))
    @Test fun lastSuccessIsOkDespiteManyFailures() =
        assertEquals(SourceState.OK, state(SourceStatEntity("manga:sh", successes = 1, failures = 30), LastOutcome(true, now - HOUR)))
    @Test fun disabledWins() = assertEquals(SourceState.DISABLED, state(SourceStatEntity("manga:sh", successes = 9), enabled = false))

    @Test fun rowsFollowRegistryOrderAndCarryCounts() {
        val rows = sourceStatusRows(listOf("km", "sh"), listOf(SourceStatEntity("manga:sh", 2, 1, 0, 77), SourceStatEntity("sh", 9, 9)), emptyMap(), now) { true }
        assertEquals(listOf("Komiku", "Shinigami"), rows.map { it.name })
        assertEquals(Triple(2, 1, 77L), rows[1].let { Triple(it.successes, it.failures, it.lastAttemptAt) })
    }

    @Test fun lastOutcomesRoundTrip() {
        val m = mapOf("sh" to LastOutcome(true, 5), "km" to LastOutcome(false, 9))
        assertEquals(m, decodeLastOutcomes(encodeLastOutcomes(m)))
        assertEquals(emptyMap<String, LastOutcome>(), decodeLastOutcomes("junk;;x=1"))
    }

    private companion object { const val HOUR = 3_600_000L; const val DAY = 24 * HOUR }
}
