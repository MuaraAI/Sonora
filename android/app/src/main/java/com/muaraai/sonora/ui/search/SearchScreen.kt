package com.muaraai.sonora.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.components.FilterPill
import com.muaraai.sonora.ui.components.TrackRow
import com.muaraai.sonora.ui.theme.SonoraTheme

private val DISCOVERY_CHIPS = listOf(
    "Top Hits Indonesia",
    "Pop",
    "Lo-Fi",
    "Chill",
    "Acoustic",
    "Rock",
    "Jazz",
    "EDM"
)

@Composable
fun SearchScreen(
    query: String,
    localResults: List<Track>,
    youtubeResults: List<Track>,
    popularTracks: List<Track>,
    searchHistory: List<String>,
    isSearchingYouTube: Boolean,
    errorMessage: String?,
    currentTrackId: String?,
    onQueryChange: (String) -> Unit,
    onClearHistory: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayNext: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        Text(
            text = "Search",
            style = MaterialTheme.typography.displaySmall,
            color = palette.text,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
        )

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            placeholder = {
                Text(
                    text = "Songs, artists, or YouTube...",
                    color = palette.muted
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = palette.muted
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = palette.muted
                        )
                    }
                }
            },
            shape = RoundedCornerShape(50),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = palette.surfaceAlt,
                unfocusedContainerColor = palette.surfaceAlt,
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.borderStrong,
                focusedTextColor = palette.text,
                unfocusedTextColor = palette.text,
                cursorColor = palette.accent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)
        ) {
            if (query.isBlank()) {
                if (searchHistory.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(bottom = 16.dp)) {
                            Text(
                                text = "Recent searches",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.text,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(searchHistory) { item ->
                                    FilterPill(
                                        label = item,
                                        selected = false,
                                        onClick = { onQueryChange(item) }
                                    )
                                }
                                item {
                                    FilterPill(
                                        label = "Clear",
                                        selected = false,
                                        onClick = onClearHistory
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    Text(
                        text = "Browse YouTube",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(DISCOVERY_CHIPS) { chip ->
                            FilterPill(
                                label = chip,
                                selected = false,
                                onClick = { onQueryChange(chip) }
                            )
                        }
                    }
                }

                if (popularTracks.isNotEmpty()) {
                    item {
                        Text(
                            text = "Popular right now",
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.text,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
                        )
                    }
                    items(popularTracks, key = { "spop_${it.id}" }) { track ->
                        TrackRow(
                            track = track,
                            isPlaying = track.id == currentTrackId,
                            onClick = { onPlayTrack(track, popularTracks) },
                            onPlayNext = { onPlayNext(track) },
                            onDownloadClick = { onDownloadTrack(track) }
                        )
                    }
                } else {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Local results show instantly",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.text
                            )
                            Text(
                                text = "Tap a category above or start typing to search offline files and YouTube.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.muted
                            )
                        }
                    }
                }
            } else {
                if (localResults.isNotEmpty()) {
                    item {
                        Text(
                            text = "On device & offline",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.muted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    items(localResults, key = { "loc_${it.id}" }) { track ->
                        TrackRow(
                            track = track,
                            isPlaying = track.id == currentTrackId,
                            onClick = { onPlayTrack(track, localResults) },
                            onPlayNext = { onPlayNext(track) }
                        )
                    }
                }

                item {
                    Text(
                        text = "YouTube",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.muted,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                    )
                }

                if (isSearchingYouTube) {
                    item {
                        LinearProgressIndicator(
                            color = palette.accent,
                            trackColor = palette.surfaceAlt,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }
                if (!errorMessage.isNullOrBlank() && youtubeResults.isEmpty()) {
                    item {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
                items(youtubeResults, key = { "yt_${it.id}" }) { track ->
                    TrackRow(
                        track = track,
                        isPlaying = track.id == currentTrackId,
                        onClick = { onPlayTrack(track, youtubeResults) },
                        onPlayNext = { onPlayNext(track) },
                        onDownloadClick = { onDownloadTrack(track) }
                    )
                }
            }
        }
    }
}
