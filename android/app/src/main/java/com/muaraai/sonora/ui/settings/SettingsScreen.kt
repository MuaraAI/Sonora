package com.muaraai.sonora.ui.settings

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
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

@OptIn(ExperimentalLayoutApi::class)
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
            .background(palette.bg),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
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
                    style = MaterialTheme.typography.displaySmall,
                    color = palette.text
                )
            }
        }

        item {
            SettingsCard(title = "Profile") {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it.take(40) },
                    label = { Text("Display name") },
                    placeholder = { Text("Your name", color = palette.muted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FilterPill(
                    label = "Save profile",
                    selected = true,
                    onClick = { onSaveDisplayName(nameDraft) }
                )
            }
        }

        item {
            SettingsCard(title = "Appearance") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
        }

        item {
            SettingsCard(title = "Local music folders") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                if (localFolders.isEmpty()) {
                    Text(
                        text = "No custom folders selected. Sonora scans MediaStore automatically when audio permission is granted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                } else {
                    localFolders.forEach { folderUri ->
                        FolderItemRow(
                            folderUri = folderUri,
                            tintAccent = true,
                            onRemove = { onRemoveLocalFolder(folderUri) }
                        )
                    }
                }
            }
        }

        item {
            SettingsCard(title = "Local audio filters") {
                Text(
                    text = "Skip tracks shorter than",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    modifier = Modifier.padding(top = 6.dp)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    text = "Excluded folders (WhatsApp, Ringtones, Alarms skipped automatically)",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    modifier = Modifier.padding(top = 6.dp)
                )
                FilterPill(
                    label = "Exclude folder",
                    selected = false,
                    onClick = onAddExcludedFolder
                )
                excludedFolders.forEach { folderUri ->
                    FolderItemRow(
                        folderUri = folderUri,
                        tintAccent = false,
                        onRemove = { onRemoveExcludedFolder(folderUri) }
                    )
                }
            }
        }

        item {
            SettingsCard(title = "Stats timezone") {
                COMMON_TIMEZONES.forEach { option ->
                    val selected = option.id == timezoneId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectTimezone(option.id) }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
            }
        }

        item {
            SettingsCard(title = "Backup & storage") {
                Text(
                    text = "Offline downloads: $downloadedSizeLabel",
                    style = SonoraTheme.monoStyle,
                    color = palette.muted
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Mediora bridge: $medioraVersion",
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
                    text = "This removes downloaded YouTube audio files ($downloadedSizeLabel). Local MP3 files on your phone stay untouched.",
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = SonoraTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.text
        )
        content()
    }
}

@Composable
private fun FolderItemRow(
    folderUri: String,
    tintAccent: Boolean,
    onRemove: () -> Unit
) {
    val palette = SonoraTheme.colors
    val label = Uri.decode(folderUri).substringAfterLast(':')
        .substringAfterLast('/').ifBlank { folderUri }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = null,
            tint = if (tintAccent) palette.accent else palette.muted
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (tintAccent) palette.text else palette.muted,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Remove folder",
                tint = palette.muted
            )
        }
    }
}
