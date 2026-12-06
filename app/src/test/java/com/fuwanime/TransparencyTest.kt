package com.fuwanime

import com.fuwanime.data.backup.isBackedUpSetting
import com.fuwanime.data.backup.settingTypeAccepted
import com.fuwanime.data.local.AppSettings
import com.fuwanime.ui.components.blurEnabled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TransparencyTest {
    @Test fun blurOnlyWhenNothingTurnsItOff() {
        assertTrue(blurEnabled(reduceTransparency = false, isLowRamDevice = false, sdkInt = 31))
        assertTrue(blurEnabled(false, false, 35))
    }

    @Test fun userToggleTurnsBlurOff() = assertFalse(blurEnabled(true, false, 35))

    @Test fun lowRamTurnsBlurOffEvenWithToggleOff() = assertFalse(blurEnabled(false, true, 35))

    @Test fun beforeAndroid12BlurIsOff() {
        assertFalse(blurEnabled(false, false, 30))
        assertFalse(blurEnabled(false, false, 24))
    }

    @Test fun settingDefaultsOffAndIsBackedUpAsBoolean() {
        assertFalse(AppSettings().reduceTransparency)
        assertTrue(isBackedUpSetting("reduce_transparency"))
        assertTrue(settingTypeAccepted("reduce_transparency", "boolean"))
        assertFalse(settingTypeAccepted("reduce_transparency", "string"))
    }

    @Test fun hazeEffectOnlyInFrostedHelper() {
        val offenders = File("src/main/java").walkTopDown()
            .filter { it.extension == "kt" && it.name != "Frosted.kt" }
            .filter { Regex("""\.hazeEffect\(""").containsMatchIn(it.readText()) }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), offenders)
    }
}
