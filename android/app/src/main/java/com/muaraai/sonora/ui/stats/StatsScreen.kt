package com.muaraai.sonora.ui.stats

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.muaraai.sonora.domain.StatsAggregator
import com.muaraai.sonora.domain.StatsSourceFilter
import com.muaraai.sonora.domain.model.StatsPeriod
import com.muaraai.sonora.domain.model.StatsSummary
import com.muaraai.sonora.ui.components.FilterPill
import com.muaraai.sonora.ui.components.SonoraPrimaryButton
import com.muaraai.sonora.ui.components.SonoraSecondaryButton
import com.muaraai.sonora.ui.components.SonoraSegmentedControl
import com.muaraai.sonora.ui.theme.SonoraTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

@Composable
fun StatsScreen(
    summary: StatsSummary,
    displayName: String,
    dataUsageLabel: String,
    avatarUri: String,
    userHashId: String,
    userNumberId: String,
    selectedPeriod: StatsPeriod,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onShareBitmap: (Bitmap, ShareCardFormat) -> Unit,
    onSaveBitmapToGallery: (Bitmap, ShareCardFormat) -> Unit,
    onOpenTimezoneSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    artworkByTrackId: Map<String, String?> = emptyMap(),
    selectedSourceFilter: StatsSourceFilter = StatsSourceFilter.ALL,
    onSelectSourceFilter: (StatsSourceFilter) -> Unit = {}
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings
    val context = LocalContext.current
    var previewFormat by remember { mutableStateOf<ShareCardFormat?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRenderingPreview by remember { mutableStateOf(false) }
    var showDataOnCard by remember { mutableStateOf(true) }
    var showIdOnCard by remember { mutableStateOf(true) }
    var topTracksCount by remember { mutableStateOf(5) }
    var visualSeed by remember { mutableStateOf(0) }

    LaunchedEffect(previewFormat, summary, displayName, showDataOnCard, showIdOnCard, dataUsageLabel, topTracksCount, avatarUri, userHashId, userNumberId, visualSeed, selectedSourceFilter, artworkByTrackId) {
        val fmt = previewFormat ?: return@LaunchedEffect
        isRenderingPreview = true
        val cardDataLabel = if (showDataOnCard) dataUsageLabel else null
        val cardIdLabel = if (showIdOnCard && userHashId.isNotBlank()) "$userHashId · #$userNumberId" else null
        val rendered = withContext(Dispatchers.IO) {
            runCatching {
                ShareCardRenderer.renderBitmap(
                    summary = summary,
                    format = fmt,
                    displayName = displayName,
                    dataUsageLabel = cardDataLabel,
                    topTracksCount = topTracksCount,
                    avatarPath = avatarUri.ifBlank { null },
                    userIdLabel = cardIdLabel,
                    visualSeed = visualSeed,
                    sourceFilter = selectedSourceFilter,
                    artworkByTrackId = artworkByTrackId,
                    context = context
                )
            }.getOrNull()
        }
        if (rendered != null) previewBitmap = rendered
        isRenderingPreview = false
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.text
                        )
                    }
                    Text(
                        text = strings.listeningStats,
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = summary.zoneId,
                    style = SonoraTheme.monoStyle,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.surface)
                        .clickable(onClick = onOpenTimezoneSettings)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                items(StatsPeriod.entries) { period ->
                    FilterPill(
                        label = period.label,
                        selected = period == selectedPeriod,
                        onClick = { onSelectPeriod(period) }
                    )
                }
            }
        }

        item {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                SonoraSegmentedControl(
                    options = StatsSourceFilter.entries,
                    selected = selectedSourceFilter,
                    labelFor = { it.label },
                    onSelect = onSelectSourceFilter
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val zone = remember(summary.zoneId) {
                    runCatching { ZoneId.of(summary.zoneId) }.getOrDefault(ZoneId.systemDefault())
                }
                Text(
                    text = StatsAggregator.formatDateRange(selectedPeriod, zone),
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
                Text(
                    text = strings.totalListeningTime,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.muted
                )
                Text(
                    text = StatsAggregator.formatDurationHuman(summary.totalListenedMs),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 36.sp,
                        lineHeight = 42.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = palette.accent
                )
                Text(
                    text = strings.dayStreak(summary.streakDays),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.text
                )

                val total = summary.totalListenedMs.coerceAtLeast(1L)
                val targetYtFraction = (summary.youtubeMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                val ytFraction by animateFloatAsState(
                    targetValue = targetYtFraction,
                    animationSpec = tween(280),
                    label = "ytSplit"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.surfaceAlt)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ytFraction)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.accent)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDotLabel(
                        dotColor = palette.accent,
                        text = "YouTube ${StatsAggregator.formatDurationHuman(summary.youtubeMs)}"
                    )
                    LegendDotLabel(
                        dotColor = palette.borderStrong,
                        text = "Offline/Local ${StatsAggregator.formatDurationHuman(summary.localMs)}"
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SonoraPrimaryButton(
                        label = strings.shareStory,
                        leadingIcon = Icons.Rounded.Share,
                        onClick = { previewFormat = ShareCardFormat.STORY },
                        modifier = Modifier.weight(1f)
                    )
                    SonoraSecondaryButton(
                        label = strings.shareSquare,
                        leadingIcon = Icons.Rounded.Share,
                        onClick = { previewFormat = ShareCardFormat.SQUARE },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (summary.totalListenedMs == 0L && summary.topTracks.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = strings.noStatsForPeriod(selectedPeriod.label),
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text
                    )
                    Text(
                        text = "Play a few tracks and Sonora will track your listening time and streak locally in ${summary.zoneId}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted
                    )
                }
            }
        }

        if (summary.topTracks.isNotEmpty()) {
            item {
                Text(
                    text = strings.topTracks,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
                )
            }
            itemsIndexed(summary.topTracks, key = { _, stat -> "tr_${stat.key}" }) { idx, stat ->
                val playsText = if (stat.playCount == 1) "1 play" else "${stat.playCount} plays"
                StatRankRow(
                    rank = idx + 1,
                    title = stat.title,
                    subtitle = "${stat.subtitle} · $playsText",
                    trailing = StatsAggregator.formatDurationHuman(stat.listenedMs),
                    artworkUri = artworkByTrackId[stat.key]
                )
            }
        }

        if (summary.topArtists.isNotEmpty()) {
            item {
                Text(
                    text = strings.topArtists,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
                )
            }
            itemsIndexed(summary.topArtists, key = { _, stat -> "ar_${stat.key}" }) { idx, stat ->
                StatRankRow(
                    rank = idx + 1,
                    title = stat.title,
                    subtitle = stat.subtitle,
                    trailing = StatsAggregator.formatDurationHuman(stat.listenedMs)
                )
            }
        }

        item {
            Text(
                text = "Share cards include watermark: sonora.muaraai.com",
                style = SonoraTheme.monoStyle,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
            )
        }
    }

    val activeFormat = previewFormat
    if (activeFormat != null) {
        Dialog(
            onDismissRequest = {
                previewBitmap = null
                previewFormat = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 20.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Preview (${activeFormat.label})",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { visualSeed = (visualSeed + 1) % 4 }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Change card style",
                                tint = palette.accent
                            )
                        }
                        TextButton(
                            onClick = {
                                previewBitmap = null
                                previewFormat = null
                            }
                        ) {
                            Text(strings.close, color = palette.muted)
                        }
                    }
                }

                val bmp = previewBitmap
                val targetRatio = when (activeFormat) {
                    ShareCardFormat.STORY -> 9f / 16f
                    ShareCardFormat.PORTRAIT -> 4f / 5f
                    ShareCardFormat.SQUARE -> 1f
                }
                val animatedRatio by animateFloatAsState(
                    targetValue = targetRatio,
                    animationSpec = tween(220),
                    label = "cardRatio"
                )
                Box(
                    modifier = Modifier
                        .heightIn(max = 290.dp)
                        .aspectRatio(animatedRatio)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.bg),
                    contentAlignment = Alignment.Center
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Share card preview",
                            contentScale = ContentScale.Fit,
                            alpha = if (isRenderingPreview) 0.45f else 1f,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (isRenderingPreview || bmp == null) {
                        CircularProgressIndicator(
                            color = palette.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                SonoraSegmentedControl(
                    options = ShareCardFormat.entries,
                    selected = activeFormat,
                    labelFor = { it.label },
                    onSelect = { previewFormat = it }
                )

                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(StatsSourceFilter.entries) { filter ->
                        FilterPill(
                            label = filter.label,
                            selected = filter == selectedSourceFilter,
                            onClick = { onSelectSourceFilter(filter) }
                        )
                    }
                    items(listOf(3, 5)) { count ->
                        FilterPill(
                            label = "Top $count",
                            selected = topTracksCount == count,
                            onClick = { topTracksCount = count }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.showDataUsage(dataUsageLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = showDataOnCard,
                        onCheckedChange = { showDataOnCard = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.accentInk,
                            checkedTrackColor = palette.accent
                        )
                    )
                }

                if (userHashId.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.showId(userHashId),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = showIdOnCard,
                            onCheckedChange = { showIdOnCard = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.accentInk,
                                checkedTrackColor = palette.accent
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SonoraSecondaryButton(
                        label = strings.save,
                        enabled = previewBitmap != null && !isRenderingPreview,
                        onClick = {
                            val ready = previewBitmap ?: return@SonoraSecondaryButton
                            onSaveBitmapToGallery(ready, activeFormat)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SonoraPrimaryButton(
                        label = strings.share,
                        enabled = previewBitmap != null && !isRenderingPreview,
                        onClick = {
                            val ready = previewBitmap ?: return@SonoraPrimaryButton
                            onShareBitmap(ready, activeFormat)
                            previewBitmap = null
                            previewFormat = null
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDotLabel(
    dotColor: Color,
    text: String
) {
    val palette = SonoraTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = text,
            style = SonoraTheme.monoStyle,
            color = palette.muted
        )
    }
}

@Composable
private fun StatRankRow(
    rank: Int,
    title: String,
    subtitle: String,
    trailing: String,
    artworkUri: String? = null
) {
    val palette = SonoraTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "$rank",
            style = SonoraTheme.monoStyle,
            color = palette.accent,
            modifier = Modifier.size(width = 24.dp, height = 18.dp)
        )
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.surfaceAlt),
            contentAlignment = Alignment.Center
        ) {
            if (!artworkUri.isNullOrBlank()) {
                AsyncImage(
                    model = artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = palette.muted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = trailing,
            style = SonoraTheme.monoStyle,
            color = palette.muted
        )
    }
}
