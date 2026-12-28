package com.example.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SecurityCryptoEngineTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
    }

    private fun generateTestAes256Key(): SecretKey {
        return KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }

    @Test
    fun pdfProtectionPolicy_usesAes256() {
        val policy = SecurityCryptoEngine.createPdfProtectionPolicy("Secret!256", AccessPermission())
        assertEquals(256, policy.encryptionKeyLength)
        assertTrue(policy.isPreferAES)
    }

    @Test
    fun pdfAes256RoundTrip_verifiesKeyLengthAndRejectsWrongPassword() {
        val outFile = File(context.cacheDir, "aes256_roundtrip_test.pdf")
        try {
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                val policy = SecurityCryptoEngine.createPdfProtectionPolicy("VaultPass#256", AccessPermission())
                doc.protect(policy)
                doc.save(outFile)
            }
            assertTrue(outFile.exists() && outFile.length() > 0L)

            var wrongPasswordRejected = false
            try {
                PDDocument.load(outFile, "WrongPass").close()
            } catch (_: InvalidPasswordException) {
                wrongPasswordRejected = true
            }
            assertTrue("Wrong password must be rejected", wrongPasswordRejected)

            PDDocument.load(outFile, "VaultPass#256").use { unlocked ->
                assertTrue(unlocked.isEncrypted)
                assertEquals(256, unlocked.encryption.length)
                assertEquals(1, unlocked.numberOfPages)
            }
        } finally {
            SecurityCryptoEngine.secureDelete(outFile)
        }
    }

    @Test
    fun aes256GcmEnvelope_roundTripAndUniqueIv() {
        val key = generateTestAes256Key()
        val plaintext = "Sensitive signature bitmap bytes".toByteArray(Charsets.UTF_8)

        val enc1 = SecurityCryptoEngine.encryptBytes(plaintext, key)
        val enc2 = SecurityCryptoEngine.encryptBytes(plaintext, key)

        assertNotNull(enc1)
        assertNotNull(enc2)
        assertTrue(SecurityCryptoEngine.isEncryptedEnvelope(enc1!!))
        assertTrue(SecurityCryptoEngine.isEncryptedEnvelope(enc2!!))
        assertFalse("Fresh random IV must produce distinct ciphertexts", enc1.contentEquals(enc2))

        assertArrayEquals(plaintext, SecurityCryptoEngine.decryptBytes(enc1, key))
        assertArrayEquals(plaintext, SecurityCryptoEngine.decryptBytes(enc2, key))
    }

    @Test
    fun aes256GcmEnvelope_rejectsTamperingAndWrongKey() {
        val key = generateTestAes256Key()
        val wrongKey = generateTestAes256Key()
        val plaintext = "DeloCraft protected payload".toByteArray(Charsets.UTF_8)
        val encrypted = SecurityCryptoEngine.encryptBytes(plaintext, key)!!

        // Flip a ciphertext byte
        val tamperedCipher = encrypted.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        assertNull(SecurityCryptoEngine.decryptBytes(tamperedCipher, key))

        // Flip an IV byte
        val tamperedIv = encrypted.copyOf().also { it[6] = (it[6].toInt() xor 0x01).toByte() }
        assertNull(SecurityCryptoEngine.decryptBytes(tamperedIv, key))

        // Corrupt magic header
        val badHeader = encrypted.copyOf().also { it[0] = 0x00 }
        assertFalse(SecurityCryptoEngine.isEncryptedEnvelope(badHeader))
        assertNull(SecurityCryptoEngine.decryptBytes(badHeader, key))

        // Wrong key must fail authentication
        assertNull(SecurityCryptoEngine.decryptBytes(encrypted, wrongKey))
    }

    @Test
    fun encryptedFile_writesCiphertextAndReadsBackPlaintext() {
        val key = generateTestAes256Key()
        val target = File(context.cacheDir, "sig_test_vault.sigenc")
        val secretPayload = "PRIVATE_SIGNATURE_PNG_DATA".toByteArray(Charsets.UTF_8)
        try {
            assertTrue(SecurityCryptoEngine.writeEncryptedFile(target, secretPayload, key))
            assertTrue(target.exists())

            val onDisk = target.readBytes()
            assertTrue(SecurityCryptoEngine.isEncryptedEnvelope(onDisk))
            assertFalse(
                "On-disk bytes must not expose plaintext",
                String(onDisk, Charsets.UTF_8).contains("PRIVATE_SIGNATURE_PNG_DATA")
            )

            assertArrayEquals(secretPayload, SecurityCryptoEngine.readProtectedFile(target, key))
        } finally {
            SecurityCryptoEngine.secureDelete(target)
        }
    }

    @Test
    fun isSensitiveTempPath_identifiesUnlockedTempPdfsOnly() {
        assertTrue(SecurityCryptoEngine.isSensitiveTempPath("/data/user/0/com.delocraft.pdfmaker/cache/delocraft_temp/unlocked_12345.pdf"))
        assertTrue(SecurityCryptoEngine.isSensitiveTempPath("unlocked_abc.pdf"))
        assertFalse(SecurityCryptoEngine.isSensitiveTempPath("/storage/emulated/0/Documents/DeloCraft/Invoice.pdf"))
        assertFalse(SecurityCryptoEngine.isSensitiveTempPath("content://media/external/file/42"))
    }

    @Test
    fun secureDelete_removesExistingFileAndHandlesMissingFile() {
        val file = File(context.cacheDir, "temp_wipe_check.bin")
        file.writeBytes(ByteArray(4096) { 0x5A })
        assertTrue(file.exists())

        SecurityCryptoEngine.secureDelete(file)
        assertFalse(file.exists())

        // Calling again on missing/null file must be safe
        SecurityCryptoEngine.secureDelete(file)
        SecurityCryptoEngine.secureDelete(null)
    }

    @Test
    fun aes256GcmEnvelope_v2HeaderTamperingRejectedAndV1Readable() {
        val key = generateTestAes256Key()
        val plaintext = "Header auth verification payload".toByteArray(Charsets.UTF_8)
        val v2 = SecurityCryptoEngine.encryptBytes(plaintext, key)!!
        assertEquals(2.toByte(), v2[3])

        // Flip version byte (downgrade attack) — must fail GCM AAD authentication
        val downgraded = v2.copyOf().also { it[3] = 1.toByte() }
        assertTrue(SecurityCryptoEngine.isEncryptedEnvelope(downgraded))
        assertNull(SecurityCryptoEngine.decryptBytes(downgraded, key))

        // Unknown version must be rejected as non-envelope
        val badVersion = v2.copyOf().also { it[3] = 99.toByte() }
        assertFalse(SecurityCryptoEngine.isEncryptedEnvelope(badVersion))
        assertNull(SecurityCryptoEngine.decryptBytes(badVersion, key))

        // Legacy DCV\x01 envelope without AAD must remain readable for existing saved signatures
        val iv = ByteArray(12) { (it + 7).toByte() }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            key,
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        val ct = cipher.doFinal(plaintext)
        val legacyV1 = byteArrayOf(0x44, 0x43, 0x56, 1, 12) + iv + ct
        assertTrue(SecurityCryptoEngine.isEncryptedEnvelope(legacyV1))
        assertArrayEquals(plaintext, SecurityCryptoEngine.decryptBytes(legacyV1, key))
    }

    @Test
    fun writeEncryptedFile_overwritesExistingSafely() {
        val key = generateTestAes256Key()
        val target = File(context.cacheDir, "sig_overwrite_vault.sigenc")
        try {
            assertTrue(SecurityCryptoEngine.writeEncryptedFile(target, "FIRST".toByteArray(), key))
            assertTrue(SecurityCryptoEngine.writeEncryptedFile(target, "SECOND_LONGER".toByteArray(), key))
            assertArrayEquals("SECOND_LONGER".toByteArray(), SecurityCryptoEngine.readProtectedFile(target, key))
        } finally {
            SecurityCryptoEngine.secureDelete(target)
        }
    }
}
