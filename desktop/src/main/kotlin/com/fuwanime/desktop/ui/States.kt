package com.fuwanime.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.common_retry
import com.fuwanime.desktop.res.desktop_try_next_source
import com.fuwanime.desktop.theme.Fuwa
import org.jetbrains.compose.resources.stringResource

/** The one primary action of a screen: a white pill with black text. */
@Composable
fun PrimaryPill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(Fuwa.control).clip(RoundedCornerShape(18.dp)).background(Fuwa.text).clickable(onClick = onClick).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Fuwa.ground, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, style = MaterialTheme.typography.labelLarge) }
}

/** A secondary action: same height, one lightness step above the card. */
@Composable
fun QuietPill(label: String, modifier: Modifier = Modifier, selected: Boolean = false, onPanel: Boolean = false, onClick: () -> Unit) {
    // On a card the pill needs the next lightness step to show; selection there is the white inversion.
    val ground = when {
        onPanel && selected -> Fuwa.text
        onPanel -> Fuwa.nested
        selected -> Fuwa.nested
        else -> Fuwa.card
    }
    Box(
        modifier.height(Fuwa.control).clip(RoundedCornerShape(18.dp)).background(ground).clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (onPanel && selected) Fuwa.ground else if (selected) Fuwa.text else Fuwa.text2, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = Fuwa.text, fontWeight = FontWeight.Bold, fontSize = 20.sp, style = MaterialTheme.typography.titleLarge, modifier = modifier)
}

/** Nothing matched: say so and offer the way out. */
@Composable
fun EmptyState(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text, color = Fuwa.text2, style = MaterialTheme.typography.bodyLarge)
        if (action != null) QuietPill(action, onClick = onAction)
    }
}

/** A failure names its source, and always offers a next step. */
@Composable
fun ErrorState(error: Throwable, onRetry: () -> Unit, onNextSource: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(errorText(error), color = Fuwa.text, style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryPill(stringResource(Res.string.common_retry), onClick = onRetry)
            if (onNextSource != null) QuietPill(stringResource(Res.string.desktop_try_next_source), onClick = onNextSource)
        }
    }
}
