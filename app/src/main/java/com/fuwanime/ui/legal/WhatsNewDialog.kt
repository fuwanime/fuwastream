package com.fuwanime.ui.legal

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.fuwanime.BuildConfig
import com.fuwanime.R

/** Short bullet list of this release, bundled as a string resource (no network, no rate limit). */
@Composable
fun WhatsNewDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.whats_new_title, BuildConfig.VERSION_NAME)) },
        text = { Text(stringResource(R.string.whats_new_body_3_7_0)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.mine_close)) } },
    )
}
