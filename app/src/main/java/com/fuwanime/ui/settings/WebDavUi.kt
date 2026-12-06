package com.fuwanime.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.data.backup.WebDavConfig
import com.fuwanime.data.backup.WebDavSync
import com.fuwanime.data.backup.WebDavSyncWorker
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Text for a WebDAV error code (see DavException). */
fun webDavErrorLabel(context: Context, code: String): String = when {
    code == "https" -> context.getString(R.string.webdav_err_https)
    code == "auth" -> context.getString(R.string.webdav_err_auth)
    code == "forbidden" -> context.getString(R.string.webdav_err_forbidden)
    code == "notfound" -> context.getString(R.string.webdav_err_notfound)
    code == "conflict" -> context.getString(R.string.webdav_err_conflict)
    code == "redirect" -> context.getString(R.string.webdav_err_redirect)
    code == "toolarge" -> context.getString(R.string.webdav_err_toolarge)
    code == "corrupt" -> context.getString(R.string.webdav_err_corrupt)
    code == "toonew" -> context.getString(R.string.webdav_err_toonew)
    else -> context.getString(R.string.webdav_err_other, code.substringAfter(':'))
}

/** Subtitle of the WebDAV row. */
fun webDavStatusLabel(context: Context, cfg: WebDavConfig): String = when {
    !cfg.configured -> context.getString(R.string.webdav_off)
    cfg.lastError != null -> webDavErrorLabel(context, cfg.lastError)
    cfg.lastMs != null -> context.getString(R.string.webdav_last, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(cfg.lastMs)))
    else -> context.getString(R.string.webdav_never)
}

@Composable
fun WebDavDialog(sync: WebDavSync, onDismiss: () -> Unit, onChanged: () -> Unit, say: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cfg by remember { mutableStateOf<WebDavConfig?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { cfg = withContext(Dispatchers.IO) { sync.store.load() } }
    val c = cfg ?: return

    // Edits stay in memory; one ordered write happens on close and before a sync (never per keystroke).
    fun save(next: WebDavConfig) { cfg = next }

    fun finish() {
        // ATOMIC + NonCancellable: the write still lands after the dialog leaves composition.
        scope.launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
            withContext(NonCancellable) { sync.store.update { c.copy(lastMs = it.lastMs, lastError = it.lastError) } }
        }
        if (c.periodic && c.configured) WebDavSyncWorker.schedule(context) else WebDavSyncWorker.cancel(context)
        onChanged()
        onDismiss()
    }

    fun run(block: suspend () -> String?, ok: Int) {
        busy = true
        scope.launch {
            // The fields must be on disk before the sync reads them.
            withContext(Dispatchers.IO) { sync.store.update { c.copy(lastMs = it.lastMs, lastError = it.lastError) } }
            val error = block()
            say(if (error == null) context.getString(ok) else webDavErrorLabel(context, error))
            busy = false
            onChanged()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) finish() },
        title = { Text(stringResource(R.string.webdav_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.webdav_disclosure), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(c.baseUrl, { save(c.copy(baseUrl = it)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.webdav_url)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(c.user, { save(c.copy(user = it)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.webdav_user)) }, singleLine = true)
                OutlinedTextField(c.password, { save(c.copy(password = it)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.webdav_password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                OutlinedTextField(c.folder, { save(c.copy(folder = it)) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.webdav_folder)) }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.webdav_sync_settings), Modifier.weight(1f))
                    Switch(c.syncSettings, { save(c.copy(syncSettings = it)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.webdav_periodic), Modifier.weight(1f))
                    Switch(c.periodic, { save(c.copy(periodic = it)) })
                }
                Text(stringResource(R.string.webdav_status, webDavStatusLabel(context, c)), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({ run({ sync.test(c) }, R.string.webdav_test_ok) }, enabled = !busy && c.configured) { Text(stringResource(R.string.webdav_test)) }
                    TextButton({ run({ sync.run() }, R.string.webdav_sync_ok) }, enabled = !busy && c.configured) { Text(stringResource(R.string.webdav_sync_now)) }
                }
            }
        },
        confirmButton = { TextButton(::finish, enabled = !busy) { Text(stringResource(R.string.mine_close)) } },
    )
}
