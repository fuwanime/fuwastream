package com.fuwanime.crash

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.fuwanime.R

/** Shown once after a crash; every button and a dismissal call [onSeen] so it never reappears. */
@Composable
fun CrashReportDialog(report: String, onSeen: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onSeen,
        title = { Text(stringResource(R.string.crash_title)) },
        text = { Text(stringResource(R.string.crash_body)) },
        confirmButton = {
            TextButton(onClick = { shareCrashReport(context, report); onSeen() }) { Text(stringResource(R.string.crash_share)) }
        },
        dismissButton = {
            TextButton(onClick = { openIssue(context, report); onSeen() }) { Text(stringResource(R.string.crash_open_issue)) }
            TextButton(onClick = onSeen) { Text(stringResource(R.string.crash_dismiss)) }
        },
    )
}
