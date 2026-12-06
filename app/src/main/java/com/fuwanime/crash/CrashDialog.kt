package com.fuwanime.crash

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        text = {
            Column {
                Text(stringResource(R.string.crash_body))
                // The user sees exactly what Share / Open issue sends.
                SelectionContainer {
                    Text(
                        report,
                        modifier = Modifier.padding(top = 12.dp).heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { shareCrashReport(context, report); onSeen() }) { Text(stringResource(R.string.crash_share)) }
        },
        dismissButton = {
            TextButton(onClick = { openIssue(context, report); onSeen() }) { Text(stringResource(R.string.crash_open_issue)) }
            TextButton(onClick = onSeen) { Text(stringResource(R.string.crash_dismiss)) }
        },
    )
}
