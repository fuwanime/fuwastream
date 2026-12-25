package com.fuwanime.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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
        val a = modeAccent(reading = true, dark = false)!!
        assertTrue(contrast(a.onPrimary, a.primary) >= 4.5f)
        assertTrue(contrast(a.onPrimaryContainer, a.primaryContainer) >= 4.5f)
    }

    @Test fun darkTextIsReadableOnEveryDarkSurface() {
        for (base in listOf(DarkScheme, DarkScheme.toAmoled())) {
            val surfaces = with(base) {
                listOf(background, surfaceContainerLowest, surfaceContainerLow, surfaceContainer, surfaceContainerHigh, surfaceContainerHighest)
            }
            for (surface in surfaces) {
                for (text in listOf(base.onSurface, base.onSurfaceVariant, base.primary, base.tertiary, base.error)) {
                    assertTrue(contrast(text, surface) >= 4.5f)
                }
            }
            assertTrue(contrast(base.onPrimary, base.primary) >= 4.5f)
            assertTrue(contrast(base.onPrimaryContainer, base.primaryContainer) >= 4.5f)
            assertTrue(contrast(base.onSecondaryContainer, base.secondaryContainer) >= 4.5f)
            assertTrue(contrast(base.onTertiaryContainer, base.tertiaryContainer) >= 4.5f)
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
                    assertTrue(contrast(shelf.onButton, shelf.buttonEnd) >= 4.5f)
                    // The wordmark and icons sit on the top bar.
                    assertTrue(contrast(scheme.onSurface, shelf.header) >= 4.5f)
                }
            }
        }
    }

    @Test fun textIsReadableInEveryHomeBox() {
        for ((base, fixed) in listOf(DarkScheme to true, DarkScheme.toAmoled() to true, LightScheme to false)) {
            val shelf = shelfColors(base, reading = false, fixed = fixed)
            assertEquals(3, shelf.layers.size)
            assertEquals(3, shelf.layerCards.size)
            shelf.layers.indices.forEach { layer ->
                val scheme = base.layerScheme(shelf, layer)
                for (surface in listOf(scheme.surface, scheme.surfaceContainerLow)) {
                    for (text in listOf(scheme.onSurface, scheme.onSurfaceVariant, scheme.primary)) {
                        assertTrue(contrast(text, surface) >= 4.5f)
                    }
                }
                assertTrue(contrast(scheme.onPrimary, scheme.primary) >= 4.5f)
                assertTrue(contrast(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5f)
                // What airs next shows its time in the accent on the card that stands out.
                if (fixed) assertTrue(contrast(scheme.primary, scheme.primaryContainer) >= 4.5f)
            }
            // The bars: the open tab, the idle ones, and the top bar's icons once a box has reached it.
            assertTrue(contrast(shelf.onNavPill, shelf.navPill) >= 4.5f)
            assertTrue(contrast(base.onSurfaceVariant, shelf.navBar) >= 4.5f)
            // The glass bar at its worst: a white poster behind it.
            if (fixed) assertTrue(contrast(base.onSurfaceVariant, lerp(Color.White, shelf.navBar, NavGlass)) >= 4.5f)
            for (layer in shelf.layers) assertTrue(contrast(base.onSurface, layer) >= 4.5f)
        }
    }

    @Test fun everyHomeBoxHasItsOwnColour() {
        for ((base, fixed) in listOf(DarkScheme to true, DarkScheme.toAmoled() to true, LightScheme to false)) {
            val shelf = shelfColors(base, reading = false, fixed = fixed)
            assertEquals(5, (shelf.layers + shelf.stage + shelf.gap).toSet().size)
            shelf.layers.zip(shelf.layerCards).forEach { (layer, card) -> assertNotEquals(layer, card) }
        }
    }

    @Test fun darkMangaKeepsThePageAndTurnsTheShelfLightAround() {
        assertNull(modeAccent(reading = true, dark = true))
        val anime = shelfColors(DarkScheme, reading = false, fixed = true)
        val manga = shelfColors(DarkScheme, reading = true, fixed = true)
        assertEquals(DarkScheme.background, anime.stage)
        assertEquals(anime.stage, manga.stage)
        assertTrue(anime.header.luminance() < anime.stage.luminance() && anime.glow.luminance() > anime.stage.luminance())
        assertTrue(manga.header.luminance() > manga.stage.luminance() && manga.glow.luminance() < manga.stage.luminance())
    }

    @Test fun shelfLightRunsOnInTheAppsOwnPaletteAndIsAShadeElsewhere() {
        for ((base, fixed) in listOf(DarkScheme to true, DarkScheme.toAmoled() to true, LightScheme to false)) {
            for (reading in listOf(false, true)) {
                val shelf = shelfColors(base, reading, fixed)
                assertEquals(fixed, shelf.lightRunsOn)
                if (!fixed) assertTrue(shelf.floor.luminance() < shelf.stage.luminance())
                assertTrue(contrast(shelf.onStage, shelf.floor) >= 4.5f)
            }
        }
    }

    @Test fun amoledPageStaysBlackAroundTheShelf() {
        for (reading in listOf(false, true)) {
            val shelf = shelfColors(DarkScheme.toAmoled(), reading, fixed = true)
            assertEquals(Color.Black, shelf.header)
            assertEquals(Color.Black, shelf.pageEnd)
        }
    }

    @Test fun modeChangeStartsAndEndsOnTheSchemes() {
        val out = LightScheme.withAccent(modeAccent(reading = true, dark = false))
        assertSame(LightScheme, LightScheme.towards(out, 0f))
        assertSame(out, LightScheme.towards(out, 1f))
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
