package com.fuwanime.ui.navigation

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.ui.components.IconWithTooltip
import com.fuwanime.ui.components.IncognitoBadge
import com.fuwanime.ui.home.Wordmark
import com.fuwanime.ui.motion.LocalReduceMotion
import com.fuwanime.ui.motion.Motion

/** What fits in the top bar: the wordmark needs a wide bar, the in-button icons need a normal font size. */
data class TopBarLayout(val showWordmark: Boolean, val showModeIcons: Boolean)

fun topBarLayout(widthDp: Int, fontScale: Float) = TopBarLayout(
    showWordmark = widthDp >= 480,
    showModeIcons = fontScale <= 1.15f,
)

/** Top bar shared by the four mode tabs: wordmark (wide only), the Anime | Manga switch, search, settings. */
@Composable
fun ModeTopBar(
    reading: Boolean,
    onModeChange: (reading: Boolean) -> Unit,
    showSearch: Boolean,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    incognito: Boolean,
    onTurnOffIncognito: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        BoxWithConstraints(Modifier.statusBarsPadding()) {
            val layout = topBarLayout(maxWidth.value.toInt(), LocalDensity.current.fontScale)
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (layout.showWordmark) {
                        Wordmark()
                        Spacer(Modifier.width(16.dp))
                    }
                    ModeSwitch(reading, onModeChange, layout.showModeIcons)
                    Spacer(Modifier.weight(1f))
                    if (showSearch) {
                        IconWithTooltip(stringResource(R.string.browse_search), Icons.Rounded.Search, onSearch, tint = MaterialTheme.colorScheme.onSurface)
                    }
                    IconWithTooltip(stringResource(R.string.browse_settings), Icons.Rounded.Settings, onSettings, tint = MaterialTheme.colorScheme.onSurface)
                }
                if (incognito) {
                    Box(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 4.dp), contentAlignment = Alignment.CenterEnd) {
                        IncognitoBadge(onTurnOffIncognito)
                    }
                }
            }
        }
    }
}

/** Connected two-option group; exactly one is checked and tapping the checked one does nothing. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModeSwitch(reading: Boolean, onChange: (reading: Boolean) -> Unit, showIcons: Boolean, modifier: Modifier = Modifier) {
    // Announced only after a user toggle, never on first composition.
    var toggled by remember { mutableStateOf(false) }
    val groupDesc = stringResource(R.string.mode_switch_desc)
    val announcement = if (toggled) stringResource(if (reading) R.string.mode_switched_manga else R.string.mode_switched_anime) else ""
    Row(
        modifier.selectableGroup().semantics { contentDescription = groupDesc },
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        ModeButton(
            checked = !reading,
            label = stringResource(R.string.mode_anime),
            icon = if (!reading) Icons.Rounded.PlayCircle else Icons.Outlined.PlayCircle,
            showIcon = showIcons,
            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
        ) { toggled = true; onChange(false) }
        ModeButton(
            checked = reading,
            label = stringResource(R.string.mode_manga),
            icon = if (reading) Icons.AutoMirrored.Rounded.MenuBook else Icons.AutoMirrored.Outlined.MenuBook,
            showIcon = showIcons,
            shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
        ) { toggled = true; onChange(true) }
    }
    if (announcement.isNotEmpty()) {
        Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = announcement })
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModeButton(
    checked: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    showIcon: Boolean,
    shapes: androidx.compose.material3.ToggleButtonShapes,
    onSelect: () -> Unit,
) {
    ToggleButton(
        checked = checked,
        onCheckedChange = { if (it) onSelect() },
        // Replace the toggle's own checkbox-style semantics so TalkBack only hears a radio button.
        modifier = Modifier.heightIn(min = 48.dp).clearAndSetSemantics {
            role = Role.RadioButton
            selected = checked
            contentDescription = label
            onClick(label) { if (!checked) onSelect(); true }
        },
        shapes = shapes,
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        if (showIcon) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, maxLines = 1)
    }
}

/** Fades between the Anime and Manga content of a tab; snaps when the user turned animations off. */
@Composable
fun ModeCrossfade(reading: Boolean, content: @Composable (reading: Boolean) -> Unit) {
    if (LocalReduceMotion.current) content(reading) else Crossfade(reading, animationSpec = tween(Motion.Medium), label = "mode") { content(it) }
}
