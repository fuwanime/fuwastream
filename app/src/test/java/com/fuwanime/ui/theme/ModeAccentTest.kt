package com.fuwanime.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeAccentTest {
    private fun contrast(a: Color, b: Color): Float {
        val hi = maxOf(a.luminance(), b.luminance())
        val lo = minOf(a.luminance(), b.luminance())
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test fun animeKeepsBaseScheme() {
        assertNull(modeAccent(reading = false, dark = true))
        assertNull(modeAccent(reading = false, dark = false))
    }

    @Test fun mangaOnColoursAreReadable() {
        for (dark in listOf(true, false)) {
            val a = modeAccent(reading = true, dark = dark)!!
            assertTrue(contrast(a.onPrimary, a.primary) >= 4.5f)
            assertTrue(contrast(a.onPrimaryContainer, a.primaryContainer) >= 4.5f)
        }
    }

    @Test fun darkMangaPrimaryStandsOutFromBackground() {
        val a = modeAccent(reading = true, dark = true)!!
        assertTrue(contrast(a.primary, DarkScheme.background) >= 3f)
    }

    @Test fun darkTextIsReadableOnEveryDarkSurface() {
        val surfaces = with(DarkScheme) {
            listOf(background, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
        }
        for (surface in surfaces) {
            assertTrue(contrast(DarkScheme.onSurface, surface) >= 4.5f)
            assertTrue(contrast(DarkScheme.onSurfaceVariant, surface) >= 4.5f)
            assertTrue(contrast(DarkScheme.primary, surface) >= 4.5f)
        }
        assertTrue(contrast(DarkScheme.onPrimaryContainer, DarkScheme.primaryContainer) >= 4.5f)
        assertTrue(contrast(DarkScheme.onSecondaryContainer, DarkScheme.secondaryContainer) >= 4.5f)
    }

    @Test fun shelfTextIsReadableOnItsStage() {
        for ((base, dark) in listOf(DarkScheme to true, DarkScheme.toAmoled() to true, LightScheme to false)) {
            for (reading in listOf(false, true)) {
                val scheme = base.withAccent(modeAccent(reading, dark))
                val stage = scheme.shelfStage()
                assertTrue(contrast(scheme.onBackground, stage) >= 4.5f)
                assertTrue(contrast(scheme.onSurfaceVariant, stage) >= 4.5f)
                assertTrue(contrast(scheme.primary, stage) >= 4.5f)
            }
        }
    }

    @Test fun mangaChangesOnlyModeAccentRoles() {
        for ((base, dark) in listOf(DarkScheme to true, LightScheme to false)) {
            val out = base.withAccent(modeAccent(reading = true, dark = dark))
            assertNotEquals(base.primary, out.primary)
            assertNotEquals(base.primaryContainer, out.primaryContainer)
            assertNotEquals(base.onPrimaryContainer, out.onPrimaryContainer)
            assertNotEquals(base.secondaryContainer, out.secondaryContainer)
            // ColorScheme has no equals(); toString lists every field.
            assertEquals(
                base.copy(
                    primary = out.primary,
                    onPrimary = out.onPrimary,
                    primaryContainer = out.primaryContainer,
                    onPrimaryContainer = out.onPrimaryContainer,
                    secondaryContainer = out.secondaryContainer,
                    onSecondaryContainer = out.onSecondaryContainer,
                    tertiary = out.tertiary,
                    onTertiary = out.onTertiary,
                ).toString(),
                out.toString(),
            )
        }
    }

    @Test fun nullAccentLeavesSchemeUntouched() {
        assertSame(DarkScheme, DarkScheme.withAccent(null))
    }
}
