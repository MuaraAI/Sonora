package com.muaraai.sonora.ui.stats

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.muaraai.sonora.R
import com.muaraai.sonora.domain.StatsAggregator
import com.muaraai.sonora.domain.StatsSourceFilter
import com.muaraai.sonora.domain.model.StatsSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.ZoneId

enum class ShareCardFormat(val width: Int, val height: Int, val label: String) {
    STORY(1080, 1920, "9:16"),
    PORTRAIT(1080, 1350, "4:5"),
    SQUARE(1080, 1080, "1:1")
}

object ShareCardRenderer {

    private const val COLOR_BG = 0xFF0F1115.toInt()
    private const val COLOR_SURFACE = 0xFF171A20.toInt()
    private const val COLOR_SURFACE_ALT = 0xFF1E232B.toInt()
    private const val COLOR_TEXT = 0xFFF0EEE9.toInt()
    private const val COLOR_MUTED = 0xFFA3A8B2.toInt()
    private const val COLOR_ACCENT = 0xFF2DC49A.toInt()
    private const val COLOR_BORDER = 0xFF3B4250.toInt()
    private const val WATERMARK = "sonora.muaraai.com"

    suspend fun renderAndShare(
        context: Context,
        summary: StatsSummary,
        format: ShareCardFormat,
        displayName: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = renderBitmap(summary, format, displayName, context = context)
            shareBitmap(context, bitmap, format).getOrThrow()
        }
    }

    suspend fun shareBitmap(
        context: Context,
        bitmap: Bitmap,
        format: ShareCardFormat
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            val outFile = File(cacheDir, "sonora_wrapped_${format.name.lowercase()}.png")
            FileOutputStream(outFile).use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "Failed to encode share card PNG"
                }
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("Sonora Stats", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "Share Sonora Stats").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        }
    }

    suspend fun saveToGallery(
        context: Context,
        bitmap: Bitmap,
        format: ShareCardFormat
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val filename = "sonora_${format.name.lowercase()}_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Sonora")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create gallery entry")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        "Failed to encode gallery PNG"
                    }
                    out.flush()
                } ?: error("Could not write image")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
            } catch (t: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw t
            }
            filename
        }
    }

    fun renderBitmap(
        summary: StatsSummary,
        format: ShareCardFormat,
        displayName: String = "",
        dataUsageLabel: String? = null,
        topTracksCount: Int = 5,
        avatarPath: String? = null,
        userIdLabel: String? = null,
        visualSeed: Int = 0,
        sourceFilter: StatsSourceFilter = StatsSourceFilter.ALL,
        artworkByTrackId: Map<String, String?> = emptyMap(),
        context: Context? = null
    ): Bitmap {
        val w = format.width.toFloat()
        val h = format.height.toFloat()
        val bitmap = Bitmap.createBitmap(format.width, format.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        canvas.drawColor(COLOR_BG)

        val margin = 64f
        val cardRect = RectF(margin, margin, w - margin, h - margin)
        val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SURFACE }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 40f, 40f, surfacePaint)
        drawCardBackdrop(canvas, cardRect, visualSeed)
        canvas.drawRoundRect(cardRect, 40f, 40f, borderPaint)

        val isSquare = format == ShareCardFormat.SQUARE
        val iconLeft = margin + 56f
        val iconTop = margin + if (isSquare) 40f else 56f
        val markSize = if (isSquare) 60f else 72f
        drawSonoraMark(canvas, iconLeft, iconTop, markSize)
        if (!avatarPath.isNullOrBlank()) {
            drawCircularAvatar(canvas, avatarPath, w - margin - 56f - markSize, iconTop, markSize)
        }

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = if (isSquare) 38f else 44f
            typeface = brandTypeface(context, bold = true)
        }
        canvas.drawText("sonora", iconLeft + markSize + 20f, iconTop + (markSize * 0.72f), brandPaint)

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = if (isSquare) 24f else 28f
            typeface = brandMonoTypeface(context)
        }
        val zone = runCatching { ZoneId.of(summary.zoneId) }.getOrDefault(ZoneId.systemDefault())
        val dateRange = StatsAggregator.formatDateRange(summary.period, zone)
        val exportedAt = StatsAggregator.formatExportTimestamp(zone)
        val cleanName = displayName.trim()
        val periodMeta = if (cleanName.isNotEmpty()) {
            "$cleanName · ${summary.period.label}"
        } else {
            summary.period.label
        }
        val metaTop = iconTop + if (isSquare) 100f else 128f
        val metaStep = if (isSquare) 30f else 38f
        canvas.drawText(periodMeta, iconLeft, metaTop, metaPaint)
        canvas.drawText(dateRange, iconLeft, metaTop + metaStep, metaPaint)

        val heroY = when (format) {
            ShareCardFormat.STORY -> 470f
            ShareCardFormat.PORTRAIT -> 415f
            ShareCardFormat.SQUARE -> 332f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = if (isSquare) 24f else 30f
            typeface = Typeface.SANS_SERIF
        }
        canvas.drawText("Total listening time", iconLeft, heroY - (if (isSquare) 66f else 96f), labelPaint)

        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = when (format) {
                ShareCardFormat.STORY -> 118f
                ShareCardFormat.PORTRAIT -> 96f
                ShareCardFormat.SQUARE -> 76f
            }
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(
            StatsAggregator.formatDurationHuman(summary.totalListenedMs),
            iconLeft,
            heroY,
            heroPaint
        )

        val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = if (isSquare) 26f else 32f
            typeface = brandTypeface(context, bold = false)
        }
        canvas.drawText("${summary.streakDays}-day listening streak", iconLeft, heroY + (if (isSquare) 40f else 62f), streakPaint)

        val barTop = heroY + if (isSquare) 62f else 114f
        val barRight = w - margin - 56f
        val barWidth = barRight - iconLeft
        var rowY: Float
        if (sourceFilter == StatsSourceFilter.ALL) {
            val barH = if (isSquare) 16f else 20f
            val barRect = RectF(iconLeft, barTop, barRight, barTop + barH)
            val barBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SURFACE_ALT }
            canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, barBgPaint)

            val total = summary.totalListenedMs.coerceAtLeast(1L)
            val ytFraction = (summary.youtubeMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            if (ytFraction > 0f) {
                val ytPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ACCENT }
                canvas.drawRoundRect(
                    RectF(iconLeft, barTop, iconLeft + barWidth * ytFraction, barTop + barH),
                    barH / 2f,
                    barH / 2f,
                    ytPaint
                )
            }

            if (isSquare) {
                val compactSplit = buildString {
                    append("YT ${StatsAggregator.formatDurationHuman(summary.youtubeMs)} · ")
                    append("Local ${StatsAggregator.formatDurationHuman(summary.localMs)}")
                    if (!dataUsageLabel.isNullOrBlank()) {
                        append(" · Data $dataUsageLabel")
                    }
                }
                canvas.drawText(compactSplit, iconLeft, barTop + 46f, metaPaint)
                rowY = barTop + 94f
            } else {
                val splitText = "YouTube ${StatsAggregator.formatDurationHuman(summary.youtubeMs)}  ·  " +
                    "Local/Offline ${StatsAggregator.formatDurationHuman(summary.localMs)}"
                canvas.drawText(splitText, iconLeft, barTop + 62f, metaPaint)
                if (!dataUsageLabel.isNullOrBlank()) {
                    canvas.drawText("Data used: $dataUsageLabel", iconLeft, barTop + 100f, metaPaint)
                }
                rowY = barTop + if (format == ShareCardFormat.STORY) 156f else 136f
                if (!dataUsageLabel.isNullOrBlank()) {
                    rowY += 28f
                }
            }
        } else {
            val singleLabel = when (sourceFilter) {
                StatsSourceFilter.YOUTUBE -> "YouTube only"
                StatsSourceFilter.LOCAL -> "Local/Offline only"
                StatsSourceFilter.ALL -> ""
            }
            if (isSquare) {
                val compactSingle = if (!dataUsageLabel.isNullOrBlank()) {
                    "$singleLabel · Data $dataUsageLabel"
                } else {
                    singleLabel
                }
                canvas.drawText(compactSingle, iconLeft, barTop + 14f, metaPaint)
                rowY = barTop + 64f
            } else {
                canvas.drawText(singleLabel, iconLeft, barTop + 14f, metaPaint)
                if (!dataUsageLabel.isNullOrBlank()) {
                    canvas.drawText("Data used: $dataUsageLabel", iconLeft, barTop + 52f, metaPaint)
                }
                rowY = barTop + if (format == ShareCardFormat.STORY) 112f else 96f
                if (!dataUsageLabel.isNullOrBlank()) {
                    rowY += 28f
                }
            }
        }
        val footerStep = if (isSquare) 28f else 36f
        val watermarkY = h - margin - if (isSquare) 24f else 32f
        val qrSize = if (isSquare) 136f else 164f
        val qrBottom = watermarkY - if (isSquare) 26f else 30f
        val exportedY = watermarkY - if (context != null) 0f else footerStep
        val userIdY = exportedY - footerStep
        val textFooterTop = if (!userIdLabel.isNullOrBlank()) userIdY else exportedY
        val footerTop = if (context != null) minOf(textFooterTop, qrBottom - qrSize - 18f) else textFooterTop
        val maxTracks = topTracksCount.coerceIn(1, 5)
        val shownTracks = summary.topTracks.take(maxTracks)

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = if (isSquare) 28f else 34f
            typeface = brandTypeface(context, bold = true)
        }
        val sectionLabel = when (shownTracks.size) {
            0 -> "Listening summary"
            1 -> "Top track"
            else -> "Top ${shownTracks.size} tracks"
        }
        canvas.drawText(sectionLabel, iconLeft, rowY, sectionPaint)
        rowY += if (isSquare) 42f else 56f
        if (shownTracks.isEmpty()) {
            val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_MUTED
                textSize = if (isSquare) 24f else 28f
                typeface = brandTypeface(context, bold = false)
            }
            canvas.drawText("No listening history yet for this period.", iconLeft, rowY + 12f, emptyPaint)
        }

        val isCompact = isSquare && maxTracks >= 5
        val subOffset = if (isCompact) 26f else 34f
        val minStep = if (isCompact) 58f else 68f
        val baseStep = when {
            format == ShareCardFormat.STORY -> 104f
            format == ShareCardFormat.PORTRAIT -> if (maxTracks >= 5) 82f else 94f
            else -> if (maxTracks >= 5) 72f else 84f
        }
        // Keep the last track subtitle clear of the footer across all card formats.
        val availableForRows = (footerTop - 44f - rowY - subOffset).coerceAtLeast(minStep * (shownTracks.size - 1).coerceAtLeast(1))
        val maxStepForFooter = if (shownTracks.size > 1) availableForRows / (shownTracks.size - 1) else baseStep
        val rowStep = minOf(baseStep, maxStepForFooter).coerceAtLeast(minStep)
        val rowTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = if (isCompact) 26f else 32f
            typeface = brandTypeface(context, bold = true)
        }
        val rowSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = if (isCompact) 20f else 26f
            typeface = Typeface.SANS_SERIF
        }
        val rowDurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = if (isCompact) 20f else 26f
            typeface = brandMonoTypeface(context)
            textAlign = Paint.Align.RIGHT
        }

        val titleMeasurePaint = TextPaint(rowTitlePaint)
        val subMeasurePaint = TextPaint(rowSubPaint)
        val thumbSize = if (isCompact) 44f else 56f
        val textLeft = iconLeft + thumbSize + 20f
        val maxTitleWidth = (barRight - textLeft - 140f).coerceAtLeast(200f)
        val thumbBadgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SURFACE_ALT }
        val thumbRankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = if (isCompact) 22f else 26f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        shownTracks.forEachIndexed { idx, stat ->
            val thumbTop = rowY - (if (isCompact) 24f else 28f)
            val thumbBmp = loadTrackThumb(artworkByTrackId[stat.key], thumbSize.toInt())
            if (thumbBmp != null) {
                drawRoundedBitmap(canvas, thumbBmp, iconLeft, thumbTop, thumbSize, 10f)
                thumbBmp.recycle()
            } else {
                canvas.drawRoundRect(
                    RectF(iconLeft, thumbTop, iconLeft + thumbSize, thumbTop + thumbSize),
                    10f,
                    10f,
                    thumbBadgePaint
                )
                canvas.drawText(
                    "${idx + 1}",
                    iconLeft + thumbSize / 2f,
                    thumbTop + thumbSize * 0.64f,
                    thumbRankPaint
                )
            }
            val rawTitle = "${idx + 1}. ${stat.title}"
            val title = TextUtils.ellipsize(rawTitle, titleMeasurePaint, maxTitleWidth, TextUtils.TruncateAt.END).toString()
            val playsLabel = if (stat.playCount == 1) "1 play" else "${stat.playCount} plays"
            val subRaw = "${stat.subtitle} · $playsLabel"
            val sub = TextUtils.ellipsize(subRaw, subMeasurePaint, maxTitleWidth, TextUtils.TruncateAt.END).toString()
            canvas.drawText(title, textLeft, rowY, rowTitlePaint)
            canvas.drawText(sub, textLeft, rowY + subOffset, rowSubPaint)
            canvas.drawText(
                StatsAggregator.formatDurationHuman(stat.listenedMs),
                barRight,
                rowY,
                rowDurPaint
            )
            rowY += rowStep
        }

        val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = if (isSquare) 21f else 24f
            typeface = brandMonoTypeface(context)
            textAlign = if (context != null) Paint.Align.LEFT else Paint.Align.CENTER
        }
        val footerX = if (context != null) iconLeft else w / 2f
        if (!userIdLabel.isNullOrBlank()) {
            canvas.drawText(userIdLabel, footerX, userIdY, watermarkPaint)
        }
        canvas.drawText(exportedAt, footerX, exportedY, watermarkPaint)
        if (context != null) {
            val qrLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_MUTED
                textSize = if (isSquare) 16f else 18f
                typeface = brandMonoTypeface(context)
                textAlign = Paint.Align.CENTER
            }
            val qrCenterX = barRight - maxOf(qrLabelPaint.measureText(WATERMARK), qrSize) / 2f
            drawQrBadge(canvas, context, qrCenterX + qrSize / 2f, qrBottom, qrSize)
            canvas.drawText(WATERMARK, qrCenterX, watermarkY, qrLabelPaint)
        } else {
            canvas.drawText(WATERMARK, footerX, watermarkY, watermarkPaint)
        }

        return bitmap
    }

    private fun drawCardBackdrop(canvas: Canvas, cardRect: RectF, seed: Int) {
        val clipPath = Path().apply {
            addRoundRect(cardRect, 40f, 40f, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)
        val pattern = ((seed % 4) + 4) % 4
        val rng = java.util.Random(seed.toLong() * 2654435761L + 17L)
        when (pattern) {
            0 -> {
                // Acoustic rings radiating softly from upper-right corner.
                val cx = cardRect.right - 80f
                val cy = cardRect.top + 180f + rng.nextInt(120)
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                for (i in 1..6) {
                    ringPaint.color = if (i % 2 == 0) COLOR_ACCENT else COLOR_BORDER
                    ringPaint.alpha = (38 - i * 4).coerceAtLeast(10)
                    canvas.drawCircle(cx, cy, i * 115f, ringPaint)
                }
            }
            1 -> {
                // Matte equalizer bars along bottom-right edge.
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ACCENT }
                val barW = 24f
                val gap = 14f
                val count = 14
                var x = cardRect.right - 56f - count * (barW + gap)
                for (i in 0 until count) {
                    val h = 70f + rng.nextFloat() * 240f
                    barPaint.alpha = 14 + rng.nextInt(24)
                    canvas.drawRoundRect(
                        RectF(x, cardRect.bottom - h, x + barW, cardRect.bottom + 20f),
                        10f,
                        10f,
                        barPaint
                    )
                    x += barW + gap
                }
            }
            2 -> {
                // Diagonal topographic bands.
                val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 42f
                }
                for (i in 0..5) {
                    bandPaint.color = if (i % 2 == 0) COLOR_SURFACE_ALT else COLOR_ACCENT
                    bandPaint.alpha = if (i % 2 == 0) 95 else 20
                    val offset = i * 120f + rng.nextInt(40)
                    canvas.drawLine(
                        cardRect.left + offset - 200f,
                        cardRect.top - 40f,
                        cardRect.right + 120f,
                        cardRect.top + offset + 380f,
                        bandPaint
                    )
                }
            }
            else -> {
                // Ordered dot matrix fading from top-right.
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val step = 56f
                var y = cardRect.top + 36f
                while (y < cardRect.top + cardRect.height() * 0.55f) {
                    var x = cardRect.left + cardRect.width() * 0.35f
                    while (x < cardRect.right - 24f) {
                        val dx = (x - cardRect.right) / cardRect.width()
                        val dy = (y - cardRect.top) / cardRect.height()
                        val alpha = ((1f - (dx * dx + dy * dy) * 2.2f) * 44f).toInt().coerceIn(0, 44)
                        if (alpha > 4) {
                            dotPaint.color = if (rng.nextInt(5) == 0) COLOR_ACCENT else COLOR_BORDER
                            dotPaint.alpha = alpha
                            canvas.drawCircle(x, y, 5f, dotPaint)
                        }
                        x += step
                    }
                    y += step
                }
            }
        }
        canvas.restore()
    }

    private fun drawRoundedBitmap(canvas: Canvas, bmp: Bitmap, left: Float, top: Float, size: Float, radius: Float) {
        val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val matrix = Matrix().apply {
            val scale = maxOf(size / bmp.width.toFloat(), size / bmp.height.toFloat())
            val dx = (size - bmp.width * scale) / 2f
            val dy = (size - bmp.height * scale) / 2f
            setScale(scale, scale)
            postTranslate(left + dx, top + dy)
        }
        shader.setLocalMatrix(matrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawRoundRect(RectF(left, top, left + size, top + size), radius, radius, paint)
    }

    private fun loadTrackThumb(uri: String?, targetPx: Int): Bitmap? {
        if (uri.isNullOrBlank()) return null
        return runCatching {
            when {
                uri.startsWith("file://") -> {
                    val clean = uri.removePrefix("file://").substringBefore('?')
                    val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    BitmapFactory.decodeFile(clean, opts)
                }
                uri.startsWith("https://i.ytimg.com/") ||
                    uri.startsWith("https://yt3.ggpht.com/") ||
                    uri.startsWith("https://yt3.googleusercontent.com/") -> {
                    val conn = (java.net.URL(uri).openConnection() as java.net.HttpURLConnection).apply {
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        connectTimeout = 2_500
                        readTimeout = 2_500
                    }
                    try {
                        if (conn.responseCode != java.net.HttpURLConnection.HTTP_OK) return@runCatching null
                        val bytes = conn.inputStream.use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8 * 1024)
                            var total = 0
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                total += n
                                if (total > 2 * 1024 * 1024) return@runCatching null
                                out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } finally {
                        conn.disconnect()
                    }
                }
                else -> null
            }?.let { raw ->
                if (raw.width > targetPx * 3 || raw.height > targetPx * 3) {
                    val scale = maxOf(targetPx.toFloat() / raw.width, targetPx.toFloat() / raw.height)
                    val sw = (raw.width * scale).toInt().coerceAtLeast(1)
                    val sh = (raw.height * scale).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(raw, sw, sh, true)
                    if (scaled !== raw) raw.recycle()
                    scaled
                } else {
                    raw
                }
            }
        }.getOrNull()
    }

    private fun drawCircularAvatar(canvas: Canvas, path: String, left: Float, top: Float, size: Float) {
        val cleanPath = path.removePrefix("file://").substringBefore('?')
        val bmp = runCatching { BitmapFactory.decodeFile(cleanPath) }.getOrNull() ?: return
        val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val matrix = Matrix().apply {
            val scale = maxOf(size / bmp.width.toFloat(), size / bmp.height.toFloat())
            setScale(scale, scale)
            postTranslate(left, top)
        }
        shader.setLocalMatrix(matrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        val r = size / 2f
        canvas.drawCircle(left + r, top + r, r, paint)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawCircle(left + r, top + r, r, border)
        bmp.recycle()
    }

    fun renderLyricQuoteBitmap(
        quoteText: String,
        trackTitle: String,
        trackArtist: String,
        displayName: String = "",
        context: Context? = null
    ): Bitmap {
        val w = 1080
        val h = 1350
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_BG)

        val margin = 64f
        val cardRect = RectF(margin, margin, w - margin, h - margin)
        val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SURFACE }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(cardRect, 40f, 40f, surfacePaint)
        canvas.drawRoundRect(cardRect, 40f, 40f, borderPaint)

        val left = margin + 64f
        val top = margin + 64f
        drawSonoraMark(canvas, left, top, 64f)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 40f
            typeface = brandTypeface(context, bold = true)
        }
        canvas.drawText("sonora", left + 84f, top + 46f, brandPaint)

        val cleanQuote = quoteText.trim()
        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 54f
            typeface = brandTypeface(context, bold = true)
        }
        val maxWidth = (w - margin * 2 - 164f).toInt().coerceAtLeast(400)
        val layout = android.text.StaticLayout.Builder
            .obtain(cleanQuote, 0, cleanQuote.length, quotePaint, maxWidth)
            .setMaxLines(6)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        // Subtle accent quote bar sized dynamically to the rendered quote height
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ACCENT }
        val barBottom = 368f + layout.height.toFloat().coerceAtLeast(80f)
        canvas.drawRoundRect(RectF(left, 360f, left + 8f, barBottom), 4f, 4f, barPaint)
        canvas.save()
        canvas.translate(left + 34f, 368f)
        layout.draw(canvas)
        canvas.restore()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = 36f
            typeface = brandTypeface(context, bold = true)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 30f
            typeface = Typeface.SANS_SERIF
        }
        val titleWidth = w - margin * 2 - if (context != null) 280f else 128f
        val safeTitle = TextUtils.ellipsize(trackTitle, titlePaint, titleWidth, TextUtils.TruncateAt.END).toString()
        val safeArtist = TextUtils.ellipsize(
            if (displayName.isNotBlank()) "$trackArtist · $displayName" else trackArtist,
            artistPaint,
            titleWidth,
            TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(safeTitle, left, h - margin - 170f, titlePaint)
        canvas.drawText(safeArtist, left, h - margin - 124f, artistPaint)

        if (context != null) {
            val qrRight = w - margin - 56f
            val qrLabelY = h - margin - 32f
            val qrSize = 156f
            val qrLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_MUTED
                textSize = 18f
                typeface = brandMonoTypeface(context)
                textAlign = Paint.Align.CENTER
            }
            val qrCenterX = qrRight - maxOf(qrLabelPaint.measureText(WATERMARK), qrSize) / 2f
            drawQrBadge(canvas, context, qrCenterX + qrSize / 2f, qrLabelY - 30f, qrSize)
            canvas.drawText(WATERMARK, qrCenterX, qrLabelY, qrLabelPaint)
        } else {
            val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_MUTED
                textSize = 24f
                typeface = brandMonoTypeface(context)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(WATERMARK, w / 2f, h - margin - 46f, watermarkPaint)
        }
        return bitmap
    }

    private fun brandTypeface(context: Context?, bold: Boolean = false): Typeface {
        if (context != null) {
            val resId = if (bold) R.font.plus_jakarta_sans_bold else R.font.ibm_plex_sans_regular
            runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull()?.let { return it }
        }
        return Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun brandMonoTypeface(context: Context?): Typeface {
        if (context != null) {
            runCatching { ResourcesCompat.getFont(context, R.font.ibm_plex_mono_regular) }.getOrNull()?.let { return it }
        }
        return Typeface.MONOSPACE
    }

    private fun drawQrBadge(canvas: Canvas, context: Context, right: Float, bottom: Float, size: Float) {
        val qrBmp = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.qr_sonora)
        }.getOrNull() ?: return
        val pad = (size * 0.09f).coerceAtLeast(12f)
        val badgeRect = RectF(right - size, bottom - size, right, bottom)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRoundRect(badgeRect, 14f, 14f, bgPaint)
        val dst = RectF(badgeRect.left + pad, badgeRect.top + pad, badgeRect.right - pad, badgeRect.bottom - pad)
        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
        canvas.drawBitmap(qrBmp, null, dst, imgPaint)
        qrBmp.recycle()
    }

    private fun drawSonoraMark(canvas: Canvas, left: Float, top: Float, size: Float) {
        val box = RectF(left, top, left + size, top + size)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_BG }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(box, size * 0.22f, size * 0.22f, bgPaint)
        canvas.drawRoundRect(box, size * 0.22f, size * 0.22f, strokePaint)

        val scale = size / 64f
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(scale, scale)

        val tealSoft = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(166, 0x2D, 0xC4, 0x9A) }
        val tealSolid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ACCENT }
        val boneSolid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT }
        canvas.drawRoundRect(RectF(12.25f, 21f, 17.75f, 37f), 2.75f, 2.75f, tealSoft)
        canvas.drawRoundRect(RectF(20.75f, 14f, 26.25f, 36f), 2.75f, 2.75f, tealSolid)
        canvas.drawRoundRect(RectF(29.25f, 14f, 34.75f, 50f), 2.75f, 2.75f, boneSolid)
        canvas.drawRoundRect(RectF(37.75f, 28f, 43.25f, 50f), 2.75f, 2.75f, tealSolid)
        canvas.drawRoundRect(RectF(46.25f, 27f, 51.75f, 43f), 2.75f, 2.75f, tealSoft)

        canvas.restore()
    }
}
