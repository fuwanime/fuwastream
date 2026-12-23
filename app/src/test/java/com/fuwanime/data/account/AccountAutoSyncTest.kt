package com.fuwanime.data.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountAutoSyncTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val now = 1_000 * hour

    @Test
    fun missingOrUnknownValue_keepsHourlySync() {
        assertEquals(AccountAutoSync.HOURLY, AccountAutoSync.fromName(null))
        assertEquals(AccountAutoSync.HOURLY, AccountAutoSync.fromName("WEEKLY"))
    }

    @Test
    fun everyValue_roundTripsThroughItsName() {
        AccountAutoSync.entries.forEach { assertEquals(it, AccountAutoSync.fromName(it.name)) }
    }

    @Test
    fun off_neverSyncsByItself() {
        assertFalse(AccountAutoSync.OFF.foregroundDue(last = 0L, now = now))
        assertFalse(AccountAutoSync.OFF.foregroundDue(last = 1L, now = now))
        assertFalse(AccountAutoSync.OFF.afterEpisode)
    }

    @Test
    fun hourly_syncsOnOpenAfterFiveMinutes() {
        assertTrue(AccountAutoSync.HOURLY.foregroundDue(last = 0L, now = now))
        assertFalse(AccountAutoSync.HOURLY.foregroundDue(last = now - 4 * minute, now = now))
        assertTrue(AccountAutoSync.HOURLY.foregroundDue(last = now - 5 * minute, now = now))
        assertTrue(AccountAutoSync.HOURLY.afterEpisode)
    }

    @Test
    fun daily_syncsOnOpenOnlyAfterADay() {
        assertFalse(AccountAutoSync.DAILY.foregroundDue(last = now - 23 * hour, now = now))
        assertTrue(AccountAutoSync.DAILY.foregroundDue(last = now - 24 * hour, now = now))
        assertFalse(AccountAutoSync.DAILY.afterEpisode)
    }

    @Test
    fun clockMovedBackwards_countsAsDue() {
        assertTrue(AccountAutoSync.DAILY.foregroundDue(last = now + hour, now = now))
    }
}
