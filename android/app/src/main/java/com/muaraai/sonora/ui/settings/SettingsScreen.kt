package com.muaraai.sonora.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ModalBottomSheet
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
import com.muaraai.sonora.data.sync.PairedPeer
import com.muaraai.sonora.data.sync.RemotePlayerState
import com.muaraai.sonora.data.sync.SonoraSyncClient
import kotlinx.coroutines.launch
import com.muaraai.sonora.data.prefs.AudioQuality
import com.muaraai.sonora.data.prefs.ThemeMode
import com.muaraai.sonora.ui.components.SonoraDialog
import com.muaraai.sonora.ui.components.SonoraPrimaryButton
import com.muaraai.sonora.ui.components.SonoraSecondaryButton
import com.muaraai.sonora.ui.components.SonoraSegmentedControl
import com.muaraai.sonora.ui.components.SonoraTextField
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
    offlineMode: Boolean = false,
    wifiOnlyDownloads: Boolean = false,
    eqEnabled: Boolean = false,
    eqPresetLabel: String = "Flat",
    onToggleOfflineMode: (Boolean) -> Unit = {},
    onToggleWifiOnlyDownloads: (Boolean) -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    pairedPeer: PairedPeer? = null,
    remoteState: RemotePlayerState? = null,
    syncStatus: String? = null,
    onPairDesktop: (String) -> Unit = {},
    onScanQrDesktop: () -> Unit = {},
    onSendRemoteCmd: (String) -> Unit = {},
    onSyncLibrary: () -> Unit = {},
    onRevokeDesktop: () -> Unit = {},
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
    var pairUriDraft by remember { mutableStateOf("") }
    var showManualPairInput by remember { mutableStateOf(false) }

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
                            Text(strings.photo, color = palette.accent)
                        }
                    }
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                    SettingsNavRow(
                        label = strings.statsTimezone,
                        value = selectedTzLabel,
                        onClick = { showTimezoneSheet = true }
                    )
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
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
                }
            }

            item {
                SettingsCard(title = strings.sectionAppearancePlayback) {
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
                        text = strings.streamingAudioQuality,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.muted
                    )
                    SonoraSegmentedControl(
                        options = AudioQuality.entries,
                        selected = audioQuality,
                        labelFor = { it.label },
                        onSelect = onSelectAudioQuality
                    )
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                    SettingsNavRow(
                        label = strings.equalizer,
                        value = if (eqEnabled) "${strings.onLabel} · $eqPresetLabel" else strings.offLabel,
                        onClick = onOpenEqualizer
                    )
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.offlineMode,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.text
                            )
                            Text(
                                text = strings.offlineModeSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        }
                        Switch(
                            checked = offlineMode,
                            onCheckedChange = onToggleOfflineMode,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.accentInk,
                                checkedTrackColor = palette.accent
                            )
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.wifiOnlyDownloads,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.text
                            )
                            Text(
                                text = strings.wifiOnlyDownloadsSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        }
                        Switch(
                            checked = wifiOnlyDownloads,
                            onCheckedChange = onToggleWifiOnlyDownloads,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.accentInk,
                                checkedTrackColor = palette.accent
                            )
                        )
                    }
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
                SettingsCard(title = "LAN Sync (Wi-Fi)") {
                    if (pairedPeer == null) {
                        Text(
                            text = "Scan the QR code in Sonora Desktop Settings (AES-256-GCM · No cloud).",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted
                        )
                        SonoraSecondaryButton(
                            label = "Scan QR Code",
                            onClick = onScanQrDesktop,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = { showManualPairInput = !showManualPairInput },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = if (showManualPairInput) "Hide manual link" else "Or paste pairing link",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.muted
                            )
                        }
                        if (showManualPairInput) {
                            OutlinedTextField(
                                value = pairUriDraft,
                                onValueChange = { pairUriDraft = it },
                                placeholder = { Text("sonora://pair?v=1&...", color = palette.muted) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = palette.accent.copy(alpha = 0.7f),
                                    unfocusedBorderColor = palette.border,
                                    focusedTextColor = palette.text,
                                    unfocusedTextColor = palette.text,
                                    cursorColor = palette.accent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            SonoraSecondaryButton(
                                label = "Pair Desktop",
                                onClick = {
                                    if (pairUriDraft.isNotBlank()) {
                                        onPairDesktop(pairUriDraft.trim())
                                        pairUriDraft = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        AboutInfoRow(
                            label = pairedPeer.hostName,
                            value = "${pairedPeer.hostIp}:${pairedPeer.hostPort}"
                        )
                        if (remoteState != null && remoteState.title.isNotBlank()) {
                            Text(
                                text = "${remoteState.title} · ${remoteState.artist}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent,
                                maxLines = 1
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SonoraSecondaryButton(
                                label = "Prev",
                                onClick = { onSendRemoteCmd("prev") },
                                modifier = Modifier.weight(1f)
                            )
                            SonoraSecondaryButton(
                                label = if (remoteState?.isPlaying == true) "Pause" else "Play",
                                onClick = { onSendRemoteCmd("toggle") },
                                modifier = Modifier.weight(1f)
                            )
                            SonoraSecondaryButton(
                                label = "Next",
                                onClick = { onSendRemoteCmd("next") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SonoraSecondaryButton(
                                label = "Sync Library",
                                onClick = onSyncLibrary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onRevokeDesktop) {
                                Text("Revoke", color = palette.warn)
                            }
                        }
                    }
                    if (!syncStatus.isNullOrBlank()) {
                        Text(
                            text = syncStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.muted
                        )
                    }
                }
            }

            item {
                SettingsCard(title = strings.sectionBackupStorage) {
                    AboutInfoRow(label = strings.offlineDownloadsLabel, value = downloadedSizeLabel)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = strings.estimatedDataUsed,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.text
                            )
                            Text(
                                text = dataUsageLabel,
                                style = SonoraTheme.monoStyle,
                                color = palette.muted
                            )
                        }
                        TextButton(onClick = onResetDataUsage) {
                            Text(strings.reset, color = palette.accent)
                        }
                    }
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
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
                    SonoraSecondaryButton(
                        label = strings.checkUpdates,
                        onClick = onCheckForUpdates,
                        modifier = Modifier.fillMaxWidth()
                    )
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                    SonoraSecondaryButton(
                        label = strings.clearDownloads,
                        destructive = true,
                        onClick = { confirmClear = true },
                        modifier = Modifier.fillMaxWidth()
                    )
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
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
                    SettingsNavRow(
                        label = strings.reportBug,
                        value = strings.reportBugSubtitle,
                        onClick = {
                            val device = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
                            val url = "https://github.com/MuaraAI/Sonora/issues/new" +
                                "?template=bug_report.yml" +
                                "&app-version=${Uri.encode("v$appVersion")}" +
                                "&device=${Uri.encode(device)}"
                            openExternalUrl(url)
                        }
                    )
                    SettingsNavRow(
                        label = strings.requestFeature,
                        value = strings.requestFeatureSubtitle,
                        onClick = {
                            openExternalUrl("https://github.com/MuaraAI/Sonora/issues/new?template=feature_request.yml")
                        }
                    )
                    HorizontalDivider(color = palette.border.copy(alpha = 0.5f))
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
        SonoraDialog(
            title = strings.profileName,
            onDismissRequest = { showProfileDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveDisplayName(nameDraft.trim())
                        showProfileDialog = false
                    }
                ) {
                    Text(strings.save, color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showProfileDialog = false }) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        ) {
            SonoraTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it.take(40) },
                placeholder = strings.profileName
            )
        }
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
        SonoraDialog(
            title = strings.clearDownloadsTitle,
            onDismissRequest = { confirmClear = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearDownloads()
                    }
                ) {
                    Text(strings.clear, color = palette.warn)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        ) {
            Text(
                text = strings.clearDownloadsBody(downloadedSizeLabel),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.muted
            )
        }
    }

    val mode = backupPassphraseMode
    if (mode != null) {
        val isExport = mode == "export"
        val validPw = passphraseDraft.isNotBlank() &&
            (!isExport || passphraseDraft.trim().length >= BackupCrypto.MIN_PASSPHRASE_LEN)
        SonoraDialog(
            title = if (isExport) strings.encryptBackupTitle else strings.decryptBackupTitle,
            onDismissRequest = { backupPassphraseMode = null },
            confirmButton = {
                TextButton(
                    enabled = validPw,
                    onClick = {
                        val pw = passphraseDraft
                        backupPassphraseMode = null
                        if (isExport) onExportBackup(pw) else onImportBackup(pw)
                    }
                ) {
                    Text(
                        text = if (isExport) strings.saveFile else strings.chooseFile,
                        color = if (validPw) palette.accent else palette.muted
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { backupPassphraseMode = null }) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        ) {
            Text(
                text = if (isExport) {
                    strings.encryptBackupBody(BackupCrypto.MIN_PASSPHRASE_LEN)
                } else {
                    strings.decryptBackupBody
                },
                color = palette.muted,
                style = MaterialTheme.typography.bodySmall
            )
            SonoraTextField(
                value = passphraseDraft,
                onValueChange = { passphraseDraft = it },
                placeholder = strings.passphrasePlaceholder,
                visualTransformation = PasswordVisualTransformation()
            )
        }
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
