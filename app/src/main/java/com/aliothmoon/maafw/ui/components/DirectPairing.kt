package com.aliothmoon.maafw.ui.components

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.aliothmoon.maafw.ui.notification.PairingNotification
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.first
import com.aliothmoon.maafw.R
import com.aliothmoon.maafw.privileged.PrivilegedServiceState
import com.aliothmoon.maafw.privileged.direct.*
import com.aliothmoon.maafw.session.SessionUiState
import com.aliothmoon.maafw.theme.MaaDesignTokens

@Composable
internal fun DirectPairingRow(state: SessionUiState) {
    val status by DirectAccess.state.collectAsStateWithLifecycle()
    val connecting = state.privilegedService == PrivilegedServiceState.Connecting
    val connected = state.privilegedServiceConnected
    val locked = state.configurationLocked
    var open by rememberSaveable { mutableStateOf(false) }
    val summary = when {
        connected -> R.string.direct_connected
        status.busy || connecting -> R.string.direct_connecting
        status.paired -> R.string.direct_paired
        else -> R.string.direct_label
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(summary), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton({ open = true }, enabled = !locked) {
            Text(stringResource(if (status.paired) R.string.direct_edit else R.string.direct_open))
        }
    }
    if (open && !locked) {
        DirectDialog(status, state.privilegedService, onClose = { open = false })
    }
}

@Composable
internal fun DirectDialog(status: DirectStatus, service: PrivilegedServiceState, onClose: () -> Unit) {
    val context = LocalContext.current
    val stage by PairingService.state.collectAsStateWithLifecycle()
    val recovery by DirectRecovery.state.collectAsStateWithLifecycle()
    val connected = service == PrivilegedServiceState.Connected
    val working = status.busy || recovery.changing || service == PrivilegedServiceState.Connecting
    val busy = working || stage.active
    var renew by remember(status.paired) { mutableStateOf(false) }
    val pairing = !status.paired || renew
    var manual by remember(pairing) { mutableStateOf(false) }
    var forget by remember { mutableStateOf(false) }
    var confirmRecovery by remember(connected) { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var noSettings by remember { mutableStateOf(false) }
    var openWhenReady by remember { mutableStateOf(false) }
    var resumeConnection by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (resumeConnection) {
            resumeConnection = false
            if (status.paired && !busy && !connected && !pairing) DirectAccess.setup(null, "", null)
        }
    }
    val colors = MaterialTheme.colorScheme
    val space = MaaDesignTokens.Spacing
    fun openSettings(intent: Intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) {
        noSettings = runCatching { context.startActivity(intent) }.isFailure
    }

    fun start() {
        denied = false
        openWhenReady = true
        PairingService.begin(context)
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) start() else denied = true
    }
    LaunchedEffect(openWhenReady) {
        if (!openWhenReady) return@LaunchedEffect
        // Read the service itself: the lifecycle collector can still hold Idle on permission return.
        val ready = PairingService.state.first { it != PairingStage.Opening }
        openWhenReady = false
        if (ready == PairingStage.Code) openSettings()
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(
        securePolicy = SecureFlagPolicy.SecureOn, usePlatformDefaultWidth = false,
    )) {
        Surface(modifier = Modifier.padding(horizontal = space.lg, vertical = space.sm)
            .widthIn(max = 440.dp).fillMaxWidth().imePadding(), shape = MaterialTheme.shapes.medium) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(space.xl),
                verticalArrangement = Arrangement.spacedBy(space.md)) {
                Text(stringResource(when {
                    forget -> R.string.direct_forget_title
                    confirmRecovery -> R.string.recovery_confirm_title
                    else -> R.string.direct_title
                }),
                    style = MaterialTheme.typography.titleLarge)
                if (confirmRecovery && connected) {
                    Text(stringResource(R.string.recovery_consent), style = MaterialTheme.typography.bodyMedium)
                    Hint(R.string.recovery_scope)
                    MaaButton({
                        confirmRecovery = false
                        DirectAccess.configureRecovery(true)
                    }, Modifier.fillMaxWidth(), enabled = !busy) {
                        Text(stringResource(R.string.recovery_confirm))
                    }
                    TextButton({ confirmRecovery = false }, Modifier.align(Alignment.End)) {
                        Text(stringResource(R.string.direct_back))
                    }
                    return@Column
                }
                if (forget) {
                    Text(stringResource(R.string.direct_forget_body), style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ forget = false }) { Text(stringResource(R.string.direct_back)) }
                        TextButton({
                            DirectAccess.forget()
                            forget = false
                            renew = false
                        }) { Text(stringResource(R.string.direct_forget), color = colors.error) }
                    }
                    return@Column
                }
                if (connected) {
                    val retained by DirectSessionClient.retained.collectAsStateWithLifecycle()
                    Text(stringResource(R.string.direct_connected), style = MaterialTheme.typography.bodyMedium)
                    Hint(if (retained) R.string.direct_kept else R.string.direct_ui_only)
                    HorizontalDivider(thickness = MaaDesignTokens.Separator.thickness, color = colors.outlineVariant)
                    RecoveryControl(recovery, busy) { confirmRecovery = true }
                    HorizontalDivider(thickness = MaaDesignTokens.Separator.thickness, color = colors.outlineVariant)
                    MaaOutlinedButton(onClick = { DirectAccess.disconnect() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.direct_disconnect))
                    }
                } else if (stage.active || (pairing && !manual)) {
                    Text(stringResource(R.string.direct_about), style = MaterialTheme.typography.bodyMedium)
                    PairingGuide()
                    if (stage.active) {
                        val prompt = when (stage) {
                            PairingStage.Pairing -> R.string.direct_pairing_now
                            PairingStage.Connecting -> R.string.direct_connecting
                            PairingStage.ConnectionPort -> R.string.direct_need_port
                            PairingStage.CodeWithPort -> R.string.direct_pair_port_missing
                            else -> R.string.direct_waiting
                        }
                        Text(stringResource(prompt), style = MaterialTheme.typography.bodyMedium)
                        if (stage == PairingStage.Code) Hint(R.string.direct_dev_hint)
                        if (stage.acceptsInput) MaaOutlinedButton({ openSettings() }, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.direct_route))
                        }
                        TextButton({ PairingService.cancel(context) }) { Text(stringResource(R.string.direct_stop)) }
                    } else {
                        val blocked = denied || stage == PairingStage.Blocked
                        val warning = when {
                            blocked -> R.string.direct_blocked
                            stage == PairingStage.Expired -> R.string.direct_expired
                            stage == PairingStage.Failed -> R.string.direct_unavailable
                            else -> status.error
                        }
                        if (warning != null) Hint(warning)
                        if (blocked) {
                            MaaOutlinedButton({
                                val appEnabled = context.getSystemService(NotificationManager::class.java)
                                    ?.areNotificationsEnabled() == true
                                val intent = Intent(if (appEnabled) Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                                    else Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    .putExtra(Settings.EXTRA_CHANNEL_ID, PairingNotification.CHANNEL)
                                openSettings(intent)
                            }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.direct_notice_settings)) }
                        }
                        MaaButton({
                            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                                != PackageManager.PERMISSION_GRANTED
                            ) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else start()
                        }, Modifier.fillMaxWidth(), enabled = !busy) { Text(stringResource(R.string.direct_begin)) }
                        Hint(R.string.direct_limited)
                    }
                } else {
                    Text(stringResource(when {
                        pairing -> R.string.direct_help
                        recovery.enabled -> R.string.recovery_start_hint
                        else -> R.string.direct_still_paired
                    }),
                        style = MaterialTheme.typography.bodyMedium)
                    MaaOutlinedButton({
                        openSettings()
                        resumeConnection = !noSettings && !pairing
                    }, enabled = !pairing || !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.direct_route))
                    }
                    ManualFields(pairing, busy, status.error ?: recovery.notice, service, recovery.enabled) { renew = false }
                    if (!pairing && recovery.enabled) TextButton({
                        DirectAccess.configureRecovery(false)
                    }, enabled = !busy) { Text(stringResource(R.string.recovery_disable)) }
                }
                if (noSettings) Hint(R.string.direct_settings_missing)
                if (status.paired && !stage.active) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        if (!connected && !renew) TextButton({ renew = true }, enabled = !busy) {
                            Text(stringResource(R.string.direct_renew))
                        }
                        TextButton({ forget = true }, enabled = !busy) {
                            Text(stringResource(R.string.direct_forget), color = colors.onSurfaceVariant)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (pairing && !connected && !stage.active) TextButton({ manual = !manual }, enabled = !busy) {
                        Text(stringResource(if (manual) R.string.direct_collapse else R.string.direct_manual))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClose) {
                        Text(stringResource(if (connected || busy) R.string.direct_close else R.string.direct_back))
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoveryControl(status: RecoveryStatus, busy: Boolean, onEnable: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.recovery_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        TextButton({
            if (status.enabled) DirectAccess.configureRecovery(false) else onEnable()
        }, enabled = !busy) {
            Text(stringResource(when {
                status.changing -> R.string.recovery_saving
                status.enabled -> R.string.recovery_turn_off
                else -> R.string.recovery_turn_on
            }))
        }
    }
    Hint(if (status.enabled) R.string.recovery_on else R.string.recovery_intro)
    status.notice?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    if (status.unusedPermission) {
        TextButton({ DirectAccess.configureRecovery(false) }, enabled = !busy) {
            Text(stringResource(R.string.recovery_revoke))
        }
    }
}

@Composable
private fun PairingGuide() {
    val space = MaaDesignTokens.Spacing
    Column(Modifier.padding(vertical = space.xs), verticalArrangement = Arrangement.spacedBy(space.md)) {
        listOf(R.string.direct_steps_one, R.string.direct_steps_two, R.string.direct_steps_three)
            .forEachIndexed { i, text ->
                Row(horizontalArrangement = Arrangement.spacedBy(space.md)) {
                    Text((i + 1).toString(), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
                }
            }
    }
}

@Composable
private fun ManualFields(
    pairing: Boolean, busy: Boolean, error: Int?, service: PrivilegedServiceState, recovery: Boolean, onSubmit: () -> Unit,
) {
    var pairPort by remember { mutableStateOf("") }
    var connectPort by remember { mutableStateOf("") }
    // Never put a pairing code in saved state.
    var code by remember { mutableStateOf("") }
    val first = if (pairing) localPort(pairPort) else null
    val second = localPort(connectPort)
    val invalid = (pairing && pairPort.length >= 4 && first == null) ||
        (connectPort.length >= 4 && second == null) || (first != null && first == second)
    val valid = !invalid && (!pairing || (validPairCode(code) && (pairPort.isEmpty() || first != null))) &&
        (connectPort.isEmpty() || second != null)
    if (pairing) {
        Digits(pairPort, R.string.direct_pair_port, !busy) { pairPort = it }
        Digits(code, R.string.direct_pair_code, !busy, secret = true) { code = it }
    }
    Digits(connectPort, R.string.direct_port, !busy) { connectPort = it }
    Hint(R.string.direct_port_help)
    val problem = when {
        invalid -> R.string.direct_invalid
        busy -> null
        error != null -> error
        service == PrivilegedServiceState.Error -> R.string.direct_connect_failed
        else -> null
    }
    if (problem != null) Text(stringResource(problem), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error)
    MaaButton({
        if (pairing) DirectAccess.setup(first, code, second) else DirectAccess.startByUser(second)
        code = ""
        onSubmit()
    }, modifier = Modifier.fillMaxWidth(), enabled = valid && !busy) {
        Text(stringResource(when {
            busy -> R.string.direct_connecting
            pairing -> R.string.direct_pair
            recovery && second == null -> R.string.recovery_start
            else -> R.string.direct_connect
        }))
    }
}

@Composable
private fun Hint(id: Int) {
    Text(stringResource(id), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Digits(value: String, label: Int, enabled: Boolean, secret: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(value, { text ->
        if (text.length <= (if (secret) 6 else 5) && text.all { it in '0'..'9' }) onChange(text)
    }, singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
        label = { Text(stringResource(label), style = MaterialTheme.typography.bodySmall) },
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.NumberPassword else KeyboardType.Number),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
}
