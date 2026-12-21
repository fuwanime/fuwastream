package com.fuwanime.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.data.ProfileRules
import com.fuwanime.data.ProfileUi
import com.fuwanime.ui.components.FuwaLinearProgress
import kotlinx.coroutines.launch

/** Quick profile from the top-bar avatar: who you are, your level, and one-tap border switching. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSheet(
    p: ProfileUi,
    reduceMotion: Boolean,
    onEquip: (String?) -> Unit,
    onOpenProfile: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var openingProfile by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val isCustomBorder = p.equippedBorder == com.fuwanime.data.ProfileRepository.CUSTOM_BORDER_ID && !p.customBorderPath.isNullOrBlank()
            AvatarWithBorder(
                border = if (isCustomBorder) null else p.equippedBorder?.let { ProfileRules.border(it) },
                size = 112.dp,
                reduceMotion = reduceMotion,
                avatarPath = p.customAvatarPath,
                customBorderPath = if (isCustomBorder) p.customBorderPath else null,
            )
            Text(p.name.ifBlank { stringResource(R.string.profile_default_name) }, style = MaterialTheme.typography.headlineSmall)
            val levelColor = Color(ProfileRules.levels[p.level - 1].color)
            Text(
                stringResource(R.string.profile_level_title, p.level, stringResource(titleRes(p.level))),
                color = levelColor,
                style = MaterialTheme.typography.titleMedium,
            )
            p.nextLevelXp?.let { next ->
                FuwaLinearProgress(
                    progress = { ((p.xp - p.levelStartXp).toFloat() / (next - p.levelStartXp)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = levelColor,
                )
            }
            Text(stringResource(R.string.profile_borders_header), style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = p.equippedBorder == null,
                    onClick = { onEquip(null) },
                    label = { Text(stringResource(R.string.profile_border_none)) },
                )
                if (!p.customBorderPath.isNullOrBlank()) {
                    FilterChip(
                        selected = isCustomBorder,
                        onClick = { onEquip(com.fuwanime.data.ProfileRepository.CUSTOM_BORDER_ID) },
                        label = { Text(stringResource(R.string.profile_border_custom)) },
                        leadingIcon = {
                            AvatarWithBorder(
                                border = null,
                                size = 24.dp,
                                reduceMotion = true,
                                avatarPath = p.customAvatarPath,
                                customBorderPath = p.customBorderPath,
                            )
                        },
                    )
                }
                ProfileRules.borders.forEach { b ->
                    val unlocked = b.id in p.unlockedBorders
                    FilterChip(
                        selected = p.equippedBorder == b.id,
                        onClick = { onEquip(b.id) },
                        enabled = unlocked,
                        label = { Text(stringResource(borderRes(b.id))) },
                        leadingIcon = {
                            if (unlocked) AvatarWithBorder(b, 24.dp, reduceMotion = true, avatarPath = p.customAvatarPath)
                            else Icon(Icons.Rounded.Lock, stringResource(R.string.profile_border_locked), Modifier.size(14.dp))
                        },
                    )
                }
            }
            FilledTonalButton(
                onClick = {
                    if (openingProfile) return@FilledTonalButton
                    openingProfile = true
                    scope.launch {
                        // Hide first so the sheet is gone before navigation; removing it mid-composition while
                        // still visible left the bottom sheet stuck on screen.
                        val hidden = try {
                            sheetState.hide()
                            true
                        } catch (ignored: Throwable) {
                            false
                        }
                        openingProfile = false
                        if (hidden) onOpenProfile()
                    }
                },
                enabled = !openingProfile,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.profile_open_full))
            }
        }
    }
}
