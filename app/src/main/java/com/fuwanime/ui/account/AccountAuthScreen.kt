package com.fuwanime.ui.account

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fuwanime.FuwaApp
import com.fuwanime.R
import com.fuwanime.data.account.AccountAuthState
import com.fuwanime.data.account.AccountAutoSync
import com.fuwanime.data.account.AccountResult
import com.fuwanime.data.account.AccountSyncWorker
import com.fuwanime.data.account.AccountUser
import com.fuwanime.data.account.SessionInfo
import com.fuwanime.data.account.SyncState
import com.fuwanime.data.account.UsernameIssue
import com.fuwanime.data.account.usernameCooldownRemainingMs
import com.fuwanime.data.account.usernameIssue
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountAuthScreen(
    onAuthenticated: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as FuwaApp).container
    val scope = rememberCoroutineScope()

    var isRegister by rememberSaveable { mutableStateOf(false) }
    var identifier by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var pendingRecoveryCode by rememberSaveable { mutableStateOf<String?>(null) }
    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    var resetResultCode by rememberSaveable { mutableStateOf<String?>(null) }

    val authState by container.accountAuthStore.state.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(authState, pendingRecoveryCode) {
        if (authState != null && pendingRecoveryCode == null && !busy) {
            onAuthenticated()
        }
    }

    val emptyErr = stringResource(R.string.account_err_empty)
    val shortPwErr = stringResource(R.string.account_err_password_short)

    fun submit() {
        if (busy) return
        errorMsg = null
        if (isRegister) {
            if (username.isBlank() || password.isBlank()) {
                errorMsg = emptyErr
                return
            }
            if (password.length < 8) {
                errorMsg = shortPwErr
                return
            }
        } else {
            if (identifier.isBlank() || password.isBlank()) {
                errorMsg = emptyErr
                return
            }
        }

        busy = true
        scope.launch {
            if (isRegister) {
                val res = container.accountSyncRepository.registerAndSync(
                    username = username.trim(),
                    email = email.trim().takeIf { it.isNotEmpty() },
                    password = password,
                )
                busy = false
                when (res) {
                    is AccountResult.Ok -> {
                        AccountSyncWorker.schedulePeriodic(context)
                        val code = res.data.recoveryCode
                        if (!code.isNullOrBlank()) {
                            pendingRecoveryCode = code
                        } else {
                            onAuthenticated()
                        }
                    }
                    is AccountResult.Error -> errorMsg = res.message
                }
            } else {
                val res = container.accountSyncRepository.loginAndSync(
                    identifier = identifier.trim(),
                    password = password,
                )
                busy = false
                when (res) {
                    is AccountResult.Ok -> {
                        AccountSyncWorker.schedulePeriodic(context)
                        onAuthenticated()
                    }
                    is AccountResult.Error -> errorMsg = res.message
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .systemBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Hero icon badge
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.secondaryContainer,
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(36.dp),
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.account_gate_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.account_gate_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                // Mode Switcher (Login / Register)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !isRegister,
                        onClick = { isRegister = false; errorMsg = null },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        enabled = !busy,
                    ) {
                        Text(stringResource(R.string.account_tab_login))
                    }
                    SegmentedButton(
                        selected = isRegister,
                        onClick = { isRegister = true; errorMsg = null },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        enabled = !busy,
                    ) {
                        Text(stringResource(R.string.account_tab_register))
                    }
                }

                // Form Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AnimatedVisibility(visible = errorMsg != null) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = errorMsg.orEmpty(),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }

                        if (isRegister) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it; errorMsg = null },
                                label = { Text(stringResource(R.string.account_field_username)) },
                                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                singleLine = true,
                                enabled = !busy,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it; errorMsg = null },
                                label = { Text(stringResource(R.string.account_field_email_optional)) },
                                leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                                singleLine = true,
                                enabled = !busy,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next,
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            OutlinedTextField(
                                value = identifier,
                                onValueChange = { identifier = it; errorMsg = null },
                                label = { Text(stringResource(R.string.account_field_identifier)) },
                                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                singleLine = true,
                                enabled = !busy,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; errorMsg = null },
                            label = { Text(stringResource(R.string.account_field_password)) },
                            supportingText = if (isRegister) {
                                { Text(stringResource(R.string.account_password_hint)) }
                            } else null,
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null,
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            enabled = !busy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = ::submit,
                            enabled = !busy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                Text(
                                    text = stringResource(
                                        if (isRegister) R.string.account_action_register else R.string.account_action_login,
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val url = container.accountApiClient.googleStartUrl()
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse(url),
                                        ),
                                    )
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.account_action_google_login),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (!isRegister) {
                            TextButton(
                                onClick = { showResetDialog = true },
                                enabled = !busy,
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text(stringResource(R.string.account_forgot_password))
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.account_register_privacy_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // Benefit hints
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BenefitRow(Icons.Rounded.CloudDone, stringResource(R.string.account_benefit_sync))
                    BenefitRow(Icons.Rounded.AutoAwesome, stringResource(R.string.account_benefit_xp))
                }
            }
        }
    }

    pendingRecoveryCode?.let { code ->
        RecoveryCodeDialog(
            code = code,
            bodyText = stringResource(R.string.account_recovery_body),
            onConfirmSaved = {
                pendingRecoveryCode = null
                onAuthenticated()
            },
        )
    }

    if (showResetDialog) {
        ResetPasswordDialog(
            initialIdentifier = identifier,
            onDismiss = { showResetDialog = false },
            onResetSuccess = { newCode ->
                showResetDialog = false
                resetResultCode = newCode
            },
        )
    }

    resetResultCode?.let { code ->
        RecoveryCodeDialog(
            code = code,
            bodyText = stringResource(R.string.account_password_reset_done),
            onConfirmSaved = { resetResultCode = null },
        )
    }
}

@Composable
private fun BenefitRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(horizontal = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The account is optional: signed out, Profile only offers the way in. */
@Composable
private fun SignedOutCard(modifier: Modifier) {
    var showLogin by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.account_section_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.account_gate_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(onClick = { showLogin = true }) { Text(stringResource(R.string.account_tab_login)) }
        }
    }
    if (showLogin) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showLogin = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box {
                AccountAuthScreen(onAuthenticated = { showLogin = false })
                TextButton(onClick = { showLogin = false }, modifier = Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(8.dp)) {
                    Text(stringResource(R.string.watch_close))
                }
            }
        }
    }
}

/** Off, hourly or daily background sync; the choice stays on this device. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoSyncPicker() {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(AccountSyncWorker.autoSync(context)) }
    Text(stringResource(R.string.account_auto_sync_title), style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        AccountAutoSync.entries.forEachIndexed { i, option ->
            SegmentedButton(
                selected = mode == option,
                onClick = {
                    mode = option
                    AccountSyncWorker.setAutoSync(context, option)
                },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = AccountAutoSync.entries.size),
            ) {
                Text(
                    stringResource(
                        when (option) {
                            AccountAutoSync.OFF -> R.string.account_auto_sync_off
                            AccountAutoSync.HOURLY -> R.string.account_auto_sync_hourly
                            AccountAutoSync.DAILY -> R.string.account_auto_sync_daily
                        },
                    ),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountManageCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = (context.applicationContext as FuwaApp).container
    val auth by container.accountAuthStore.state.collectAsStateWithLifecycle()
    val syncState by container.accountSyncRepository.syncState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var showDevices by remember { mutableStateOf(false) }
    var sessions by remember { mutableStateOf<List<SessionInfo>>(emptyList()) }
    var loadingSessions by remember { mutableStateOf(false) }
    var showChangePassword by rememberSaveable { mutableStateOf(false) }
    var showChangeUsername by rememberSaveable { mutableStateOf(false) }
    var showRegenRecovery by rememberSaveable { mutableStateOf(false) }
    var regeneratedCode by rememberSaveable { mutableStateOf<String?>(null) }
    var showDeleteAccount by rememberSaveable { mutableStateOf(false) }

    val currentAuth: AccountAuthState = auth ?: run {
        SignedOutCard(modifier)
        return
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentAuth.user.username,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!currentAuth.user.email.isNullOrBlank()) {
                        Text(
                            text = currentAuth.user.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        showDevices = true
                        loadingSessions = true
                        scope.launch {
                            val res = container.accountApiClient.sessions()
                            if (res is AccountResult.Ok) sessions = res.data
                            loadingSessions = false
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Devices, contentDescription = stringResource(R.string.account_devices_title))
                }
            }

            val syncLabel = when (val s = syncState) {
                SyncState.Syncing -> stringResource(R.string.account_status_syncing)
                is SyncState.Error -> s.message
                is SyncState.Success -> "${stringResource(R.string.account_status_synced)} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.syncedAt))}"
                SyncState.Idle -> if (currentAuth.lastSyncedAt > 0L) {
                    "${stringResource(R.string.account_status_synced)} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(currentAuth.lastSyncedAt))}"
                } else {
                    stringResource(R.string.account_status_never)
                }
            }

            Text(
                text = syncLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (syncState is SyncState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                // appScope: leaving the screen must not cut a running sync short.
                onClick = { container.appScope.launch { container.accountSyncRepository.syncNow() } },
                enabled = syncState != SyncState.Syncing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.account_action_sync_now))
            }
            AutoSyncPicker()

            OutlinedButton(
                onClick = { scope.launch { container.accountSyncRepository.logout() } },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.account_action_logout))
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = { showChangePassword = true }) {
                    Text(stringResource(R.string.account_action_change_password))
                }
                TextButton(onClick = { showChangeUsername = true }) {
                    Text(stringResource(R.string.account_action_change_username))
                }
                TextButton(onClick = { showRegenRecovery = true }) {
                    Text(stringResource(R.string.account_action_regen_recovery))
                }
                TextButton(
                    onClick = { showDeleteAccount = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.account_action_delete))
                }
            }
        }
    }

    if (showDevices) {
        ModalBottomSheet(onDismissRequest = { showDevices = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.account_devices_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (loadingSessions) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                } else {
                    sessions.forEach { session ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(session.deviceName, fontWeight = FontWeight.Medium)
                                val sub = if (session.current) stringResource(R.string.account_device_current)
                                else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(session.lastActiveAt))
                                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!session.current) {
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            if (container.accountApiClient.revokeSession(session.id) is AccountResult.Ok) {
                                                sessions = sessions.filterNot { it.id == session.id }
                                            }
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.account_device_revoke))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showChangePassword) {
        ChangePasswordDialog(
            onDismiss = { showChangePassword = false },
            onChanged = {
                showChangePassword = false
                Toast.makeText(context, context.getString(R.string.account_password_changed), Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (showChangeUsername) {
        ChangeUsernameDialog(
            user = currentAuth.user,
            onDismiss = { showChangeUsername = false },
            onChanged = { user ->
                container.accountAuthStore.updateUser(user)
                showChangeUsername = false
                Toast.makeText(context, context.getString(R.string.account_username_changed), Toast.LENGTH_SHORT).show()
            },
        )
    }

    if (showRegenRecovery) {
        RegenerateRecoveryDialog(
            onDismiss = { showRegenRecovery = false },
            onGenerated = { code ->
                showRegenRecovery = false
                regeneratedCode = code
            },
        )
    }

    regeneratedCode?.let { code ->
        RecoveryCodeDialog(
            code = code,
            bodyText = stringResource(R.string.account_recovery_body),
            onConfirmSaved = { regeneratedCode = null },
        )
    }

    if (showDeleteAccount) {
        DeleteAccountDialog(
            onDismiss = { showDeleteAccount = false },
            onDeleted = { showDeleteAccount = false },
        )
    }
}

@Composable
private fun RecoveryCodeDialog(
    code: String,
    bodyText: String,
    onConfirmSaved: () -> Unit,
) {
    val context = LocalContext.current
    val copiedMsg = stringResource(R.string.account_recovery_copied)
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.account_recovery_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(bodyText, style = MaterialTheme.typography.bodySmall)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = code,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("FuwaStream Recovery Code", code))
                    Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                },
            ) {
                Text(stringResource(R.string.account_recovery_copy))
            }
        },
        confirmButton = {
            Button(onClick = onConfirmSaved) {
                Text(stringResource(R.string.account_recovery_saved))
            }
        },
    )
}

@Composable
private fun ResetPasswordDialog(
    initialIdentifier: String,
    onDismiss: () -> Unit,
    onResetSuccess: (String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as FuwaApp).container
    val scope = rememberCoroutineScope()
    var identifier by rememberSaveable { mutableStateOf(initialIdentifier) }
    var recoveryCode by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val emptyErr = stringResource(R.string.account_err_empty)
    val shortPwErr = stringResource(R.string.account_err_password_short)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.account_reset_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = identifier,
                    onValueChange = { identifier = it; errorMsg = null },
                    label = { Text(stringResource(R.string.account_field_identifier)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = recoveryCode,
                    onValueChange = { recoveryCode = it; errorMsg = null },
                    label = { Text(stringResource(R.string.account_field_recovery_code)) },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it; errorMsg = null },
                    label = { Text(stringResource(R.string.account_field_new_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.watch_close)) }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    if (identifier.isBlank() || recoveryCode.isBlank() || newPassword.isBlank()) {
                        errorMsg = emptyErr; return@Button
                    }
                    if (newPassword.length < 8) {
                        errorMsg = shortPwErr; return@Button
                    }
                    busy = true
                    scope.launch {
                        val res = container.accountApiClient.resetPassword(
                            identifier = identifier.trim(),
                            recoveryCode = recoveryCode.trim(),
                            newPassword = newPassword,
                        )
                        busy = false
                        when (res) {
                            is AccountResult.Ok -> onResetSuccess(res.data)
                            is AccountResult.Error -> errorMsg = res.message
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.account_action_reset_password))
            }
        },
    )
}

@Composable
private fun ChangePasswordDialog(
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as FuwaApp).container
    val scope = rememberCoroutineScope()
    var currentPassword by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val emptyErr = stringResource(R.string.account_err_empty)
    val shortPwErr = stringResource(R.string.account_err_password_short)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.account_action_change_password)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it; errorMsg = null },
                    label = { Text(stringResource(R.string.account_field_current_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it; errorMsg = null },
                    label = { Text(stringResource(R.string.account_field_new_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.watch_close)) }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    if (currentPassword.isBlank() || newPassword.isBlank()) {
                        errorMsg = emptyErr; return@Button
                    }
                    if (newPassword.length < 8) {
                        errorMsg = shortPwErr; return@Button
                    }
                    busy = true
                    scope.launch {
                        val res = container.accountApiClient.changePassword(currentPassword, newPassword)
                        busy = false
                        when (res) {
                            is AccountResult.Ok -> onChanged()
                            is AccountResult.Error -> errorMsg = res.message
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.account_action_change_password))
            }
        },
    )
}

@Composable
private fun ChangeUsernameDialog(
    user: AccountUser,
    onDismiss: () -> Unit,
    onChanged: (AccountUser) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as FuwaApp).container
    val scope = rememberCoroutineScope()
    var username by rememberSaveable { mutableStateOf(user.username) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val coolingDown = usernameCooldownRemainingMs(user.usernameNextChangeAt, System.currentTimeMillis()) > 0L
    val cooldownDate = remember(user.usernameNextChangeAt) {
        user.usernameNextChangeAt?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) }
    }
    val lengthErr = stringResource(R.string.account_err_username_length)
    val charsErr = stringResource(R.string.account_err_username_chars)
    val sameErr = stringResource(R.string.account_err_username_same)
    val takenErr = stringResource(R.string.account_err_username_taken)
    val cooldownErr = stringResource(R.string.account_err_username_cooldown)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.account_username_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (coolingDown && cooldownDate != null) {
                    Text(
                        stringResource(R.string.account_username_cooldown_until, cooldownDate),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.take(32); errorMsg = null },
                    label = { Text(stringResource(R.string.account_username_field)) },
                    supportingText = { Text(stringResource(R.string.account_username_hint)) },
                    singleLine = true,
                    enabled = !busy && !coolingDown,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.watch_close)) }
        },
        confirmButton = {
            Button(
                enabled = !busy && !coolingDown,
                onClick = {
                    when (usernameIssue(username, user.username)) {
                        UsernameIssue.LENGTH -> {
                            errorMsg = lengthErr
                            return@Button
                        }
                        UsernameIssue.CHARS -> {
                            errorMsg = charsErr
                            return@Button
                        }
                        UsernameIssue.SAME -> {
                            errorMsg = sameErr
                            return@Button
                        }
                        null -> Unit
                    }
                    busy = true
                    scope.launch {
                        val res = container.accountApiClient.changeUsername(username.trim())
                        busy = false
                        when (res) {
                            is AccountResult.Ok -> onChanged(res.data)
                            is AccountResult.Error -> errorMsg = when (res.code) {
                                409 -> takenErr
                                429 -> cooldownErr
                                400 -> charsErr
                                else -> res.message
                            }
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.account_action_change_username))
            }
        },
    )
}

@Composable
private fun RegenerateRecoveryDialog(
    onDismiss: () -> Unit,
    onGenerated: (String) -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as FuwaApp).container
    val scope = rememberCoroutineScope()
    var password by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val emptyErr = stringResource(R.string.account_err_empty)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.account_action_regen_recovery)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMsg = null },
                    label = { Text(stringResource(R.string.account_field_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.watch_close)) }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    if (password.isBlank()) { errorMsg = emptyErr; return@Button }
                    busy = true
                    scope.launch {
                        val res = container.accountApiClient.regenerateRecoveryCode(password)
                        busy = false
                        when (res) {
                            is AccountResult.Ok -> onGenerated(res.data)
                            is AccountResult.Error -> errorMsg = res.message
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.account_action_regen_recovery))
            }
        },
    )
}

@Composable
private fun DeleteAccountDialog(
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val container = (context.applicationContext as FuwaApp).container
    val scope = rememberCoroutineScope()
    var password by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val emptyErr = stringResource(R.string.account_err_empty)

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.account_action_delete)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.account_delete_warning), style = MaterialTheme.typography.bodySmall)
                if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMsg = null },
                    label = { Text(stringResource(R.string.account_field_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.watch_close)) }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onClick = {
                    if (password.isBlank()) { errorMsg = emptyErr; return@Button }
                    busy = true
                    scope.launch {
                        val res = container.accountSyncRepository.deleteAccount(password)
                        busy = false
                        when (res) {
                            is AccountResult.Ok -> onDeleted()
                            is AccountResult.Error -> errorMsg = res.message
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.account_action_delete))
            }
        },
    )
}

