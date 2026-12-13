package com.fuwanime.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.data.isNewerRelease
import com.fuwanime.data.remote.GitHubRelease
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.desktop_update_available
import com.fuwanime.desktop.res.desktop_update_open
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.QuietPill
import org.jetbrains.compose.resources.stringResource

/** A newer release than this build, or null. Only an https link to the project's own GitHub page is ever offered. */
data class Update(val version: String, val url: String)

fun updateFor(latest: GitHubRelease?, currentVersion: String, enabled: Boolean, repo: String): Update? {
    if (!enabled || latest == null || latest.tagName.isBlank()) return null
    if (!isNewerRelease(latest.tagName, "v${currentVersion.substringBefore('-')}")) return null
    val page = "https://github.com/$repo/releases/tag/${latest.tagName}"
    // The link is built here, not taken from the response, so a tampered answer cannot send the user elsewhere.
    return Update(latest.tagName.removePrefix("v"), page).takeIf { Regex("""v[0-9A-Za-z.\-]+""").matches(latest.tagName) }
}

/** Shown on Home only when an update exists. No auto-install: it opens the download page. */
@Composable
fun UpdateNotice(update: Update, onOpen: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Fuwa.card).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(Res.string.desktop_update_available, update.version), color = Fuwa.text, fontSize = 14.sp, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        QuietPill(stringResource(Res.string.desktop_update_open), onPanel = true) { onOpen(update.url) }
    }
}

fun openInBrowser(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}
