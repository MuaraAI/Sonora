package com.muaraai.sonora.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.theme.SonoraTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionSheet(
    track: Track,
    playlists: List<PlaylistEntity>,
    onToggleLike: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onAddToPlaylist: (Long, Track) -> Unit,
    onCreatePlaylistAndAdd: (String, Track) -> Unit,
    onDownload: (Track) -> Unit,
    onEditMetadata: (Track, String, String, String?) -> Unit,
    onPickCustomCover: (Track) -> Unit,
    onDismiss: () -> Unit,
    onCancelDownload: ((Track) -> Unit)? = null,
    onRemoveDownload: ((Track) -> Unit)? = null,
    onViewArtist: ((String) -> Unit)? = null,
    onShareLink: ((Track) -> Unit)? = null,
    onDeleteFromLibrary: ((Track) -> Unit)? = null
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings
    val activeDownload = LocalActiveDownloads.current[track.id]
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surfaceAlt),
                    contentAlignment = Alignment.Center
                ) {
                    if (!track.artworkUri.isNullOrBlank()) {
                        AsyncImage(
                            model = track.artworkUri,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = palette.muted
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text,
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

            HorizontalDivider(
                color = palette.border.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = 6.dp)
            )

            ActionRow(
                icon = if (track.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                label = if (track.isLiked) "Remove from Liked Songs" else "Save to Liked Songs",
                iconTint = if (track.isLiked) palette.accent else palette.text,
                onClick = {
                    onToggleLike(track)
                    onDismiss()
                }
            )
            ActionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                label = "Add to playlist",
                iconTint = palette.text,
                onClick = { showPlaylistPicker = true }
            )
            ActionRow(
                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                label = "Play next",
                iconTint = palette.text,
                onClick = {
                    onPlayNext(track)
                    onDismiss()
                }
            )
            ActionRow(
                icon = Icons.Rounded.QueueMusic,
                label = "Add to queue",
                iconTint = palette.text,
                onClick = {
                    onAddToQueue(track)
                    onDismiss()
                }
            )
            ActionRow(
                icon = Icons.Rounded.Edit,
                label = "Edit info & cover",
                iconTint = palette.text,
                onClick = { showEditDialog = true }
            )
            if (onViewArtist != null &&
                track.artist.isNotBlank() &&
                !track.artist.equals("Unknown Artist", ignoreCase = true) &&
                !track.artist.equals("YouTube", ignoreCase = true)
            ) {
                ActionRow(
                    icon = Icons.Rounded.Person,
                    label = "View artist",
                    iconTint = palette.text,
                    onClick = {
                        onViewArtist(track.artist.trim().removeSuffix(" - Topic").trim())
                        onDismiss()
                    }
                )
            }
            if (onShareLink != null) {
                ActionRow(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    iconTint = palette.text,
                    onClick = {
                        onShareLink(track)
                        onDismiss()
                    }
                )
            }
            if (track.isDownloaded) {
                ActionRow(
                    icon = Icons.Rounded.CheckCircle,
                    label = if (onRemoveDownload != null) "Remove offline download" else "Saved offline",
                    iconTint = palette.accent,
                    onClick = {
                        onRemoveDownload?.invoke(track)
                        onDismiss()
                    }
                )
            } else if (activeDownload?.isActive == true) {
                val pct = activeDownload.percent
                val label = if (pct in 0..100) {
                    "${strings.downloading}... $pct%"
                } else {
                    strings.preparingDownload
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onCancelDownload?.invoke(track)
                            onDismiss()
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (pct in 0..100) {
                        CircularProgressIndicator(
                            progress = { pct / 100f },
                            modifier = Modifier.size(22.dp),
                            color = palette.accent,
                            trackColor = palette.surfaceAlt,
                            strokeWidth = 2.2.dp
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = palette.accent,
                            trackColor = palette.surfaceAlt,
                            strokeWidth = 2.2.dp
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.accent
                        )
                        if (onCancelDownload != null) {
                            Text(
                                text = strings.cancelDownload,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        }
                    }
                }
            } else if (!track.isOfflineAvailable) {
                ActionRow(
                    icon = Icons.Rounded.Download,
                    label = "Download offline",
                    iconTint = palette.text,
                    onClick = {
                        onDownload(track)
                        onDismiss()
                    }
                )
            }
            if (onDeleteFromLibrary != null) {
                HorizontalDivider(
                    color = palette.border,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                ActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = strings.deleteFromLibrary,
                    iconTint = palette.warn,
                    onClick = { showDeleteConfirm = true }
                )
            }
        }
    }

    if (showPlaylistPicker) {
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPlaylistPicker = false },
            containerColor = palette.surface,
            title = { Text("Add to playlist", color = palette.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("Create new playlist...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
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
                                            showPlaylistPicker = false
                                            onDismiss()
                                        }
                                        .padding(vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        onCreatePlaylistAndAdd(newName.trim(), track)
                        showPlaylistPicker = false
                        onDismiss()
                    }
                ) {
                    Text("Create & add", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPlaylistPicker = false }) {
                    Text("Close", color = palette.muted)
                }
            }
        )
    }

    if (showEditDialog) {
        var titleDraft by remember(track.id) { mutableStateOf(track.title) }
        var artistDraft by remember(track.id) { mutableStateOf(track.artist) }
        var albumDraft by remember(track.id) { mutableStateOf(track.album.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = palette.surface,
            title = { Text("Edit info & cover", color = palette.text) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surfaceAlt)
                                .clickable { onPickCustomCover(track) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (!track.artworkUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = track.artworkUri,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(76.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = palette.muted,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "1:1 cover preview",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.text
                            )
                            TextButton(
                                onClick = { onPickCustomCover(track) },
                                modifier = Modifier.padding(0.dp)
                            ) {
                                Text("Choose 1:1 cover photo", color = palette.accent)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it.take(120) },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = artistDraft,
                        onValueChange = { artistDraft = it.take(80) },
                        label = { Text("Artist") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = albumDraft,
                        onValueChange = { albumDraft = it.take(80) },
                        label = { Text("Album (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = titleDraft.isNotBlank(),
                    onClick = {
                        onEditMetadata(
                            track,
                            titleDraft.trim(),
                            artistDraft.trim().ifBlank { track.artist },
                            albumDraft.trim().ifBlank { null }
                        )
                        showEditDialog = false
                        onDismiss()
                    }
                ) {
                    Text("Save", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancel", color = palette.muted)
                }
            }
        )
    }

    if (showDeleteConfirm && onDeleteFromLibrary != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = palette.surface,
            title = { Text(strings.removeTracksTitle(1), color = palette.text) },
            text = { Text(strings.removeTracksMessage, color = palette.muted) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteFromLibrary(track)
                        onDismiss()
                    }
                ) {
                    Text(strings.delete, color = palette.warn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    onClick: () -> Unit
) {
    val palette = SonoraTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.text
        )
    }
}
