package com.fuwanime.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fuwanime.ui.theme.AnimeTheme
import com.fuwanime.ui.theme.LocalAmoledBlack
import com.fuwanime.ui.theme.LocalMurasaki

/** The player page in the app's own dark palette: close to black, with the purple kept to the block around the title. */
@Immutable
internal data class PlayerColors(
    /** Everything below the title block. */
    val page: ColorScheme,
    /** Title, episode buttons and download. */
    val title: ColorScheme,
    val episode: Color,
    /** How much of the text colour a button keeps while it is off; a little more than Material's, so it stays readable. */
    val disabledText: Float = 0.5f,
    val disabledLine: Float = 0.22f,
)

internal fun ColorScheme.playerColors() = PlayerColors(
    page = copy(
        background = Color(0xFF170D1C),
        surface = Color(0xFF170D1C),
        surfaceDim = Color(0xFF170D1C),
        surfaceBright = Color(0xFF3A2545),
        surfaceVariant = Color(0xFF3A2545),
        onSurfaceVariant = Color(0xFFC9B3CF),
        surfaceContainerLowest = Color(0xFF120A16),
        surfaceContainerLow = Color(0xFF221429),
        surfaceContainer = Color(0xFF221429),
        surfaceContainerHigh = Color(0xFF261630),
        surfaceContainerHighest = Color(0xFF261630),
        outline = Color(0xFF8A6696),
        outlineVariant = Color(0xFF6B4A75),
    ),
    title = copy(
        background = Color(0xFF4A2054),
        surface = Color(0xFF4A2054),
        secondaryContainer = Color(0xFF6A3873),
    ),
    episode = Color(0xFFB9E0EC),
)

/** Null where the player keeps the colours of its surroundings: light, wallpaper and pure black. */
private val LocalPlayerColors = compositionLocalOf<PlayerColors?> { null }

private val TitleBlockShape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)

/** [AnimeTheme] for the player, with [PlayerColors] on top where the app shows its own dark palette. */
@Composable
internal fun PlayerTheme(seed: Color?, content: @Composable () -> Unit) {
    AnimeTheme(seed) {
        if (LocalMurasaki.current && !LocalAmoledBlack.current) {
            val base = MaterialTheme.colorScheme
            val colors = remember(base) { base.playerColors() }
            CompositionLocalProvider(LocalPlayerColors provides colors) { PlayerScheme(colors.page, content) }
        } else {
            content()
        }
    }
}

/** The purple block that holds the title and the buttons; a plain column where the player has no colours of its own. */
@Composable
internal fun PlayerTitleBlock(padding: Dp, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalPlayerColors.current
    if (colors == null) {
        Column(Modifier.padding(padding), content = content)
    } else {
        PlayerScheme(colors.title) {
            Column(Modifier.fillMaxWidth().background(colors.title.surface, TitleBlockShape).padding(padding), content = content)
        }
    }
}

@Composable
private fun PlayerScheme(scheme: ColorScheme, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
}

@Composable
internal fun episodeLabelColor(): Color = LocalPlayerColors.current?.episode ?: MaterialTheme.colorScheme.primary

@Composable
internal fun episodeButtonColors(): ButtonColors {
    val colors = LocalPlayerColors.current ?: return ButtonDefaults.buttonColors()
    return ButtonDefaults.buttonColors(disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = colors.disabledText))
}

@Composable
internal fun episodeOutlinedColors(): ButtonColors {
    val colors = LocalPlayerColors.current ?: return ButtonDefaults.outlinedButtonColors()
    return ButtonDefaults.outlinedButtonColors(disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = colors.disabledText))
}

@Composable
internal fun episodeOutline(enabled: Boolean): BorderStroke {
    val colors = LocalPlayerColors.current ?: return ButtonDefaults.outlinedButtonBorder(enabled)
    val scheme = MaterialTheme.colorScheme
    return BorderStroke(1.dp, if (enabled) scheme.outlineVariant else scheme.onSurface.copy(alpha = colors.disabledLine))
}
