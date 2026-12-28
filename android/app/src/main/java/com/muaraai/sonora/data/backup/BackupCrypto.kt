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
 * v2 format: [4B magic "SNRA"] [1B version=2] [16B salt] [12B IV] [ciphertext + 16B GCM tag]
 * with the 33-byte header bound as GCM AAD.
 * Decrypt also accepts legacy v1 blobs (no AAD, 100k iterations) for backward compatibility.
 */
object BackupCrypto {
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'N'.code.toByte(), 'R'.code.toByte(), 'A'.code.toByte())
    private const val VERSION_V1: Byte = 1
    private const val VERSION_V2: Byte = 2
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val HEADER_LEN = 4 + 1 + SALT_LEN + IV_LEN
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val ITERATIONS_V1 = 100_000
    private const val ITERATIONS_V2 = 210_000
    const val MIN_PASSPHRASE_LEN = 6

    fun encrypt(plaintext: ByteArray, passphrase: String): ByteArray {
        val clean = passphrase.trim()
        require(clean.length >= MIN_PASSPHRASE_LEN) {
            "Passphrase must be at least $MIN_PASSPHRASE_LEN non-blank characters"
        }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also(rng::nextBytes)
        val iv = ByteArray(IV_LEN).also(rng::nextBytes)
        val header = ByteBuffer.allocate(HEADER_LEN)
            .put(MAGIC)
            .put(VERSION_V2)
            .put(salt)
            .put(iv)
            .array()

        val keyBytes = deriveKeyBytes(passphrase, salt, ITERATIONS_V2)
        val ciphertext = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(header)
            cipher.doFinal(plaintext)
        } finally {
            keyBytes.fill(0)
        }

        return ByteBuffer.allocate(header.size + ciphertext.size)
            .put(header)
            .put(ciphertext)
            .array()
    }

    fun decrypt(blob: ByteArray, passphrase: String): ByteArray {
        require(passphrase.isNotBlank()) { "Passphrase must not be blank" }
        val minSize = HEADER_LEN + 16
        require(blob.size >= minSize) { "Invalid backup file" }

        val buf = ByteBuffer.wrap(blob)
        val magic = ByteArray(MAGIC.size).also(buf::get)
        require(magic.contentEquals(MAGIC)) { "Not a Sonora backup file" }

        val version = buf.get()
        require(version == VERSION_V1 || version == VERSION_V2) {
            "Unsupported backup version: $version"
        }

        val salt = ByteArray(SALT_LEN).also(buf::get)
        val iv = ByteArray(IV_LEN).also(buf::get)
        val ciphertext = ByteArray(buf.remaining()).also(buf::get)
        val iterations = if (version == VERSION_V2) ITERATIONS_V2 else ITERATIONS_V1

        val keyBytes = deriveKeyBytes(passphrase, salt, iterations)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
            if (version == VERSION_V2) {
                cipher.updateAAD(blob, 0, HEADER_LEN)
            }
            cipher.doFinal(ciphertext)
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun deriveKeyBytes(passphrase: String, salt: ByteArray, iterations: Int): ByteArray {
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}
