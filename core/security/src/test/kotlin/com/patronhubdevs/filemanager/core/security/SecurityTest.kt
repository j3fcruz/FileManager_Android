package com.patronhubdevs.filemanager.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Software AES-GCM with the same contract as KeystoreSecretCipher, for JVM tests. */
class SoftwareCipher(key: ByteArray = ByteArray(32) { it.toByte() }) : SecretCipher {
    private val k = SecretKeySpec(key, "AES")
    override fun encrypt(plain: ByteArray, aad: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv)); updateAAD(aad) }
        return byteArrayOf(1) + iv + c.doFinal(plain)
    }
    override fun decrypt(blob: ByteArray, aad: ByteArray): ByteArray = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, blob.copyOfRange(1, 13))); updateAAD(aad) }
        c.doFinal(blob, 13, blob.size - 13)
    } catch (e: Exception) { throw DecryptionFailedException(e) }
}

class CredentialStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var dir: File
    private lateinit var store: CredentialStore

    @Before fun setUp() { dir = tmp.newFolder("c"); store = CredentialStore(dir, SoftwareCipher()) }

    @Test fun `round trip`() {
        store.put("p1", "s3cret!".toCharArray())
        assertEquals("s3cret!", String(store.get("p1")!!))
    }

    @Test fun `plaintext never appears on disk`() {
        store.put("p1", "SuperSecretPassword".toCharArray())
        dir.listFiles()!!.forEach { assertFalse(String(it.readBytes(), Charsets.ISO_8859_1).contains("SuperSecretPassword")) }
    }

    @Test fun `tampered blob yields null not partial data`() {
        store.put("p1", "pw".toCharArray())
        val f = File(dir, "p1.cred"); val b = f.readBytes(); b[b.size - 1] = (b[b.size - 1].toInt() xor 1).toByte(); f.writeBytes(b)
        assertNull(store.get("p1"))
    }

    @Test fun `blob cannot be swapped between ids`() {
        store.put("a", "alpha".toCharArray()); store.put("b", "beta".toCharArray())
        File(dir, "a.cred").copyTo(File(dir, "b.cred"), overwrite = true)
        assertNull("AAD binding must reject a swapped blob", store.get("b"))
    }

    @Test fun `invalid ids are rejected to prevent path traversal`() {
        try { store.put("../x", "pw".toCharArray()); fail() } catch (_: IllegalArgumentException) { }
    }

    @Test fun `remove deletes`() { store.put("p", "x".toCharArray()); store.remove("p"); assertNull(store.get("p")) }
}

class PinManagerTest {
    @get:Rule val tmp = TemporaryFolder()
    private var now = 1_000_000L
    private lateinit var file: File
    private lateinit var pin: PinManager

    @Before fun setUp() { file = File(tmp.newFolder("s"), "pin.bin"); pin = PinManager(file, SoftwareCipher(), { now }, iterations = 1_000) }

    @Test fun `correct and wrong pin`() {
        pin.setPin("1234".toCharArray())
        assertEquals(PinCheck.Ok, pin.verify("1234".toCharArray()))
        assertTrue(pin.verify("0000".toCharArray()) is PinCheck.Wrong)
    }

    @Test fun `lockout after repeated failures then recovers after delay`() {
        pin.setPin("1234".toCharArray())
        repeat(PinManager.FREE_ATTEMPTS - 1) { assertTrue(pin.verify("9999".toCharArray()) is PinCheck.Wrong) }
        assertTrue(pin.verify("9999".toCharArray()) is PinCheck.LockedOut)
        assertTrue("correct PIN is refused while locked", pin.verify("1234".toCharArray()) is PinCheck.LockedOut)
        now += 31_000
        assertEquals(PinCheck.Ok, pin.verify("1234".toCharArray()))
    }

    @Test fun `lockout survives restart`() {
        pin.setPin("1234".toCharArray()); repeat(PinManager.FREE_ATTEMPTS) { pin.verify("9999".toCharArray()) }
        val reopened = PinManager(file, SoftwareCipher(), { now }, 1_000)
        assertTrue(reopened.verify("1234".toCharArray()) is PinCheck.LockedOut)
    }

    @Test fun `pin is not stored in plaintext`() {
        pin.setPin("987654".toCharArray())
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("987654"))
    }

    @Test fun `corrupt record fails closed`() {
        pin.setPin("1234".toCharArray())
        file.writeBytes(ByteArray(64) { 7 })
        assertTrue(pin.isSet())
        assertEquals(PinCheck.Unrecoverable, pin.verify("1234".toCharArray()))
    }

    @Test fun `different key cannot read record - fails closed`() {
        pin.setPin("1234".toCharArray())
        val other = PinManager(file, SoftwareCipher(ByteArray(32) { 99 }), { now }, 1_000)
        assertEquals(PinCheck.Unrecoverable, other.verify("1234".toCharArray()))
    }

    @Test fun `weak pins rejected`() {
        listOf("12", "abcd", "1234567890123").forEach { try { pin.setPin(it.toCharArray()); fail(it) } catch (_: IllegalArgumentException) { } }
    }

    @Test fun `no pin set`() { assertEquals(PinCheck.NotSet, pin.verify("1234".toCharArray())) }
}

class PrivateVaultTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var vault: PrivateVault
    private lateinit var dir: File

    @Before fun setUp() {
        dir = tmp.newFolder("v")
        vault = PrivateVault(dir, File(tmp.newFolder("k"), "vault.key"), SoftwareCipher(), chunkSize = 4096)
    }

    private fun add(name: String, data: ByteArray) = vault.add(name, ByteArrayInputStream(data))
    private fun read(id: String) = ByteArrayOutputStream().also { vault.extract(id, it) }.toByteArray()

    @Test fun `round trip for empty small exact-chunk and multi-chunk files`() {
        listOf(0, 1, 4095, 4096, 4097, 100_000).forEach { n ->
            val data = ByteArray(n) { (it * 31 + n).toByte() }
            assertArrayEquals("size $n", data, read(add("f$n", data).id))
        }
    }

    // Regression: the decrypted filename chunk used to be prepended to every export.
    @Test fun `regression - export contains only file content, never the filename`() {
        val e = add("name-must-not-leak.txt", "payload".toByteArray())
        assertEquals("payload", String(read(e.id)))
        assertEquals(0, read(add("empty.bin", ByteArray(0)).id).size)
    }

    @Test fun `ciphertext does not contain plaintext or filename`() {
        val e = add("secret-name.txt", "TOP SECRET CONTENT".toByteArray().let { b -> ByteArray(10_000) { b[it % b.size] } })
        val raw = String(File(dir, "${e.id}.phv").readBytes(), Charsets.ISO_8859_1)
        assertFalse(raw.contains("TOP SECRET")); assertFalse(raw.contains("secret-name"))
    }

    @Test fun `list returns original names`() {
        add("b.txt", byteArrayOf(1)); add("a.txt", byteArrayOf(2))
        assertEquals(listOf("a.txt", "b.txt"), vault.list().map { it.originalName })
    }

    private fun expectIntegrityFailure(id: String) {
        try { read(id); fail("tampering was not detected") } catch (_: VaultIntegrityException) { }
    }

    @Test fun `flipped ciphertext bit is detected`() {
        val e = add("f", ByteArray(20_000) { it.toByte() })
        val f = File(dir, "${e.id}.phv")
        RandomAccessFile(f, "rw").use { r -> r.seek(5_000); val b = r.read(); r.seek(5_000); r.write(b xor 1) }
        expectIntegrityFailure(e.id)
    }

    @Test fun `truncation at a chunk boundary is detected`() {
        val e = add("f", ByteArray(20_000) { it.toByte() })
        val f = File(dir, "${e.id}.phv")
        // Drop the last chunk entirely: remaining chunks authenticate individually, only the final flag catches this.
        val bytes = f.readBytes()
        var off = 25; var lastStart = off
        while (off < bytes.size) { lastStart = off; val len = java.nio.ByteBuffer.wrap(bytes, off, 4).int; off += 4 + len }
        f.writeBytes(bytes.copyOf(lastStart))
        expectIntegrityFailure(e.id)
    }

    @Test fun `chunk reordering is detected`() {
        val e = add("f", ByteArray(20_000) { it.toByte() })
        val f = File(dir, "${e.id}.phv"); val bytes = f.readBytes()
        val starts = ArrayList<Int>(); var off = 25
        while (off < bytes.size) { starts += off; off += 4 + java.nio.ByteBuffer.wrap(bytes, off, 4).int }
        // swap chunk 1 and chunk 2 (both full-size content chunks)
        val c1 = bytes.copyOfRange(starts[1], starts[2]); val c2 = bytes.copyOfRange(starts[2], starts[3])
        f.writeBytes(bytes.copyOfRange(0, starts[1]) + c2 + c1 + bytes.copyOfRange(starts[3], bytes.size))
        expectIntegrityFailure(e.id)
    }

    @Test fun `header modification is detected`() {
        val e = add("f", ByteArray(100) { it.toByte() })
        val f = File(dir, "${e.id}.phv")
        RandomAccessFile(f, "rw").use { r -> r.seek(8); val b = r.read(); r.seek(8); r.write(b xor 0x40) } // salt byte
        expectIntegrityFailure(e.id)
    }

    @Test fun `trailing garbage is detected`() {
        val e = add("f", ByteArray(100) { it.toByte() })
        File(dir, "${e.id}.phv").appendBytes(byteArrayOf(0, 0, 0, 20) + ByteArray(20))
        expectIntegrityFailure(e.id)
    }

    @Test fun `wrong master key cannot decrypt`() {
        val e = add("f", ByteArray(100))
        val other = PrivateVault(dir, File(tmp.newFolder("k2"), "vault.key"), SoftwareCipher())
        try { other.extract(e.id, ByteArrayOutputStream()); fail() } catch (_: VaultIntegrityException) { }
    }

    @Test fun `invalid ids are rejected`() {
        try { vault.delete("../../etc/passwd"); fail() } catch (_: IllegalArgumentException) { }
        try { vault.extract("../x", ByteArrayOutputStream()); fail() } catch (_: IllegalArgumentException) { }
    }

    @Test fun `delete removes file`() {
        val e = add("f", byteArrayOf(1)); assertTrue(vault.delete(e.id)); assertTrue(vault.list().isEmpty())
    }
}
