package com.fuwanime

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.ui.legal.Onboarding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OnboardingStoreTest {
    private fun store() = SettingsStore(ApplicationProvider.getApplicationContext<Context>())

    @Test fun onboardingFlagsSurviveWipeAndStayOutOfBackups() = runBlocking {
        val s = store()
        s.completeFirstRun(77)
        s.setThemeMode(com.fuwanime.data.local.ThemeMode.DARK)

        assertFalse(s.exportSettings().any { it.key == "first_run_done" || it.key == "last_seen_version_code" })
        s.clearUserData()

        assertEquals(Onboarding(true, 77), s.onboarding.first())
        assertEquals(com.fuwanime.data.local.ThemeMode.SYSTEM, s.settings.first().themeMode)
    }

    @Test fun anInstallThatConfirmedAgeBeforeTheUpdateIsMigrated() = runBlocking {
        val upgrader = store()
        upgrader.confirmAge()
        upgrader.migrateExistingInstall()
        assertEquals(Onboarding(true, null), upgrader.onboarding.first())
    }

    @Test fun aFreshInstallStaysInFirstRunEvenAfterAProcessDeath() = runBlocking {
        val fresh = store()
        fresh.migrateExistingInstall()
        assertEquals(Onboarding(false, null), fresh.onboarding.first())

        // Age confirmed, then the process dies mid first run; the next launch migrates again.
        fresh.confirmAge()
        fresh.migrateExistingInstall()
        assertEquals(Onboarding(false, null), fresh.onboarding.first())
    }
}
