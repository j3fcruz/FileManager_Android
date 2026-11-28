package com.patronhubdevs.filemanager.core.security

import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

sealed interface RecoveryCheck {
    /** Code accepted and consumed. [remaining] unused codes are left. */
    data class Ok(val remaining: Int) : RecoveryCheck
    data class Wrong(val attemptsLeftBeforeLockout: Int) : RecoveryCheck
    data class LockedOut(val retryAfterMillis: Long) : RecoveryCheck
    /** No backup codes were ever created (or all were removed). */
    data object NotSet : RecoveryCheck
    /** Record exists but cannot be read (corrupt / Keystore key invalidated). Fail closed. */
    data object Unrecoverable : RecoveryCheck
}

/**
 * One-time backup codes for resetting a forgotten app PIN.
 *
 *  - 10 codes, 8 symbols each from a 32-symbol unambiguous alphabet (40 bits of entropy per code), shown as XXXX-XXXX.
 *  - Only salted PBKDF2-HMAC-SHA256 hashes are stored, inside a [SecretCipher]-encrypted record (device Keystore bound).
 *    The plaintext codes exist only in the list returned by [generate]; they cannot be shown again.
 *  - Each code works once. Failed attempts use an escalating, persisted lockout (same policy as [PinManager]).
 *  - [generate] always replaces the previous set, so old codes stop working.
 *
 * Honest scope: a valid code is equivalent to knowing the PIN for the app-lock screen. It does not touch
 * Private-folder encryption (that key lives in the Keystore, independent of the PIN).
 */
class RecoveryCodeManager(
    private val file: File,
    private val cipher: SecretCipher,
    private val clock: () -> Long = System::currentTimeMillis,
    private val iterations: Int = 120_000,
) {
    private class Record(val salt: ByteArray, val hashes: List<ByteArray>, val used: BooleanArray, val failures: Int, val lockedUntil: Long)

    fun isSet(): Boolean = file.exists()

    /** Unused codes left, or 0 when none exist / the record is unreadable. */
    fun remaining(): Int = load()?.used?.count { !it } ?: 0

    fun clear() { file.delete() }

    /** Creates a fresh set of [COUNT] codes, replacing any previous set. Display them once; they cannot be recovered. */
    fun generate(): List<String> {
        val rnd = SecureRandom()
        val codes = LinkedHashSet<String>()
        while (codes.size < COUNT) codes += newCode(rnd)
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val list = codes.toList()
        save(Record(salt, list.map { derive(normalize(it), salt) }, BooleanArray(COUNT), 0, 0))
        return list
    }

    fun verifyAndConsume(input: CharArray): RecoveryCheck {
        if (!file.exists()) return RecoveryCheck.NotSet
        val r = load() ?: return RecoveryCheck.Unrecoverable
        val now = clock()
        if (r.lockedUntil > now) return RecoveryCheck.LockedOut(r.lockedUntil - now)

        val candidate = normalize(String(input))
        val derived = derive(candidate, r.salt)
        // Compare against every unused hash without early exit (no timing signal about which slot matched).
        var hit = -1
        for (i in r.hashes.indices) if (MessageDigest.isEqual(derived, r.hashes[i]) && !r.used[i]) hit = i
        if (hit >= 0 && candidate.length == CODE_LEN) {
            val used = r.used.copyOf().also { it[hit] = true }
            save(Record(r.salt, r.hashes, used, 0, 0))
            return RecoveryCheck.Ok(used.count { !it })
        }
        val failures = r.failures + 1
        val lock = if (failures >= FREE_ATTEMPTS) now + backoff(failures) else 0L
        save(Record(r.salt, r.hashes, r.used, failures, lock))
        return if (lock > 0) RecoveryCheck.LockedOut(lock - now) else RecoveryCheck.Wrong(FREE_ATTEMPTS - failures)
    }

    private fun backoff(failures: Int): Long {
        val step = (failures - FREE_ATTEMPTS).coerceAtMost(10)
        return (30_000L shl step).coerceAtMost(24L * 3600_000)
    }

    private fun derive(code: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(code.toCharArray(), salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }

    private fun save(r: Record) {
        val plain = ByteBuffer.allocate(16 + 4 + 8 + COUNT * 33)
            .put(r.salt).putInt(r.failures).putLong(r.lockedUntil)
            .also { b -> for (i in 0 until COUNT) { b.put(r.hashes[i]); b.put(if (r.used[i]) 1 else 0) } }
            .array()
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(cipher.encrypt(plain, AAD))
        AtomicFiles.replace(tmp, file)
        plain.fill(0)
    }

    private fun load(): Record? {
        if (!file.exists()) return null
        return try {
            val b = ByteBuffer.wrap(cipher.decrypt(file.readBytes(), AAD))
            val salt = ByteArray(16).also { b.get(it) }
            val failures = b.int; val locked = b.long
            val hashes = ArrayList<ByteArray>(COUNT); val used = BooleanArray(COUNT)
            for (i in 0 until COUNT) { hashes += ByteArray(32).also { b.get(it) }; used[i] = b.get().toInt() != 0 }
            Record(salt, hashes, used, failures, locked)
        } catch (e: Exception) { null }
    }

    companion object {
        private val AAD = "phd-recovery-v1".toByteArray()
        const val COUNT = 10
        const val CODE_LEN = 8
        const val FREE_ATTEMPTS = 5
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ" // Crockford base32: no I, L, O, U

        private fun newCode(rnd: SecureRandom): String {
            val s = CharArray(CODE_LEN) { ALPHABET[rnd.nextInt(ALPHABET.length)] }
            return String(s, 0, 4) + "-" + String(s, 4, 4)
        }

        /** Forgiving input: case, spaces and dashes are ignored; O→0, I/L→1 (the alphabet has no O, I or L). */
        fun normalize(raw: String): String = raw.uppercase()
            .filter { it.isLetterOrDigit() }
            .replace('O', '0').replace('I', '1').replace('L', '1')

        /** Plain-text export for the user to store offline. */
        fun formatForExport(codes: List<String>, appName: String, publisher: String): String = buildString {
            appendLine("$appName — backup codes")
            appendLine(publisher)
            appendLine()
            appendLine("Each code works once and resets your app PIN. Keep this file offline and private.")
            appendLine("Creating new codes invalidates all of these.")
            appendLine()
            codes.forEachIndexed { i, c -> appendLine("%2d. %s".format(i + 1, c)) }
        }
    }
}
