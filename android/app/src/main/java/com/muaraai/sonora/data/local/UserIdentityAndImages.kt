package com.muaraai.sonora.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom

data class SonoraUserId(
    val numberId: String,
    val hashId: String
)

object UserIdentityHelper {
    fun generateOfflineId(): SonoraUserId {
        val seed = ByteArray(16)
        SecureRandom().nextBytes(seed)
        val digest = MessageDigest.getInstance("SHA-256").digest(seed)
        val hex10 = digest.take(5).joinToString("") { "%02X".format(it) }
        val hashId = "SNR-$hex10"
        var num = 0L
        for (i in 0 until 8) {
            num = (num shl 8) or (digest[i].toLong() and 0xFFL)
        }
        val positive = if (num == Long.MIN_VALUE) 0L else kotlin.math.abs(num)
        val numberId = (positive % 10_000_000_000L).toString().padStart(10, '0')
        return SonoraUserId(numberId = numberId, hashId = hashId)
    }
}

object SquareImageHelper {
    private const val MAX_INPUT_BYTES = 12 * 1024 * 1024

    suspend fun saveSquareJpeg(
        context: Context,
        sourceUri: Uri,
        destFile: File,
        targetSizePx: Int = 512,
        quality: Int = 88
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_INPUT_BYTES) error("Image is too large (max 12 MB)")
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            } ?: error("Cannot read selected image")

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("Invalid image file")

            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (maxDim / (sample * 2) >= targetSizePx) {
                sample *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: error("Could not decode image")

            val squareSize = minOf(decoded.width, decoded.height)
            val cropX = (decoded.width - squareSize) / 2
            val cropY = (decoded.height - squareSize) / 2
            val cropped = Bitmap.createBitmap(decoded, cropX, cropY, squareSize, squareSize)
            val scaled = if (squareSize != targetSizePx) {
                Bitmap.createScaledBitmap(cropped, targetSizePx, targetSizePx, true)
            } else {
                cropped
            }

            destFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
            try {
                FileOutputStream(tmpFile).use { out ->
                    check(scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                        "Failed to compress image"
                    }
                    out.flush()
                }
                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    tmpFile.copyTo(destFile, overwrite = true)
                    tmpFile.delete()
                }
            } catch (t: Throwable) {
                tmpFile.delete()
                throw t
            } finally {
                if (scaled !== cropped) scaled.recycle()
                if (cropped !== decoded) cropped.recycle()
                decoded.recycle()
            }

            Uri.fromFile(destFile)
                .buildUpon()
                .appendQueryParameter("v", System.currentTimeMillis().toString())
                .build()
                .toString()
        }
    }

    fun profileAvatarFile(context: Context): File =
        File(File(context.filesDir, "profile"), "avatar.jpg")

    fun customCoverFile(context: Context, trackId: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(trackId.toByteArray(Charsets.UTF_8))
        val name = digest.take(10).joinToString("") { "%02x".format(it) }
        return File(File(context.filesDir, "custom_covers"), "$name.jpg")
    }
}
