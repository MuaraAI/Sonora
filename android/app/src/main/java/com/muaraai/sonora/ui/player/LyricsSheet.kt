package com.muaraai.sonora.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.muaraai.sonora.domain.LrcParser
import com.muaraai.sonora.domain.LyricsRomanizer
import com.muaraai.sonora.domain.repository.LyricsResult
import com.muaraai.sonora.ui.components.SonoraSkeletonBox
import com.muaraai.sonora.ui.theme.SonoraTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LyricsSheet(
    trackTitle: String,
    trackArtist: String,
    lyrics: LyricsResult?,
    isLoading: Boolean,
    errorMessage: String?,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onShareQuote: (String) -> Unit = {},
    onRetry: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val lines = lyrics?.lines.orEmpty()
    val isSynced = lyrics?.isSynced == true
    val activeIdx = if (isSynced) {
        LrcParser.activeLineIndex(lines, positionMs)
    } else {
        -1
    }
    var userScrolledRecently by remember { mutableStateOf(false) }
    val hasRomanizable = remember(lines) {
        lines.any { LyricsRomanizer.hasRomanizableScript(it.text) }
    }
    var showRomanized by remember(trackTitle, trackArtist) { mutableStateOf(false) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            userScrolledRecently = true
        } else if (userScrolledRecently) {
            delay(4500L)
            userScrolledRecently = false
        }
    }

    LaunchedEffect(activeIdx, userScrolledRecently) {
        if (activeIdx >= 0 && !userScrolledRecently) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.lyrics,
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.text
                        )
                        if (lyrics != null && lines.isNotEmpty()) {
                            Text(
                                text = if (isSynced) strings.synced else strings.plain,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSynced) palette.accent else palette.muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.surfaceAlt)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (hasRomanizable) {
                            Text(
                                text = "Rom",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (showRomanized) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (showRomanized) palette.bg else palette.muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (showRomanized) palette.accent else palette.surfaceAlt)
                                    .clickable { showRomanized = !showRomanized }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = if (trackArtist.isNotBlank()) "$trackTitle · $trackArtist" else trackTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val shareable = if (isSynced) lines.getOrNull(activeIdx)?.text else null
                if (!shareable.isNullOrBlank()) {
                    IconButton(onClick = { onShareQuote(shareable) }) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share lyric quote",
                            tint = palette.accent
                        )
                    }
                }
            }

            when {
                isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        listOf(0.82f, 0.64f, 0.90f, 0.56f, 0.78f, 0.68f, 0.72f).forEach { frac ->
                            SonoraSkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth(frac)
                                    .height(18.dp),
                                shape = RoundedCornerShape(4.dp)
                            )
                        }
                    }
                }
                !errorMessage.isNullOrBlank() -> {
                    Column(
                        modifier = Modifier.padding(vertical = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted
                        )
                        if (onRetry != null) {
                            TextButton(onClick = onRetry) {
                                Text(strings.retry, color = palette.accent)
                            }
                        }
                    }
                }
                lines.isEmpty() -> {
                    Text(
                        text = strings.noLyricsFound,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted,
                        modifier = Modifier.padding(vertical = 32.dp)
                    )
                }
                else -> {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            itemsIndexed(lines, key = { idx, line -> "${idx}_${line.timestampMs}" }) { idx, line ->
                                val isActive = idx == activeIdx
                                val lineColor by animateColorAsState(
                                    targetValue = if (isActive) {
                                        palette.accent
                                    } else {
                                        palette.text.copy(alpha = if (isSynced) 0.55f else 0.9f)
                                    },
                                    animationSpec = tween(200),
                                    label = "lyricColor"
                                )
                                val scale by animateFloatAsState(
                                    targetValue = if (isActive) 1.04f else 1.0f,
                                    animationSpec = tween(200),
                                    label = "lyricScale"
                                )
                                val romanized = if (showRomanized) {
                                    remember(line.text) { LyricsRomanizer.romanizeLine(line.text) }
                                } else {
                                    null
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                        }
                                        .combinedClickable(
                                            onClick = {
                                                if (isSynced) line.timestampMs?.let(onSeek)
                                            },
                                            onLongClick = { if (line.text.isNotBlank()) onShareQuote(line.text) }
                                        )
                                ) {
                                    Text(
                                        text = line.text,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                            lineHeight = 27.sp
                                        ),
                                        color = lineColor
                                    )
                                    if (!romanized.isNullOrBlank()) {
                                        Text(
                                            text = romanized,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp
                                            ),
                                            color = palette.muted.copy(alpha = if (isActive) 0.95f else 0.7f)
                                        )
                                    }
                                }
                            }
                        }
                        if (isSynced && userScrolledRecently && activeIdx >= 0) {
                            Text(
                                text = strings.jumpToCurrent,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.bg,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 16.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.accent)
                                    .clickable {
                                        userScrolledRecently = false
                                        scope.launch {
                                            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
