package com.muaraai.sonora.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.domain.StatsAggregator
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.domain.model.hdArtworkCandidates
import com.muaraai.sonora.playback.PlaybackUiState
import com.muaraai.sonora.playback.RepeatMode
import com.muaraai.sonora.ui.components.LocalActiveDownloads
import com.muaraai.sonora.ui.components.SonoraDialog
import com.muaraai.sonora.ui.components.SonoraEqualizerIndicator
import com.muaraai.sonora.ui.components.SonoraTextField
import com.muaraai.sonora.ui.theme.SonoraTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    state: PlaybackUiState,
    playlists: List<PlaylistEntity>,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onAddToPlaylist: (Long, Track) -> Unit,
    onCreatePlaylistAndAdd: (String, Track) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onCancelDownload: ((Track) -> Unit)? = null,
    onOpenEqualizer: (() -> Unit)? = null
) {
    val track = state.currentTrack ?: return
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings
    val activeDownload = LocalActiveDownloads.current[track.id]
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var controlHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(controlHint) {
        if (controlHint != null) {
            kotlinx.coroutines.delay(2000L)
            controlHint = null
        }
    }
    val dragOffsetX = remember(track.id) { Animatable(0f) }

    var dominantTint by remember(track.artworkUri, palette.isDark) { mutableStateOf(palette.surfaceAlt) }
    val animatedTint by animateColorAsState(
        targetValue = dominantTint,
        animationSpec = tween(350),
        label = "nowPlayingTint"
    )
    val artSwipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    LaunchedEffect(track.artworkUri, palette.isDark) {
        val art = track.artworkUri
        if (art.isNullOrBlank()) {
            dominantTint = palette.surfaceAlt
            return@LaunchedEffect
        }
        runCatching {
            val loader = SingletonImageLoader.get(context)
            val request = ImageRequest.Builder(context)
                .data(art)
                .size(64, 64)
                .allowHardware(false)
                .build()
            val result = loader.execute(request)
            if (result is SuccessResult) {
                val bmp = result.image.toBitmap().copy(Bitmap.Config.ARGB_8888, false)
                val pal = Palette.from(bmp).generate()
                val sw = if (palette.isDark) {
                    pal.getDarkMutedColor(0xFF1E232B.toInt())
                } else {
                    pal.getLightMutedColor(0xFFEAE6DD.toInt())
                }
                dominantTint = Color(sw)
            }
        }
    }

    val sleepLabel = when {
        state.sleepAtEndOfTrack -> strings.endOfSong
        state.sleepTimerRemainingSec != null -> {
            val mins = state.sleepTimerRemainingSec / 60
            val secs = state.sleepTimerRemainingSec % 60
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
        else -> strings.sleep
    }
    val sleepActive = state.sleepAtEndOfTrack || state.sleepTimerRemainingSec != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.bg,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(animatedTint.copy(alpha = 0.45f), palette.bg)
                    )
                )
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(palette.border)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimize",
                        tint = palette.text
                    )
                }
                Text(
                    text = track.sourceLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.muted
                )
                IconButton(onClick = { showAddToPlaylist = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = "Add to playlist",
                        tint = palette.text
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .sizeIn(maxWidth = 360.dp, maxHeight = 360.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer { translationX = dragOffsetX.value * 0.45f }
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface)
                    .pointerInput(track.id) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { _, dragAmount ->
                                scope.launch {
                                    dragOffsetX.snapTo((dragOffsetX.value + dragAmount).coerceIn(-220f, 220f))
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dragOffsetX.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium))
                                }
                            },
                            onDragEnd = {
                                val total = dragOffsetX.value
                                if (total < -artSwipeThresholdPx) onSkipNext()
                                else if (total > artSwipeThresholdPx) onSkipPrevious()
                                scope.launch {
                                    dragOffsetX.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium))
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Crossfade(
                    targetState = track.artworkUri,
                    animationSpec = tween(220),
                    label = "artworkCrossfade"
                ) { art ->
                    val candidates = remember(art) { hdArtworkCandidates(art) }
                    var candidateIdx by remember(art) { mutableIntStateOf(0) }
                    val activeArt = candidates.getOrNull(candidateIdx)
                    if (!activeArt.isNullOrBlank()) {
                        AsyncImage(
                            model = activeArt,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            onError = {
                                if (candidateIdx < candidates.lastIndex) {
                                    candidateIdx += 1
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = palette.muted,
                                modifier = Modifier.size(64.dp)
                            )
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = controlHint != null,
                    enter = fadeIn(tween(140)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                ) {
                    Text(
                        text = controlHint.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(palette.bg.copy(alpha = 0.88f))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.text,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.currentRepeatTarget > 1) {
                        Text(
                            text = SonoraTheme.strings.repeatTimesProgress(
                                state.currentRepeatIteration,
                                state.currentRepeatTarget
                            ),
                            style = SonoraTheme.monoStyle,
                            color = palette.accent,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onToggleLike(track) }) {
                        Icon(
                            imageVector = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (track.isLiked) "Unlike" else "Like",
                            tint = if (track.isLiked) palette.accent else palette.text
                        )
                    }
                    val dlState = when {
                        track.isDownloaded -> 2
                        activeDownload?.isActive == true -> 1
                        !track.isOfflineAvailable -> 0
                        else -> -1
                    }
                    Box(
                        modifier = Modifier.widthIn(min = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = dlState,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "nowPlayingDownloadState"
                        ) { target ->
                            when (target) {
                                2 -> Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = strings.savedOffline,
                                    tint = palette.accent,
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp)
                                        .size(22.dp)
                                )
                                1 -> {
                                    val pct = activeDownload?.percent ?: -1
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable(enabled = onCancelDownload != null) {
                                                onCancelDownload?.invoke(track)
                                            }
                                            .padding(horizontal = 6.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (pct in 0..100) {
                                            CircularProgressIndicator(
                                                progress = { pct / 100f },
                                                modifier = Modifier.size(18.dp),
                                                color = palette.accent,
                                                trackColor = palette.surfaceAlt,
                                                strokeWidth = 2.2.dp
                                            )
                                            Text(
                                                text = "$pct%",
                                                style = SonoraTheme.monoStyle,
                                                color = palette.accent
                                            )
                                        } else {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                color = palette.accent,
                                                trackColor = palette.surfaceAlt,
                                                strokeWidth = 2.2.dp
                                            )
                                        }
                                    }
                                }
                                0 -> IconButton(onClick = { onDownload(track) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = strings.downloadOffline,
                                        tint = palette.text
                                    )
                                }
                                else -> Spacer(modifier = Modifier.size(48.dp))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val maxMs = state.durationMs.coerceAtLeast(1L)
            var isDragging by remember { mutableStateOf(false) }
            var dragPositionMs by remember { mutableLongStateOf(state.positionMs) }
            val shownPositionMs = if (isDragging) dragPositionMs else state.positionMs

            val bufferedFraction = (state.bufferedPositionMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
            val activeFraction = (shownPositionMs.coerceIn(0L, maxMs).toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
            val hasDuration = state.durationMs > 0L
            Slider(
                enabled = hasDuration,
                value = shownPositionMs.coerceIn(0L, maxMs).toFloat(),
                onValueChange = {
                    isDragging = true
                    dragPositionMs = it.toLong()
                },
                onValueChangeFinished = {
                    isDragging = false
                    onSeek(dragPositionMs)
                },
                valueRange = 0f..maxMs.toFloat(),
                thumb = {
                    if (hasDuration) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(palette.text)
                        )
                    }
                },
                track = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(palette.surfaceAlt)
                    ) {
                        if (bufferedFraction > 0f && !track.isOfflineAvailable) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(bufferedFraction)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.text.copy(alpha = 0.30f))
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(activeFraction)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(palette.accent)
                        )
                    }
                },
                colors = SliderDefaults.colors(
                    thumbColor = palette.text,
                    activeTrackColor = palette.accent,
                    inactiveTrackColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = StatsAggregator.formatTimerMono(shownPositionMs),
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
                Text(
                    text = StatsAggregator.formatTimerMono(state.durationMs),
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        controlHint = if (!state.shuffleEnabled) strings.shuffleOn else strings.shuffleOff
                        onToggleShuffle()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (state.shuffleEnabled) palette.accent else palette.muted
                    )
                }
                IconButton(onClick = onSkipPrevious) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous",
                        tint = palette.text,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isBuffering) {
                        SonoraEqualizerIndicator(
                            isAnimating = true,
                            height = 24.dp,
                            barWidth = 3.5.dp,
                            spacing = 3.dp,
                            barColor = palette.accentInk.copy(alpha = 0.85f),
                            centerColor = palette.accentInk
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            tint = palette.accentInk,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                IconButton(onClick = onSkipNext) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next",
                        tint = palette.text,
                        modifier = Modifier.size(34.dp)
                    )
                }
                IconButton(
                    onClick = {
                        controlHint = when (state.repeatMode) {
                            RepeatMode.OFF -> strings.repeatAll
                            RepeatMode.ALL -> strings.repeatOne
                            RepeatMode.ONE -> strings.repeatOff
                        }
                        onCycleRepeat()
                    }
                ) {
                    Icon(
                        imageVector = if (state.repeatMode == RepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = "Repeat",
                        tint = if (state.repeatMode == RepeatMode.OFF) palette.muted else palette.accent
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Single bottom thumb utility bar (no duplicates).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface.copy(alpha = 0.7f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${state.playbackSpeed}x",
                    style = SonoraTheme.monoStyle,
                    color = if (state.playbackSpeed == 1.0f) palette.muted else palette.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val nextSpeed = when (state.playbackSpeed) {
                                0.75f -> 1.0f
                                1.0f -> 1.25f
                                1.25f -> 1.5f
                                1.5f -> 2.0f
                                else -> 0.75f
                            }
                            controlHint = strings.speedLabel(nextSpeed)
                            onCycleSpeed()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
                Text(
                    text = sleepLabel,
                    style = SonoraTheme.monoStyle,
                    color = if (sleepActive) palette.accent else palette.muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            controlHint = when {
                                state.sleepAtEndOfTrack -> strings.sleepOff
                                state.sleepTimerMinutes == null -> strings.sleepMinutes(15)
                                state.sleepTimerMinutes == 15 -> strings.sleepMinutes(30)
                                state.sleepTimerMinutes == 30 -> strings.sleepMinutes(60)
                                else -> strings.sleepEndOfSong
                            }
                            onCycleSleepTimer()
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onOpenEqualizer != null) {
                        IconButton(onClick = onOpenEqualizer) {
                            Icon(
                                imageVector = Icons.Rounded.Equalizer,
                                contentDescription = strings.equalizer,
                                tint = palette.text
                            )
                        }
                    }
                    IconButton(onClick = onOpenLyrics) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = strings.lyrics,
                            tint = palette.text
                        )
                    }
                    IconButton(onClick = onOpenQueue) {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = "Open queue",
                            tint = palette.text
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showAddToPlaylist) {
        var newName by remember { mutableStateOf("") }
        SonoraDialog(
            title = strings.addToPlaylist,
            onDismissRequest = { showAddToPlaylist = false },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onCreatePlaylistAndAdd(newName.trim(), track)
                        showAddToPlaylist = false
                    }
                ) {
                    Text(
                        text = strings.createAndAdd,
                        color = if (newName.isNotBlank()) palette.accent else palette.muted
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddToPlaylist = false }) {
                    Text(strings.close, color = palette.muted)
                }
            }
        ) {
            SonoraTextField(
                value = newName,
                onValueChange = { newName = it },
                placeholder = strings.createNewPlaylistPlaceholder
            )
            if (playlists.isNotEmpty()) {
                LazyColumn(modifier = Modifier.height((playlists.size * 48).coerceAtMost(200).dp)) {
                    items(playlists, key = { it.id }) { pl ->
                        Text(
                            text = pl.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.text,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAddToPlaylist(pl.id, track)
                                    showAddToPlaylist = false
                                }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
}
