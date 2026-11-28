package com.patronhubdevs.filemanager.core.security

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class VaultIntegrityException(msg: String, cause: Throwable? = null) : Exception(msg, cause)

data class VaultEntry(val id: String, val originalName: String, val encryptedSize: Long)

/**
 * Private folder = app-private storage + real encryption (NOT merely hidden).
 *
 * Key management: a random 256-bit vault master key is generated once and stored wrapped by the
 * Keystore-backed [SecretCipher]; it is unwrapped into memory only while the vault is used.
 *
 * File format (per vault file):
 *   magic "PHDV" | version(1) | fileSalt(16) | chunkSize(4) | { len(4) | AES-GCM(chunk) }*
 *  - per-file key = HMAC-SHA256(master, "phd-vault-file" || fileSalt)  → keys never repeat
 *  - nonce       = 4 zero bytes || 8-byte big-endian chunk counter     → unique per key
 *  - AAD         = header bytes || counter || isFinal flag
 *    → reordering, dropping, or TRUNCATING chunks fails authentication, as does editing the header.
 *  - chunk 0 holds the original filename; content starts at chunk 1.
 */
class PrivateVault(
    private val dir: File,
    private val masterKeyFile: File,
    private val wrapCipher: SecretCipher,
    private val chunkSize: Int = 64 * 1024,
) {
    init { dir.mkdirs() }

    private val random = SecureRandom()

    // ---------------- key handling ----------------

    // Serializes first-use key creation: two concurrent callers must never each create a different key.
    private val keyLock = Any()

    private fun masterKey(): ByteArray = synchronized(keyLock) { loadOrCreateMasterKey() }

    private fun loadOrCreateMasterKey(): ByteArray {
        if (masterKeyFile.exists()) {
            return try { wrapCipher.decrypt(masterKeyFile.readBytes(), AAD_KEY) }
            catch (e: DecryptionFailedException) { throw VaultIntegrityException("Vault key unreadable (invalidated or corrupt)", e) }
        }
        val k = ByteArray(32).also { random.nextBytes(it) }
        masterKeyFile.parentFile?.mkdirs()
        val tmp = File(masterKeyFile.parentFile, masterKeyFile.name + ".tmp")
        tmp.writeBytes(wrapCipher.encrypt(k, AAD_KEY))
        check(tmp.renameTo(masterKeyFile)) { "Could not persist vault key" }
        return k
    }

    private fun fileKey(master: ByteArray, salt: ByteArray): SecretKeySpec {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(master, "HmacSHA256"))
        mac.update("phd-vault-file".toByteArray())
        mac.update(salt)
        return SecretKeySpec(mac.doFinal(), "AES")
    }

    private fun nonce(counter: Long): ByteArray =
        ByteBuffer.allocate(12).putInt(0).putLong(counter).array()

    private fun aad(header: ByteArray, counter: Long, last: Boolean): ByteArray =
        ByteBuffer.allocate(header.size + 9).put(header).putLong(counter).put(if (last) 1 else 0).array()

    // ---------------- API ----------------

    /** Encrypts [input] into the vault under a random id. Caller deletes the plaintext source. */
    fun add(originalName: String, input: InputStream): VaultEntry {
        val id = UUID.randomUUID().toString()
        val target = File(dir, "$id.phv")
        val tmp = File(dir, "$id.tmp")
        val master = masterKey()
        try {
            val salt = ByteArray(16).also { random.nextBytes(it) }
            val key = fileKey(master, salt)
            val header = ByteBuffer.allocate(4 + 1 + 16 + 4)
                .put("PHDV".toByteArray()).put(1).put(salt).putInt(chunkSize).array()

            tmp.outputStream().buffered().use { raw ->
                val out = DataOutputStream(raw)
                out.write(header)
                var counter = 0L
                // chunk 0: filename (always "last=false": content chunks follow, even if empty)
                writeChunk(out, key, header, counter++, originalName.toByteArray(Charsets.UTF_8), false)

                // Read-ahead by one chunk so we know which chunk is the final one.
                var cur = ByteArray(chunkSize)
                var curLen = readFully(input, cur)
                if (curLen <= 0) {
                    writeChunk(out, key, header, counter, ByteArray(0), true)
                } else {
                    var next = ByteArray(chunkSize)
                    while (true) {
                        val nextLen = if (curLen == chunkSize) readFully(input, next) else 0
                        val isLast = nextLen <= 0
                        writeChunk(out, key, header, counter++, cur.copyOf(curLen), isLast)
                        if (isLast) break
                        val t = cur; cur = next; next = t; curLen = nextLen
                    }
                }
                out.flush()
            }
            check(tmp.renameTo(target)) { "Could not finalize vault file" }
            return VaultEntry(id, originalName, target.length())
        } catch (e: Exception) {
            tmp.delete(); target.delete(); throw e
        } finally { master.fill(0) }
    }

    /** Streams decrypted content to [out]. Throws [VaultIntegrityException] on ANY tampering. */
    fun extract(id: String, out: OutputStream) {
        val master = masterKey()
        try {
            // Chunk 0 is the encrypted filename, not content: never write it to the output.
            readFile(id, master) { index, plain -> if (index > 0L) out.write(plain) }
        } finally { master.fill(0) }
    }

    fun list(): List<VaultEntry> {
        val master = masterKey()
        try {
            return dir.listFiles { f -> f.name.endsWith(".phv") }.orEmpty().mapNotNull { f ->
                val id = f.name.removeSuffix(".phv")
                runCatching { VaultEntry(id, readName(id, master), f.length()) }.getOrNull()
            }.sortedBy { it.originalName.lowercase() }
        } finally { master.fill(0) }
    }

    fun delete(id: String): Boolean {
        require(id.matches(Regex("^[0-9a-fA-F-]{36}$"))) { "Invalid id" }
        return File(dir, "$id.phv").delete()
    }

    // ---------------- internals ----------------

    private fun writeChunk(out: DataOutputStream, key: SecretKeySpec, header: ByteArray, counter: Long, plain: ByteArray, last: Boolean) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce(counter)))
        c.updateAAD(aad(header, counter, last))
        val ct = c.doFinal(plain)
        out.writeInt(ct.size)
        out.write(ct)
    }

    private fun readName(id: String, master: ByteArray): String {
        var name: String? = null
        readFile(id, master, nameOnly = true) { idx, plain -> if (idx == 0L) name = String(plain, Charsets.UTF_8) }
        return name ?: throw VaultIntegrityException("Missing name chunk")
    }

    private fun readFile(id: String, master: ByteArray, nameOnly: Boolean = false, sink: (Long, ByteArray) -> Unit) {
        require(id.matches(Regex("^[0-9a-fA-F-]{36}$"))) { "Invalid id" }
        val f = File(dir, "$id.phv")
        f.inputStream().buffered().use { raw ->
            val din = DataInputStream(raw)
            val header = ByteArray(25)
            try { din.readFully(header) } catch (e: EOFException) { throw VaultIntegrityException("Truncated header") }
            val bb = ByteBuffer.wrap(header)
            val magic = ByteArray(4).also { bb.get(it) }
            if (!magic.contentEquals("PHDV".toByteArray()) || bb.get().toInt() != 1) throw VaultIntegrityException("Bad vault file")
            val salt = ByteArray(16).also { bb.get(it) }
            val declaredChunk = bb.int
            if (declaredChunk !in 1024..(4 * 1024 * 1024)) throw VaultIntegrityException("Bad chunk size")
            val key = fileKey(master, salt)

            var counter = 0L
            var sawFinal = false
            while (true) {
                val len = try { din.readInt() } catch (e: EOFException) { break }
                if (sawFinal) throw VaultIntegrityException("Data after final chunk")
                if (len < 16 || len > declaredChunk + 16 + 4096) throw VaultIntegrityException("Bad chunk length")
                val ct = ByteArray(len)
                try { din.readFully(ct) } catch (e: EOFException) { throw VaultIntegrityException("Truncated chunk") }

                // Chunk 0 (name) is never final; others: try final=false then final=true.
                val plain = decryptChunk(key, header, counter, ct)
                    ?: throw VaultIntegrityException("Authentication failed at chunk $counter (tampered or wrong key)")
                sawFinal = plain.second
                sink(counter, plain.first)
                if (nameOnly && counter == 0L) return
                counter++
            }
            if (!sawFinal) throw VaultIntegrityException("File truncated (missing final chunk)")
        }
    }

    /** Returns (plaintext, isFinal) or null if neither flag authenticates. */
    private fun decryptChunk(key: SecretKeySpec, header: ByteArray, counter: Long, ct: ByteArray): Pair<ByteArray, Boolean>? {
        for (last in booleanArrayOf(false, true)) {
            try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce(counter)))
                c.updateAAD(aad(header, counter, last))
                return c.doFinal(ct) to last
            } catch (e: java.security.GeneralSecurityException) { /* try other flag */ }
        }
        return null
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) break
            off += n
        }
        return off
    }

    companion object {
        private val AAD_KEY = "phd-vault-master-v1".toByteArray()
    }
}
