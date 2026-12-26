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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    displayName: String,
    timezoneId: String,
    themeMode: ThemeMode,
    medioraVersion: String,
    downloadedSizeLabel: String,
    localFolders: Set<String>,
    excludedFolders: Set<String>,
    minAudioDurationSec: Int,
    minAudioSizeKb: Int,
    onSaveDisplayName: (String) -> Unit,
    onExportBackup: (String) -> Unit,
    onImportBackup: (String) -> Unit,
    onAddLocalFolder: () -> Unit,
    onRemoveLocalFolder: (String) -> Unit,
    onAddExcludedFolder: () -> Unit,
    onRemoveExcludedFolder: (String) -> Unit,
    onSelectMinDurationSec: (Int) -> Unit,
    onSelectMinSizeKb: (Int) -> Unit,
    onRescanLocalFolders: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onSelectTimezone: (String) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onClearDownloads: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = SonoraTheme.colors
    var confirmClear by remember { mutableStateOf(false) }
    var nameDraft by remember(displayName) { mutableStateOf(displayName) }
    var backupPassphraseMode by remember { mutableStateOf<String?>(null) }
    var passphraseDraft by remember { mutableStateOf("") }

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
                text = "Profile",
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it.take(40) },
                    placeholder = { Text("Your display name", color = palette.muted) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilterPill(
                    label = "Save",
                    selected = true,
                    onClick = { onSaveDisplayName(nameDraft) }
                )
            }
        }

        item {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp)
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
            Text(
                text = "Local music folders",
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
            )
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterPill(
                    label = "Add folder",
                    selected = true,
                    onClick = onAddLocalFolder
                )
                FilterPill(
                    label = "Rescan",
                    selected = false,
                    onClick = onRescanLocalFolders
                )
            }
        }

        items(localFolders.toList(), key = { "folder_$it" }) { folderUri ->
            val label = android.net.Uri.decode(folderUri).substringAfterLast(':')
                .substringAfterLast('/').ifBlank { folderUri }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = palette.accent
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.text,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onRemoveLocalFolder(folderUri) }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove folder",
                        tint = palette.muted
                    )
                }
            }
        }

        item {
            Text(
                text = "Local audio filters",
                style = MaterialTheme.typography.labelMedium,
                color = palette.muted,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 6.dp)
            )
            Text(
                text = "Skip tracks shorter than",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0, 30, 60, 90, 120).forEach { sec ->
                    FilterPill(
                        label = if (sec == 0) "Off" else "${sec}s",
                        selected = sec == minAudioDurationSec,
                        onClick = { onSelectMinDurationSec(sec) }
                    )
                }
            }
            Text(
                text = "Skip files smaller than",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
            )
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0, 100, 500, 1000).forEach { kb ->
                    FilterPill(
                        label = if (kb == 0) "Off" else "${kb} KB",
                        selected = kb == minAudioSizeKb,
                        onClick = { onSelectMinSizeKb(kb) }
                    )
                }
            }
            Text(
                text = "Excluded folders (WhatsApp, Ringtones, Alarms auto-skipped)",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
            )
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterPill(
                    label = "Exclude folder",
                    selected = false,
                    onClick = onAddExcludedFolder
                )
            }
        }

        items(excludedFolders.toList(), key = { "exfolder_$it" }) { folderUri ->
            val label = android.net.Uri.decode(folderUri).substringAfterLast(':')
                .substringAfterLast('/').ifBlank { folderUri }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = palette.muted
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onRemoveExcludedFolder(folderUri) }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove excluded folder",
                        tint = palette.muted
                    )
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Offline storage: $downloadedSizeLabel",
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterPill(
                        label = "Backup (encrypted)",
                        selected = false,
                        onClick = {
                            passphraseDraft = ""
                            backupPassphraseMode = "export"
                        }
                    )
                    FilterPill(
                        label = "Restore",
                        selected = false,
                        onClick = {
                            passphraseDraft = ""
                            backupPassphraseMode = "import"
                        }
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterPill(
                        label = "Clear downloads",
                        selected = false,
                        onClick = { confirmClear = true }
                    )
                    FilterPill(
                        label = "Check updates",
                        selected = false,
                        onClick = onCheckForUpdates
                    )
                }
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

    val mode = backupPassphraseMode
    if (mode != null) {
        val isExport = mode == "export"
        AlertDialog(
            onDismissRequest = { backupPassphraseMode = null },
            containerColor = palette.surface,
            title = {
                Text(
                    text = if (isExport) "Encrypt backup" else "Decrypt backup",
                    color = palette.text
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isExport) {
                            "Choose a passphrase (min 4 characters) to encrypt playlists, stats, and preferences with AES-256-GCM."
                        } else {
                            "Enter the passphrase used when creating this .sonora backup."
                        },
                        color = palette.muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = passphraseDraft,
                        onValueChange = { passphraseDraft = it },
                        placeholder = { Text("Passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = passphraseDraft.length >= 4,
                    onClick = {
                        val pw = passphraseDraft
                        backupPassphraseMode = null
                        if (isExport) onExportBackup(pw) else onImportBackup(pw)
                    }
                ) {
                    Text(if (isExport) "Save file" else "Choose file", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { backupPassphraseMode = null }) {
                    Text("Cancel", color = palette.muted)
                }
            }
        )
    }
}
