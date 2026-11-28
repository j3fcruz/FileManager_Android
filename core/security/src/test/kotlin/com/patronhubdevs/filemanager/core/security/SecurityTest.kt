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


class LockPolicyTest {
    @Test fun `only a verified pin unlocks`() {
        assertTrue(LockPolicy.unlocks(PinCheck.Ok))
        assertFalse(LockPolicy.unlocks(PinCheck.NotSet))
        assertFalse(LockPolicy.unlocks(PinCheck.Unrecoverable))
        assertFalse(LockPolicy.unlocks(PinCheck.Wrong(2)))
        assertFalse(LockPolicy.unlocks(PinCheck.LockedOut(1000)))
    }

    @Test fun `every non-unlocking result has a message`() {
        listOf(PinCheck.NotSet, PinCheck.Unrecoverable, PinCheck.Wrong(2), PinCheck.LockedOut(1000))
            .forEach { assertTrue(LockPolicy.message(it).isNotBlank()) }
    }
}

/** Slows key wrapping so the first-use race window is wide enough to hit deterministically. */
private class SlowEncryptCipher(private val d: SecretCipher) : SecretCipher {
    override fun encrypt(plain: ByteArray, aad: ByteArray): ByteArray { Thread.sleep(150); return d.encrypt(plain, aad) }
    override fun decrypt(blob: ByteArray, aad: ByteArray): ByteArray = d.decrypt(blob, aad)
}

class VaultConcurrentFirstUseTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `concurrent first adds all stay readable`() {
        val vault = PrivateVault(File(tmp.root, "vault"), File(tmp.root, "sec/vault.key"), SlowEncryptCipher(SoftwareCipher()), chunkSize = 1024)
        val n = 8
        val start = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(n)
        try {
            val futures = (0 until n).map { i ->
                pool.submit<VaultEntry> {
                    start.await()
                    vault.add("f$i.txt", ByteArrayInputStream("content-$i".toByteArray()))
                }
            }
            start.countDown()
            val entries = futures.map { it.get(30, java.util.concurrent.TimeUnit.SECONDS) }
            entries.forEachIndexed { i, e ->
                val out = ByteArrayOutputStream()
                vault.extract(e.id, out)
                assertEquals("content-$i", out.toString("UTF-8"))
            }
        } finally { pool.shutdownNow() }
    }
}

/**
 * Regression for the Windows-only Gradle failures in PinManagerTest: saving over an EXISTING file must work.
 * (File.renameTo returns false on Windows when the target exists; the old code treated that as an error.)
 */
class AtomicFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `replaces an existing target and leaves no temp file`() {
        val target = tmp.newFile("t.bin").apply { writeText("old") }
        val t = File(tmp.root, "t.bin.tmp").apply { writeText("new") }
        AtomicFiles.replace(t, target)
        assertEquals("new", target.readText())
        assertFalse(t.exists())
    }

    @Test fun `creates the target when it does not exist`() {
        val target = File(tmp.root, "fresh.bin")
        val t = File(tmp.root, "fresh.bin.tmp").apply { writeText("v") }
        AtomicFiles.replace(t, target)
        assertEquals("v", target.readText())
    }

    @Test fun `failure keeps the previous target intact`() {
        val target = tmp.newFile("keep.bin").apply { writeText("keep") }
        try { AtomicFiles.replace(File(tmp.root, "missing.tmp"), target); fail("expected an exception") } catch (_: java.io.IOException) { }
        assertEquals("keep", target.readText())
    }

    @Test fun `pin record can be rewritten many times in a row`() {
        val f = File(tmp.newFolder("p"), "pin.bin"); var now = 1_000_000L
        val pm = PinManager(f, SoftwareCipher(), { now }, iterations = 1_000)
        pm.setPin("1234".toCharArray())
        repeat(3) { assertEquals(PinCheck.Ok, pm.verify("1234".toCharArray())) }
        assertTrue(pm.verify("0000".toCharArray()) is PinCheck.Wrong)
        pm.setPin("4321".toCharArray())
        assertEquals(PinCheck.Ok, pm.verify("4321".toCharArray()))
    }

    @Test fun `credential can be overwritten`() {
        val store = CredentialStore(tmp.newFolder("c"), SoftwareCipher())
        store.put("a", "one".toCharArray()); store.put("a", "two".toCharArray())
        assertEquals("two", String(store.get("a")!!))
    }

    // ---- AppLockState: system picker round-trip must not relock; everything else still must.
    private class Clk { var t = 1_000_000L }

    @Test fun `picker round-trip does not relock even with immediate auto-lock`() {
        val c = Clk(); val st = AppLockState { c.t }; st.unlock()
        st.beginExternalFlow(); st.onBackgrounded(); c.t += 20_000
        st.onForegrounded(true, 0)
        assertFalse(st.locked.value)
    }

    @Test fun `without external flow immediate auto-lock relocks`() {
        val c = Clk(); val st = AppLockState { c.t }; st.unlock()
        st.onBackgrounded(); c.t += 1_000
        st.onForegrounded(true, 0)
        assertTrue(st.locked.value)
    }

    @Test fun `external flow is single use`() {
        val c = Clk(); val st = AppLockState { c.t }; st.unlock()
        st.beginExternalFlow(); st.onBackgrounded(); c.t += 5_000; st.onForegrounded(true, 0)
        st.onBackgrounded(); c.t += 5_000; st.onForegrounded(true, 0)
        assertTrue(st.locked.value)
    }

    @Test fun `abandoned picker beyond grace still relocks`() {
        val c = Clk(); val st = AppLockState { c.t }; st.unlock()
        st.beginExternalFlow(60_000); st.onBackgrounded(); c.t += 61_000
        st.onForegrounded(true, 30)
        assertTrue(st.locked.value)
    }

}

class RecoveryCodeTest {
    @get:Rule val tmp = TemporaryFolder()
    private var now = 1_000_000L
    private lateinit var file: File
    private lateinit var rc: RecoveryCodeManager

    @Before fun setUp() { file = File(tmp.newFolder("r"), "recovery.bin"); rc = RecoveryCodeManager(file, SoftwareCipher(), { now }, iterations = 1_000) }

    @Test fun `generates 10 distinct well-formed codes`() {
        val codes = rc.generate()
        assertEquals(10, codes.size); assertEquals(10, codes.toSet().size)
        codes.forEach { assertTrue(it, Regex("[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}").matches(it)) }
        assertEquals(10, rc.remaining()); assertTrue(rc.isSet())
    }

    @Test fun `code works once then is spent`() {
        val c = rc.generate()
        assertEquals(RecoveryCheck.Ok(9), rc.verifyAndConsume(c[0].toCharArray()))
        assertTrue(rc.verifyAndConsume(c[0].toCharArray()) is RecoveryCheck.Wrong)
        assertEquals(9, rc.remaining())
        assertEquals(RecoveryCheck.Ok(8), rc.verifyAndConsume(c[1].toCharArray()))
    }

    @Test fun `input is forgiving about case spaces dashes and look-alikes`() {
        val c = rc.generate()[3]
        val messy = " " + c.lowercase().replace("-", " ") + " "
        assertTrue(rc.verifyAndConsume(messy.toCharArray()) is RecoveryCheck.Ok)
        assertEquals("00111AB2", RecoveryCodeManager.normalize("OOll-1ab2"))
    }

    @Test fun `regenerating invalidates the old set`() {
        val old = rc.generate(); val new = rc.generate()
        assertTrue(rc.verifyAndConsume(old[0].toCharArray()) is RecoveryCheck.Wrong)
        assertTrue(rc.verifyAndConsume(new[0].toCharArray()) is RecoveryCheck.Ok)
    }

    @Test fun `wrong codes escalate to lockout and the lockout persists across restart`() {
        rc.generate()
        repeat(4) { assertTrue(rc.verifyAndConsume("ZZZZ-ZZZZ".toCharArray()) is RecoveryCheck.Wrong) }
        assertTrue(rc.verifyAndConsume("ZZZZ-ZZZZ".toCharArray()) is RecoveryCheck.LockedOut)
        val reopened = RecoveryCodeManager(file, SoftwareCipher(), { now }, 1_000)
        assertTrue(reopened.verifyAndConsume("ZZZZ-ZZZZ".toCharArray()) is RecoveryCheck.LockedOut)
        now += 31_000
        val again = reopened.verifyAndConsume("ZZZZ-ZZZZ".toCharArray()) // delay elapsed; a further miss re-locks for longer
        assertTrue(again is RecoveryCheck.LockedOut && again.retryAfterMillis > 30_000)
    }

    @Test fun `correct code is refused while locked out`() {
        val c = rc.generate()
        repeat(5) { rc.verifyAndConsume("ZZZZ-ZZZZ".toCharArray()) }
        assertTrue(rc.verifyAndConsume(c[0].toCharArray()) is RecoveryCheck.LockedOut)
    }

    @Test fun `not set and unrecoverable fail closed`() {
        assertEquals(RecoveryCheck.NotSet, rc.verifyAndConsume("AAAA-AAAA".toCharArray()))
        rc.generate()
        val other = RecoveryCodeManager(file, SoftwareCipher(ByteArray(32) { 77 }), { now }, 1_000)
        assertEquals(RecoveryCheck.Unrecoverable, other.verifyAndConsume("AAAA-AAAA".toCharArray()))
        assertEquals(0, other.remaining())
    }

    @Test fun `file holds no plaintext code`() {
        val c = rc.generate()
        val raw = String(file.readBytes(), Charsets.ISO_8859_1)
        c.forEach { assertFalse(raw.contains(it)); assertFalse(raw.contains(it.replace("-", ""))) }
    }

    @Test fun `pin reset consumes a code sets the pin and clears pin lockout`() {
        val pinFile = File(file.parentFile, "pin.bin")
        val pin = PinManager(pinFile, SoftwareCipher(), { now }, 1_000); pin.setPin("1234".toCharArray())
        repeat(5) { pin.verify("0000".toCharArray()) }
        assertTrue(pin.verify("1234".toCharArray()) is PinCheck.LockedOut)
        val codes = rc.generate()
        val r = PinReset(pin, rc).reset(codes[0].toCharArray(), "987654".toCharArray())
        assertEquals(PinResetResult.Done(9), r)
        assertEquals(PinCheck.Ok, pin.verify("987654".toCharArray()))
        assertTrue(PinReset(pin, rc).reset(codes[0].toCharArray(), "1111".toCharArray()) is PinResetResult.Rejected) // spent
        assertEquals(PinCheck.Ok, pin.verify("987654".toCharArray())) // unchanged
    }

    @Test fun `invalid new pin does not burn a code`() {
        val pin = PinManager(File(file.parentFile, "pin.bin"), SoftwareCipher(), { now }, 1_000); pin.setPin("1234".toCharArray())
        val codes = rc.generate()
        assertTrue(PinReset(pin, rc).reset(codes[0].toCharArray(), "12".toCharArray()) is PinResetResult.InvalidPin)
        assertEquals(10, rc.remaining())
        assertEquals(PinCheck.Ok, pin.verify("1234".toCharArray()))
    }

    @Test fun `export text lists all codes with publisher`() {
        val c = rc.generate()
        val t = RecoveryCodeManager.formatForExport(c, "File Manager", "PatronHubDevs IT Services")
        c.forEach { assertTrue(t.contains(it)) }
        assertTrue(t.contains("PatronHubDevs IT Services"))
    }
}
