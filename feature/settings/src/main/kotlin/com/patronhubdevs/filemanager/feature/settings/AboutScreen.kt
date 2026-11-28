package com.patronhubdevs.filemanager.feature.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.SettingsDivider
import com.patronhubdevs.filemanager.core.designsystem.SettingsGroup
import com.patronhubdevs.filemanager.core.designsystem.SettingsItem
import com.patronhubdevs.filemanager.core.designsystem.Spacing
import kotlinx.coroutines.launch
import java.util.Calendar

/** Opens [url] in the device's default browser. HTTPS only; never a WebView. Returns false if it could not be opened. */
fun openHttpsUrl(context: Context, url: String): Boolean {
    if (!AboutLinks.isSafeHttps(url)) return false
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try { context.startActivity(intent); true } catch (_: ActivityNotFoundException) { false }
}

/** Settings → About. Works fully offline: nothing here needs the network; links only open on tap. */
@Composable
fun AboutScreen(onBack: () -> Unit, extras: AboutExtras) {
    val context = LocalContext.current
    val info = remember(context, extras) { readAppInfo(context, extras.buildType) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    AboutContent(
        info = info,
        extras = extras,
        notes = ReleaseNotesCatalog.forVersion(info.versionName),
        year = Calendar.getInstance().get(Calendar.YEAR),
        snackbar = snackbar,
        onBack = onBack,
        onOpenUrl = { url -> if (!openHttpsUrl(context, url)) scope.launch { snackbar.showSnackbar("No web browser available to open this link") } },
        onCopy = { text ->
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("${extras.appName} info", text))
            scope.launch { snackbar.showSnackbar("App info copied") }
        },
    )
}

/** Stateless UI (all values passed in) so it can be tested and previewed without Android services. */
@Composable
fun AboutContent(
    info: AppInfo,
    extras: AboutExtras,
    notes: ReleaseNotes?,
    year: Int,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { AppTopBar(title = "About", onBack = onBack) },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = Dimens.contentMaxWidth).fillMaxWidth().padding(horizontal = Spacing.lg).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                // 1. Application information
                SettingsGroup("Application") {
                    SettingsItem(title = extras.appName, subtitle = "Application name", icon = Icons.Outlined.Info)
                    SettingsDivider()
                    SettingsItem(title = "Version", subtitle = info.versionName, modifier = Modifier.testTag("about_version"))
                    SettingsDivider()
                    SettingsItem(title = "Build number", subtitle = info.versionCode.toString(), modifier = Modifier.testTag("about_build"))
                    SettingsDivider()
                    SettingsItem(title = "Build type", subtitle = info.buildType.ifBlank { "Unknown" })
                    SettingsDivider()
                    SettingsItem(title = "Publisher", subtitle = Publisher.NAME)
                    SettingsDivider()
                    SettingsItem(title = "Application ID", subtitle = info.packageName)
                    SettingsDivider()
                    SettingsItem(
                        title = "Copy app info", subtitle = "Version and device details for support requests. No personal data, no file names.",
                        icon = Icons.Outlined.ContentCopy, onClick = { onCopy(info.asText(extras.appName)) },
                    )
                }

                // 2. Device information
                SettingsGroup("Device") {
                    SettingsItem(title = "Android version", subtitle = "Android ${info.androidRelease} (API ${info.sdk})")
                }

                // 3. Technology (only entries whose version was read from the bundled library)
                if (extras.technology.isNotEmpty()) {
                    SettingsGroup("Technology") {
                        extras.technology.forEachIndexed { i, t ->
                            if (i > 0) SettingsDivider()
                            SettingsItem(title = t.label, subtitle = "Version ${t.version}")
                        }
                    }
                }

                // 4. What's new: the installed version only
                SettingsGroup("What's new in ${info.versionName}") {
                    if (notes == null) {
                        SettingsItem(title = "No release notes", subtitle = "There are no release notes for version ${info.versionName}.")
                    } else {
                        notes.sections.forEachIndexed { i, (cat, lines) ->
                            if (i > 0) SettingsDivider()
                            Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                Text(cat.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                            }
                        }
                    }
                }

                // 5. Official product website (only when assigned and safe) and 6. publisher website: visually distinct
                extras.productWebsite?.takeIf { AboutLinks.isSafeHttps(it) }?.let { url ->
                    SettingsGroup("Product") {
                        LinkRow(AboutLinks.PRODUCT_LABEL, url, Icons.Outlined.Language, "about_product_link", onOpenUrl)
                    }
                }
                SettingsGroup("Publisher") {
                    LinkRow(AboutLinks.PUBLISHER_LABEL, AboutLinks.PUBLISHER_URL, Icons.Outlined.Business, "about_publisher_link", onOpenUrl)
                }

                // 7. Copyright
                Text(
                    Copyright.text(year),
                    modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xl).testTag("about_copyright"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun LinkRow(label: String, url: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, onOpen: (String) -> Unit) {
    SettingsItem(
        title = label, subtitle = url, icon = icon, onClick = { onOpen(url) },
        modifier = Modifier.testTag(tag).semantics { contentDescription = "$label, $url, opens in your browser" },
        trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
    )
}
