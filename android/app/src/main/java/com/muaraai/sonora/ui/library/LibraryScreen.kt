package com.muaraai.sonora.ui.library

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.data.prefs.LibraryViewMode
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.components.FilterPill
import com.muaraai.sonora.ui.components.TrackRow
import com.muaraai.sonora.ui.theme.SonoraTheme

enum class LibraryFilter(val label: String) {
    ALL("All"),
    DOWNLOADS("Downloads"),
    LOCAL("Local"),
    PLAYLISTS("Playlists")
}

@Composable
fun LibraryScreen(
    tracks: List<Track>,
    playlists: List<PlaylistEntity>,
    pinnedPlaylistIds: List<Long>,
    selectedFilter: LibraryFilter,
    viewMode: LibraryViewMode,
    currentTrackId: String?,
    hasAudioPermission: Boolean,
    onSelectFilter: (LibraryFilter) -> Unit,
    onToggleViewMode: () -> Unit,
    onRequestAudioPermission: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onOpenPlaylist: (PlaylistEntity) -> Unit,
    onTogglePinPlaylist: (Long) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayNext: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    var showCreateDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Library",
                style = MaterialTheme.typography.displaySmall,
                color = palette.text
            )
            Row {
                IconButton(onClick = { showCreateDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Create playlist",
                        tint = palette.text
                    )
                }
                IconButton(onClick = onToggleViewMode) {
                    Icon(
                        imageVector = if (viewMode == LibraryViewMode.LIST) {
                            Icons.Rounded.GridView
                        } else {
                            Icons.Rounded.ViewList
                        },
                        contentDescription = "Toggle grid/list",
                        tint = palette.text
                    )
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 12.dp)
        ) {
            items(LibraryFilter.entries) { filter ->
                FilterPill(
                    label = filter.label,
                    selected = filter == selectedFilter,
                    onClick = { onSelectFilter(filter) }
                )
            }
        }

        if (selectedFilter == LibraryFilter.LOCAL && !hasAudioPermission) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Allow audio access",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text
                )
                Text(
                    text = "Grant access to list MP3/M4A files stored on your phone. YouTube streaming still works without it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted
                )
                FilterPill(
                    label = "Grant permission",
                    selected = true,
                    onClick = onRequestAudioPermission
                )
            }
        } else if (selectedFilter == LibraryFilter.PLAYLISTS) {
            val sortedPlaylists = playlists.sortedByDescending { pinnedPlaylistIds.contains(it.id) }
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(sortedPlaylists, key = { it.id }) { playlist ->
                    val pinned = pinnedPlaylistIds.contains(playlist.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPlaylist(playlist) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.text
                            )
                            if (pinned) {
                                Text(
                                    text = "Pinned",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.accent
                                )
                            }
                        }
                        IconButton(onClick = { onTogglePinPlaylist(playlist.id) }) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pin playlist",
                                tint = if (pinned) palette.accent else palette.muted
                            )
                        }
                    }
                }
            }
        } else if (viewMode == LibraryViewMode.GRID) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(tracks, key = { it.id }) { track ->
                    Column(
                        modifier = Modifier.clickable { onPlayTrack(track, tracks) },
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.surface)
                        ) {
                            if (!track.artworkUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = track.artworkUri,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (track.id == currentTrackId) palette.accent else palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} · ${track.sourceLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(tracks, key = { it.id }) { track ->
                    TrackRow(
                        track = track,
                        isPlaying = track.id == currentTrackId,
                        onClick = { onPlayTrack(track, tracks) },
                        onPlayNext = { onPlayNext(track) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = palette.surface,
            title = { Text("New playlist", color = palette.text) },
            text = {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    placeholder = { Text("Playlist name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreatePlaylist(playlistName)
                        playlistName = ""
                        showCreateDialog = false
                    }
                ) {
                    Text("Create", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel", color = palette.muted)
                }
            }
        )
    }
}
