package com.fuwanime.desktop.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.common_tab_explore
import com.fuwanime.desktop.res.common_tab_home
import com.fuwanime.desktop.res.common_tab_library
import com.fuwanime.desktop.res.common_tab_schedule
import com.fuwanime.desktop.res.mine_settings
import com.fuwanime.desktop.res.system_shortcut_search_long
import com.fuwanime.desktop.theme.Fuwa
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val LINKS: List<Pair<Screen, StringResource>> = listOf(
    Screen.Home to Res.string.common_tab_home,
    Screen.Explore to Res.string.common_tab_explore,
    Screen.Schedule to Res.string.common_tab_schedule,
    Screen.Library to Res.string.common_tab_library,
)

/** 48px bar on the page ground; its content shares the page's centred column. The rule shows only while scrolled. */
@Composable
fun TopBar(active: Screen, scrolled: Boolean, query: String, onQuery: (String) -> Unit, onOpen: (Screen) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Fuwa.ground)) {
        Box(Modifier.fillMaxWidth().height(Fuwa.topBar), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = Fuwa.column).fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("fuwastream", color = Fuwa.text, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(32.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    LINKS.forEach { (screen, label) -> NavLink(stringResource(label), active == screen) { onOpen(screen) } }
                }
                Spacer(Modifier.weight(1f))
                SearchField(query, onQuery)
                Spacer(Modifier.width(24.dp))
                NavLink(stringResource(Res.string.mine_settings), active == Screen.Settings) { onOpen(Screen.Settings) }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(if (scrolled) Fuwa.rule else Fuwa.ground))
    }
}

/** Active is marked by the label's lightness alone: no pill, no underline, no accent. */
@Composable
private fun NavLink(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (active) Fuwa.text else Fuwa.navIdle,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(vertical = 8.dp),
    )
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    Box(
        Modifier.width(280.dp).height(Fuwa.control).clip(RoundedCornerShape(18.dp)).background(Fuwa.card).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (query.isEmpty()) Text(stringResource(Res.string.system_shortcut_search_long), color = Fuwa.meta, fontSize = 14.sp, style = MaterialTheme.typography.bodyMedium)
        BasicTextField(
            query, onQuery, singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Fuwa.text, fontSize = 14.sp),
            cursorBrush = SolidColor(Fuwa.text),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
