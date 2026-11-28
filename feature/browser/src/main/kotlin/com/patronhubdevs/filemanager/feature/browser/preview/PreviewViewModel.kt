package com.patronhubdevs.filemanager.feature.browser.preview

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.filesystem.BackendRouter
import com.patronhubdevs.filemanager.core.filesystem.FileCategory
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.common.NavArg
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.IoDispatcher
import com.patronhubdevs.filemanager.core.filesystem.MimeCategories
import com.patronhubdevs.filemanager.feature.browser.install.ApkInstaller
import com.patronhubdevs.filemanager.feature.browser.install.InstallEvents
import com.patronhubdevs.filemanager.feature.browser.install.InstallOutcome
import com.patronhubdevs.filemanager.feature.browser.install.InstallStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject

/** One-shot snackbar message; [openPackage] adds an "Open" action after a successful install. */
data class InstallMessage(val text: String, val openPackage: String? = null)

sealed interface PreviewState {
    data object Loading : PreviewState
    data class Text(val content: String, val truncated: Boolean) : PreviewState
    data class Image(val model: String) : PreviewState
    data class Pdf(val ref: FileRef) : PreviewState
    data class Media(val uri: String, val isVideo: Boolean) : PreviewState
    data class Apk(
        val label: String, val packageName: String, val versionName: String?, val versionCode: Long,
        val minSdk: Int, val targetSdk: Int, val sizeBytes: Long,
        /** SHA-256 of the APK signing certificate (apksigner/keytool form), or null if unsigned/unreadable. */
        val signerSha256: String? = null,
    ) : PreviewState
    /** No safe internal viewer: offer ACTION_VIEW. */
    data class Unsupported(val reason: String) : PreviewState
    data class Failed(val message: String) : PreviewState
}

@HiltViewModel
class PreviewViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val router: BackendRouter,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
    private val installer: ApkInstaller,
) : ViewModel() {

    val ref = FileRef(NavArg.decode(checkNotNull(saved.get<String>("ref"))))
    private val _state = MutableStateFlow<PreviewState>(PreviewState.Loading)
    val state: StateFlow<PreviewState> = _state.asStateFlow()
    var item: FileItem? = null
        private set

    private val _installing = MutableStateFlow(false)
    val installing: StateFlow<Boolean> = _installing.asStateFlow()
    private val _messages = MutableSharedFlow<InstallMessage>(extraBufferCapacity = 4)
    val installMessages: SharedFlow<InstallMessage> = _messages.asSharedFlow()

    init {
        load()
        viewModelScope.launch {
            InstallEvents.flow.collect { o ->
                _installing.value = false
                _messages.tryEmit(
                    when (o) {
                        is InstallOutcome.Success -> InstallMessage("Installed ${(state.value as? PreviewState.Apk)?.label ?: o.packageName ?: "app"}", o.packageName)
                        is InstallOutcome.Failed -> InstallMessage(o.message)
                    },
                )
            }
        }
    }

    fun canInstall(): Boolean = installer.canInstall()
    fun permissionSettingsIntent() = installer.permissionSettingsIntent().also { installer.expectExternalUi() }
    fun expectExternalUi() = installer.expectExternalUi()

    /** Hands the APK to Android's PackageInstaller; the user confirms in the system dialog. The result arrives via [installMessages]. */
    fun install() {
        val apk = state.value as? PreviewState.Apk ?: return
        if (_installing.value) return
        _installing.value = true
        viewModelScope.launch {
            installer.install(ref, apk.sizeBytes).onFailure { e ->
                _installing.value = false
                _messages.tryEmit(InstallMessage("Could not start installation: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    private fun load() = viewModelScope.launch {
        _state.value = withContext(io) {
            try {
                val it = router.backendFor(ref).stat(ref) ?: return@withContext PreviewState.Failed("File no longer exists")
                item = it
                when (MimeCategories.categoryOf(it)) {
                    FileCategory.IMAGE -> if (it.extension == "svg") textOf(it) else PreviewState.Image(ref.value)
                    FileCategory.VIDEO -> PreviewState.Media(ref.value, true)
                    FileCategory.AUDIO -> PreviewState.Media(ref.value, false)
                    FileCategory.APK -> apkOf(it)
                    FileCategory.DOCUMENT -> if (it.extension == "pdf") PreviewState.Pdf(ref) else PreviewState.Unsupported("No built-in viewer for .${it.extension}")
                    FileCategory.TEXT, FileCategory.CODE -> textOf(it)
                    else -> PreviewState.Unsupported("No built-in viewer for this file type")
                }
            } catch (e: SecurityException) {
                PreviewState.Failed("Permission denied")
            } catch (e: Exception) {
                PreviewState.Failed(e.message ?: "Could not open file")
            }
        }
    }

    /** Reads at most [MAX_TEXT] bytes. HTML/SVG are shown as inert text, never rendered. */
    private fun textOf(it: FileItem): PreviewState {
        val buf = ByteArray(MAX_TEXT + 1)
        var n = 0
        router.backendFor(ref).openInput(ref).use { ins ->
            while (n < buf.size) { val r = ins.read(buf, n, buf.size - n); if (r < 0) break; n += r }
        }
        val truncated = n > MAX_TEXT
        var text = String(buf, 0, minOf(n, MAX_TEXT), Charsets.UTF_8)
        if (!truncated && it.extension == "json") text = prettyJson(text) ?: text
        return PreviewState.Text(text, truncated)
    }

    private fun prettyJson(s: String): String? = runCatching {
        val t = s.trim()
        if (t.startsWith("[")) JSONArray(t).toString(2) else JSONObject(t).toString(2)
    }.getOrNull()

    /** Reads metadata with PackageManager (manifest + signing certificate). Nothing is installed here; see [install]. */
    private fun apkOf(it: FileItem): PreviewState {
        val local: File = if (ref.isLocal) File(ref.value) else {
            if (it.sizeBytes > MAX_APK_COPY) return PreviewState.Unsupported("APK too large to inspect")
            File.createTempFile("apk-preview", ".apk", context.cacheDir).also { f -> // unique name: concurrent previews cannot collide
                router.backendFor(ref).openInput(ref).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            }
        }
        try {
            val flags = if (android.os.Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
            val pi = context.packageManager.getPackageArchiveInfo(local.absolutePath, flags)
                ?: return PreviewState.Failed("Not a valid APK")
            val ai = pi.applicationInfo
            ai?.sourceDir = local.absolutePath; ai?.publicSourceDir = local.absolutePath
            val label = ai?.loadLabel(context.packageManager)?.toString() ?: pi.packageName
            @Suppress("DEPRECATION")
            val vc = if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
            val signer: ByteArray? = runCatching {
                if (android.os.Build.VERSION.SDK_INT >= 28) pi.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                else @Suppress("DEPRECATION") pi.signatures?.firstOrNull()?.toByteArray()
            }.getOrNull()
            return PreviewState.Apk(label, pi.packageName, pi.versionName, vc, ai?.minSdkVersion ?: 0, ai?.targetSdkVersion ?: 0, it.sizeBytes, signer?.let(InstallStatus::sha256Fingerprint))
        } finally {
            if (!ref.isLocal) local.delete()
        }
    }

    private companion object {
        const val MAX_TEXT = 1_000_000
        const val MAX_APK_COPY = 200L * 1024 * 1024
    }
}
