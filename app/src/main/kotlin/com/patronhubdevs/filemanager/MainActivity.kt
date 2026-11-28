package com.patronhubdevs.filemanager

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.patronhubdevs.filemanager.core.filesystem.StaleFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.patronhubdevs.filemanager.core.designsystem.PatronHubTheme
import com.patronhubdevs.filemanager.core.designsystem.ThemeMode
import com.patronhubdevs.filemanager.core.security.AppLockState
import com.patronhubdevs.filemanager.core.security.SettingsRepository
import com.patronhubdevs.filemanager.feature.settings.LockScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** FragmentActivity (not ComponentActivity) because BiometricPrompt requires a FragmentActivity. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var lockState: AppLockState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(initialValue = com.patronhubdevs.filemanager.core.security.AppSettings())
            val locked by lockState.locked.collectAsStateWithLifecycle()
            val mode = runCatching { ThemeMode.valueOf(s.themeMode) }.getOrDefault(ThemeMode.SYSTEM)

            PatronHubTheme(mode, s.dynamicColor) {
                Surface(Modifier.fillMaxSize()) {
                    // Lock only gates the UI; the app starts locked whenever app lock is enabled.
                    if (s.appLockEnabled && locked) LockScreen(biometricEnabled = s.biometricEnabled)
                    else AppNavHost()
                }
            }
        }
        // Secure by default until the setting is known, so no frame can be captured before it loads; then follow the
        // app-lock setting continuously (also when it is toggled while the app is running).
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                settings.settings.map { it.appLockEnabled }.distinctUntilChanged().collect { enabled ->
                    if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        // Remove temporary share copies older than an hour (they are only needed while the receiving app reads them).
        lifecycleScope.launch(Dispatchers.IO) { StaleFiles.purge(File(cacheDir, "share"), STALE_SHARE_MS) }
    }

    override fun onStop() {
        super.onStop()
        lockState.onBackgrounded()
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            val s = settings.settings.first()
            lockState.onForegrounded(s.appLockEnabled, s.autoLockSeconds)
        }
    }

    private companion object { const val STALE_SHARE_MS = 60L * 60 * 1000 }
}
