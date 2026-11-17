package com.patronhubdevs.filemanager.feature.network

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.protocol.commons.EnumWithValue
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.msfscc.FileAttributes
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.util.EnumSet
import java.util.concurrent.TimeUnit

data class RemoteEntry(val name: String, val path: String, val isDirectory: Boolean, val size: Long, val modified: Long)

data class SmbTarget(
    val host: String,
    val port: Int,
    val share: String,
    val username: String,
    val domain: String,
    val password: CharArray,
)

/** Everything the UI/ViewModel needs from SMB. Blocking calls: invoke on an IO dispatcher. */
interface RemoteFileClient : Closeable {
    fun list(path: String): List<RemoteEntry>
    fun download(path: String, out: OutputStream, onBytes: (Long) -> Unit)
    fun upload(path: String, input: InputStream, onBytes: (Long) -> Unit)
    fun rename(path: String, newName: String)
    fun delete(path: String, isDirectory: Boolean)
    fun mkdir(path: String)
}

/**
 * smbj-backed client. Security posture:
 *  - SMB 2/3 only (smbj has no SMB1), so the legacy SMB1 attack surface is absent.
 *  - SMB3 encryption is REQUESTED (withEncryptData). If the server does not support it, the
 *    connection fails rather than silently falling back to an unencrypted session.
 *  - Credentials are held in a CharArray and cleared after authentication.
 *
 * NOTE: not exercised against a real server in this repository's build environment.
 */
class SmbjClient(target: SmbTarget) : RemoteFileClient {

    private val client: SMBClient
    private val connection: Connection
    private val session: Session
    private val share: DiskShare

    init {
        val config = SmbConfig.builder()
            .withTimeout(30, TimeUnit.SECONDS)
            .withSoTimeout(60, TimeUnit.SECONDS)
            .withEncryptData(true)
            .build()
        client = SMBClient(config)
        try {
            connection = client.connect(target.host, target.port)
            val auth = AuthenticationContext(target.username, target.password.copyOf(), target.domain)
            session = connection.authenticate(auth)
            share = session.connectShare(target.share) as? DiskShare
                ?: throw IllegalArgumentException("'${target.share}' is not a file share")
        } catch (e: Exception) {
            runCatching { client.close() }
            throw e
        } finally {
            target.password.fill('\u0000')
        }
    }

    private fun norm(p: String) = p.trim('/', '\\').replace('/', '\\')

    override fun list(path: String): List<RemoteEntry> =
        share.list(norm(path))
            .filter { it.fileName != "." && it.fileName != ".." }
            .map {
                val isDir = EnumWithValue.EnumUtils.isSet(it.fileAttributes, FileAttributes.FILE_ATTRIBUTE_DIRECTORY)
                val full = if (norm(path).isEmpty()) it.fileName else norm(path) + "\\" + it.fileName
                RemoteEntry(it.fileName, full, isDir, it.endOfFile, it.lastWriteTime.toEpochMillis())
            }

    override fun download(path: String, out: OutputStream, onBytes: (Long) -> Unit) {
        share.openFile(
            norm(path), EnumSet.of(AccessMask.GENERIC_READ), null,
            EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ), SMB2CreateDisposition.FILE_OPEN, null,
        ).use { f ->
            f.inputStream.use { ins ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = ins.read(buf); if (n < 0) break; out.write(buf, 0, n); onBytes(n.toLong()) }
            }
        }
    }

    override fun upload(path: String, input: InputStream, onBytes: (Long) -> Unit) {
        // FILE_CREATE fails if it exists: never silently overwrite a remote file.
        share.openFile(
            norm(path), EnumSet.of(AccessMask.GENERIC_WRITE), null,
            SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_CREATE, null,
        ).use { f ->
            f.outputStream.use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); onBytes(n.toLong()) }
            }
        }
    }

    override fun rename(path: String, newName: String) {
        require('/' !in newName && '\\' !in newName) { "Invalid name" }
        val parent = norm(path).substringBeforeLast('\\', "")
        val target = if (parent.isEmpty()) newName else "$parent\\$newName"
        val isDir = share.folderExists(norm(path))
        val handle = if (isDir) share.openDirectory(norm(path), EnumSet.of(AccessMask.GENERIC_ALL), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)
        else share.openFile(norm(path), EnumSet.of(AccessMask.GENERIC_ALL), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null)
        handle.use { it.rename(target, false) } // replace=false: fail on collision
    }

    override fun delete(path: String, isDirectory: Boolean) {
        if (isDirectory) share.rmdir(norm(path), true) else share.rm(norm(path))
    }

    override fun mkdir(path: String) = share.mkdir(norm(path))

    override fun close() {
        runCatching { share.close() }; runCatching { session.close() }
        runCatching { connection.close() }; runCatching { client.close() }
    }
}
