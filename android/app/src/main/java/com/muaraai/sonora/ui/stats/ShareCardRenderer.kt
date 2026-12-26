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
    private const val WATERMARK = "sonora.muaraai.com · github.com/MuaraAI/Sonora"

    suspend fun renderAndShare(
        context: Context,
        summary: StatsSummary,
        format: ShareCardFormat,
        displayName: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = renderBitmap(summary, format, displayName)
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
        sourceFilter: StatsSourceFilter = StatsSourceFilter.ALL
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

        val iconLeft = margin + 56f
        val iconTop = margin + 56f
        drawSonoraMark(canvas, iconLeft, iconTop, 72f)
        if (!avatarPath.isNullOrBlank()) {
            drawCircularAvatar(canvas, avatarPath, w - margin - 56f - 72f, iconTop, 72f)
        }

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("sonora", iconLeft + 94f, iconTop + 52f, brandPaint)

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 28f
            typeface = Typeface.MONOSPACE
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
        canvas.drawText(periodMeta, iconLeft, iconTop + 128f, metaPaint)
        canvas.drawText(dateRange, iconLeft, iconTop + 166f, metaPaint)

        val heroY = when (format) {
            ShareCardFormat.STORY -> 470f
            ShareCardFormat.PORTRAIT -> 415f
            ShareCardFormat.SQUARE -> 375f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 30f
            typeface = Typeface.SANS_SERIF
        }
        canvas.drawText("Total listening time", iconLeft, heroY - 96f, labelPaint)

        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = if (format == ShareCardFormat.STORY) 118f else 96f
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
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText("${summary.streakDays}-day listening streak", iconLeft, heroY + 62f, streakPaint)

        val barTop = heroY + 114f
        val barRight = w - margin - 56f
        val barWidth = barRight - iconLeft
        var rowY: Float
        if (sourceFilter == StatsSourceFilter.ALL) {
            val barRect = RectF(iconLeft, barTop, barRight, barTop + 20f)
            val barBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_SURFACE_ALT }
            canvas.drawRoundRect(barRect, 10f, 10f, barBgPaint)

            val total = summary.totalListenedMs.coerceAtLeast(1L)
            val ytFraction = (summary.youtubeMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            if (ytFraction > 0f) {
                val ytPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ACCENT }
                canvas.drawRoundRect(
                    RectF(iconLeft, barTop, iconLeft + barWidth * ytFraction, barTop + 20f),
                    10f,
                    10f,
                    ytPaint
                )
            }

            val splitText = "YouTube ${StatsAggregator.formatDurationHuman(summary.youtubeMs)}  ·  " +
                "Local/Offline ${StatsAggregator.formatDurationHuman(summary.localMs)}"
            canvas.drawText(splitText, iconLeft, barTop + 62f, metaPaint)
            if (!dataUsageLabel.isNullOrBlank()) {
                canvas.drawText("Data used: $dataUsageLabel", iconLeft, barTop + 100f, metaPaint)
            }
            rowY = barTop + when (format) {
                ShareCardFormat.STORY -> 156f
                ShareCardFormat.PORTRAIT -> 136f
                ShareCardFormat.SQUARE -> 118f
            }
        } else {
            val singleLabel = when (sourceFilter) {
                StatsSourceFilter.YOUTUBE -> "YouTube only"
                StatsSourceFilter.LOCAL -> "Local/Offline only"
                StatsSourceFilter.ALL -> ""
            }
            canvas.drawText(singleLabel, iconLeft, barTop + 14f, metaPaint)
            if (!dataUsageLabel.isNullOrBlank()) {
                canvas.drawText("Data used: $dataUsageLabel", iconLeft, barTop + 52f, metaPaint)
            }
            rowY = barTop + when (format) {
                ShareCardFormat.STORY -> 112f
                ShareCardFormat.PORTRAIT -> 96f
                ShareCardFormat.SQUARE -> 82f
            }
        }
        if (!dataUsageLabel.isNullOrBlank()) {
            rowY += 28f
        }
        val footerTop = if (!userIdLabel.isNullOrBlank()) h - margin - 118f else h - margin - 82f
        val maxTracks = topTracksCount.coerceIn(1, 5)
        val shownTracks = summary.topTracks.take(maxTracks)

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 34f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("Top $maxTracks tracks", iconLeft, rowY, sectionPaint)
        rowY += if (format == ShareCardFormat.SQUARE && maxTracks >= 5) 42f else 56f

        val baseStep = when {
            format == ShareCardFormat.STORY -> 104f
            format == ShareCardFormat.PORTRAIT -> if (maxTracks >= 5) 82f else 94f
            else -> if (maxTracks >= 5) 66f else 78f
        }
        // Keep the last track subtitle clear of the footer across all card formats.
        val availableForRows = (footerTop - 52f - rowY - 34f).coerceAtLeast(160f)
        val maxStepForFooter = if (shownTracks.size > 1) availableForRows / (shownTracks.size - 1) else baseStep
        val rowStep = minOf(baseStep, maxStepForFooter)
        val isCompact = rowStep < 70f
        val rowTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = if (isCompact) 28f else 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val rowSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = if (isCompact) 22f else 26f
            typeface = Typeface.SANS_SERIF
        }
        val rowDurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = if (isCompact) 22f else 26f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }

        val titleMeasurePaint = TextPaint(rowTitlePaint)
        val subMeasurePaint = TextPaint(rowSubPaint)
        val maxTitleWidth = (barWidth - 180f).coerceAtLeast(240f)
        val subOffset = if (isCompact) 28f else 34f
        shownTracks.forEachIndexed { idx, stat ->
            val rawTitle = "${idx + 1}. ${stat.title}"
            val title = TextUtils.ellipsize(rawTitle, titleMeasurePaint, maxTitleWidth, TextUtils.TruncateAt.END).toString()
            val playsLabel = if (stat.playCount == 1) "1 play" else "${stat.playCount} plays"
            val subRaw = "${stat.subtitle} · $playsLabel"
            val sub = TextUtils.ellipsize(subRaw, subMeasurePaint, maxTitleWidth, TextUtils.TruncateAt.END).toString()
            canvas.drawText(title, iconLeft, rowY, rowTitlePaint)
            canvas.drawText(sub, iconLeft + 34f, rowY + subOffset, rowSubPaint)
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
            textSize = 24f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        if (!userIdLabel.isNullOrBlank()) {
            canvas.drawText(userIdLabel, w / 2f, footerTop, watermarkPaint)
        }
        canvas.drawText("Exported $exportedAt", w / 2f, h - margin - 82f, watermarkPaint)
        canvas.drawText(WATERMARK, w / 2f, h - margin - 44f, watermarkPaint)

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
        displayName: String = ""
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
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("sonora", left + 84f, top + 46f, brandPaint)

        // Subtle accent quote bar
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ACCENT }
        canvas.drawRoundRect(RectF(left, 360f, left + 8f, 640f), 4f, 4f, barPaint)

        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 54f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val maxWidth = (w - margin * 2 - 164f).toInt().coerceAtLeast(400)
        val layout = android.text.StaticLayout.Builder
            .obtain(quoteText.trim().take(240), 0, quoteText.trim().take(240).length, quotePaint, maxWidth)
            .setMaxLines(6)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(left + 34f, 368f)
        layout.draw(canvas)
        canvas.restore()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 30f
            typeface = Typeface.SANS_SERIF
        }
        val titleWidth = w - margin * 2 - 128f
        val safeTitle = TextUtils.ellipsize(trackTitle, titlePaint, titleWidth, TextUtils.TruncateAt.END).toString()
        val safeArtist = TextUtils.ellipsize(
            if (displayName.isNotBlank()) "$trackArtist · $displayName" else trackArtist,
            artistPaint,
            titleWidth,
            TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(safeTitle, left, h - margin - 170f, titlePaint)
        canvas.drawText(safeArtist, left, h - margin - 124f, artistPaint)

        val watermarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 24f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(WATERMARK, w / 2f, h - margin - 46f, watermarkPaint)
        return bitmap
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

        val waveOuter = Path().apply {
            moveTo(44f, 18f)
            cubicTo(36f, 12f, 18f, 14f, 18f, 24f)
            cubicTo(18f, 32f, 46f, 32f, 46f, 42f)
            cubicTo(46f, 51f, 28f, 52f, 20f, 46f)
        }
        val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawPath(waveOuter, outerPaint)

        val waveInner = Path().apply {
            moveTo(39f, 23f)
            cubicTo(33f, 19f, 24f, 20f, 24f, 25f)
            cubicTo(24f, 30f, 40f, 31f, 40f, 39f)
            cubicTo(40f, 44f, 31f, 45f, 25f, 41f)
        }
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, 0x2D, 0xC4, 0x9A)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawPath(waveInner, innerPaint)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT }
        canvas.drawCircle(44f, 18f, 2.2f, dotPaint)

        canvas.restore()
    }
}
