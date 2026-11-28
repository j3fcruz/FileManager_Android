package com.patronhubdevs.filemanager.feature.browser.preview

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.designsystem.Spacing
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.patronhubdevs.filemanager.core.common.Formatters
import com.patronhubdevs.filemanager.core.designsystem.ErrorState
import com.patronhubdevs.filemanager.core.designsystem.LoadingState
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.MimeCategories
import com.patronhubdevs.filemanager.core.filesystem.StaleFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val MAX_COPY_FOR_EXTERNAL = 256L * 1024 * 1024
private const val STALE_SHARE_MS = 60L * 60 * 1000

/**
 * URI another app may read. SAF/MediaStore URIs pass through. Local files go through FileProvider;
 * because FileProvider only exposes app-private folders, any other local file is first copied to
 * the app cache (bounded, previous copies removed) instead of crashing with IllegalArgumentException.
 */
suspend fun externalUri(context: Context, ref: FileRef): Uri = withContext(Dispatchers.IO) {
    if (ref.isSaf) return@withContext Uri.parse(ref.value)
    val authority = "${context.packageName}.fileprovider"
    val file = File(ref.value)
    try {
        FileProvider.getUriForFile(context, authority, file)
    } catch (_: IllegalArgumentException) {
        require(file.length() <= MAX_COPY_FOR_EXTERNAL) { "This file is too large to hand to another app (limit 256 MB)." }
        // One directory per share: a copy another app is still reading is never deleted by a later share.
        // Old copies are removed by age (the same one-hour rule MainActivity applies at startup).
        val root = File(context.cacheDir, "share").apply { mkdirs() }
        StaleFiles.purge(root, STALE_SHARE_MS)
        val dir = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
        val copy = File(dir, file.name.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
        file.copyTo(copy, overwrite = true)
        FileProvider.getUriForFile(context, authority, copy)
    }
}

/** Opens (VIEW) or shares (SEND) via the system chooser. Returns an error message, or null on success. */
suspend fun launchExternal(context: Context, ref: FileRef, mime: String?, share: Boolean): String? {
    val uri = try { externalUri(context, ref) } catch (e: Exception) { return e.message ?: "Cannot prepare this file" }
    val type = mime ?: "*/*"
    val intent = if (share) {
        Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
    } else {
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
    }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = android.content.ClipData.newRawUri("", uri)
    return try {
        context.startActivity(Intent.createChooser(intent, null))
        null
    } catch (_: ActivityNotFoundException) {
        "No app can ${if (share) "share" else "open"} this file type"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewScreen(onBack: () -> Unit, viewModel: PreviewViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var showInfo by remember { mutableStateOf(false) }
    val item = viewModel.item
    val mime = item?.mimeType ?: item?.let { MimeCategories.mimeFor(it.extension) }
    val installing by viewModel.installing.collectAsStateWithLifecycle()
    var showInstallPermission by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        viewModel.installMessages.collect { m ->
            val r = snackbar.showSnackbar(m.text, actionLabel = if (m.openPackage != null) "Open" else null, duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed && m.openPackage != null) {
                ctx.packageManager.getLaunchIntentForPackage(m.openPackage)?.let { viewModel.expectExternalUi(); ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    ?: snackbar.showSnackbar("This app has no launcher screen")
            }
        }
    }
    fun external(share: Boolean) {
        scope.launch { launchExternal(ctx, viewModel.ref, mime, share)?.let { snackbar.showSnackbar(it) } }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            AppTopBar(
                title = item?.name ?: "Preview",
                subtitle = item?.let { "${Formatters.size(it.sizeBytes)} · ${Formatters.date(it.lastModified)}" },
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showInfo = true }, enabled = item != null) { Icon(Icons.Outlined.Info, "File information") }
                    IconButton(onClick = { external(share = true) }) { Icon(Icons.Outlined.Share, "Share") }
                    IconButton(onClick = { external(share = false) }) { Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open with another app") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            when (val s = state) {
                PreviewState.Loading -> LoadingState()
                is PreviewState.Failed -> ErrorState(s.message)
                is PreviewState.Unsupported -> Column(Modifier.padding(Spacing.xl)) {
                    Text(s.reason)
                    Button(onClick = { external(share = false) }, modifier = Modifier.padding(top = Spacing.md)) { Text("Open with another app") }
                }
                is PreviewState.Text -> SelectionContainer {
                    Column(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(Spacing.md)) {
                        if (s.truncated) Text("Showing first 1 MB only", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                        Text(s.content, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                is PreviewState.Image -> AsyncImage(s.model, item?.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                is PreviewState.Pdf -> PdfPages(s.ref)
                is PreviewState.Media -> MediaPlayer(s.uri, s.isVideo)
                is PreviewState.Apk -> Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(s.label, style = MaterialTheme.typography.titleLarge)
                    Text("Package: ${s.packageName}")
                    Text("Version: ${s.versionName ?: "?"} (${s.versionCode})")
                    Text("Min SDK ${s.minSdk} · Target SDK ${s.targetSdk}")
                    Text("Size: ${Formatters.size(s.sizeBytes)}")
                    s.signerSha256?.let { Text("Signer SHA-256:", style = MaterialTheme.typography.labelMedium); SelectionContainer { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) } }
                        ?: Text("Not signed or signature unreadable", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    Text(
                        "Install only APKs from sources you trust. Android will ask you to confirm, and Play Protect may scan the app.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Spacing.md),
                    )
                    Button(
                        onClick = { if (viewModel.canInstall()) viewModel.install() else showInstallPermission = true },
                        enabled = !installing,
                        modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                    ) { Text(if (installing) "Installing\u2026" else "Install") }
                }
            }
        }
    }

    if (showInstallPermission) {
        AlertDialog(
            onDismissRequest = { showInstallPermission = false },
            title = { Text("Allow installing apps?") },
            text = { Text("Android needs your permission before File Manager can install apps. Turn on \"Allow from this source\" on the next screen, come back, and tap Install again. You can revoke it any time in Android settings.") },
            confirmButton = { TextButton(onClick = { showInstallPermission = false; ctx.startActivity(viewModel.permissionSettingsIntent()) }) { Text("Open settings") } },
            dismissButton = { TextButton(onClick = { showInstallPermission = false }) { Text("Cancel") } },
        )
    }

    if (showInfo && item != null) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("File information") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text("Name: ${item.name}")
                    Text("Type: ${mime ?: "unknown"}")
                    Text("Size: ${Formatters.size(item.sizeBytes)}")
                    Text("Modified: ${Formatters.date(item.lastModified)}")
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Close") } },
        )
    }
}

@Composable
private fun PdfPages(ref: FileRef) {
    val ctx = LocalContext.current
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }

    LaunchedEffect(ref) {
        withContext(Dispatchers.IO) {
            try {
                val d = if (ref.isSaf) ctx.contentResolver.openFileDescriptor(Uri.parse(ref.value), "r")
                else ParcelFileDescriptor.open(File(ref.value), ParcelFileDescriptor.MODE_READ_ONLY)
                pfd = d
                renderer = PdfRenderer(d ?: error("Cannot open PDF"))
            } catch (e: Exception) { loadError = e.message ?: "Cannot render PDF" }
        }
    }
    DisposableEffect(Unit) { onDispose { runCatching { renderer?.close() }; runCatching { pfd?.close() } } }

    val r = renderer
    when {
        loadError != null -> ErrorState(loadError!!)
        r == null -> LoadingState()
        else -> LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(List(r.pageCount) { it }) { _, index ->
                var bmp by remember(index) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(index) {
                    bmp = withContext(Dispatchers.IO) {
                        // PdfRenderer allows one open page at a time.
                        synchronized(r) {
                            r.openPage(index).use { page ->
                                val w = 1080
                                val h = (w.toFloat() / page.width * page.height).toInt()
                                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                                    it.eraseColor(android.graphics.Color.WHITE)
                                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        }
                    }
                }
                bmp?.let { Image(it.asImageBitmap(), "Page ${index + 1}", Modifier.fillMaxWidth().padding(vertical = 4.dp), contentScale = ContentScale.FillWidth) }
            }
        }
    }
}

// PlayerView.controllerShowTimeoutMs is Media3 @UnstableApi; opt in on this one declaration only.
// Must be androidx.annotation.OptIn (lint UnsafeOptInUsageError); kotlin.OptIn is not recognised for Media3 markers.
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MediaPlayer(uri: String, isVideo: Boolean) {
    val ctx = LocalContext.current
    val player = remember(uri) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(if (uri.startsWith("/")) Uri.fromFile(File(uri)) else Uri.parse(uri))); prepare() } }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player; useController = true; if (!isVideo) controllerShowTimeoutMs = 0 } },
        modifier = Modifier.fillMaxSize(),
    )
}
