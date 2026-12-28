package com.example.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Centralized cryptographic utility for DeloCraft:
 * - Upgrades PDF protection to AES-256 (PDF AESV3 / SHA-256).
 * - Encrypts private app-stored files (such as saved signatures) with a hardware-backed
 *   Android Keystore AES-256-GCM key and 128-bit authentication tag.
 * - Zero-wipes sensitive temporary files (decrypted PDFs, removed signatures) before deleting.
 * - Never logs keys, passwords, or decrypted document content.
 */
object SecurityCryptoEngine {
    const val PDF_AES_KEY_LENGTH_BITS = 256
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "delocraft_vault_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val MAX_WIPE_BYTES = 16L * 1024L * 1024L
    private const val WIPE_CHUNK_BYTES = 64 * 1024
    private const val ENCRYPTED_FORMAT_VERSION_V1: Byte = 1
    private const val ENCRYPTED_FORMAT_VERSION_V2: Byte = 2
    private const val MAGIC_PREFIX_LEN = 3
    private const val HEADER_LEN = MAGIC_PREFIX_LEN + 1 + 1 // "DCV" + version + ivLen

    private val ENVELOPE_PREFIX = byteArrayOf(0x44, 0x43, 0x56) // "DCV"
    private val secureRandom = SecureRandom()
    private val keyLock = Any()

    /**
     * Builds a standardized PDF AES-256 protection policy (AESV3 / SHA-256).
     */
    fun createPdfProtectionPolicy(
        password: String,
        permissions: AccessPermission
    ): StandardProtectionPolicy {
        return StandardProtectionPolicy(password, password, permissions).apply {
            encryptionKeyLength = PDF_AES_KEY_LENGTH_BITS
            isPreferAES = true
        }
    }

    /**
     * Returns true when [pathOrUri] points to a decrypted temporary PDF file
     * that must never be persisted to disk caches.
     */
    fun isSensitiveTempPath(pathOrUri: String): Boolean {
        val fileName = pathOrUri.substringAfterLast('/').substringAfterLast('\\')
        return fileName.startsWith("unlocked_", ignoreCase = true) ||
            pathOrUri.contains("/delocraft_temp/unlocked_", ignoreCase = true)
    }

    /**
     * Checks whether raw bytes carry a supported DeloCraft authenticated encryption envelope.
     */
    fun isEncryptedEnvelope(bytes: ByteArray): Boolean {
        if (bytes.size <= HEADER_LEN + GCM_IV_LENGTH_BYTES) return false
        for (i in ENVELOPE_PREFIX.indices) {
            if (bytes[i] != ENVELOPE_PREFIX[i]) return false
        }
        val version = bytes[MAGIC_PREFIX_LEN]
        return version == ENCRYPTED_FORMAT_VERSION_V1 || version == ENCRYPTED_FORMAT_VERSION_V2
    }

    /**
     * Encrypts [plaintext] using AES-256-GCM with the provided [secretKey] (defaults to
     * the non-exportable Android Keystore master key). Writes the "DCV\x02" envelope which
     * binds the header (magic, version, IV length) as GCM associated data.
     * Returns null if the hardware keystore is unavailable.
     */
    fun encryptBytes(
        plaintext: ByteArray,
        secretKey: SecretKey? = getOrCreateKeystoreKey()
    ): ByteArray? {
        val key = secretKey ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val iv = if (isKeystoreKey(key)) {
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.iv
        } else {
            ByteArray(GCM_IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }.also { randomIv ->
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, randomIv))
            }
        }
        if (iv == null || iv.size != GCM_IV_LENGTH_BYTES) return null
        val header = ByteArray(HEADER_LEN).apply {
            ENVELOPE_PREFIX.copyInto(this, 0)
            this[MAGIC_PREFIX_LEN] = ENCRYPTED_FORMAT_VERSION_V2
            this[MAGIC_PREFIX_LEN + 1] = iv.size.toByte()
        }
        cipher.updateAAD(header)
        val ciphertext = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(header.size + iv.size + ciphertext.size)
            .put(header)
            .put(iv)
            .put(ciphertext)
            .array()
    }

    /**
     * Decrypts an authenticated "DCV\x02" (or legacy "DCV\x01") AES-256-GCM payload.
     * Returns null if the envelope is malformed, tampered with, or the key is unavailable.
     */
    fun decryptBytes(
        envelope: ByteArray,
        secretKey: SecretKey? = getOrCreateKeystoreKey()
    ): ByteArray? {
        if (!isEncryptedEnvelope(envelope)) return null
        val key = secretKey ?: return null
        return runCatching {
            val version = envelope[MAGIC_PREFIX_LEN]
            val ivLen = envelope[MAGIC_PREFIX_LEN + 1].toInt() and 0xFF
            if (ivLen != GCM_IV_LENGTH_BYTES) return@runCatching null
            val ivStart = HEADER_LEN
            val cipherStart = ivStart + ivLen
            if (cipherStart >= envelope.size) return@runCatching null
            val iv = envelope.copyOfRange(ivStart, cipherStart)
            val ciphertext = envelope.copyOfRange(cipherStart, envelope.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            if (version == ENCRYPTED_FORMAT_VERSION_V2) {
                cipher.updateAAD(envelope, 0, HEADER_LEN)
            }
            cipher.doFinal(ciphertext)
        }.getOrNull()
    }

    /**
     * Atomically writes [plaintext] encrypted with AES-256-GCM to [destination].
     * Never deletes an existing destination prior to replacement.
     * Returns false if encryption fails (never silently writes unencrypted data on Android).
     */
    fun writeEncryptedFile(
        destination: File,
        plaintext: ByteArray,
        secretKey: SecretKey? = getOrCreateKeystoreKey()
    ): Boolean {
        val encrypted = encryptBytes(plaintext, secretKey) ?: return false
        val parent = destination.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmp = File(parent, "${destination.name}.enc.tmp")
        return try {
            FileOutputStream(tmp, false).use { out ->
                out.write(encrypted)
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (tmp.renameTo(destination)) {
                true
            } else {
                tmp.copyTo(destination, overwrite = true)
                secureDelete(tmp)
                destination.exists() && destination.length() > 0L
            }
        } catch (_: Throwable) {
            secureDelete(tmp)
            false
        }
    }

    /**
     * Reads bytes from [file], decrypting AES-256-GCM envelopes transparently.
     * Supports legacy plaintext files saved by older app versions so existing user
     * signatures continue to work seamlessly.
     */
    fun readProtectedFile(
        file: File,
        secretKey: SecretKey? = getOrCreateKeystoreKey()
    ): ByteArray? {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        return if (isEncryptedEnvelope(raw)) {
            decryptBytes(raw, secretKey)
        } else {
            raw
        }
    }

    /**
     * Decodes a saved signature image, decrypting AES-256-GCM envelopes in memory only.
     * Never writes decrypted signature bytes to temporary storage.
     * If a legacy unencrypted PNG is detected and the Android Keystore is available,
     * transparently upgrades it to AES-256-GCM at rest.
     */
    fun decodeProtectedBitmap(
        filePath: String,
        migrateLegacyIfPlaintext: Boolean = true
    ): Bitmap? {
        val file = File(filePath)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        val key = getOrCreateKeystoreKey()
        val imageBytes = if (isEncryptedEnvelope(raw)) {
            decryptBytes(raw, key) ?: return null
        } else {
            if (migrateLegacyIfPlaintext && key != null) {
                runCatching { writeEncryptedFile(file, raw, key) }
            }
            raw
        }
        return try {
            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
        } finally {
            imageBytes.fill(0)
        }
    }

    /**
     * Overwrites sensitive temporary file contents with zeroes (capped for speed on huge files),
     * truncates to 0 bytes, and deletes the file.
     */
    fun secureDelete(file: File?) {
        if (file == null || !file.exists()) return
        if (!file.isFile) {
            runCatching { file.deleteRecursively() }
            return
        }
        runCatching {
            val totalLen = file.length()
            if (totalLen > 0L) {
                RandomAccessFile(file, "rw").use { raf ->
                    var remaining = totalLen.coerceAtMost(MAX_WIPE_BYTES)
                    val zeros = ByteArray(WIPE_CHUNK_BYTES)
                    raf.seek(0L)
                    while (remaining > 0L) {
                        val count = remaining.coerceAtMost(zeros.size.toLong()).toInt()
                        raf.write(zeros, 0, count)
                        remaining -= count
                    }
                    raf.setLength(0L)
                    runCatching { raf.fd.sync() }
                }
            }
        }
        runCatching { file.delete() }
    }

    private fun isKeystoreKey(key: SecretKey): Boolean =
        key.encoded == null

    private fun getOrCreateKeystoreKey(): SecretKey? {
        return synchronized(keyLock) {
            runCatching {
                val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
                if (existing != null) return@runCatching existing

                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                generator.init(spec)
                generator.generateKey()
            }.getOrNull()
        }
    }
}
