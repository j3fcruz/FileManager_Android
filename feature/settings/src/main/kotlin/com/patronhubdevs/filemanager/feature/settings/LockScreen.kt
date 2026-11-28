package com.patronhubdevs.filemanager.feature.settings

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.security.PinReset
import com.patronhubdevs.filemanager.core.security.PinResetResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.hilt.navigation.compose.hiltViewModel
import com.patronhubdevs.filemanager.core.security.AppLockState
import com.patronhubdevs.filemanager.core.security.LockPolicy
import com.patronhubdevs.filemanager.core.security.PinManager
import com.patronhubdevs.filemanager.core.security.RecoveryCodeManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class LockViewModel @Inject constructor(
    private val pin: PinManager,
    private val lock: AppLockState,
    private val reset: PinReset,
) : ViewModel() {
    private val _msg = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _msg.asStateFlow()

    private val _recoveryMsg = MutableStateFlow<String?>(null)
    val recoveryMessage: StateFlow<String?> = _recoveryMsg.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun submit(p: CharArray) = viewModelScope.launch {
        val r = withContext(Dispatchers.Default) { pin.verify(p) }
        p.fill('0')
        if (LockPolicy.unlocks(r)) { lock.unlock(); return@launch }
        _msg.value = LockPolicy.message(r)
    }

    fun biometricSuccess() = lock.unlock()

    /** "Forgot PIN": a valid unused backup code authorises a new PIN, then the app unlocks. */
    fun recover(code: CharArray, newPin: CharArray) = viewModelScope.launch {
        if (_busy.value) { code.fill('0'); newPin.fill('0'); return@launch }
        _busy.value = true
        try {
            val r = withContext(Dispatchers.Default) { reset.reset(code, newPin) } // PBKDF2: keep off the main thread
            when (r) {
                is PinResetResult.Done -> { _msg.value = null; _recoveryMsg.value = null; lock.unlock() }
                is PinResetResult.InvalidPin -> _recoveryMsg.value = r.reason
                is PinResetResult.Rejected -> _recoveryMsg.value = LockPolicy.recoveryMessage(r.check)
            }
        } finally { code.fill('0'); newPin.fill('0'); _busy.value = false }
    }

    fun clearRecoveryMessage() { _recoveryMsg.value = null }
}

/**
 * Lock screen (layout follows the PatronHubDevs login reference): app logo, title, PIN field with show/hide,
 * "Forgot PIN?" (backup-code reset), primary Unlock, biometrics, offline note and publisher line.
 */
@Composable
fun LockScreen(biometricEnabled: Boolean, viewModel: LockViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val msg by viewModel.message.collectAsStateWithLifecycle()
    var pin by remember { mutableStateOf("") }
    var showPin by remember { mutableStateOf(false) }
    var showRecovery by remember { mutableStateOf(false) }

    fun promptBiometric() {
        val act = ctx as? FragmentActivity ?: return
        if (BiometricManager.from(act).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) return
        val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = viewModel.biometricSuccess()
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle("Unlock $LOCK_APP_NAME")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("Use PIN").build(),
        )
    }
    LaunchedEffect(biometricEnabled) { if (biometricEnabled) promptBiometric() }

    fun submit() { if (pin.length >= 4) { viewModel.submit(pin.toCharArray()); pin = "" } }

    Scaffold(topBar = { AppTopBar(title = LOCK_APP_NAME) }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(16.dp))
            Image(painterResource(R.drawable.ic_file_manager_logo), contentDescription = "$LOCK_APP_NAME logo", modifier = Modifier.size(112.dp))
            Text("Unlock $LOCK_APP_NAME", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 24.dp))
            Text("Enter your PIN to open $LOCK_APP_NAME.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))

            OutlinedTextField(
                pin, { if (it.length <= 12 && it.all(Char::isDigit)) pin = it }, singleLine = true, label = { Text("PIN") },
                leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                trailingIcon = {
                    IconButton(onClick = { showPin = !showPin }) {
                        Icon(if (showPin) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPin) "Hide PIN" else "Show PIN")
                    }
                },
                visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                isError = msg != null,
                supportingText = msg?.let { m -> { Text(m) } },
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { viewModel.clearRecoveryMessage(); showRecovery = true }) { Text("Forgot PIN?") }
            }
            Button(onClick = ::submit, enabled = pin.length >= 4, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp)); Spacer(Modifier.size(8.dp)); Text("Unlock")
            }
            if (biometricEnabled) {
                OutlinedButton(onClick = ::promptBiometric, modifier = Modifier.fillMaxWidth().height(52.dp).padding(top = 8.dp)) {
                    Icon(Icons.Outlined.Fingerprint, null, Modifier.size(18.dp)); Spacer(Modifier.size(8.dp)); Text("Unlock with Biometrics")
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Key, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("  Offline \u2022 Your files and keys never leave this device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Shield, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("  Secured by ${Publisher.NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (showRecovery) RecoveryDialog(viewModel) { showRecovery = false }
}

/** Forgot PIN: backup code + new PIN (twice). The code is consumed only when the new PIN is valid. */
@Composable
private fun RecoveryDialog(viewModel: LockViewModel, onDismiss: () -> Unit) {
    val err by viewModel.recoveryMessage.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    var code by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val digitsOnly: (String) -> Boolean = { it.length <= 12 && it.all(Char::isDigit) }
    val mismatch = confirm.isNotEmpty() && confirm != newPin
    val ready = RecoveryCodeManager.normalize(code).length == RecoveryCodeManager.CODE_LEN && newPin.length >= 4 && newPin == confirm && !busy

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Reset PIN with a backup code") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Enter one of your 10 backup codes, then choose a new PIN. Each code works once.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(code, { if (it.length <= 12) code = it.uppercase() }, singleLine = true, label = { Text("Backup code") },
                    placeholder = { Text("XXXX-XXXX") }, isError = err != null, supportingText = err?.let { e -> { Text(e) } },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                OutlinedTextField(newPin, { if (digitsOnly(it)) newPin = it }, singleLine = true, label = { Text("New PIN (4-12 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(confirm, { if (digitsOnly(it)) confirm = it }, singleLine = true, label = { Text("Confirm new PIN") },
                    visualTransformation = PasswordVisualTransformation(), isError = mismatch, supportingText = if (mismatch) { { Text("PINs do not match") } } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = { viewModel.recover(code.toCharArray(), newPin.toCharArray()); code = ""; newPin = ""; confirm = "" }) { Text(if (busy) "Checking\u2026" else "Reset PIN") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } },
    )
}

private const val LOCK_APP_NAME = "File Manager"
