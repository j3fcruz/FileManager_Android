package com.patronhubdevs.filemanager.feature.settings

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EnhancedEncryption
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.SettingsDivider
import com.patronhubdevs.filemanager.core.designsystem.SettingsGroup
import com.patronhubdevs.filemanager.core.designsystem.SettingsItem
import com.patronhubdevs.filemanager.core.designsystem.SettingsSwitchItem
import com.patronhubdevs.filemanager.core.designsystem.Spacing

@Composable
fun SettingsScreen(
    onBack: (() -> Unit)?,
    onOpenNetwork: () -> Unit,
    onOpenVault: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val s = ui.settings
    val snackbar = remember { SnackbarHostState() }
    var pinDialog by remember { mutableStateOf<String?>(null) } // "set" | "remove"
    var dialog by remember { mutableStateOf<String?>(null) }    // "theme" | "sort" | "autolock" | "licenses"
    val context = LocalContext.current
    val version = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "unknown"
    }

    LaunchedEffect(ui.message) { ui.message?.let { snackbar.showSnackbar(it); viewModel.messageShown() } }

    Scaffold(
        topBar = { AppTopBar(title = "Settings", onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxWidth().padding(horizontal = Spacing.lg).verticalScroll(rememberScrollState())) {
                SettingsGroup("Appearance") {
                    SettingsItem(
                        title = "Theme", subtitle = themeLabel(s.themeMode), icon = Icons.Outlined.Palette,
                        onClick = { dialog = "theme" },
                    )
                    SettingsDivider()
                    SettingsSwitchItem(
                        title = "Dynamic color", subtitle = if (Build.VERSION.SDK_INT >= 31) "Use wallpaper colors instead of the brand blue" else "Requires Android 12 or newer",
                        checked = s.dynamicColor, enabled = Build.VERSION.SDK_INT >= 31,
                        onCheckedChange = { v -> viewModel.update { it.copy(dynamicColor = v) } },
                    )
                    SettingsDivider()
                    SettingsSwitchItem(
                        title = "Grid view by default", subtitle = "Show folders as thumbnails instead of a list", icon = Icons.Outlined.GridView,
                        checked = s.gridLayout, onCheckedChange = { v -> viewModel.update { it.copy(gridLayout = v) } },
                    )
                }

                SettingsGroup("File management") {
                    SettingsSwitchItem(
                        title = "Show hidden files", subtitle = "Files and folders starting with a dot",
                        checked = s.showHidden, onCheckedChange = { v -> viewModel.update { it.copy(showHidden = v) } },
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Default sorting", subtitle = sortLabel(s.sortField, s.sortDescending), icon = Icons.AutoMirrored.Outlined.Sort,
                        onClick = { dialog = "sort" },
                    )
                    SettingsDivider()
                    SettingsSwitchItem(
                        title = "Confirm before deleting", subtitle = "Ask before moving items to Trash or deleting them",
                        checked = s.confirmDelete, onCheckedChange = { v -> viewModel.update { it.copy(confirmDelete = v) } },
                    )
                    SettingsDivider()
                    SettingsItem(
                        title = "Trash behavior", icon = Icons.Outlined.Delete,
                        subtitle = "Delete moves items to the app Trash where they can be restored. \"Delete permanently\" bypasses it and always asks first.",
                    )
                }

                SettingsGroup("Security") {
                    SettingsItem(
                        title = if (ui.pinSet) "App lock is on" else "App lock is off", icon = Icons.Outlined.Lock,
                        subtitle = "Locks the app behind a PIN. It does not encrypt your files; use the Private folder for that.",
                        trailing = { TextButton(onClick = { pinDialog = if (ui.pinSet) "remove" else "set" }) { Text(if (ui.pinSet) "Remove" else "Set PIN") } },
                    )
                    if (ui.pinSet) {
                        SettingsDivider()
                        SettingsSwitchItem(
                            title = "Unlock with biometrics", subtitle = "Fingerprint or face, with PIN as fallback", icon = Icons.Outlined.Fingerprint,
                            checked = s.biometricEnabled, onCheckedChange = { v -> viewModel.update { it.copy(biometricEnabled = v) } },
                        )
                        SettingsDivider()
                        SettingsItem(
                            title = "Auto-lock", subtitle = autoLockLabel(s.autoLockSeconds), icon = Icons.Outlined.Timer,
                            onClick = { dialog = "autolock" },
                        )
                    }
                    SettingsDivider()
                    SettingsItem(
                        title = "Private folder", subtitle = "Encrypted storage protected by your PIN", icon = Icons.Outlined.EnhancedEncryption,
                        onClick = onOpenVault, trailing = { Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    )
                }

                SettingsGroup("Network") {
                    SettingsItem(
                        title = "SMB connections", subtitle = "Add, browse and remove saved servers (passwords are stored encrypted)", icon = Icons.Outlined.Lan,
                        onClick = onOpenNetwork, trailing = { Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    )
                }

                SettingsGroup("About") {
                    SettingsItem(title = "PatronHubDevs File Manager", subtitle = "Version $version", icon = Icons.Outlined.Info)
                    SettingsDivider()
                    SettingsItem(title = "Publisher", subtitle = "PatronHubDevs IT Services")
                    SettingsDivider()
                    SettingsItem(title = "Privacy", subtitle = "No analytics, no ads, no tracking. Network access is used only for SMB connections you create.")
                    SettingsDivider()
                    SettingsItem(title = "Open-source licenses", subtitle = "Libraries used by this app", onClick = { dialog = "licenses" })
                    SettingsDivider()
                    SettingsItem(title = "Updates", subtitle = "This app never checks for updates itself. Updates arrive through the store or release channel you installed it from.")
                }
                Spacer(Modifier.height(Spacing.xl))
            }
        }
    }

    when (dialog) {
        "theme" -> ChoiceDialog(
            "Theme", listOf("SYSTEM" to "System default", "LIGHT" to "Light", "DARK" to "Dark"), s.themeMode,
            onDismiss = { dialog = null },
        ) { k -> viewModel.update { it.copy(themeMode = k) }; dialog = null }
        "sort" -> ChoiceDialog(
            "Default sorting", listOf("NAME" to "Name", "SIZE" to "Size", "DATE" to "Date modified", "TYPE" to "Type"), s.sortField,
            onDismiss = { dialog = null }, footer = {
                SettingsSwitchItem("Descending order", s.sortDescending, { v -> viewModel.update { it.copy(sortDescending = v) } })
            },
        ) { k -> viewModel.update { it.copy(sortField = k) }; dialog = null }
        "autolock" -> ChoiceDialog(
            "Auto-lock after", listOf("0" to "Immediately", "30" to "30 seconds", "120" to "2 minutes", "600" to "10 minutes"), s.autoLockSeconds.toString(),
            onDismiss = { dialog = null },
        ) { k -> viewModel.update { it.copy(autoLockSeconds = k.toLong()) }; dialog = null }
        "licenses" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Open-source licenses") },
            text = {
                Text(
                    "AndroidX Jetpack (Compose, Room, Navigation, DataStore, Biometric, Lifecycle, Media3), Hilt/Dagger, " +
                        "Kotlin and kotlinx.coroutines, Coil and smbj are used under the Apache License 2.0. " +
                        "Full license texts are available from each project's repository.",
                )
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("Close") } },
        )
    }

    when (pinDialog) {
        "set" -> PinDialog("Set a PIN (4-12 digits)", "Save", onDismiss = { pinDialog = null }) { viewModel.setPin(it); pinDialog = null }
        "remove" -> PinDialog("Enter current PIN to remove lock", "Remove", onDismiss = { pinDialog = null }) { viewModel.disableLock(it); pinDialog = null }
    }
}

private fun themeLabel(mode: String) = when (mode) { "LIGHT" -> "Light"; "DARK" -> "Dark"; else -> "System default" }
private fun sortLabel(field: String, desc: Boolean) =
    "${when (field) { "SIZE" -> "Size"; "DATE" -> "Date modified"; "TYPE" -> "Type"; else -> "Name" }}, ${if (desc) "descending" else "ascending"}"
private fun autoLockLabel(sec: Long) = when (sec) { 0L -> "Immediately when leaving the app"; 30L -> "After 30 seconds"; 120L -> "After 2 minutes"; 600L -> "After 10 minutes"; else -> "After $sec seconds" }

/** Single-choice dialog with radio buttons; the whole row is the target and selection is announced as a RadioButton. */
@Composable
private fun ChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onDismiss: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    onPick: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (key, label) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = Dimens.touchTarget)
                            .selectable(selected = key == selected, role = Role.RadioButton, onClick = { onPick(key) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = key == selected, onClick = null)
                        Text(label, Modifier.padding(start = Spacing.md), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                footer?.invoke()
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
fun PinDialog(title: String, confirm: String, onDismiss: () -> Unit, onPin: (CharArray) -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(pin, { if (it.length <= 12 && it.all(Char::isDigit)) pin = it }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                label = { Text("PIN") }, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(enabled = pin.length >= 4, onClick = { onPin(pin.toCharArray()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
