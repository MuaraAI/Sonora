package com.muaraai.sonora.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muaraai.sonora.data.prefs.ThemeMode
import com.muaraai.sonora.ui.components.FilterPill
import com.muaraai.sonora.ui.theme.SonoraTheme

data class TimezoneOption(val id: String, val label: String)

private val COMMON_TIMEZONES = listOf(
    TimezoneOption("Asia/Jakarta", "WIB · Jakarta (UTC+7)"),
    TimezoneOption("Asia/Makassar", "WITA · Makassar (UTC+8)"),
    TimezoneOption("Asia/Jayapura", "WIT · Jayapura (UTC+9)"),
    TimezoneOption("Asia/Singapore", "SGT · Singapore (UTC+8)"),
    TimezoneOption("Asia/Tokyo", "JST · Tokyo (UTC+9)"),
    TimezoneOption("UTC", "UTC (UTC+0)")
)

@Composable
fun SettingsScreen(
    timezoneId: String,
    themeMode: ThemeMode,
    medioraVersion: String,
    downloadedSizeLabel: String,
    onSelectTimezone: (String) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onClearDownloads: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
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
                        contentDescription = "Back",
                        tint = palette.text
                    )
                }
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text
                )
            }
        }

        item {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    FilterPill(
                        label = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                        selected = mode == themeMode,
                        onClick = { onSelectTheme(mode) }
                    )
                }
            }
        }

        item {
            Text(
                text = "Stats timezone",
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
            )
        }

        items(COMMON_TIMEZONES, key = { it.id }) { option ->
            val selected = option.id == timezoneId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectTimezone(option.id) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) palette.accent else palette.text
                    )
                    Text(
                        text = option.id,
                        style = SonoraTheme.monoStyle,
                        color = palette.muted
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = palette.accent
                    )
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Offline storage: $downloadedSizeLabel",
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
                FilterPill(
                    label = "Clear downloads",
                    selected = false,
                    onClick = { confirmClear = true },
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                Text(
                    text = "Mediora engine: $medioraVersion",
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
                Text(
                    text = "sonora.muaraai.com · github.com/MuaraAI/Sonora",
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = palette.surface,
            title = { Text("Clear offline downloads?", color = palette.text) },
            text = {
                Text(
                    text = "This removes downloaded YouTube audio files ($downloadedSizeLabel). Local MP3 files on your phone are not affected.",
                    color = palette.muted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearDownloads()
                    }
                ) {
                    Text("Clear", color = palette.warn)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel", color = palette.muted)
                }
            }
        )
    }
}
