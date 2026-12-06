package com.fuwanime.ui.legal

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fuwanime.R
import com.fuwanime.data.backup.BackupWorker
import com.fuwanime.data.local.SettingsStore
import com.fuwanime.ui.settings.folderName
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Shown once on a fresh install, after the age gate: content preference, backup folder, notifications.
 * Every step can be skipped; step 3 owns the notification permission request, so it is asked once.
 */
@Composable
fun FirstRunScreen(store: SettingsStore, onFinish: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(0) }
    val state = FirstRunState(step)
    var hideMature by rememberSaveable { mutableStateOf(true) }
    var backupFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var backupFailed by rememberSaveable { mutableStateOf(false) }
    fun notifyGranted() = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    var notifications by remember { mutableStateOf(notifyGranted()) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Same path as Settings: keep access across reboots or the daily worker loses the folder.
        val granted = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.isSuccess
        backupFailed = !granted
        if (!granted) return@rememberLauncherForActivityResult
        backupFolder = uri.toString()
        scope.launch {
            store.setBackupTree(uri.toString())
            if (store.backup.first().auto) BackupWorker.schedule(context)
        }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifications = it }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 40.dp)) {
            Text(
                stringResource(R.string.firstrun_step_counter, step + 1, FirstRunState.STEPS),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(listOf(R.string.firstrun_step_content, R.string.firstrun_step_backup, R.string.firstrun_step_notify)[step]),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (step) {
                    0 -> {
                        Text(stringResource(R.string.firstrun_content_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.mine_hide_mature), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Switch(checked = hideMature, onCheckedChange = { hideMature = it })
                        }
                    }
                    1 -> {
                        Text(stringResource(R.string.firstrun_backup_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { pickFolder.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.firstrun_backup_pick))
                        }
                        backupFolder?.let { Text(stringResource(R.string.firstrun_backup_picked, folderName(context.resources, Uri.parse(it)))) }
                        if (backupFailed) Text(stringResource(R.string.mine_backup_folder_unusable), color = MaterialTheme.colorScheme.error)
                    }
                    else -> {
                        Text(stringResource(R.string.firstrun_notify_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        when {
                            Build.VERSION.SDK_INT < 33 -> Text(stringResource(R.string.firstrun_notify_not_needed))
                            notifications -> Text(stringResource(R.string.firstrun_notify_granted))
                            else -> OutlinedButton(
                                onClick = { askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.firstrun_notify_allow)) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (step > 0) TextButton(onClick = { step = state.back().step }) { Text(stringResource(R.string.mine_back)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { if (state.isLast) onFinish() else step = state.next().step }) { Text(stringResource(R.string.firstrun_skip)) }
                Spacer(Modifier.padding(4.dp))
                Button(onClick = {
                    if (step == 0) scope.launch { store.setHideMature(hideMature) }
                    if (state.isLast) onFinish() else step = state.next().step
                }) { Text(stringResource(if (state.isLast) R.string.firstrun_done else R.string.firstrun_next)) }
            }
        }
    }
}
