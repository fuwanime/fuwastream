package com.fuwanime

import com.fuwanime.ui.legal.FirstRunState
import com.fuwanime.ui.legal.WhatsNewAction
import com.fuwanime.ui.legal.isExistingInstall
import com.fuwanime.ui.legal.migratedFirstRunDone
import com.fuwanime.ui.legal.shouldShowFirstRun
import com.fuwanime.ui.legal.whatsNewAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstRunLogicTest {
    @Test fun freshInstallAfterAgeGateSeesFirstRun() = assertTrue(shouldShowFirstRun(true, null, null))
    @Test fun neverBeforeTheAgeGate() = assertFalse(shouldShowFirstRun(false, null, null))
    @Test fun doneIsDone() = assertFalse(shouldShowFirstRun(true, true, null))
    @Test fun explicitFalseStillShows() = assertTrue(shouldShowFirstRun(true, false, null))
    @Test fun lastSeenPresentMeansExistingInstall() = assertFalse(shouldShowFirstRun(true, null, 42015000))

    @Test fun upgradeFromBeforeThisFeatureIsMigratedToDone() {
        assertTrue(isExistingInstall(ageConfirmed = true, firstRunDone = null, lastSeenVersionCode = null))
    }

    @Test fun migrationOnlyForConfirmedInstallsWithNoFlags() {
        assertFalse(isExistingInstall(false, null, null)) // fresh install
        assertFalse(isExistingInstall(true, false, null)) // first run in progress
        assertFalse(isExistingInstall(true, true, null))
        assertFalse(isExistingInstall(true, null, 1))
    }

    @Test fun stepsWalkForwardAndBackAndClamp() {
        var s = FirstRunState()
        assertEquals(0, s.step); assertFalse(s.isLast)
        s = s.next().next()
        assertTrue(s.isLast)
        assertEquals(2, s.next().step)
        assertEquals(1, s.back().step)
        assertEquals(0, FirstRunState().back().step)
        assertEquals(3, FirstRunState.STEPS)
    }

    @Test fun whatsNewTable() {
        assertEquals(WhatsNewAction.SilentMark, whatsNewAction(10, null, fresh = true))
        assertEquals(WhatsNewAction.SilentMark, whatsNewAction(10, 3, fresh = true))
        assertEquals(WhatsNewAction.Show, whatsNewAction(10, null, fresh = false))
        assertEquals(WhatsNewAction.Show, whatsNewAction(10, 9, fresh = false))
        assertEquals(WhatsNewAction.None, whatsNewAction(10, 10, fresh = false))
        assertEquals(WhatsNewAction.None, whatsNewAction(10, 11, fresh = false)) // downgrade
    }

    @Test fun startupMigrationMarksUpgradersDoneAndEveryoneElseExplicitlyNotDone() {
        assertEquals(true, migratedFirstRunDone(ageConfirmed = true, firstRunDone = null, lastSeenVersionCode = null)) // upgrader
        assertEquals(false, migratedFirstRunDone(false, null, null)) // fresh install before the age gate
        // Age confirmed, then the process died mid first run: the flag is already false, so it is left alone.
        assertEquals(null, migratedFirstRunDone(true, false, null))
        assertEquals(null, migratedFirstRunDone(true, true, 5))
    }
}
