@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.fuwanime.ui.components

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.fuwanime.ui.motion.LocalReduceMotion

// Single source for the Expressive indicators; the experimental opt-in and any 1.x rename stay in this file.
// Bars 4 dp or thinner keep a flat LinearProgressIndicator at their call site: a wave does not fit there.

/** Screen- or section-level indeterminate loading (morphing shape); a static arc when animations are reduced. */
@Composable
fun FuwaLoading(modifier: Modifier = Modifier, color: Color = LoadingIndicatorDefaults.indicatorColor) {
    if (LocalReduceMotion.current) CircularProgressIndicator(progress = { 0.25f }, modifier = modifier, color = color)
    else LoadingIndicator(modifier = modifier, color = color)
}

/** Wavy linear bar for thick, long-lived progress; flat when animations are reduced. [progress] null means indeterminate. */
@Composable
fun FuwaLinearProgress(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    color: Color = ProgressIndicatorDefaults.linearColor,
) {
    val reduce = LocalReduceMotion.current
    when {
        progress == null && reduce -> LinearProgressIndicator(modifier = modifier, color = color)
        progress == null -> LinearWavyProgressIndicator(modifier = modifier, color = color)
        reduce -> LinearProgressIndicator(progress = progress, modifier = modifier, color = color)
        else -> LinearWavyProgressIndicator(progress = progress, modifier = modifier, color = color)
    }
}
