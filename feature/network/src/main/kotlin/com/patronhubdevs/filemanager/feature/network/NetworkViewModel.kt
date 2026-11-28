package com.patronhubdevs.filemanager.feature.network

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.patronhubdevs.filemanager.core.database.NetworkProfileDao
import com.patronhubdevs.filemanager.core.database.NetworkProfileEntity
import com.patronhubdevs.filemanager.core.filesystem.BackendRouter
import com.patronhubdevs.filemanager.core.filesystem.FileRef
import com.patronhubdevs.filemanager.core.filesystem.IoDispatcher
import com.patronhubdevs.filemanager.core.security.CredentialStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

data class NetworkUiState(
    val profiles: List<NetworkProfileEntity> = emptyList(),
    val connected: NetworkProfileEntity? = null,
    val path: String = "",
    val entries: List<RemoteEntry> = emptyList(),
    val busy: Boolean = false,
    val transferred: Long = 0,
    val message: String? = null,
    val error: String? = null,
)

@HiltViewModel
class NetworkViewModel @Inject constructor(
    private val profiles: NetworkProfileDao,
    private val credentials: CredentialStore,
    private val router: BackendRouter,
    private val lock: com.patronhubdevs.filemanager.core.security.AppLockState,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    private val local = MutableStateFlow(NetworkUiState())
    val state: StateFlow<NetworkUiState> = combine(local, profiles.observeAll()) { l, p -> l.copy(profiles = p) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NetworkUiState())

    /** Leaving for the system picker must not trigger the app lock on return. */
    fun expectExternalUi() = lock.beginExternalFlow()

    private var client: RemoteFileClient? = null

    // Overridable for tests.
    internal var clientFactory: (SmbTarget) -> RemoteFileClient = { SmbjClient(it) }

    fun saveProfile(label: String, host: String, port: Int, share: String, user: String, domain: String, password: CharArray) =
        viewModelScope.launch {
            val id = UUID.randomUUID().toString()
            // Password goes ONLY to the Keystore-encrypted store; the DB row has no secret.
            withContext(io) { credentials.put(id, password) }
            password.fill('\u0000')
            profiles.upsert(NetworkProfileEntity(id, label.ifBlank { host }, host.trim(), port, share.trim(), user, domain, System.currentTimeMillis()))
        }

    fun deleteProfile(p: NetworkProfileEntity) = viewModelScope.launch {
        withContext(io) { credentials.remove(p.id) }
        profiles.delete(p.id)
    }

    fun connect(p: NetworkProfileEntity) = viewModelScope.launch {
        local.update { it.copy(busy = true, error = null) }
        try {
            val pw = withContext(io) { credentials.get(p.id) } ?: throw IllegalStateException("Saved password is missing or unreadable. Edit the connection and re-enter it.")
            val c = withContext(io) { clientFactory(SmbTarget(p.host, p.port, p.share, p.username, p.domain, pw)) }
            client?.close(); client = c
            local.update { it.copy(connected = p, path = "") }
            listPath("")
        } catch (e: Exception) {
            local.update { it.copy(busy = false, error = friendly(e)) }
        }
    }

    fun disconnect() { client?.close(); client = null; local.update { NetworkUiState() } }

    fun open(e: RemoteEntry) { if (e.isDirectory) viewModelScope.launch { listPath(e.path) } }
    fun up() { val p = local.value.path; if (p.isNotEmpty()) viewModelScope.launch { listPath(p.substringBeforeLast('\\', "")) } }
    fun refresh() = viewModelScope.launch { listPath(local.value.path) }

    private suspend fun listPath(path: String) {
        val c = client ?: return
        local.update { it.copy(busy = true, error = null) }
        try {
            val list = withContext(io) { c.list(path).sortedWith(compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase() }) }
            local.update { it.copy(path = path, entries = list, busy = false) }
        } catch (e: Exception) { local.update { it.copy(busy = false, error = friendly(e)) } }
    }

    /** Download into a directory the user granted via SAF (or any backend-routable folder). */
    fun download(e: RemoteEntry, destDir: FileRef) = viewModelScope.launch {
        val c = client ?: return@launch
        if (e.isDirectory) { note("Folder download is not supported; download files individually."); return@launch }
        local.update { it.copy(busy = true, transferred = 0) }
        val backend = router.backendFor(destDir)
        var target: FileRef? = null
        try {
            withContext(io) {
                val t = backend.createFile(destDir, e.name, null) // fails on collision
                target = t
                backend.openOutput(t).use { out ->
                    c.download(e.path, out) { n -> local.update { it.copy(transferred = it.transferred + n) } }
                    backend.sync(out)
                }
            }
            note("Downloaded ${e.name}")
        } catch (ex: Exception) {
            target?.let { runCatching { withContext(io) { backend.delete(it) } } } // no partial files
            note("Download failed: ${friendly(ex)}")
        } finally { local.update { it.copy(busy = false) } }
    }

    fun upload(uri: Uri) = viewModelScope.launch {
        val c = client ?: return@launch
        local.update { it.copy(busy = true, transferred = 0) }
        try {
            withContext(io) {
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { q -> if (q.moveToFirst()) q.getString(0) else null } ?: "upload"
                val dest = if (local.value.path.isEmpty()) name else local.value.path + "\\" + name
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    c.upload(dest, ins) { n -> local.update { it.copy(transferred = it.transferred + n) } }
                } ?: throw java.io.IOException("Cannot read selected file")
            }
            note("Uploaded"); listPath(local.value.path)
        } catch (ex: Exception) { note("Upload failed: ${friendly(ex)}") } finally { local.update { it.copy(busy = false) } }
    }

    fun rename(e: RemoteEntry, newName: String) = remoteOp("Renamed") { it.rename(e.path, newName.trim()) }
    fun delete(e: RemoteEntry) = remoteOp("Deleted") { it.delete(e.path, e.isDirectory) }
    fun mkdir(name: String) = remoteOp("Folder created") {
        val p = local.value.path
        it.mkdir(if (p.isEmpty()) name.trim() else p + "\\" + name.trim())
    }

    private fun remoteOp(ok: String, op: (RemoteFileClient) -> Unit) = viewModelScope.launch {
        val c = client ?: return@launch
        try { withContext(io) { op(c) }; note(ok); listPath(local.value.path) }
        catch (ex: Exception) { note("Failed: ${friendly(ex)}") }
    }

    private fun note(m: String) = local.update { it.copy(message = m) }
    fun messageShown() = local.update { it.copy(message = null) }

    /** Never surfaces raw credentials; maps common failures to actionable text. */
    private fun friendly(e: Throwable): String = when {
        e is com.hierynomus.mssmb2.SMBApiException -> "Server refused the request (${e.status})"
        e is java.net.UnknownHostException -> "Host not found"
        e is java.net.ConnectException || e is java.net.SocketTimeoutException -> "Cannot reach server"
        else -> e.message ?: e.javaClass.simpleName
    }

    override fun onCleared() { client?.close() }
}
