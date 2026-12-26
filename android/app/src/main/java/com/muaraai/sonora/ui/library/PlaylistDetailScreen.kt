package com.muaraai.sonora.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.components.SonoraPrimaryButton
import com.muaraai.sonora.ui.components.SonoraSecondaryButton
import com.muaraai.sonora.ui.components.TrackRow
import com.muaraai.sonora.ui.theme.SonoraTheme

@Composable
fun PlaylistDetailScreen(
    playlist: PlaylistEntity,
    tracks: List<Track>,
    currentTrackId: String?,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onDownloadAll: () -> Unit,
    onRenamePlaylist: (String) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayNext: (Track) -> Unit,
    onRemoveTrack: (Track) -> Unit,
    onDeletePlaylist: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    var confirmDelete by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameDraft by remember(playlist.name) { mutableStateOf(playlist.name) }
    val hasDownloadable = remember(tracks) { tracks.any { !it.isOfflineAvailable } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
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
                Column {
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${tracks.size} tracks",
                        style = SonoraTheme.monoStyle,
                        color = palette.muted
                    )
                }
            }
            Row {
                IconButton(onClick = { showRename = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Rename playlist",
                        tint = palette.muted
                    )
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete playlist",
                        tint = palette.muted
                    )
                }
            }
        }

        if (tracks.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 40.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Playlist is empty",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text
                )
                Text(
                    text = "Tap the playlist button inside Now Playing to add songs here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SonoraPrimaryButton(
                    label = "Play",
                    leadingIcon = Icons.Rounded.PlayArrow,
                    onClick = onPlayAll,
                    modifier = Modifier.weight(1f)
                )
                SonoraSecondaryButton(
                    label = "Shuffle",
                    leadingIcon = Icons.Rounded.Shuffle,
                    onClick = onShuffleAll,
                    modifier = Modifier.weight(1f)
                )
                if (hasDownloadable) {
                    IconButton(onClick = onDownloadAll) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Download all offline",
                            tint = palette.accent
                        )
                    }
                }
            }

            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(tracks, key = { it.id }) { track ->
                    var menuOpen by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrackRow(
                            track = track,
                            isPlaying = track.id == currentTrackId,
                            onClick = { onPlayTrack(track, tracks) },
                            onPlayNext = { onPlayNext(track) },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Track options",
                                tint = palette.muted
                            )
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Play next") },
                                    onClick = {
                                        menuOpen = false
                                        onPlayNext(track)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Remove from playlist") },
                                    onClick = {
                                        menuOpen = false
                                        onRemoveTrack(track)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            containerColor = palette.surface,
            title = { Text("Rename playlist", color = palette.text) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it.take(50) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameDraft.isNotBlank(),
                    onClick = {
                        onRenamePlaylist(renameDraft.trim())
                        showRename = false
                    }
                ) {
                    Text("Save", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) {
                    Text("Cancel", color = palette.muted)
                }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = palette.surface,
            title = { Text("Delete playlist?", color = palette.text) },
            text = {
                Text(
                    text = "\"${playlist.name}\" will be removed. Your audio files stay untouched.",
                    color = palette.muted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeletePlaylist()
                    }
                ) {
                    Text("Delete", color = palette.warn)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = palette.muted)
                }
            }
        )
    }
}
