package com.fuwanime.desktop.shell

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.account_tab_login
import com.fuwanime.desktop.res.common_tab_explore
import com.fuwanime.desktop.res.common_tab_home
import com.fuwanime.desktop.res.common_tab_library
import com.fuwanime.desktop.res.common_tab_schedule
import com.fuwanime.desktop.res.mine_settings
import com.fuwanime.desktop.res.system_shortcut_search_long
import com.fuwanime.desktop.theme.Fuwa
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.skia.Image as SkiaImage

private val LINKS: List<Pair<Screen, StringResource>> = listOf(
    Screen.Home to Res.string.common_tab_home,
    Screen.Explore to Res.string.common_tab_explore,
    Screen.Schedule to Res.string.common_tab_schedule,
    Screen.Library to Res.string.common_tab_library,
)

/** 60dp Obsidian top bar matching Android v4.2 branding, clear active nav markers, search field, and account access. */
@Composable
fun TopBar(
    active: Screen,
    scrolled: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onOpen: (Screen) -> Unit,
    accountUsername: String? = null,
) {
    val brandIcon = remember {
        runCatching {
            val stream = object {}.javaClass.getResourceAsStream("/fuwastream-icon.png")
            stream?.use { SkiaImage.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }
        }.getOrNull()
    }
    Column(Modifier.fillMaxWidth().background(Fuwa.ground)) {
        Box(Modifier.fillMaxWidth().height(Fuwa.topBar), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = Fuwa.column).fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onOpen(Screen.Home) },
                ) {
                    if (brandIcon != null) {
                        Image(
                            bitmap = brandIcon,
                            contentDescription = "FuwaStream",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, Fuwa.lavender, CircleShape),
                        )
                    }
                    Row {
                        Text("Fuwa", color = Fuwa.lavender, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = (-0.4).sp, style = MaterialTheme.typography.titleMedium)
                        Text("Stream", color = Fuwa.text, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, letterSpacing = (-0.4).sp, style = MaterialTheme.typography.titleMedium)
                    }
                }
                Spacer(Modifier.width(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    LINKS.forEach { (screen, label) -> NavLink(stringResource(label), active == screen) { onOpen(screen) } }
                }
                Spacer(Modifier.weight(1f))
                SearchField(query, onQuery)
                Spacer(Modifier.width(12.dp))
                AccountButton(
                    username = accountUsername,
                    active = active == Screen.Settings,
                    onClick = { onOpen(Screen.Settings) },
                )
                Spacer(Modifier.width(6.dp))
                NavLink(stringResource(Res.string.mine_settings), active == Screen.Settings) { onOpen(Screen.Settings) }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (scrolled) Fuwa.borderStrong else Fuwa.rule))
    }
}

/** Active destination marked by shape, border, weight, and color (not color lightness alone). */
@Composable
private fun NavLink(label: String, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Fuwa.radiusSm)
    val bg = when {
        active -> Fuwa.lavenderDim
        hovered -> Fuwa.card
        else -> Fuwa.ground
    }
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(bg)
            .then(if (active) Modifier.border(1.dp, Fuwa.lavender.copy(alpha = 0.45f), shape) else Modifier)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (active) Fuwa.lavender else if (hovered) Fuwa.text else Fuwa.navIdle,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 13.5.sp,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun AccountButton(username: String?, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(Fuwa.radiusSm)
    val signedIn = !username.isNullOrBlank()
    val label = if (signedIn) "@$username" else stringResource(Res.string.account_tab_login)
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(if (hovered) Fuwa.hover else Fuwa.card)
            .border(1.dp, if (signedIn || active) Fuwa.lavender.copy(alpha = 0.5f) else Fuwa.border, shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (signedIn) {
            // Marks real signed-in sync state.
            Box(Modifier.size(7.dp).clip(CircleShape).background(Fuwa.lavender))
        }
        Text(
            label,
            color = if (signedIn) Fuwa.text else Fuwa.text2,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .width(264.dp)
            .height(36.dp)
            .clip(shape)
            .background(Fuwa.card)
            .border(1.dp, if (focused) Fuwa.lavender else Fuwa.border, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(stringResource(Res.string.system_shortcut_search_long), color = Fuwa.meta, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                interactionSource = interaction,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Fuwa.text, fontSize = 13.5.sp),
                cursorBrush = SolidColor(Fuwa.lavender),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Text(
                "×",
                color = Fuwa.text2,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onQuery("") }
                    .padding(horizontal = 2.dp),
            )
        }
    }
}
