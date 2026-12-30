package com.muaraai.sonora.data.sync

import androidx.room.withTransaction

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class SyncPairUri(
    val ip: String,
    val port: Int,
    val pin: String,
    val keyHex: String,
    val hostSnrId: String
)

data class PairedPeer(
    val peerId: String,
    val deviceToken: String,
    val hostName: String,
    val hostSnrId: String,
    val hostIp: String,
    val hostPort: Int
)

data class RemotePlayerState(
    val title: String,
    val artist: String,
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean
)

data class SyncLikedTrackDto(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long
)

data class SyncPlaylistDto(
    val name: String,
    val trackIds: List<String>
)

data class SyncSnapshot(
    val likedTracks: List<SyncLikedTrackDto>,
    val playlists: List<SyncPlaylistDto>
)

data class SyncPersistSummary(
    val likedCount: Int,
    val playlistCount: Int,
    val linkedTrackCount: Int
)

/**
 * Encrypts the paired device token at rest using Android Keystore (AES-256-GCM).
 * Transparently reads legacy plaintext tokens so existing pairings keep working.
 */
object SyncTokenCipher {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "sonora_sync_token_v1"
    private const val PREFIX = "enc1:"
    private const val GCM_TAG_BITS = 128

    private fun getOrCreateKey(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = ks.getKey(ALIAS, null) as? javax.crypto.SecretKey
        if (existing != null) return existing
        val gen = javax.crypto.KeyGenerator.getInstance(
            android.security.keystore.KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE
        )
        gen.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plaintext: String): String {
        return runCatching {
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ct.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
            PREFIX + android.util.Base64.encodeToString(combined, android.util.Base64.NO_WRAP)
        }.getOrElse { plaintext }
    }

    fun decrypt(stored: String): String? {
        if (!stored.startsWith(PREFIX)) return stored
        return runCatching {
            val raw = android.util.Base64.decode(stored.removePrefix(PREFIX), android.util.Base64.NO_WRAP)
            if (raw.isEmpty()) return null
            val ivLen = raw[0].toInt() and 0xFF
            if (ivLen <= 0 || raw.size <= 1 + ivLen) return null
            val iv = raw.copyOfRange(1, 1 + ivLen)
            val ct = raw.copyOfRange(1 + ivLen, raw.size)
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE,
                getOrCreateKey(),
                javax.crypto.spec.GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }
}

suspend fun persistSyncSnapshot(
    db: com.muaraai.sonora.data.db.SonoraDatabase,
    snapshot: SyncSnapshot,
    nowMs: Long = System.currentTimeMillis()
): SyncPersistSummary {
    val trackDao = db.trackDao()
    val playlistDao = db.playlistDao()
    val validLiked = snapshot.likedTracks
        .filter { it.id.isNotBlank() && it.id.length <= 128 }
        .distinctBy { it.id }
    val validPlaylists = snapshot.playlists
        .mapNotNull { pl ->
            val trimmed = pl.name.trim()
            if (trimmed.isEmpty()) null else pl.copy(name = trimmed)
        }

    var linkedTrackCount = 0
    db.withTransaction {
        val toUpsert = mutableListOf<com.muaraai.sonora.data.db.TrackEntity>()
        for (dto in validLiked) {
            val existing = trackDao.getById(dto.id)
            if (existing != null) {
                if (!existing.isLiked) {
                    trackDao.setLiked(existing.id, true, existing.likedAt ?: nowMs)
                }
            } else {
                toUpsert.add(
                    com.muaraai.sonora.data.db.TrackEntity(
                        id = dto.id,
                        source = com.muaraai.sonora.data.db.TrackSource.YOUTUBE,
                        title = dto.title.ifBlank { dto.id },
                        artist = dto.artist.ifBlank { "Unknown" },
                        durationMs = dto.durationMs.coerceAtLeast(0L),
                        addedAt = nowMs,
                        isLiked = true,
                        likedAt = nowMs
                    )
                )
            }
        }
        if (toUpsert.isNotEmpty()) {
            trackDao.upsertAll(toUpsert)
        }

        val existingPlaylists = playlistDao.getAll()
            .associateBy { it.name.trim().lowercase() }
            .toMutableMap()

        for (pl in validPlaylists) {
            val key = pl.name.lowercase()
            val playlistId = existingPlaylists[key]?.id ?: run {
                val created = com.muaraai.sonora.data.db.PlaylistEntity(
                    name = pl.name,
                    createdAt = nowMs,
                    updatedAt = nowMs
                )
                val newId = playlistDao.insert(created)
                existingPlaylists[key] = created.copy(id = newId)
                newId
            }
            val uniqueIds = pl.trackIds
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.length <= 128 }
                .distinct()
            for (tid in uniqueIds) {
                if (trackDao.getById(tid) != null && playlistDao.addTrack(playlistId, tid)) {
                    linkedTrackCount++
                }
            }
        }
    }
    return SyncPersistSummary(
        likedCount = validLiked.size,
        playlistCount = validPlaylists.size,
        linkedTrackCount = linkedTrackCount
    )
}

/**
 * Lightweight zero-dependency LAN Wi-Fi pairing client matching Sonora Desktop's
 * `desktop/src/sync.rs` wire format:
 * - Strictly RFC1918 IPv4 / IPv6 link-local only (WAN rejected)
 * - 4-byte big-endian length-prefixed frames
 * - AES-256-GCM encryption (`[12-byte nonce][ciphertext + 16-byte tag]`)
 */
object SonoraSyncClient {
    private const val MAX_FRAME_BYTES = 64 * 1024
    private const val DISCOVERY_PORT = 54322
    private const val DISCOVERY_TIMEOUT_MS = 1_500
    private val DISCOVERY_PROBE = "sonora_discover_v1".toByteArray(Charsets.UTF_8)
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val GCM_TAG_BITS = 128
    private const val NONCE_BYTES = 12
    private val rng = SecureRandom()

    fun parsePairUri(raw: String): SyncPairUri? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("sonora://pair?")) return null
        val query = trimmed.substringAfter("sonora://pair?")
        val params = mutableMapOf<String, String>()
        for (part in query.split('&')) {
            val idx = part.indexOf('=')
            if (idx <= 0) continue
            val k = part.substring(0, idx)
            val v = Uri.decode(part.substring(idx + 1))
            params[k] = v
        }
        val ip = params["ip"]?.trim().orEmpty()
        val port = params["port"]?.toIntOrNull() ?: return null
        val pin = params["pin"]?.trim().orEmpty()
        val keyHex = params["key"]?.trim().orEmpty()
        val hostId = params["id"]?.trim().orEmpty()
        if (ip.isEmpty() || port !in 1..65535 || !isValidPin(pin) || !isValidHexKey(keyHex)) {
            return null
        }
        if (!isPrivateLanIp(ip)) return null
        return SyncPairUri(ip, port, pin, keyHex, hostId)
    }

    /** Pure-JVM query parser helper usable in unit tests without Android Uri. */
    internal fun parsePairUriRaw(raw: String): SyncPairUri? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("sonora://pair?")) return null
        val query = trimmed.substringAfter("sonora://pair?")
        val params = mutableMapOf<String, String>()
        for (part in query.split('&')) {
            val idx = part.indexOf('=')
            if (idx <= 0) continue
            val k = part.substring(0, idx)
            val v = java.net.URLDecoder.decode(part.substring(idx + 1), "UTF-8")
            params[k] = v
        }
        val ip = params["ip"]?.trim().orEmpty()
        val port = params["port"]?.toIntOrNull() ?: return null
        val pin = params["pin"]?.trim().orEmpty()
        val keyHex = params["key"]?.trim().orEmpty()
        val hostId = params["id"]?.trim().orEmpty()
        if (ip.isEmpty() || port !in 1..65535 || !isValidPin(pin) || !isValidHexKey(keyHex)) {
            return null
        }
        if (!isPrivateLanIp(ip)) return null
        return SyncPairUri(ip, port, pin, keyHex, hostId)
    }

    private fun isValidPin(pin: String): Boolean =
        pin.length == 6 && pin.all { it in '0'..'9' }

    private fun isValidHexKey(keyHex: String): Boolean =
        keyHex.length == 64 && keyHex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /**
     * Strictly accepts numeric RFC1918 IPv4 or link-local IPv6 literals only.
     * Rejects hostnames to eliminate DNS rebinding / TOCTOU and main-thread DNS lookups.
     */
    fun isPrivateLanIp(host: String): Boolean {
        val clean = host.trim()
        val ipv4Parts = clean.split('.')
        if (ipv4Parts.size == 4) {
            val octets = ipv4Parts.map { part ->
                if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return false
                val n = part.toIntOrNull() ?: return false
                if (n !in 0..255) return false
                n
            }
            val o0 = octets[0]
            val o1 = octets[1]
            return o0 == 10 || (o0 == 172 && o1 in 16..31) || (o0 == 192 && o1 == 168)
        }
        // Only accept explicit bracketed/unbracketed numeric fe80:: link-local literals.
        val unbracketed = clean.removePrefix("[").removeSuffix("]")
        if (unbracketed.contains(':')) {
            val addr = try {
                InetAddress.getByName(unbracketed)
            } catch (_: Exception) {
                return false
            }
            return addr is Inet6Address && addr.isLinkLocalAddress
        }
        return false
    }

    fun encryptFrame(key: ByteArray, plaintext: ByteArray): ByteArray {
        require(key.size == 32) { "AES-256 key must be 32 bytes" }
        val nonce = ByteArray(NONCE_BYTES)
        rng.nextBytes(nonce)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        val ct = cipher.doFinal(plaintext)
        return nonce + ct
    }

    fun decryptFrame(key: ByteArray, frame: ByteArray): ByteArray {
        require(key.size == 32) { "AES-256 key must be 32 bytes" }
        require(frame.size >= NONCE_BYTES + 16) { "Frame too short" }
        val nonce = frame.copyOfRange(0, NONCE_BYTES)
        val ct = frame.copyOfRange(NONCE_BYTES, frame.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        return cipher.doFinal(ct)
    }

    fun computeAuthMacHex(tokenHex: String, nonce: String, tsMs: Long): String {
        val keyBytes = hexDecode(tokenHex)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        val digest = mac.doFinal("$nonce:$tsMs".toByteArray(Charsets.UTF_8))
        return hexEncode(digest)
    }

    suspend fun pair(
        uri: SyncPairUri,
        deviceName: String,
        snrId: String
    ): Result<PairedPeer> = withContext(Dispatchers.IO) {
        if (!isPrivateLanIp(uri.ip)) {
            return@withContext Result.failure(IllegalArgumentException("Only private LAN IPs are allowed"))
        }
        val key = try {
            hexDecode(uri.keyHex)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(uri.ip, uri.port), CONNECT_TIMEOUT_MS)
                socket.soTimeout = READ_TIMEOUT_MS
                val out = DataOutputStream(socket.getOutputStream())
                val inp = DataInputStream(socket.getInputStream())

                val req = JSONObject()
                    .put("type", "pair_req")
                    .put("pin", uri.pin)
                    .put("device_name", deviceName.take(64))
                    .put("snr_id", snrId.take(32))
                    .put("platform", "android")
                    .put("ts_ms", System.currentTimeMillis())
                val enc = encryptFrame(key, req.toString().toByteArray(Charsets.UTF_8))
                out.writeInt(enc.size)
                out.write(enc)
                out.flush()

                val respLen = inp.readInt()
                if (respLen <= 0 || respLen > MAX_FRAME_BYTES) {
                    return@withContext Result.failure(IllegalStateException("Invalid sync frame size"))
                }
                val respEnc = ByteArray(respLen)
                inp.readFully(respEnc)
                val respPlain = decryptFrame(key, respEnc).toString(Charsets.UTF_8)
                val json = JSONObject(respPlain)
                when (json.optString("type")) {
                    "pair_ok" -> Result.success(
                        PairedPeer(
                            peerId = json.getString("peer_id"),
                            deviceToken = json.getString("device_token"),
                            hostName = json.optString("host_name", "Sonora Desktop"),
                            hostSnrId = json.optString("host_snr_id", uri.hostSnrId),
                            hostIp = uri.ip,
                            hostPort = uri.port
                        )
                    )
                    "pair_err" -> Result.failure(
                        IllegalStateException(json.optString("reason", "Pairing rejected"))
                    )
                    else -> Result.failure(IllegalStateException("Unexpected sync response"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendRemoteCommand(
        peer: PairedPeer,
        cmd: String,
        positionMs: Long? = null
    ): Result<RemotePlayerState> = withContext(Dispatchers.IO) {
        if (!isPrivateLanIp(peer.hostIp)) {
            return@withContext Result.failure(IllegalArgumentException("Only private LAN IPs are allowed"))
        }
        val key = try {
            hexDecode(peer.deviceToken)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val nonceBytes = ByteArray(12)
        rng.nextBytes(nonceBytes)
        val nonce = hexEncode(nonceBytes)
        val tsMs = System.currentTimeMillis()
        val macHex = computeAuthMacHex(peer.deviceToken, nonce, tsMs)

        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(peer.hostIp, peer.hostPort), CONNECT_TIMEOUT_MS)
                socket.soTimeout = READ_TIMEOUT_MS
                val out = DataOutputStream(socket.getOutputStream())
                val inp = DataInputStream(socket.getInputStream())

                val req = JSONObject()
                    .put("type", "player_cmd")
                    .put("peer_id", peer.peerId)
                    .put("cmd", cmd)
                    .put("ts_ms", tsMs)
                    .put("nonce", nonce)
                    .put("mac_hex", macHex)
                if (positionMs != null) {
                    req.put("position_ms", positionMs)
                }
                val enc = encryptFrame(key, req.toString().toByteArray(Charsets.UTF_8))
                out.writeInt(enc.size)
                out.write(enc)
                out.flush()

                val respLen = inp.readInt()
                if (respLen <= 0 || respLen > MAX_FRAME_BYTES) {
                    return@withContext Result.failure(IllegalStateException("Invalid sync frame size"))
                }
                val respEnc = ByteArray(respLen)
                inp.readFully(respEnc)
                val respPlain = decryptFrame(key, respEnc).toString(Charsets.UTF_8)
                val json = JSONObject(respPlain)
                when (json.optString("type")) {
                    "player_state" -> Result.success(
                        RemotePlayerState(
                            title = json.optString("title", ""),
                            artist = json.optString("artist", ""),
                            positionMs = json.optLong("position_ms", 0L),
                            durationMs = json.optLong("duration_ms", 0L),
                            isPlaying = json.optBoolean("is_playing", false)
                        )
                    )
                    "auth_err" -> Result.failure(
                        IllegalStateException(json.optString("reason", "Authentication rejected"))
                    )
                    else -> Result.failure(IllegalStateException("Unexpected sync response"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseSyncSnapshotJson(rawJson: String): SyncSnapshot {
        val root = Json.parseToJsonElement(rawJson).jsonObject
        val likedArr = root["liked_tracks"]?.jsonArray
        val liked = mutableListOf<SyncLikedTrackDto>()
        if (likedArr != null) {
            for (el in likedArr) {
                val obj = el as? JsonObject ?: continue
                val id = obj["id"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (id.isEmpty()) continue
                liked.add(
                    SyncLikedTrackDto(
                        id = id,
                        title = obj["title"]?.jsonPrimitive?.content.orEmpty(),
                        artist = obj["artist"]?.jsonPrimitive?.content.orEmpty(),
                        durationMs = obj["duration_ms"]?.jsonPrimitive?.longOrNull ?: 0L
                    )
                )
            }
        }
        val plArr = root["playlists"]?.jsonArray
        val pls = mutableListOf<SyncPlaylistDto>()
        if (plArr != null) {
            for (el in plArr) {
                val obj = el as? JsonObject ?: continue
                val name = obj["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (name.isEmpty()) continue
                val ids = obj["track_ids"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.content.trim().takeIf(String::isNotEmpty) }
                    .orEmpty()
                pls.add(SyncPlaylistDto(name = name, trackIds = ids))
            }
        }
        return SyncSnapshot(likedTracks = liked, playlists = pls)
    }

    suspend fun pullSnapshot(peer: PairedPeer): Result<SyncSnapshot> = withContext(Dispatchers.IO) {
        if (!isPrivateLanIp(peer.hostIp)) {
            return@withContext Result.failure(IllegalArgumentException("Only private LAN IPs are allowed"))
        }
        val key = try {
            hexDecode(peer.deviceToken)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val nonceBytes = ByteArray(12)
        rng.nextBytes(nonceBytes)
        val nonce = hexEncode(nonceBytes)
        val tsMs = System.currentTimeMillis()
        val macHex = computeAuthMacHex(peer.deviceToken, nonce, tsMs)

        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(peer.hostIp, peer.hostPort), CONNECT_TIMEOUT_MS)
                socket.soTimeout = READ_TIMEOUT_MS
                val out = DataOutputStream(socket.getOutputStream())
                val inp = DataInputStream(socket.getInputStream())

                val req = JSONObject()
                    .put("type", "sync_pull")
                    .put("peer_id", peer.peerId)
                    .put("ts_ms", tsMs)
                    .put("nonce", nonce)
                    .put("mac_hex", macHex)
                val enc = encryptFrame(key, req.toString().toByteArray(Charsets.UTF_8))
                out.writeInt(enc.size)
                out.write(enc)
                out.flush()

                val respLen = inp.readInt()
                if (respLen <= 0 || respLen > MAX_FRAME_BYTES) {
                    return@withContext Result.failure(IllegalStateException("Invalid sync frame size"))
                }
                val respEnc = ByteArray(respLen)
                inp.readFully(respEnc)
                val respPlain = decryptFrame(key, respEnc).toString(Charsets.UTF_8)
                val json = JSONObject(respPlain)
                when (json.optString("type")) {
                    "sync_snapshot" -> Result.success(parseSyncSnapshotJson(respPlain))
                    "auth_err" -> Result.failure(
                        IllegalStateException(json.optString("reason", "Authentication rejected"))
                    )
                    else -> Result.failure(IllegalStateException("Unexpected sync response"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pollAndroidCommands(peer: PairedPeer): Result<List<Pair<String, Long?>>> = withContext(Dispatchers.IO) {
        if (!isPrivateLanIp(peer.hostIp)) {
            return@withContext Result.failure(IllegalArgumentException("Only private LAN IPs are allowed"))
        }
        val key = try {
            hexDecode(peer.deviceToken)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val nonceBytes = ByteArray(12)
        rng.nextBytes(nonceBytes)
        val nonce = hexEncode(nonceBytes)
        val tsMs = System.currentTimeMillis()
        val macHex = computeAuthMacHex(peer.deviceToken, nonce, tsMs)

        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(peer.hostIp, peer.hostPort), CONNECT_TIMEOUT_MS)
                socket.soTimeout = READ_TIMEOUT_MS
                val out = DataOutputStream(socket.getOutputStream())
                val inp = DataInputStream(socket.getInputStream())

                val req = JSONObject()
                    .put("type", "poll_android_cmds")
                    .put("peer_id", peer.peerId)
                    .put("ts_ms", tsMs)
                    .put("nonce", nonce)
                    .put("mac_hex", macHex)
                val enc = encryptFrame(key, req.toString().toByteArray(Charsets.UTF_8))
                out.writeInt(enc.size)
                out.write(enc)
                out.flush()

                val respLen = inp.readInt()
                if (respLen <= 0 || respLen > MAX_FRAME_BYTES) {
                    return@withContext Result.failure(IllegalStateException("Invalid sync frame size"))
                }
                val respEnc = ByteArray(respLen)
                inp.readFully(respEnc)
                val respPlain = decryptFrame(key, respEnc).toString(Charsets.UTF_8)
                val json = JSONObject(respPlain)
                when (json.optString("type")) {
                    "android_cmd_batch" -> {
                        val arr = json.optJSONArray("cmds")
                        val cmds = mutableListOf<Pair<String, Long?>>()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val c = obj.optString("cmd", "").trim()
                                if (c.isEmpty()) continue
                                val pos = if (obj.isNull("position_ms")) null else obj.optLong("position_ms")
                                cmds.add(c to pos)
                            }
                        }
                        Result.success(cmds)
                    }
                    "auth_err" -> Result.failure(
                        IllegalStateException(json.optString("reason", "Authentication rejected"))
                    )
                    else -> Result.failure(IllegalStateException("Unexpected sync response"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseDiscoveryReply(rawJson: String, senderIp: String): Pair<String, Int>? {
        if (!isPrivateLanIp(senderIp)) return null
        val root = runCatching { Json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        if (root["type"]?.jsonPrimitive?.content != "sonora_here") return null
        val snrId = root["snr_id"]?.jsonPrimitive?.content?.trim().orEmpty()
        val port = root["port"]?.jsonPrimitive?.longOrNull?.toInt() ?: return null
        if (snrId.isEmpty() || port !in 1..65535) return null
        return snrId to port
    }

    /**
     * Broadcasts a non-sensitive LAN UDP probe to relocate a previously paired Desktop
     * after switching Wi-Fi networks or DHCP IP rotation (zero secrets sent).
     */
    suspend fun discoverDesktopBySnrId(targetSnrId: String): Pair<String, Int>? =
        withContext(Dispatchers.IO) {
            if (targetSnrId.isBlank()) return@withContext null
            try {
                java.net.DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = DISCOVERY_TIMEOUT_MS
                    val broadcastAddr = InetAddress.getByName("255.255.255.255")
                    val packet = java.net.DatagramPacket(
                        DISCOVERY_PROBE,
                        DISCOVERY_PROBE.size,
                        broadcastAddr,
                        DISCOVERY_PORT
                    )
                    socket.send(packet)
                    val buf = ByteArray(512)
                    val deadline = System.currentTimeMillis() + DISCOVERY_TIMEOUT_MS
                    while (System.currentTimeMillis() < deadline) {
                        val resp = java.net.DatagramPacket(buf, buf.size)
                        socket.receive(resp)
                        val senderIp = resp.address?.hostAddress ?: continue
                        val text = String(resp.data, 0, resp.length, Charsets.UTF_8)
                        val parsed = parseDiscoveryReply(text, senderIp) ?: continue
                        if (parsed.first == targetSnrId) {
                            return@withContext senderIp to parsed.second
                        }
                    }
                    null
                }
            } catch (_: Exception) {
                null
            }
        }

    internal fun hexEncode(bytes: ByteArray): String {
        val hex = "0123456789abcdef"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(hex[v ushr 4])
            sb.append(hex[v and 0x0F])
        }
        return sb.toString()
    }

    internal fun hexDecode(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "Odd hex length" }
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            val hi = clean[i * 2].digitToInt(16)
            val lo = clean[i * 2 + 1].digitToInt(16)
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}
