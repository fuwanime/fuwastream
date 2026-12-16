package com.fuwanime.desktop.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.account_action_login
import com.fuwanime.desktop.res.account_action_logout
import com.fuwanime.desktop.res.account_action_register
import com.fuwanime.desktop.res.account_action_sync_now
import com.fuwanime.desktop.res.account_field_email_optional
import com.fuwanime.desktop.res.account_field_identifier
import com.fuwanime.desktop.res.account_field_password
import com.fuwanime.desktop.res.account_field_username
import com.fuwanime.desktop.res.account_gate_subtitle
import com.fuwanime.desktop.res.account_section_title
import com.fuwanime.desktop.res.account_tab_login
import com.fuwanime.desktop.res.account_tab_register
import com.fuwanime.desktop.res.desktop_auto_next
import com.fuwanime.desktop.res.desktop_backup_desc
import com.fuwanime.desktop.res.desktop_credits
import com.fuwanime.desktop.res.desktop_export
import com.fuwanime.desktop.res.desktop_hide_mature_desc
import com.fuwanime.desktop.res.desktop_import
import com.fuwanime.desktop.res.desktop_lang_en
import com.fuwanime.desktop.res.desktop_lang_id
import com.fuwanime.desktop.res.desktop_lang_ms
import com.fuwanime.desktop.res.desktop_lang_zh
import com.fuwanime.desktop.res.desktop_licenses
import com.fuwanime.desktop.res.desktop_move_down
import com.fuwanime.desktop.res.desktop_move_up
import com.fuwanime.desktop.res.desktop_quality
import com.fuwanime.desktop.res.desktop_quality_best
import com.fuwanime.desktop.res.desktop_section_content
import com.fuwanime.desktop.res.desktop_section_data
import com.fuwanime.desktop.res.desktop_section_display
import com.fuwanime.desktop.res.desktop_section_player
import com.fuwanime.desktop.res.mine_about_title
import com.fuwanime.desktop.res.mine_clear_history
import com.fuwanime.desktop.res.mine_clear_history_body
import com.fuwanime.desktop.res.mine_hide_mature
import com.fuwanime.desktop.res.mine_language
import com.fuwanime.desktop.res.mine_language_system
import com.fuwanime.desktop.res.mine_source_order
import com.fuwanime.desktop.res.mine_source_order_desc
import com.fuwanime.desktop.res.mine_source_order_reset
import com.fuwanime.desktop.res.mine_version
import com.fuwanime.desktop.store.QUALITY_BEST
import com.fuwanime.desktop.store.QUALITY_CHOICES
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.QuietPill
import com.fuwanime.desktop.ui.sourceName
import org.jetbrains.compose.resources.stringResource

data class AccountView(
    val username: String? = null,
    val email: String? = null,
    val syncStatusText: String = "",
    val syncing: Boolean = false,
    val error: String? = null,
    val recoveryCode: String? = null,
)

/** Everything the settings screen shows, as plain values. */
data class SettingsView(
    val quality: Int = QUALITY_BEST,
    val order: List<String> = listOf("od", "kr", "ak"),
    val autoPlayNext: Boolean = true,
    val hideMature: Boolean = true,
    val language: String = "",
    val version: String = "",
    /** The outcome of the last import or export, shown under the Data buttons. */
    val notice: String? = null,
    val account: AccountView = AccountView(),
)

class SettingsActions(
    val onQuality: (Int) -> Unit = {},
    val onOrder: (List<String>) -> Unit = {},
    val onResetOrder: () -> Unit = {},
    val onAutoPlayNext: (Boolean) -> Unit = {},
    val onHideMature: (Boolean) -> Unit = {},
    val onLanguage: (String) -> Unit = {},
    val onExport: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onClearHistory: () -> Unit = {},
    val onAccountLogin: (String, String) -> Unit = { _, _ -> },
    val onAccountRegister: (String, String, String) -> Unit = { _, _, _ -> },
    val onAccountSync: () -> Unit = {},
    val onAccountLogout: () -> Unit = {},
    val onDismissRecoveryCode: () -> Unit = {},
)

/** [order] with the item at [index] moved one place up or down; unchanged at the ends. */
fun moved(order: List<String>, index: Int, up: Boolean): List<String> {
    val to = if (up) index - 1 else index + 1
    if (index !in order.indices || to !in order.indices) return order
    return order.toMutableList().apply { add(to, removeAt(index)) }
}

/** Two columns per section: what it is on the left, its controls in a panel on the right. */
@Composable
fun SettingsContent(view: SettingsView, actions: SettingsActions = SettingsActions(), listState: LazyListState = rememberLazyListState()) {
    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item {
            Section(stringResource(Res.string.desktop_section_player), stringResource(Res.string.mine_source_order_desc)) {
                Field(stringResource(Res.string.desktop_quality)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QUALITY_CHOICES.forEach { q -> QuietPill(if (q == QUALITY_BEST) stringResource(Res.string.desktop_quality_best) else "${q}p", selected = view.quality == q, onPanel = true) { actions.onQuality(q) } }
                    }
                }
                Field(stringResource(Res.string.mine_source_order)) {
                    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        view.order.forEachIndexed { i, id ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("${i + 1}. ${sourceName(id) ?: id}", color = Fuwa.text, fontSize = 14.sp, modifier = Modifier.width(160.dp), style = MaterialTheme.typography.bodyMedium)
                                Link(stringResource(Res.string.desktop_move_up), enabled = i > 0) { actions.onOrder(moved(view.order, i, up = true)) }
                                Link(stringResource(Res.string.desktop_move_down), enabled = i < view.order.lastIndex) { actions.onOrder(moved(view.order, i, up = false)) }
                            }
                        }
                        Link(stringResource(Res.string.mine_source_order_reset), onClick = actions.onResetOrder)
                    }
                }
                Toggle(stringResource(Res.string.desktop_auto_next), view.autoPlayNext, actions.onAutoPlayNext)
            }
        }
        item {
            Section(stringResource(Res.string.desktop_section_content), stringResource(Res.string.desktop_hide_mature_desc)) {
                Toggle(stringResource(Res.string.mine_hide_mature), view.hideMature, actions.onHideMature)
            }
        }
        item {
            Section(stringResource(Res.string.desktop_section_display), "") {
                Field(stringResource(Res.string.mine_language)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "" to stringResource(Res.string.mine_language_system), "id" to stringResource(Res.string.desktop_lang_id), "en" to stringResource(Res.string.desktop_lang_en),
                            "ms" to stringResource(Res.string.desktop_lang_ms), "zh-CN" to stringResource(Res.string.desktop_lang_zh),
                        ).forEach { (tag, label) -> QuietPill(label, selected = view.language == tag, onPanel = true) { actions.onLanguage(tag) } }
                    }
                }
            }
        }
        item {
            Section(stringResource(Res.string.account_section_title), stringResource(Res.string.account_gate_subtitle)) {
                val acc = view.account
                if (acc.username != null) {
                    val header = if (!acc.email.isNullOrBlank()) "${acc.username} (${acc.email})" else acc.username
                    Text(header, color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (acc.syncStatusText.isNotBlank()) {
                        Text(acc.syncStatusText, color = Fuwa.text2, fontSize = 13.sp)
                    }
                    if (acc.recoveryCode != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(acc.recoveryCode, color = Fuwa.text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            QuietPill("OK", onPanel = true, onClick = actions.onDismissRecoveryCode)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuietPill(stringResource(Res.string.account_action_sync_now), selected = acc.syncing, onPanel = true, onClick = actions.onAccountSync)
                        QuietPill(stringResource(Res.string.account_action_logout), onPanel = true, onClick = actions.onAccountLogout)
                    }
                } else {
                    var registerMode by remember { mutableStateOf(false) }
                    var identifier by remember { mutableStateOf("") }
                    var username by remember { mutableStateOf("") }
                    var email by remember { mutableStateOf("") }
                    var password by remember { mutableStateOf("") }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuietPill(stringResource(Res.string.account_tab_login), selected = !registerMode, onPanel = true) { registerMode = false }
                        QuietPill(stringResource(Res.string.account_tab_register), selected = registerMode, onPanel = true) { registerMode = true }
                    }
                    if (acc.error != null) {
                        Text(acc.error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                    if (registerMode) {
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text(stringResource(Res.string.account_field_username)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text(stringResource(Res.string.account_field_email_optional)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    } else {
                        OutlinedTextField(value = identifier, onValueChange = { identifier = it }, label = { Text(stringResource(Res.string.account_field_identifier)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(Res.string.account_field_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    QuietPill(
                        label = stringResource(if (registerMode) Res.string.account_action_register else Res.string.account_action_login),
                        selected = acc.syncing,
                        onPanel = true,
                    ) {
                        if (registerMode) actions.onAccountRegister(username.trim(), email.trim(), password)
                        else actions.onAccountLogin(identifier.trim(), password)
                    }
                }
            }
        }
        item {
            Section(stringResource(Res.string.desktop_section_data), stringResource(Res.string.desktop_backup_desc)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuietPill(stringResource(Res.string.desktop_export), onPanel = true, onClick = actions.onExport)
                    QuietPill(stringResource(Res.string.desktop_import), onPanel = true, onClick = actions.onImport)
                }
                if (view.notice != null) Text(view.notice, color = Fuwa.text, fontSize = 14.sp, style = MaterialTheme.typography.bodyMedium)
                Field(stringResource(Res.string.mine_clear_history_body)) { QuietPill(stringResource(Res.string.mine_clear_history), onPanel = true, onClick = actions.onClearHistory) }
            }
        }
        item {
            // The About panel is one of the three places the gradient is allowed.
            Section(stringResource(Res.string.mine_about_title), "", gradient = true) {
                Text(stringResource(Res.string.mine_version, view.version), color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(Res.string.desktop_credits), color = Fuwa.text2, fontSize = 14.sp, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(Res.string.desktop_licenses), color = Fuwa.meta, fontSize = 13.sp, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Section(title: String, description: String, gradient: Boolean = false, content: @Composable () -> Unit) {
    Centered {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            androidx.compose.foundation.layout.Column(Modifier.width(360.dp).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, color = Fuwa.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, style = MaterialTheme.typography.titleMedium)
                if (description.isNotBlank()) Text(description, color = Fuwa.meta, fontSize = 14.sp, lineHeight = 20.sp, style = MaterialTheme.typography.bodyMedium)
            }
            androidx.compose.foundation.layout.Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).then(if (gradient) Modifier.background(Fuwa.gradientTop) else Modifier.background(Fuwa.card)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) { content() }
        }
    }
}

@Composable
private fun Field(label: String, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Fuwa.text2, fontWeight = FontWeight.Medium, fontSize = 14.sp, style = MaterialTheme.typography.bodyMedium)
        content()
    }
}

/** A switch row: the title on the left, a 28x16 toggle on the right; its state is told by position and lightness. */
@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Fuwa.text, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Box(Modifier.width(28.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Fuwa.text else Fuwa.nested), contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.padding(2.dp).width(12.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(if (on) Fuwa.ground else Fuwa.meta))
        }
    }
}

@Composable
private fun Link(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(text, color = if (enabled) Fuwa.text else Fuwa.nested, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(vertical = 4.dp))
}
