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
        val manga = DarkScheme.withAccent(modeAccent(reading = true, dark = true))
        assertTrue(contrast(manga.primary, manga.background) >= 3f)
    }

    @Test fun darkTextIsReadableOnEveryDarkSurface() {
        for (base in listOf(DarkScheme, DarkScheme.toAmoled())) {
            for (reading in listOf(false, true)) {
                val scheme = base.withAccent(modeAccent(reading, dark = true))
                val surfaces = with(scheme) {
                    listOf(background, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
                }
                for (surface in surfaces) {
                    assertTrue(contrast(scheme.onSurface, surface) >= 4.5f)
                    assertTrue(contrast(scheme.onSurfaceVariant, surface) >= 4.5f)
                    assertTrue(contrast(scheme.primary, surface) >= 4.5f)
                }
                assertTrue(contrast(scheme.onPrimary, scheme.primary) >= 4.5f)
                assertTrue(contrast(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5f)
                assertTrue(contrast(scheme.onSecondaryContainer, scheme.secondaryContainer) >= 4.5f)
            }
        }
    }

    @Test fun shelfTextIsReadableOnItsStage() {
        for ((base, dark) in listOf(DarkScheme to true, DarkScheme.toAmoled() to true, LightScheme to false)) {
            for (reading in listOf(false, true)) {
                val scheme = base.withAccent(modeAccent(reading, dark))
                for (fixed in listOf(dark, false)) {
                    val shelf = shelfColors(scheme, reading, fixed)
                    assertTrue(contrast(shelf.onStage, shelf.stage) >= 4.5f)
                    assertTrue(contrast(shelf.onStageVariant, shelf.stage) >= 4.5f)
                    // Wallpaper colours bring their own scheme; the derived shelf is only checked on the light one here.
                    if (fixed || !dark) assertTrue(contrast(shelf.note, shelf.stage) >= 4.5f)
                    assertTrue(contrast(shelf.onButton, shelf.button) >= 4.5f)
                }
            }
        }
    }

    @Test fun darkMangaSwapsThePageColours() {
        val out = DarkScheme.withAccent(modeAccent(reading = true, dark = true))
        assertNotEquals(DarkScheme.background, out.background)
        assertNotEquals(DarkScheme.primaryContainer, out.primaryContainer)
        assertEquals(DarkScheme.error, out.error)
        assertNotEquals(shelfColors(DarkScheme, reading = false, fixed = true), shelfColors(out, reading = true, fixed = true))
    }

    @Test fun amoledStaysBlackInManga() {
        val out = DarkScheme.toAmoled().withAccent(modeAccent(reading = true, dark = true))
        assertEquals(Color.Black, out.background)
        assertEquals(Color.Black, out.surfaceContainerLowest)
    }

    @Test fun modeChangeStartsAndEndsOnTheSchemes() {
        val out = DarkScheme.withAccent(modeAccent(reading = true, dark = true))
        assertSame(DarkScheme, DarkScheme.towards(out, 0f))
        assertSame(out, DarkScheme.towards(out, 1f))
    }

    @Test fun lightMangaChangesOnlyModeAccentRoles() {
        for ((base, dark) in listOf(LightScheme to false)) {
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
