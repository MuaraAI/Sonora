package com.muaraai.sonora.data.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SonoraSyncClientTest {

    @Test
    fun rejectsPublicIpsAndAllowsRfc1918() {
        assertTrue(SonoraSyncClient.isPrivateLanIp("192.168.1.12"))
        assertTrue(SonoraSyncClient.isPrivateLanIp("10.0.0.5"))
        assertTrue(SonoraSyncClient.isPrivateLanIp("172.16.0.1"))
        assertFalse(SonoraSyncClient.isPrivateLanIp("8.8.8.8"))
        assertFalse(SonoraSyncClient.isPrivateLanIp("172.32.0.1"))
        assertFalse(SonoraSyncClient.isPrivateLanIp("1.1.1.1"))
    }

    @Test
    fun parsesValidPairUriAndBlocksWan() {
        val key = "ab".repeat(32)
        val ok = SonoraSyncClient.parsePairUriRaw(
            "sonora://pair?v=1&ip=192.168.1.12&port=54321&pin=849201&key=$key&id=SNR-HOST01"
        )
        assertNotNull(ok)
        assertEquals("192.168.1.12", ok?.ip)
        assertEquals(54321, ok?.port)
        assertEquals("849201", ok?.pin)

        val wan = SonoraSyncClient.parsePairUriRaw(
            "sonora://pair?v=1&ip=8.8.8.8&port=54321&pin=849201&key=$key&id=SNR-HOST01"
        )
        assertNull(wan)
    }

    @Test
    fun aesGcmRoundtripAndTamperDetection() {
        val key = ByteArray(32) { it.toByte() }
        val payload = """{"type":"pair_req","pin":"849201"}""".toByteArray(Charsets.UTF_8)
        val enc = SonoraSyncClient.encryptFrame(key, payload)
        val dec = SonoraSyncClient.decryptFrame(key, enc)
        assertArrayEquals(payload, dec)

        val tampered = enc.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x55).toByte()
        var failed = false
        try {
            SonoraSyncClient.decryptFrame(key, tampered)
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun computesDeterministicHmacAuthHex() {
        val token = "11".repeat(32)
        val mac1 = SonoraSyncClient.computeAuthMacHex(token, "nonce123", 1700000000000L)
        val mac2 = SonoraSyncClient.computeAuthMacHex(token, "nonce123", 1700000000000L)
        assertEquals(64, mac1.length)
        assertEquals(mac1, mac2)
    }

    @Test
    fun parsesSyncSnapshotJson() {
        val raw = """{"type":"sync_snapshot","liked_tracks":[{"id":"yt:abc","title":"Nina","artist":".Feast","duration_ms":277000}],"playlists":[{"name":"Chill","track_ids":["yt:abc"]}]}"""
        val snap = SonoraSyncClient.parseSyncSnapshotJson(raw)
        assertEquals(1, snap.likedTracks.size)
        assertEquals("yt:abc", snap.likedTracks[0].id)
        assertEquals(1, snap.playlists.size)
        assertEquals("Chill", snap.playlists[0].name)
        assertEquals(listOf("yt:abc"), snap.playlists[0].trackIds)
    }

    @Test
    fun parsesDiscoveryReplyAndRejectsWanSender() {
        val raw = """{"type":"sonora_here","v":1,"snr_id":"SNR-HOST01","port":54321,"name":"Omarchy"}"""
        val ok = SonoraSyncClient.parseDiscoveryReply(raw, "192.168.1.12")
        assertNotNull(ok)
        assertEquals("SNR-HOST01", ok?.first)
        assertEquals(54321, ok?.second)
        assertNull(SonoraSyncClient.parseDiscoveryReply(raw, "8.8.8.8"))
    }
}
