package com.muaraai.sonora.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SwapVert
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.domain.StatsAggregator
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.domain.repository.PlaylistTrackEntry
import com.muaraai.sonora.ui.components.FilterPill
import com.muaraai.sonora.ui.components.SonoraPrimaryButton
import com.muaraai.sonora.ui.components.SonoraSecondaryButton
import com.muaraai.sonora.ui.components.TrackRow
import com.muaraai.sonora.ui.theme.SonoraTheme

@Composable
fun PlaylistDetailScreen(
    playlist: PlaylistEntity,
    entries: List<PlaylistTrackEntry>,
    currentTrackId: String?,
    activeDownloadIds: Set<String> = emptySet(),
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onDownloadAll: () -> Unit,
    onRenamePlaylist: (String) -> Unit,
    onPlayTrack: (Track, Int) -> Unit,
    onPlayNext: (Track) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onSetTrackRepeat: (Track, Int) -> Unit,
    onRemoveTrack: (PlaylistTrackEntry) -> Unit,
    onOpenTrackActions: ((Track) -> Unit)? = null,
    onDeletePlaylist: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings
    val tracks = remember(entries) { entries.map { it.track } }
    var confirmDelete by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameDraft by remember(playlist.name) { mutableStateOf(playlist.name) }
    var isReordering by remember { mutableStateOf(false) }
    var repeatTargetEntry by remember { mutableStateOf<PlaylistTrackEntry?>(null) }

    val hasDownloadable = remember(tracks, activeDownloadIds) {
        tracks.any { !it.isOfflineAvailable && it.id !in activeDownloadIds }
    }
    val totalDurationMs = remember(tracks) { tracks.sumOf { it.durationMs.coerceAtLeast(0L) } }
    val artworkUris = remember(tracks) { tracks.mapNotNull { it.artworkUri } }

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
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.back,
                        tint = palette.text
                    )
                }
                Row {
                    if (entries.size > 1) {
                        IconButton(onClick = { isReordering = !isReordering }) {
                            Icon(
                                imageVector = if (isReordering) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                                contentDescription = if (isReordering) strings.done else strings.reorderTracks,
                                tint = if (isReordering) palette.accent else palette.muted
                            )
                        }
                    }
                    IconButton(onClick = {
                        renameDraft = playlist.name
                        showRename = true
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = strings.renamePlaylist,
                            tint = palette.muted
                        )
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = strings.deletePlaylistTitle,
                            tint = palette.muted
                        )
                    }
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
                    PlaylistMosaicCover(
                        artworkUris = artworkUris,
                        size = 104.dp
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = if (totalDurationMs > 0L) {
                            "${strings.tracksCount(tracks.size)} · ${StatsAggregator.formatDurationHuman(totalDurationMs)}"
                        } else {
                            strings.tracksCount(tracks.size)
                        }
                        Text(
                            text = meta,
                            style = SonoraTheme.monoStyle,
                            color = palette.muted
                        )
                    }
                }

                if (tracks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SonoraPrimaryButton(
                            label = strings.play,
                            leadingIcon = Icons.Rounded.PlayArrow,
                            onClick = onPlayAll,
                            modifier = Modifier.weight(1f)
                        )
                        SonoraSecondaryButton(
                            label = strings.shuffle,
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
                }
            }
        }

        if (entries.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = palette.muted
                    )
                    Text(
                        text = strings.playlistEmptyTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text
                    )
                    Text(
                        text = strings.playlistEmptyBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted
                    )
                }
            }
        } else {
            itemsIndexed(entries, key = { _, entry -> entry.track.id }) { index, entry ->
                val track = entry.track
                var menuOpen by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackRow(
                        track = track,
                        isPlaying = track.id == currentTrackId,
                        onClick = { onPlayTrack(track, index) },
                        onPlayNext = { onPlayNext(track) },
                        onLongClick = onOpenTrackActions?.let { fn -> { fn(track) } },
                        modifier = Modifier.weight(1f)
                    )
                    if (entry.repeatCount > 1 && !isReordering) {
                        Text(
                            text = "${entry.repeatCount}×",
                            style = SonoraTheme.monoStyle,
                            color = palette.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.surfaceAlt)
                                .clickable { repeatTargetEntry = entry }
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                    if (isReordering) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                enabled = index > 0,
                                onClick = { onMoveTrack(index, index - 1) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "Move up",
                                    tint = if (index > 0) palette.text else palette.border,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                enabled = index < entries.lastIndex,
                                onClick = { onMoveTrack(index, index + 1) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = "Move down",
                                    tint = if (index < entries.lastIndex) palette.text else palette.border,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = strings.moreActions,
                                tint = palette.muted
                            )
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(strings.playNext) },
                                    onClick = {
                                        menuOpen = false
                                        onPlayNext(track)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("${strings.repeatPerTrack} (${entry.repeatCount}×)") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Repeat,
                                            contentDescription = null,
                                            tint = if (entry.repeatCount > 1) palette.accent else palette.muted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        repeatTargetEntry = entry
                                    }
                                )
                                if (onOpenTrackActions != null) {
                                    DropdownMenuItem(
                                        text = { Text(strings.moreActions) },
                                        onClick = {
                                            menuOpen = false
                                            onOpenTrackActions(track)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(strings.removeFromPlaylist, color = palette.warn) },
                                    onClick = {
                                        menuOpen = false
                                        onRemoveTrack(entry)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val editingRepeat = repeatTargetEntry
    if (editingRepeat != null) {
        var customValue by remember(editingRepeat.track.id, editingRepeat.repeatCount) {
            mutableStateOf(editingRepeat.repeatCount.toString())
        }
        val presets = listOf(1, 2, 3, 5, 10)
        AlertDialog(
            onDismissRequest = { repeatTargetEntry = null },
            containerColor = palette.surface,
            title = { Text(strings.repeatPerTrack, color = palette.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = editingRepeat.track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = strings.repeatPerTrackHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { preset ->
                            FilterPill(
                                label = "${preset}×",
                                selected = customValue.toIntOrNull() == preset,
                                onClick = { customValue = preset.toString() }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customValue,
                        onValueChange = { raw ->
                            val digits = raw.filter(Char::isDigit).take(2)
                            customValue = digits
                        },
                        label = { Text("1 – 20") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                val parsed = customValue.toIntOrNull()
                val valid = parsed != null && parsed in 1..20
                TextButton(
                    enabled = valid,
                    onClick = {
                        parsed?.let { onSetTrackRepeat(editingRepeat.track, it) }
                        repeatTargetEntry = null
                    }
                ) {
                    Text(strings.save, color = if (valid) palette.accent else palette.muted)
                }
            },
            dismissButton = {
                TextButton(onClick = { repeatTargetEntry = null }) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        )
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = {
                showRename = false
                renameDraft = playlist.name
            },
            containerColor = palette.surface,
            title = { Text(strings.renamePlaylist, color = palette.text) },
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
                    Text(strings.save, color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRename = false
                    renameDraft = playlist.name
                }) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = palette.surface,
            title = { Text(strings.deletePlaylistTitle, color = palette.text) },
            text = {
                Text(
                    text = strings.deletePlaylistBody(playlist.name),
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
                    Text(strings.delete, color = palette.warn)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        )
    }
}
