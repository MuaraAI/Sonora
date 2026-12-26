package com.muaraai.sonora.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muaraai.sonora.domain.LrcParser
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
    onDismiss: () -> Unit
) {
    val palette = SonoraTheme.colors
    val listState = rememberLazyListState()
    val lines = lyrics?.lines.orEmpty()
    val activeIdx = if (lyrics?.isSynced == true) {
        LrcParser.activeLineIndex(lines, positionMs)
    } else {
        -1
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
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
                    Text(
                        text = "Lyrics",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.text
                    )
                    Text(
                        text = if (trackArtist.isNotBlank()) "$trackTitle · $trackArtist" else trackTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                }
                val shareable = lines.getOrNull(activeIdx)?.text ?: lines.firstOrNull()?.text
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
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted,
                        modifier = Modifier.padding(vertical = 32.dp)
                    )
                }
                lines.isEmpty() -> {
                    Text(
                        text = "No lyrics or transcript found for this track.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted,
                        modifier = Modifier.padding(vertical = 32.dp)
                    )
                }
                else -> {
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
                                    palette.text.copy(alpha = if (lyrics?.isSynced == true) 0.55f else 0.9f)
                                },
                                animationSpec = tween(200),
                                label = "lyricColor"
                            )
                            val scale by animateFloatAsState(
                                targetValue = if (isActive) 1.04f else 1.0f,
                                animationSpec = tween(200),
                                label = "lyricScale"
                            )
                            Text(
                                text = line.text,
                                fontSize = 19.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                lineHeight = 27.sp,
                                color = lineColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                    }
                                    .combinedClickable(
                                        onClick = { line.timestampMs?.let(onSeek) },
                                        onLongClick = { if (line.text.isNotBlank()) onShareQuote(line.text) }
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}
