package com.patronhubdevs.filemanager.feature.settings

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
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
import com.patronhubdevs.filemanager.core.security.PinCheck
import com.patronhubdevs.filemanager.core.security.PinManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class LockViewModel @Inject constructor(private val pin: PinManager, private val lock: AppLockState) : ViewModel() {
    private val _msg = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _msg.asStateFlow()

    fun submit(p: CharArray) = viewModelScope.launch {
        val r = withContext(Dispatchers.Default) { pin.verify(p) }
        p.fill('0')
        when (r) {
            PinCheck.Ok -> lock.unlock()
            is PinCheck.Wrong -> _msg.value = "Incorrect PIN. ${r.attemptsLeftBeforeLockout} attempt(s) before a delay."
            is PinCheck.LockedOut -> _msg.value = "Locked. Try again in ${(r.retryAfterMillis / 1000) + 1}s."
            // Fail closed: never unlock when the PIN record cannot be verified.
            PinCheck.Unrecoverable -> _msg.value = "PIN data is unreadable (security key changed). Clear app data to reset."
            PinCheck.NotSet -> lock.unlock() // lock enabled flag without PIN cannot occur via UI
        }
    }

    fun biometricSuccess() = lock.unlock()
}

@Composable
fun LockScreen(biometricEnabled: Boolean, viewModel: LockViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val msg by viewModel.message.collectAsStateWithLifecycle()
    var pin by remember { mutableStateOf("") }

    fun promptBiometric() {
        val act = ctx as? FragmentActivity ?: return
        if (BiometricManager.from(act).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) return
        val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = viewModel.biometricSuccess()
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle("Unlock PatronHubDevs Files")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("Use PIN").build(),
        )
    }
    LaunchedEffect(biometricEnabled) { if (biometricEnabled) promptBiometric() }

    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary)
        Text("Locked", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
        OutlinedTextField(pin, { if (it.length <= 12 && it.all(Char::isDigit)) pin = it }, singleLine = true, label = { Text("PIN") },
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.padding(top = 16.dp))
        msg?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        Button(onClick = { viewModel.submit(pin.toCharArray()); pin = "" }, enabled = pin.length >= 4, modifier = Modifier.padding(top = 12.dp)) { Text("Unlock") }
        if (biometricEnabled) OutlinedButton(onClick = ::promptBiometric, modifier = Modifier.padding(top = 8.dp)) { Icon(Icons.Outlined.Fingerprint, null); Text("  Use biometrics") }
    }
}
