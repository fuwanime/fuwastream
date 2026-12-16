package com.fuwanime.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.common_retry
import com.fuwanime.desktop.res.desktop_try_next_source
import com.fuwanime.desktop.theme.Fuwa
import org.jetbrains.compose.resources.stringResource

/** Primary action button: solid Lavender accent with dark obsidian text. */
@Composable
fun PrimaryPill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .height(Fuwa.control)
            .clip(shape)
            .background(if (hovered) Fuwa.lavenderHover else Fuwa.lavender)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Fuwa.onLavender, fontWeight = FontWeight.Bold, fontSize = 14.sp, style = MaterialTheme.typography.labelLarge)
    }
}

/** Secondary / filter control: crisp 8dp corners, clear selected accent border, hover feedback. */
@Composable
fun QuietPill(label: String, modifier: Modifier = Modifier, selected: Boolean = false, onPanel: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Fuwa.radiusSm)
    val ground = when {
        selected -> Fuwa.lavenderDim
        hovered -> Fuwa.hover
        onPanel -> Fuwa.nested
        else -> Fuwa.card
    }
    val borderColor = when {
        selected -> Fuwa.lavender
        hovered -> Fuwa.borderStrong
        else -> Fuwa.border
    }
    val textColor = when {
        selected -> Fuwa.lavender
        hovered -> Fuwa.text
        else -> Fuwa.text2
    }
    Box(
        modifier
            .height(Fuwa.control)
            .clip(shape)
            .background(ground)
            .border(1.dp, borderColor, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = textColor, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, fontSize = 13.sp, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, meta: String? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, color = Fuwa.text, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.3).sp, style = MaterialTheme.typography.titleLarge)
        if (!meta.isNullOrBlank()) {
            Text(meta, color = Fuwa.meta, fontWeight = FontWeight.Medium, fontSize = 13.sp, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Nothing matched: explain clearly and offer a way out. */
@Composable
fun EmptyState(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Fuwa.radiusLg))
            .background(Fuwa.card)
            .border(1.dp, Fuwa.border, RoundedCornerShape(Fuwa.radiusLg))
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text, color = Fuwa.text2, style = MaterialTheme.typography.bodyLarge)
        if (action != null) QuietPill(action, onPanel = true, onClick = onAction)
    }
}

/** Failure state: names its source and always offers recovery actions. */
@Composable
fun ErrorState(error: Throwable, onRetry: () -> Unit, onNextSource: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Fuwa.radiusLg))
            .background(Fuwa.card)
            .border(1.dp, Fuwa.border, RoundedCornerShape(Fuwa.radiusLg))
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(errorText(error), color = Fuwa.text, style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryPill(stringResource(Res.string.common_retry), onClick = onRetry)
            if (onNextSource != null) QuietPill(stringResource(Res.string.desktop_try_next_source), onPanel = true, onClick = onNextSource)
        }
    }
}
