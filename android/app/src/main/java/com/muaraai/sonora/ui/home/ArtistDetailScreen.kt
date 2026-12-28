package com.muaraai.sonora.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.components.SonoraPrimaryButton
import com.muaraai.sonora.ui.components.SonoraSecondaryButton
import com.muaraai.sonora.ui.components.TrackRow
import com.muaraai.sonora.ui.components.TrackRowSkeleton
import com.muaraai.sonora.ui.theme.SonoraTheme

@Composable
fun ArtistDetailScreen(
    artistName: String,
    avatarUri: String?,
    tracks: List<Track>,
    isLoading: Boolean,
    currentTrackId: String?,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayNext: (Track) -> Unit,
    onToggleLike: (Track) -> Unit,
    onOpenTrackActions: (Track) -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onShufflePlay: (List<Track>) -> Unit,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null,
    onDownloadTrack: ((Track) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.back,
                        tint = palette.text
                    )
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(palette.surfaceAlt),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!avatarUri.isNullOrBlank()) {
                            AsyncImage(
                                model = avatarUri,
                                contentDescription = artistName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = artistName.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                style = MaterialTheme.typography.displaySmall,
                                color = palette.accent
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = artistName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = strings.tracksCount(tracks.size),
                            style = SonoraTheme.monoStyle,
                            color = palette.muted
                        )
                    }
                }

                if (tracks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SonoraPrimaryButton(
                            label = "Play",
                            leadingIcon = Icons.Rounded.PlayArrow,
                            onClick = { onPlayAll(tracks) },
                            modifier = Modifier.weight(1f)
                        )
                        SonoraSecondaryButton(
                            label = "Shuffle",
                            leadingIcon = Icons.Rounded.Shuffle,
                            onClick = { onShufflePlay(tracks) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (isLoading && tracks.isEmpty()) {
            items(6) { TrackRowSkeleton() }
        } else if (tracks.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = errorMessage ?: "No tracks found for $artistName.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted
                    )
                    if (errorMessage != null && onRetry != null) {
                        TextButton(onClick = onRetry) {
                            Text("Retry", color = palette.accent)
                        }
                    }
                }
            }
        } else {
            items(tracks, key = { it.id }) { track ->
                TrackRow(
                    track = track,
                    isPlaying = track.id == currentTrackId,
                    onClick = { onPlayTrack(track, tracks) },
                    onPlayNext = { onPlayNext(track) },
                    onDownloadClick = onDownloadTrack?.let { fn -> { fn(track) } },
                    onToggleLike = { onToggleLike(track) },
                    onLongClick = { onOpenTrackActions(track) }
                )
            }
            if (isLoading) {
                item { TrackRowSkeleton() }
            }
        }
    }
}
