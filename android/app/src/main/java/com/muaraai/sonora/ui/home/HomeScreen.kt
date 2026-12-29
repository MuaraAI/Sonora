package com.muaraai.sonora.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muaraai.sonora.data.remote.YouTubeClient
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.components.TrackRow
import com.muaraai.sonora.ui.components.TrackRowSkeleton
import com.muaraai.sonora.ui.theme.SonoraTheme

@Composable
fun HomeScreen(
    recentTracks: List<Track>,
    popularTracks: List<Track>,
    isLoadingPopular: Boolean,
    downloadsCount: Int,
    localCount: Int,
    currentTrackId: String?,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayNext: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onToggleLike: ((Track) -> Unit)? = null,
    onOpenTrackActions: ((Track) -> Unit)? = null,
    onOpenDownloads: () -> Unit,
    onOpenLocal: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenArtist: ((String) -> Unit)? = null,
    onRefreshPopular: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "sonora",
                    style = MaterialTheme.typography.displaySmall,
                    color = palette.text
                )
                Row {
                    IconButton(onClick = onOpenStats) {
                        Icon(
                            imageVector = Icons.Rounded.BarChart,
                            contentDescription = "Listening Stats",
                            tint = palette.text
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = palette.text
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ShortcutCard(
                    title = strings.offline,
                    subtitle = strings.savedCount(downloadsCount),
                    icon = Icons.Rounded.DownloadDone,
                    onClick = onOpenDownloads,
                    modifier = Modifier.weight(1f)
                )
                ShortcutCard(
                    title = strings.localAudio,
                    subtitle = strings.filesCount(localCount),
                    icon = Icons.Rounded.FolderOpen,
                    onClick = onOpenLocal,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (recentTracks.isEmpty() && popularTracks.isEmpty() && !isLoadingPopular) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.nothingPlayedYet,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text
                    )
                    Text(
                        text = strings.emptyHomeHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted
                    )
                    if (onRefreshPopular != null) {
                        TextButton(onClick = onRefreshPopular) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(" Retry", color = palette.accent)
                        }
                    }
                }
            }
        }

        val continueTracks = recentTracks.take(8)
        val continueIds = continueTracks.mapTo(mutableSetOf()) { it.id }
        val olderRecentTracks = recentTracks.filter { it.id !in continueIds }

        if (continueTracks.isNotEmpty()) {
            item {
                Text(
                    text = strings.continueListening,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 12.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(continueTracks, key = { it.id }) { track ->
                        RecentCard(
                            track = track,
                            onClick = { onPlayTrack(track, recentTracks) }
                        )
                    }
                }
            }
        }

        val knownArtists = (recentTracks + popularTracks)
            .map { it.artist.trim().removeSuffix(" - Topic").trim() }
            .filter { artist ->
                artist.isNotBlank() &&
                    !artist.equals("Unknown Artist", ignoreCase = true) &&
                    !artist.equals("Local Folder", ignoreCase = true) &&
                    !artist.equals("YouTube", ignoreCase = true)
            }
            .distinctBy { it.lowercase() }
            .take(10)

        if (knownArtists.isNotEmpty()) {
            item {
                val ytArtistAvatars by YouTubeClient.artistAvatars.collectAsState()
                Text(
                    text = strings.artists,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(knownArtists, key = { "art_${it.lowercase()}" }) { artist ->
                        val artistTracks = (recentTracks + popularTracks).filter {
                            it.artist.trim().removeSuffix(" - Topic").trim().equals(artist, ignoreCase = true)
                        }
                        val artUri = ytArtistAvatars[artist.trim().lowercase()]
                            ?: artistTracks.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri
                        Column(
                            modifier = Modifier
                                .width(84.dp)
                                .clickable {
                                    if (onOpenArtist != null) {
                                        onOpenArtist(artist)
                                    } else {
                                        artistTracks.firstOrNull()?.let { first ->
                                            onPlayTrack(first, artistTracks)
                                        }
                                    }
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.surfaceAlt),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!artUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = artUri,
                                        contentDescription = artist,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(64.dp)
                                    )
                                } else {
                                    Text(
                                        text = artist.first().uppercaseChar().toString(),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = palette.accent
                                    )
                                }
                            }
                            Text(
                                text = artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (isLoadingPopular && popularTracks.isEmpty()) {
            item {
                Text(
                    text = strings.popularOnYouTube,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
                )
            }
            items(4) {
                TrackRowSkeleton()
            }
        } else if (popularTracks.isNotEmpty() || onRefreshPopular != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 24.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = strings.popularOnYouTube,
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.text
                    )
                    if (onRefreshPopular != null) {
                        IconButton(onClick = onRefreshPopular, enabled = !isLoadingPopular) {
                            if (isLoadingPopular) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.accent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh recommendations",
                                    tint = palette.muted
                                )
                            }
                        }
                    }
                }
            }
            if (popularTracks.isEmpty()) {
                item {
                    Text(
                        text = strings.noRecommendationsYet,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
            items(popularTracks, key = { "pop_${it.id}" }) { track ->
                TrackRow(
                    track = track,
                    isPlaying = track.id == currentTrackId,
                    onClick = { onPlayTrack(track, popularTracks) },
                    onPlayNext = { onPlayNext(track) },
                    onDownloadClick = { onDownloadTrack(track) },
                    onToggleLike = onToggleLike?.let { fn -> { fn(track) } },
                    onLongClick = onOpenTrackActions?.let { fn -> { fn(track) } }
                )
            }
        }

        if (olderRecentTracks.isNotEmpty()) {
            item {
                Text(
                    text = strings.moreFromHistory,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
                )
            }
            items(olderRecentTracks, key = { "recent_${it.id}" }) { track ->
                TrackRow(
                    track = track,
                    isPlaying = track.id == currentTrackId,
                    onClick = { onPlayTrack(track, recentTracks) },
                    onPlayNext = { onPlayNext(track) },
                    onDownloadClick = { onDownloadTrack(track) },
                    onToggleLike = onToggleLike?.let { fn -> { fn(track) } },
                    onLongClick = onOpenTrackActions?.let { fn -> { fn(track) } }
                )
            }
        }
    }
}

@Composable
private fun ShortcutCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(22.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = SonoraTheme.monoStyle,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentCard(
    track: Track,
    onClick: () -> Unit
) {
    val palette = SonoraTheme.colors
    Column(
        modifier = Modifier
            .width(136.dp)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(136.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surface),
            contentAlignment = Alignment.Center
        ) {
            if (!track.artworkUri.isNullOrBlank()) {
                AsyncImage(
                    model = track.artworkUri,
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(136.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = palette.muted,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Text(
            text = track.title,
            style = MaterialTheme.typography.labelMedium,
            color = palette.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
