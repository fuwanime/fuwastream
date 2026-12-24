package com.fuwanime.ui.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import com.fuwanime.ui.theme.LocalShelfColors
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.ui.components.IconWithTooltip
import com.fuwanime.ui.components.IncognitoBadge
import com.fuwanime.ui.home.Wordmark
import com.fuwanime.data.ProfileRules
import com.fuwanime.data.ProfileUi
import com.fuwanime.ui.profile.AvatarWithBorder
import com.fuwanime.ui.profile.borderRes
import com.fuwanime.ui.motion.LocalReduceMotion
import com.fuwanime.ui.motion.Motion

/** Top bar shared by the four mode tabs: wordmark, Trakteer support, settings, account/cloud, and mascot avatar. The mode switch lives in the bottom bar. */
@Composable
fun ModeTopBar(
    onSupport: () -> Unit,
    onSettings: () -> Unit,
    incognito: Boolean,
    onTurnOffIncognito: () -> Unit,
    profile: ProfileUi?,
    /** Passed in: this bar sits outside the LocalReduceMotion provider. */
    reduceMotion: Boolean,
    onProfile: () -> Unit,
    accountSignedIn: Boolean = false,
    onAccount: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Turns the bar's own colours into those of what is passing under it; asked on every draw. */
    tint: (Color) -> Color = { it },
) {
    val page = MaterialTheme.colorScheme.surface
    val top = LocalShelfColors.current?.header ?: page
    Surface(
        modifier.fillMaxWidth().drawBehind { drawRect(Brush.verticalGradient(listOf(tint(top), tint(page)))) },
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Wordmark()
                Spacer(Modifier.weight(1f))
                if (incognito) {
                    IncognitoBadge(onTurnOffIncognito, Modifier.padding(end = 2.dp))
                }
                IconWithTooltip(stringResource(R.string.mine_donate_title), Icons.Rounded.Favorite, onSupport, tint = MaterialTheme.colorScheme.onSurface)
                IconWithTooltip(stringResource(R.string.browse_settings), Icons.Rounded.Settings, onSettings, tint = MaterialTheme.colorScheme.onSurface)
                IconWithTooltip(
                    stringResource(if (accountSignedIn) R.string.account_section_title else R.string.account_tab_login),
                    if (accountSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.AccountCircle,
                    onAccount,
                    tint = if (accountSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                if (profile != null) TopBarAvatar(profile, reduceMotion, onProfile)
            }
        }
    }
}

/** Local profile avatar with its border, top right; opens the profile sheet. */
@Composable
private fun TopBarAvatar(profile: ProfileUi, reduceMotion: Boolean, onClick: () -> Unit) {
    val isCustomBorder = profile.equippedBorder == com.fuwanime.data.ProfileRepository.CUSTOM_BORDER_ID && !profile.customBorderPath.isNullOrBlank()
    val border = if (isCustomBorder) null else profile.equippedBorder?.let { ProfileRules.border(it) }
    val borderName = stringResource(
        when {
            isCustomBorder -> R.string.profile_border_custom
            border != null -> borderRes(border.id)
            else -> R.string.profile_border_none
        },
    )
    val desc = stringResource(R.string.profile_avatar_cd, profile.level, borderName)
    Box(
        Modifier
            .padding(start = 4.dp, end = 4.dp)
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = desc, onClick = onClick)
            .clearAndSetSemantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        AvatarWithBorder(
            border = border,
            size = 38.dp,
            reduceMotion = reduceMotion,
            avatarPath = profile.customAvatarPath,
            customBorderPath = if (isCustomBorder) profile.customBorderPath else null,
        )
    }
}

/** Mode currently active; the centre button always reflects the active mode so it never contradicts the screen. */
internal fun modeActive(reading: Boolean): Int = if (reading) R.string.mode_manga else R.string.mode_anime

/** Centre slot of the bottom bar / rail: grounded pill/circle button showing the active mode with a swap affordance. */
@Composable
fun ModeNavButton(reading: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val current = stringResource(modeActive(reading))
    val desc = stringResource(R.string.mode_switch_desc)
    Column(
        modifier
            .clip(MaterialTheme.shapes.large)
            .toggleable(value = reading, role = Role.Switch, onValueChange = { onToggle() })
            .semantics { contentDescription = desc; stateDescription = current }
            .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.primary)
                    .border(2.dp, colors.surfaceContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (reading) Icons.AutoMirrored.Rounded.MenuBook else Icons.Rounded.PlayCircle,
                    null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHighest)
                    .border(1.dp, colors.surfaceContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.SwapHoriz, null, tint = colors.primary, modifier = Modifier.size(11.dp))
            }
        }
        Text(
            current,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.primary,
            maxLines = 1,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** Fades between the Anime and Manga content of a tab; snaps when the user turned animations off. */
@Composable
fun ModeCrossfade(reading: Boolean, content: @Composable (reading: Boolean) -> Unit) {
    if (LocalReduceMotion.current) content(reading) else Crossfade(reading, animationSpec = tween(Motion.Medium), label = "mode") { content(it) }
}
