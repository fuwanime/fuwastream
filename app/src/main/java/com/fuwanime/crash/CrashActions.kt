package com.fuwanime.crash

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.fuwanime.R

private const val ISSUE_TITLE = "Crash report"

fun shareCrashReport(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Opens a pre-filled GitHub issue; an overlong report goes to the clipboard instead of the URL. */
fun openIssue(context: Context, report: String?) {
    val link = IssueUrl.build(ISSUE_TITLE, report?.let { "```\n$it" }.orEmpty(), deviceInfo(), if (report != null) "\n```" else "")
    if (link.truncated) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("report", link.fullBody))
        Toast.makeText(context, R.string.crash_copied, Toast.LENGTH_LONG).show()
    }
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
