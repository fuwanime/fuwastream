package com.fuwanime.data.manga

import com.fuwanime.data.local.SourceStatEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceStatusModelTest {
    private fun state(stat: SourceStatEntity?, enabled: Boolean = true) =
        sourceStatusRows(listOf("sh"), listOfNotNull(stat), { enabled }).single().state

    @Test fun noRowIsUnused() = assertEquals(SourceState.UNUSED, state(null))
    @Test fun successesAreOk() = assertEquals(SourceState.OK, state(SourceStatEntity("manga:sh", successes = 5, failures = 1)))
    @Test fun failureAfterASuccessIsFailed() = assertEquals(SourceState.FAILED, state(SourceStatEntity("manga:sh", successes = 1, failures = 1)))
    @Test fun disabledWins() = assertEquals(SourceState.DISABLED, state(SourceStatEntity("manga:sh", successes = 9), enabled = false))

    @Test fun rowsFollowRegistryOrderAndCarryCounts() {
        val rows = sourceStatusRows(listOf("km", "sh"), listOf(SourceStatEntity("manga:sh", 2, 1, 0, 77), SourceStatEntity("sh", 9, 9)), { true })
        assertEquals(listOf("Komiku", "Shinigami"), rows.map { it.name })
        assertEquals(Triple(2, 1, 77L), rows[1].let { Triple(it.successes, it.failures, it.lastAttemptAt) })
    }
}
