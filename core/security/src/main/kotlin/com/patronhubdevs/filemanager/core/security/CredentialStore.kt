package com.patronhubdevs.filemanager.core.security

import android.content.Context
import java.io.File

/**
 * Stores secrets (e.g. SMB passwords) encrypted with [SecretCipher]; the AAD binds each blob to
 * its id so a blob cannot be swapped between profiles. Plaintext never touches disk.
 * Files live in no-backup storage so secrets are not extracted by cloud backup/device transfer
 * (the Keystore key would not travel with them anyway).
 */
class CredentialStore(private val dir: File, private val cipher: SecretCipher) {

    init { dir.mkdirs() }

    private fun fileFor(id: String): File {
        require(id.matches(ID_RE)) { "Invalid credential id" }
        return File(dir, "$id.cred")
    }

    fun put(id: String, secret: CharArray) {
        val bytes = String(secret).toByteArray(Charsets.UTF_8)
        try {
            val blob = cipher.encrypt(bytes, id.toByteArray())
            val tmp = File(dir, "$id.tmp")
            tmp.writeBytes(blob)
            if (!tmp.renameTo(fileFor(id))) { tmp.delete(); error("Could not persist credential") }
        } finally {
            bytes.fill(0)
        }
    }

    /** Returns null when absent OR unreadable (tampered / key invalidated) — never partial data. */
    fun get(id: String): CharArray? {
        val f = fileFor(id)
        if (!f.exists()) return null
        return try {
            val plain = cipher.decrypt(f.readBytes(), id.toByteArray())
            val chars = String(plain, Charsets.UTF_8).toCharArray()
            plain.fill(0)
            chars
        } catch (e: DecryptionFailedException) {
            null
        }
    }

    fun remove(id: String) { runCatching { fileFor(id).delete() } }

    companion object {
        private val ID_RE = Regex("^[A-Za-z0-9_-]{1,64}$")
        fun create(context: Context, cipher: SecretCipher) =
            CredentialStore(File(context.noBackupFilesDir, "credentials"), cipher)
    }
}
