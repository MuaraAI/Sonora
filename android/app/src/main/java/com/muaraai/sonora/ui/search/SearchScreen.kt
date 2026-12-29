package com.muaraai.sonora.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.ui.components.FilterPill
import com.muaraai.sonora.ui.components.TrackRow
import com.muaraai.sonora.ui.components.TrackRowSkeleton
import com.muaraai.sonora.ui.theme.SonoraTheme

private val DISCOVERY_CATEGORIES = listOf(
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
    onSubmitQuery: (String) -> Unit,
    onClearHistory: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onPlayNext: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onToggleLike: ((Track) -> Unit)? = null,
    onOpenTrackActions: ((Track) -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    onRemoveHistoryItem: ((String) -> Unit)? = null,
    isLoadingPopular: Boolean = false,
    suggestions: List<String> = emptyList(),
    onSuggestionClick: ((String) -> Unit)? = null,
    offlineMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings
    val focusManager = LocalFocusManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        Text(
            text = strings.search,
            style = MaterialTheme.typography.displaySmall,
            color = palette.text,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
        )

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    onSubmitQuery(query)
                    focusManager.clearFocus()
                }
            ),
            placeholder = {
                Text(
                    text = strings.searchPlaceholder,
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
                unfocusedBorderColor = palette.border,
                focusedTextColor = palette.text,
                unfocusedTextColor = palette.text,
                cursorColor = palette.accent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        if (query.isNotBlank() && suggestions.isNotEmpty() && !offlineMode) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface)
            ) {
                suggestions.take(5).forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                focusManager.clearFocus()
                                if (onSuggestionClick != null) {
                                    onSuggestionClick(suggestion)
                                } else {
                                    onQueryChange(suggestion)
                                    onSubmitQuery(suggestion)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = palette.muted
                        )
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)
        ) {
            if (query.isBlank()) {
                if (searchHistory.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(bottom = 16.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.recentSearches,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.text
                                )
                                Text(
                                    text = strings.clear,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(onClick = onClearHistory)
                                        .padding(horizontal = 10.dp, vertical = 10.dp)
                                )
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(searchHistory, key = { it.lowercase() }) { item ->
                                    FilterPill(
                                        label = item,
                                        selected = false,
                                        onClick = {
                                            focusManager.clearFocus()
                                            onQueryChange(item)
                                            onSubmitQuery(item)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = strings.browse,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.text,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)
                    )
                }
                items(DISCOVERY_CATEGORIES.chunked(2)) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { category ->
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 54.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.surface)
                                    .clickable {
                                        focusManager.clearFocus()
                                        onQueryChange(category)
                                        onSubmitQuery(category)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = palette.accent
                                )
                                Text(
                                    text = category,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Box(modifier = Modifier.weight(1f))
                        }
                    }
                }

                if (isLoadingPopular && popularTracks.isEmpty()) {
                    item {
                        Text(
                            text = strings.popularRightNow,
                            style = MaterialTheme.typography.headlineMedium,
                            color = palette.text,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
                        )
                    }
                    items(4) { TrackRowSkeleton() }
                } else if (popularTracks.isNotEmpty()) {
                    item {
                        Text(
                            text = strings.popularRightNow,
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
                            onDownloadClick = { onDownloadTrack(track) },
                            onToggleLike = onToggleLike?.let { fn -> { fn(track) } },
                            onLongClick = onOpenTrackActions?.let { fn -> { fn(track) } }
                        )
                    }
                }
            } else {
                if (localResults.isNotEmpty()) {
                    item {
                        Text(
                            text = strings.onDeviceOffline(localResults.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    items(localResults, key = { "loc_${it.id}" }) { track ->
                        TrackRow(
                            track = track,
                            isPlaying = track.id == currentTrackId,
                            onClick = {
                                onSubmitQuery(query)
                                onPlayTrack(track, localResults)
                            },
                            onPlayNext = { onPlayNext(track) },
                            onToggleLike = onToggleLike?.let { fn -> { fn(track) } },
                            onLongClick = onOpenTrackActions?.let { fn -> { fn(track) } }
                        )
                    }
                }

                item {
                    Text(
                        text = if (offlineMode) strings.offlineMode else "YouTube",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.muted,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                    )
                }

                if (offlineMode) {
                    item {
                        Text(
                            text = strings.offlineModeSearchHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                } else {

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
                    if (youtubeResults.isEmpty()) {
                        items(4) { TrackRowSkeleton() }
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.surface)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted,
                                modifier = Modifier.weight(1f)
                            )
                            if (onRetry != null) {
                                TextButton(onClick = onRetry) {
                                    Text("Retry", color = palette.accent)
                                }
                            }
                        }
                    }
                } else if (!isSearchingYouTube && youtubeResults.isEmpty() && localResults.isEmpty()) {
                    item {
                        Text(
                            text = strings.noMatchesFor(query),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
                        )
                    }
                }
                items(youtubeResults, key = { "yt_${it.id}" }) { track ->
                    TrackRow(
                        track = track,
                        isPlaying = track.id == currentTrackId,
                        onClick = {
                            if (!isSearchingYouTube) {
                                onSubmitQuery(query)
                                onPlayTrack(track, youtubeResults)
                            }
                        },
                        onPlayNext = { if (!isSearchingYouTube) onPlayNext(track) },
                        onDownloadClick = { if (!isSearchingYouTube) onDownloadTrack(track) },
                        onToggleLike = onToggleLike?.let { fn -> { if (!isSearchingYouTube) fn(track) } },
                        onLongClick = onOpenTrackActions?.let { fn -> { if (!isSearchingYouTube) fn(track) } },
                        modifier = Modifier.alpha(if (isSearchingYouTube) 0.55f else 1f)
                    )
                }
                }
            }
        }
    }
}
