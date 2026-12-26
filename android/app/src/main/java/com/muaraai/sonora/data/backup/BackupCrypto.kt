package com.muaraai.sonora.data.backup

import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated encryption for Sonora local backups:
 * Format: [4B magic "SNRA"] [1B version=1] [16B salt] [12B IV] [ciphertext + 16B GCM tag]
 */
object BackupCrypto {
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'N'.code.toByte(), 'R'.code.toByte(), 'A'.code.toByte())
    private const val VERSION: Byte = 1
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val ITERATIONS = 100_000

    fun encrypt(plaintext: ByteArray, passphrase: String): ByteArray {
        require(passphrase.length >= 4) { "Passphrase must be at least 4 characters" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also(rng::nextBytes)
        val iv = ByteArray(IV_LEN).also(rng::nextBytes)
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)

        return ByteBuffer.allocate(MAGIC.size + 1 + SALT_LEN + IV_LEN + ciphertext.size)
            .put(MAGIC)
            .put(VERSION)
            .put(salt)
            .put(iv)
            .put(ciphertext)
            .array()
    }

    fun decrypt(blob: ByteArray, passphrase: String): ByteArray {
        val minSize = MAGIC.size + 1 + SALT_LEN + IV_LEN + 16
        require(blob.size >= minSize) { "Invalid backup file" }

        val buf = ByteBuffer.wrap(blob)
        val magic = ByteArray(MAGIC.size).also(buf::get)
        require(magic.contentEquals(MAGIC)) { "Not a Sonora backup file" }

        val version = buf.get()
        require(version == VERSION) { "Unsupported backup version: $version" }

        val salt = ByteArray(SALT_LEN).also(buf::get)
        val iv = ByteArray(IV_LEN).also(buf::get)
        val ciphertext = ByteArray(buf.remaining()).also(buf::get)
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(derived, "AES")
    }
}
