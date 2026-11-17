package com.patronhubdevs.filemanager.core.security

import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

sealed interface PinCheck {
    data object Ok : PinCheck
    data class Wrong(val attemptsLeftBeforeLockout: Int) : PinCheck
    data class LockedOut(val retryAfterMillis: Long) : PinCheck
    data object NotSet : PinCheck
    /** PIN record exists but cannot be read (corrupt / Keystore key invalidated). Fail closed. */
    data object Unrecoverable : PinCheck
}

/**
 * App PIN: PBKDF2-HMAC-SHA256 (salted, high iteration count), constant-time compare, and an
 * escalating lockout persisted across restarts. The record is encrypted via [SecretCipher] so
 * the hash+salt are bound to this device's Keystore key (offline brute force of a copied
 * file is then not possible without the device key).
 *
 * Honest scope: this gates the APP UI. It does not encrypt files; see PrivateVault for that.
 */
class PinManager(
    private val file: File,
    private val cipher: SecretCipher,
    private val clock: () -> Long = System::currentTimeMillis,
    private val iterations: Int = 210_000,
) {
    private data class Record(val salt: ByteArray, val hash: ByteArray, val failures: Int, val lockedUntil: Long)

    fun isSet(): Boolean = file.exists()

    fun setPin(pin: CharArray) {
        require(pin.size in 4..12 && pin.all { it.isDigit() }) { "PIN must be 4-12 digits" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        save(Record(salt, derive(pin, salt), 0, 0))
    }

    fun clear() { file.delete() }

    fun verify(pin: CharArray): PinCheck {
        if (!file.exists()) return PinCheck.NotSet
        val r = load() ?: return PinCheck.Unrecoverable
        val now = clock()
        if (r.lockedUntil > now) return PinCheck.LockedOut(r.lockedUntil - now)
        return if (MessageDigest.isEqual(derive(pin, r.salt), r.hash)) {
            save(r.copy(failures = 0, lockedUntil = 0)); PinCheck.Ok
        } else {
            val failures = r.failures + 1
            val lock = if (failures >= FREE_ATTEMPTS) now + backoff(failures) else 0L
            save(r.copy(failures = failures, lockedUntil = lock))
            if (lock > 0) PinCheck.LockedOut(lock - now) else PinCheck.Wrong(FREE_ATTEMPTS - failures)
        }
    }

    private fun backoff(failures: Int): Long {
        val step = (failures - FREE_ATTEMPTS).coerceAtMost(10)
        return (30_000L shl step).coerceAtMost(24L * 3600_000)
    }

    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }

    private fun save(r: Record) {
        val plain = ByteArray(16 + 32 + 4 + 8).also {
            java.nio.ByteBuffer.wrap(it).put(r.salt).put(r.hash).putInt(r.failures).putLong(r.lockedUntil)
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(cipher.encrypt(plain, AAD))
        check(tmp.renameTo(file)) { "Could not persist PIN record" }
        plain.fill(0)
    }

    private fun load(): Record? {
        if (!file.exists()) return null
        return try {
            val b = java.nio.ByteBuffer.wrap(cipher.decrypt(file.readBytes(), AAD))
            val salt = ByteArray(16).also { b.get(it) }
            val hash = ByteArray(32).also { b.get(it) }
            Record(salt, hash, b.int, b.long)
        } catch (e: Exception) { null } // caller maps to PinCheck.Unrecoverable; never silently disable the lock
    }

    companion object {
        private val AAD = "phd-pin-v1".toByteArray()
        const val FREE_ATTEMPTS = 5
    }
}
