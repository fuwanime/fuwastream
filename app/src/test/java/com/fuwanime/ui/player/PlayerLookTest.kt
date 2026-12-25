package com.fuwanime.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.fuwanime.ui.theme.DarkScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLookTest {
    private val player = DarkScheme.playerColors()

    private fun contrast(a: Color, b: Color): Float {
        val hi = maxOf(a.luminance(), b.luminance())
        val lo = minOf(a.luminance(), b.luminance())
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test fun textIsReadableOnEverySurface() {
        for (scheme in listOf(player.page, player.title)) {
            for (surface in listOf(scheme.background, scheme.surfaceContainerLow, scheme.surfaceContainerHighest, scheme.surfaceVariant)) {
                for (text in listOf(scheme.onSurface, scheme.onSurfaceVariant, scheme.primary)) {
                    assertTrue(contrast(text, surface) >= 4.5f)
                }
            }
        }
        assertTrue(contrast(player.episode, player.title.surface) >= 4.5f)
    }

    @Test fun purpleStaysInTheTitleBlock() {
        assertTrue(player.page.background.luminance() < player.title.surface.luminance())
        assertTrue(player.title.surface.luminance() < DarkScheme.background.luminance())
        assertEquals(DarkScheme.primary, player.page.primary)
    }

    @Test fun buttonsThatAreOffStayReadable() {
        val off = player.title.onSurface.copy(alpha = player.disabledText).compositeOver(player.title.surface)
        assertTrue(contrast(off, player.title.surface) >= 3f)
    }
}
