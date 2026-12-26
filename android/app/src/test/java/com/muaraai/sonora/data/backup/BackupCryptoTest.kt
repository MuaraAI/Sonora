package com.muaraai.sonora.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class BackupCryptoTest {

    @Test
    fun encryptAndDecrypt_roundTripsPayload() {
        val original = "{\"displayName\":\"Curzy\",\"events\":42}".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(original, "secret123")
        val decrypted = BackupCrypto.decrypt(encrypted, "secret123")
        assertArrayEquals(original, decrypted)
    }

    @Test(expected = Exception::class)
    fun decrypt_failsWithWrongPassphrase() {
        val encrypted = BackupCrypto.encrypt("hello".toByteArray(), "correct")
        BackupCrypto.decrypt(encrypted, "wrongpass")
    }

    @Test(expected = IllegalArgumentException::class)
    fun decrypt_rejectsInvalidMagicHeader() {
        BackupCrypto.decrypt(ByteArray(64) { 0x42 }, "secret123")
    }
}
