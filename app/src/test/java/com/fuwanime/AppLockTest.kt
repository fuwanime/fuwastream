package com.fuwanime

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.fuwanime.data.AppLock
import com.fuwanime.data.appContentVisible
import com.fuwanime.data.lockAvailable
import com.fuwanime.data.shouldLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AppLockTest {
    private val grace = 30_000L

    @Test fun disabledNeverLocks() {
        assertFalse(shouldLock(false, false, 0, 999_999, grace, false))
        assertFalse(shouldLock(false, true, 0, 999_999, grace, false))
    }

    @Test fun contentHiddenOnlyWhileLockedOutsidePip() {
        assertTrue(appContentVisible(false, false))
        assertFalse(appContentVisible(true, false))
        assertTrue(appContentVisible(true, true))
    }

    @Test fun staysLockedUntilUnlocked() = assertTrue(shouldLock(true, true, null, 0, grace, false))

    @Test fun graceWindow() {
        assertFalse(shouldLock(true, false, 1_000, 30_999, grace, false))
        assertTrue(shouldLock(true, false, 1_000, 31_000, grace, false))
        assertTrue(shouldLock(true, false, 1_000, 1_000, 0, false)) // grace 0 locks on every return
    }

    @Test fun neverBackgroundedOrPipDoesNotLock() {
        assertFalse(shouldLock(true, false, null, 10_000_000, grace, false))
        assertFalse(shouldLock(true, false, 0, 10_000_000, grace, true))
    }

    @Test fun clockMovingBackwardsLocks() = assertTrue(shouldLock(true, false, 50_000, 10_000, grace, false))

    @Test fun availability() {
        assertTrue(lockAvailable(34, 0, false))
        assertFalse(lockAvailable(34, 11, true)) // none enrolled on API 30+
        assertTrue(lockAvailable(29, 12, true)) // combined authenticators unsupported on 29: secured screen lock is enough
        assertFalse(lockAvailable(29, 12, false))
    }

    private fun lock(): AppLock =
        AppLock(ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("applock_test", Context.MODE_PRIVATE).also { it.edit().clear().commit() })

    @Test fun sessionFlowWithFakeClock() {
        val l = lock()
        assertFalse(l.locked.value) // disabled: cold start is open
        l.setEnabled(true)
        l.setGraceSeconds(30)
        assertFalse(l.locked.value) // enabling just authenticated
        l.onStopped(1_000)
        assertFalse(l.onStarted(20_000, inPip = false)) // inside grace
        l.onStopped(100_000)
        assertTrue(l.onStarted(131_000, inPip = false)) // past grace
        l.unlock()
        l.onStopped(200_000)
        assertFalse(l.onStarted(500_000, inPip = true)) // returning into PiP never locks
    }

    @Test fun promptActivityDoesNotRelock() {
        val l = lock(); l.setEnabled(true)
        l.authenticating = true
        l.onStopped(0)
        l.authenticating = false
        assertFalse(l.onStarted(1_000_000, inPip = false))
    }

    @Test fun newProcessStartsLockedWhenEnabled() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("applock_test2", Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("enabled", true).commit()
        assertEquals(true, AppLock(prefs).locked.value)
    }
}
