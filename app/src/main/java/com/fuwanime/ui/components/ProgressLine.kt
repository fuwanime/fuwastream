package com.fuwanime.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import com.fuwanime.ui.theme.LocalMurasaki
import com.fuwanime.ui.theme.LocalShelfColors

/** A thin line for how far a title was watched or read, brighter towards the end in the app's own dark palette. */
@Composable
fun ProgressLine(progress: Float, trackColor: Color, modifier: Modifier = Modifier) {
    val end = MaterialTheme.colorScheme.tertiary
    val start = LocalShelfColors.current?.progressStart?.takeIf { LocalMurasaki.current } ?: end
    val done = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
    Box(
        modifier
            .progressSemantics(done)
            .drawBehind {
                drawRect(trackColor)
                val width = size.width * done
                if (width <= 0f) return@drawBehind
                val rtl = layoutDirection == LayoutDirection.Rtl
                val left = if (rtl) size.width - width else 0f
                val colors = if (rtl) listOf(end, start) else listOf(start, end)
                drawRect(Brush.horizontalGradient(colors, startX = left, endX = left + width), Offset(left, 0f), Size(width, size.height))
            },
    )
}
