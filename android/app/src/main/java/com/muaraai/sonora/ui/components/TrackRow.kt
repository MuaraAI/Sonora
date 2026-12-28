package com.muaraai.sonora.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muaraai.sonora.data.local.DownloadTaskProgress
import com.muaraai.sonora.domain.StatsAggregator
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.theme.SonoraTheme

val LocalActiveDownloads = compositionLocalOf<Map<String, DownloadTaskProgress>> { emptyMap() }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    onDownloadClick: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onToggleLike: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    trailingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val palette = SonoraTheme.colors

    val content: @Composable () -> Unit = {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(if (isSelected) palette.accent.copy(alpha = 0.12f) else palette.bg)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isSelectionMode) {
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isSelected) palette.accent else palette.muted,
                    modifier = Modifier.size(22.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.surfaceAlt),
                contentAlignment = Alignment.Center
            ) {
                if (!track.artworkUri.isNullOrBlank()) {
                    AsyncImage(
                        model = track.artworkUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(48.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = palette.muted,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(palette.bg.copy(alpha = 0.58f)),
                        contentAlignment = Alignment.Center
                    ) {
                        SonoraEqualizerIndicator(
                            isAnimating = true,
                            height = 18.dp,
                            barWidth = 3.dp,
                            spacing = 2.dp
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isPlaying) palette.accent else palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${track.artist} · ${track.sourceLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (track.durationMs > 0L) {
                        Text(
                            text = StatsAggregator.formatTimerMono(track.durationMs),
                            style = SonoraTheme.monoStyle,
                            color = palette.muted
                        )
                    }
                }
            }

            val activeDownload = LocalActiveDownloads.current[track.id]
            val badgeState = when {
                track.isDownloaded -> 2
                activeDownload?.isActive == true -> 1
                else -> 0
            }
            AnimatedContent(
                targetState = badgeState,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "trackDownloadBadge"
            ) { state ->
                when (state) {
                    2 -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Downloaded offline",
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    1 -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val pct = activeDownload?.percent ?: -1
                        if (pct in 0..100) {
                            CircularProgressIndicator(
                                progress = { pct / 100f },
                                modifier = Modifier.size(16.dp),
                                color = palette.accent,
                                trackColor = palette.surfaceAlt,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "$pct%",
                                style = SonoraTheme.monoStyle,
                                color = palette.accent
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = palette.accent,
                                trackColor = palette.surfaceAlt,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                    else -> Unit
                }
            }

            if (!isSelectionMode && onToggleLike != null) {
                IconButton(
                    onClick = onToggleLike,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (track.isLiked) "Unlike" else "Like",
                        tint = if (track.isLiked) palette.accent else palette.muted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            val moreAction = onMoreClick ?: onLongClick
            if (!isSelectionMode && moreAction != null) {
                IconButton(
                    onClick = moreAction,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More options",
                        tint = palette.muted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            trailingContent?.invoke(this)
        }
    }

    if (onPlayNext == null || isSelectionMode) {
        content()
    } else {
        val dismissState = rememberSwipeToDismissBoxState()
        LaunchedEffect(dismissState.currentValue) {
            if (dismissState.currentValue == SwipeToDismissBoxValue.StartToEnd) {
                onPlayNext()
                dismissState.reset()
            }
        }
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromEndToStart = false,
            backgroundContent = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .background(palette.surfaceAlt)
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = palette.accent
                        )
                        Text(
                            text = "Play next",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent
                        )
                    }
                }
            },
            content = { content() }
        )
    }
}
