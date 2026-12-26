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
import androidx.compose.material.icons.rounded.MusicNote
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.data.prefs.LibraryViewMode
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.components.FilterPill
import com.muaraai.sonora.ui.components.SonoraPrimaryButton
import com.muaraai.sonora.ui.components.TrackRow
import com.muaraai.sonora.ui.theme.SonoraTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import androidx.compose.runtime.collectAsState

enum class LibraryFilter(val label: String) {
    ALL("All"),
    LIKED("Liked"),
    HISTORY("History"),
    DOWNLOADS("Downloads"),
    LOCAL("Local"),
    PLAYLISTS("Playlists")
}

private enum class TrackSort(val label: String) {
    DEFAULT("Recent"),
    TITLE("A-Z"),
    ARTIST("Artist")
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
    onToggleLike: ((Track) -> Unit)? = null,
    onOpenTrackActions: ((Track) -> Unit)? = null,
    playlistArtworkFlow: (Long) -> Flow<List<String>> = { emptyFlow() },
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings
    var showCreateDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(TrackSort.DEFAULT) }

    val displayedTracks = remember(tracks, sortMode) {
        when (sortMode) {
            TrackSort.DEFAULT -> tracks
            TrackSort.TITLE -> tracks.sortedBy { it.title.lowercase() }
            TrackSort.ARTIST -> tracks.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
        }
    }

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
                text = strings.library,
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
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            items(LibraryFilter.entries) { filter ->
                val filterLabel = when (filter) {
                    LibraryFilter.ALL -> strings.filterAll
                    LibraryFilter.LIKED -> strings.filterLiked
                    LibraryFilter.HISTORY -> strings.filterHistory
                    LibraryFilter.DOWNLOADS -> strings.filterDownloads
                    LibraryFilter.LOCAL -> strings.filterLocal
                    LibraryFilter.PLAYLISTS -> strings.filterPlaylists
                }
                FilterPill(
                    label = filterLabel,
                    selected = filter == selectedFilter,
                    onClick = { onSelectFilter(filter) }
                )
            }
        }

        if (selectedFilter != LibraryFilter.PLAYLISTS && tracks.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.tracksCount(tracks.size),
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
                Text(
                    text = "Sort: ${sortMode.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            val values = TrackSort.entries
                            sortMode = values[(sortMode.ordinal + 1) % values.size]
                        }
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                )
            }
        }

        if (selectedFilter == LibraryFilter.LOCAL && !hasAudioPermission && displayedTracks.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = strings.allowAudioAccess,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.text
                )
                Text(
                    text = "Grant access to list MP3/M4A files stored on your phone. YouTube streaming still works without it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted
                )
                SonoraPrimaryButton(
                    label = strings.grantPermission,
                    onClick = onRequestAudioPermission
                )
            }
        } else if (selectedFilter == LibraryFilter.PLAYLISTS) {
            val sortedPlaylists = playlists.sortedByDescending { pinnedPlaylistIds.contains(it.id) }
            if (sortedPlaylists.isEmpty()) {
                LibraryEmptyState(
                    title = "No playlists yet",
                    body = "Tap the + button above to organize your favorite tracks."
                )
            } else if (viewMode == LibraryViewMode.GRID) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(sortedPlaylists, key = { it.id }) { playlist ->
                        val pinned = pinnedPlaylistIds.contains(playlist.id)
                        val covers by remember(playlist.id) { playlistArtworkFlow(playlist.id) }
                            .collectAsState(initial = emptyList())
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.surface)
                                .clickable { onOpenPlaylist(playlist) }
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PlaylistMosaicCover(artworkUris = covers, size = 128.dp, modifier = Modifier.fillMaxWidth())
                            Text(
                                text = playlist.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (pinned) {
                                Text(
                                    text = "Pinned",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.accent
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(sortedPlaylists, key = { it.id }) { playlist ->
                        val pinned = pinnedPlaylistIds.contains(playlist.id)
                        val covers by remember(playlist.id) { playlistArtworkFlow(playlist.id) }
                            .collectAsState(initial = emptyList())
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenPlaylist(playlist) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                PlaylistMosaicCover(artworkUris = covers, size = 48.dp)
                                Column {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = palette.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (pinned) {
                                        Text(
                                            text = "Pinned",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = palette.accent
                                        )
                                    }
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
            }
        } else if (displayedTracks.isEmpty()) {
            val (emptyTitle, emptyBody) = when (selectedFilter) {
                LibraryFilter.LIKED -> "No liked songs yet" to "Tap the heart icon on any track to save it here."
                LibraryFilter.HISTORY -> "No listening history yet" to "Tracks you play for at least 1 second will appear here."
                LibraryFilter.DOWNLOADS -> "No offline downloads" to "Download YouTube tracks to play them without internet."
                LibraryFilter.LOCAL -> "No local audio found" to "Add music folders or adjust filters in Settings."
                else -> "Your library is empty" to "Play a song from Search or scan your local music folders."
            }
            LibraryEmptyState(title = emptyTitle, body = emptyBody)
        } else if (viewMode == LibraryViewMode.GRID) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(displayedTracks, key = { it.id }) { track ->
                    Column(
                        modifier = Modifier.clickable { onPlayTrack(track, displayedTracks) },
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!track.artworkUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = track.artworkUri,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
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
                items(displayedTracks, key = { it.id }) { track ->
                    TrackRow(
                        track = track,
                        isPlaying = track.id == currentTrackId,
                        onClick = { onPlayTrack(track, displayedTracks) },
                        onPlayNext = { onPlayNext(track) },
                        onToggleLike = onToggleLike?.let { fn -> { fn(track) } },
                        onLongClick = onOpenTrackActions?.let { fn -> { fn(track) } }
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
                    enabled = playlistName.isNotBlank(),
                    onClick = {
                        onCreatePlaylist(playlistName.trim())
                        playlistName = ""
                        showCreateDialog = false
                    }
                ) {
                    Text("Create", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        )
    }
}

@Composable
private fun PlaylistMosaicCover(
    artworkUris: List<String>,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    val unique = artworkUris.filter { it.isNotBlank() }.distinct()
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(palette.surfaceAlt),
        contentAlignment = Alignment.Center
    ) {
        when {
            unique.size >= 4 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AsyncImage(model = unique[0], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                        AsyncImage(model = unique[1], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AsyncImage(model = unique[2], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                        AsyncImage(model = unique[3], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize())
                    }
                }
            }
            unique.isNotEmpty() -> {
                AsyncImage(
                    model = unique.first(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = palette.accent
                )
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    title: String,
    body: String
) {
    val palette = SonoraTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.text
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.muted
        )
    }
}
