package com.muaraai.sonora.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muaraai.sonora.data.backup.BackupCrypto
import com.muaraai.sonora.data.prefs.AudioQuality
import com.muaraai.sonora.data.prefs.ThemeMode
import com.muaraai.sonora.ui.components.SonoraPrimaryButton
import com.muaraai.sonora.ui.components.SonoraSecondaryButton
import com.muaraai.sonora.ui.components.SonoraSegmentedControl
import com.muaraai.sonora.ui.theme.AppLanguage
import com.muaraai.sonora.ui.theme.SonoraTheme

data class TimezoneOption(val id: String, val label: String)

private val COMMON_TIMEZONES = listOf(
    TimezoneOption("Asia/Jakarta", "WIB · Jakarta (UTC+7)"),
    TimezoneOption("Asia/Makassar", "WITA · Makassar (UTC+8)"),
    TimezoneOption("Asia/Jayapura", "WIT · Jayapura (UTC+9)"),
    TimezoneOption("Asia/Kuala_Lumpur", "MYT · Malaysia (UTC+8)"),
    TimezoneOption("Asia/Singapore", "SGT · Singapore (UTC+8)"),
    TimezoneOption("Asia/Tokyo", "JST · Tokyo (UTC+9)"),
    TimezoneOption("America/New_York", "ET · New York (US)"),
    TimezoneOption("America/Chicago", "CT · Chicago (US)"),
    TimezoneOption("America/Los_Angeles", "PT · Los Angeles (US)"),
    TimezoneOption("UTC", "UTC (UTC+0)")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    displayName: String,
    profileAvatarUri: String,
    userNumberId: String,
    userHashId: String,
    timezoneId: String,
    themeMode: ThemeMode,
    appLanguage: AppLanguage,
    audioQuality: AudioQuality,
    dataUsageLabel: String,
    autoplayEnabled: Boolean,
    appVersion: String,
    medioraVersion: String,
    downloadedSizeLabel: String,
    localFolders: Set<String>,
    excludedFolders: Set<String>,
    minAudioDurationSec: Int,
    minAudioSizeKb: Int,
    onSaveDisplayName: (String) -> Unit,
    onPickProfileAvatar: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectAudioQuality: (AudioQuality) -> Unit,
    onResetDataUsage: () -> Unit,
    onToggleAutoplay: (Boolean) -> Unit,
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
    val strings = SonoraTheme.strings
    val context = LocalContext.current
    val openExternalUrl: (String) -> Unit = { rawUrl ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
    var confirmClear by remember { mutableStateOf(false) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showTimezoneSheet by remember { mutableStateOf(false) }
    var nameDraft by remember(displayName) { mutableStateOf(displayName) }
    var backupPassphraseMode by remember { mutableStateOf<String?>(null) }
    var passphraseDraft by remember { mutableStateOf("") }

    val selectedTzLabel = remember(timezoneId) {
        COMMON_TIMEZONES.firstOrNull { it.id == timezoneId }?.label ?: timezoneId
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        // Pinned top bar.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.bg)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = strings.back,
                    tint = palette.text
                )
            }
            Text(
                text = strings.settings,
                style = MaterialTheme.typography.headlineMedium,
                color = palette.text
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SettingsCard(title = strings.sectionGeneral) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                nameDraft = displayName
                                showProfileDialog = true
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(palette.surfaceAlt)
                                .clickable(onClick = onPickProfileAvatar),
                            contentAlignment = Alignment.Center
                        ) {
                            if (profileAvatarUri.isNotBlank()) {
                                AsyncImage(
                                    model = profileAvatarUri,
                                    contentDescription = "Profile avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(52.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = displayName.ifBlank { strings.notSet },
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.text
                            )
                            if (userHashId.isNotBlank()) {
                                Text(
                                    text = "$userHashId · #$userNumberId",
                                    style = SonoraTheme.monoStyle,
                                    color = palette.muted
                                )
                            }
                        }
                        TextButton(onClick = onPickProfileAvatar) {
                            Text("Photo", color = palette.accent)
                        }
                    }
                    SettingsNavRow(
                        label = strings.statsTimezone,
                        value = selectedTzLabel,
                        onClick = { showTimezoneSheet = true }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.autoplayRadio,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.text
                            )
                            Text(
                                text = strings.autoplaySubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        }
                        Switch(
                            checked = autoplayEnabled,
                            onCheckedChange = onToggleAutoplay,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.accentInk,
                                checkedTrackColor = palette.accent
                            )
                        )
                    }
                    Text(
                        text = strings.appearance,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                    SonoraSegmentedControl(
                        options = ThemeMode.entries,
                        selected = themeMode,
                        labelFor = { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } },
                        onSelect = onSelectTheme
                    )
                    Text(
                        text = strings.language,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                    SonoraSegmentedControl(
                        options = AppLanguage.entries,
                        selected = appLanguage,
                        labelFor = { it.label },
                        onSelect = onSelectLanguage
                    )
                    Text(
                        text = "Streaming audio quality",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                    SonoraSegmentedControl(
                        options = AudioQuality.entries,
                        selected = audioQuality,
                        labelFor = { it.label },
                        onSelect = onSelectAudioQuality
                    )
                }
            }

            item {
                SettingsCard(title = strings.sectionLocalFolders) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SonoraPrimaryButton(
                            label = strings.addFolder,
                            onClick = onAddLocalFolder,
                            modifier = Modifier.weight(1f)
                        )
                        SonoraSecondaryButton(
                            label = strings.rescan,
                            onClick = onRescanLocalFolders,
                            modifier = Modifier.weight(1f)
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
                SettingsCard(title = strings.sectionLocalFilters) {
                    Text(
                        text = strings.skipShorterThan,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                    SonoraSegmentedControl(
                        options = listOf(0, 30, 60, 90, 120),
                        selected = minAudioDurationSec,
                        labelFor = { if (it == 0) "Off" else "${it}s" },
                        onSelect = onSelectMinDurationSec
                    )

                    Text(
                        text = strings.skipSmallerThan,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                    SonoraSegmentedControl(
                        options = listOf(0, 100, 500, 1000),
                        selected = minAudioSizeKb,
                        labelFor = {
                            when (it) {
                                0 -> "Off"
                                1000 -> "1 MB"
                                else -> "$it KB"
                            }
                        },
                        onSelect = onSelectMinSizeKb
                    )

                    Text(
                        text = "WhatsApp, Ringtones, and Alarms are skipped automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                    SonoraSecondaryButton(
                        label = strings.excludeFolder,
                        onClick = onAddExcludedFolder,
                        modifier = Modifier.fillMaxWidth()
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
                SettingsCard(title = strings.sectionBackupStorage) {
                    Text(
                        text = "Offline downloads: $downloadedSizeLabel",
                        style = SonoraTheme.monoStyle,
                        color = palette.muted
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Estimated data used: $dataUsageLabel",
                            style = SonoraTheme.monoStyle,
                            color = palette.muted,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onResetDataUsage) {
                            Text("Reset", color = palette.accent)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SonoraSecondaryButton(
                            label = strings.backup,
                            onClick = {
                                passphraseDraft = ""
                                backupPassphraseMode = "export"
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SonoraSecondaryButton(
                            label = strings.restore,
                            onClick = {
                                passphraseDraft = ""
                                backupPassphraseMode = "import"
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SonoraSecondaryButton(
                            label = strings.checkUpdates,
                            onClick = onCheckForUpdates,
                            modifier = Modifier.weight(1f)
                        )
                        SonoraSecondaryButton(
                            label = strings.clearDownloads,
                            destructive = true,
                            onClick = { confirmClear = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                SettingsCard(title = strings.sectionAbout) {
                    AboutInfoRow(label = strings.sonoraVersion, value = "v$appVersion")
                    AboutInfoRow(label = strings.medioraEngine, value = medioraVersion)
                    SettingsNavRow(
                        label = strings.website,
                        value = "sonora.muaraai.com",
                        onClick = { openExternalUrl("https://sonora.muaraai.com") }
                    )
                    SettingsNavRow(
                        label = "GitHub",
                        value = "github.com/MuaraAI/Sonora",
                        onClick = { openExternalUrl("https://github.com/MuaraAI/Sonora") }
                    )
                    Text(
                        text = strings.supportDonate,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SonoraPrimaryButton(
                            label = "Saweria",
                            onClick = { openExternalUrl("https://saweria.co/MuaraAI") },
                            modifier = Modifier.weight(1f)
                        )
                        SonoraSecondaryButton(
                            label = "SociaBuzz",
                            onClick = { openExternalUrl("https://sociabuzz.com/muaraai") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "saweria.co/MuaraAI · sociabuzz.com/muaraai",
                        style = SonoraTheme.monoStyle,
                        color = palette.muted
                    )
                }
            }
        }
    }

    if (showProfileDialog) {
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            containerColor = palette.surface,
            title = { Text("Profile name", color = palette.text) },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it.take(40) },
                    placeholder = { Text("Your name", color = palette.muted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveDisplayName(nameDraft.trim())
                        showProfileDialog = false
                    }
                ) {
                    Text("Save", color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showProfileDialog = false }) {
                    Text("Cancel", color = palette.muted)
                }
            }
        )
    }

    if (showTimezoneSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTimezoneSheet = false },
            containerColor = palette.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = strings.statsTimezone,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                COMMON_TIMEZONES.forEach { option ->
                    val selected = option.id == timezoneId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onSelectTimezone(option.id)
                                showTimezoneSheet = false
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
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
        val validPw = passphraseDraft.isNotBlank() &&
            (!isExport || passphraseDraft.length >= BackupCrypto.MIN_PASSPHRASE_LEN)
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
                            "Choose a passphrase (min ${BackupCrypto.MIN_PASSPHRASE_LEN} characters) to encrypt playlists, liked songs, stats, and preferences with AES-256-GCM."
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
                    enabled = validPw,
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
            .padding(16.dp),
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
private fun AboutInfoRow(
    label: String,
    value: String
) {
    val palette = SonoraTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.text
        )
        Text(
            text = value,
            style = SonoraTheme.monoStyle,
            color = palette.accent
        )
    }
}

@Composable
private fun SettingsNavRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val palette = SonoraTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.text
            )
            Text(
                text = value,
                style = SonoraTheme.monoStyle,
                color = palette.muted
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = palette.muted
        )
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
