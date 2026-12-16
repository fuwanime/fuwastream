package com.fuwanime.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fuwanime.data.isNewerRelease
import com.fuwanime.data.remote.GitHubRelease
import com.fuwanime.desktop.res.Res
import com.fuwanime.desktop.res.desktop_update_available
import com.fuwanime.desktop.res.desktop_update_open
import com.fuwanime.desktop.theme.Fuwa
import com.fuwanime.desktop.ui.PrimaryPill
import org.jetbrains.compose.resources.stringResource

/** A newer release than this build, or null. Only an https link to the project's own GitHub page is ever offered. */
data class Update(val version: String, val url: String)

fun updateFor(latest: GitHubRelease?, currentVersion: String, enabled: Boolean, repo: String): Update? {
    if (!enabled || latest == null || latest.tagName.isBlank()) return null
    if (!isNewerRelease(latest.tagName, "v${currentVersion.substringBefore('-')}")) return null
    val page = "https://github.com/$repo/releases/tag/${latest.tagName}"
    return Update(latest.tagName.removePrefix("v"), page).takeIf { Regex("""v[0-9A-Za-z.\-]+""").matches(latest.tagName) }
}

/** Shown on Home only when an update exists. No auto-install: it opens the download page. */
@Composable
fun UpdateNotice(update: Update, onOpen: (String) -> Unit) {
    val shape = RoundedCornerShape(Fuwa.radiusMd)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Fuwa.lavenderDim)
            .border(1.dp, Fuwa.lavender.copy(alpha = 0.5f), shape)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(Res.string.desktop_update_available, update.version),
            color = Fuwa.text,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        PrimaryPill(stringResource(Res.string.desktop_update_open)) { onOpen(update.url) }
    }
}

fun openInBrowser(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}
