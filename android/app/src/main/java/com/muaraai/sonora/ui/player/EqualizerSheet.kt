package com.muaraai.sonora.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muaraai.sonora.playback.EqMath
import com.muaraai.sonora.playback.EqPreset
import com.muaraai.sonora.playback.EqSettings
import com.muaraai.sonora.ui.components.FilterPill
import com.muaraai.sonora.ui.theme.SonoraTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(
    settings: EqSettings,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onBandChange: (Int, Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings
    val bands = EqMath.normalizeBands(settings.bandsDb)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.equalizer,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.text
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(onClick = onReset) {
                        Text(strings.reset, color = palette.muted)
                    }
                    Switch(
                        checked = settings.enabled,
                        onCheckedChange = onToggleEnabled,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.accentInk,
                            checkedTrackColor = palette.accent
                        )
                    )
                }
            }

            LazyRow(
                contentPadding = PaddingValues(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(EqPreset.entries) { preset ->
                    FilterPill(
                        label = preset.label,
                        selected = settings.preset == preset,
                        onClick = { onSelectPreset(preset) }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                EqMath.BAND_LABELS.forEachIndexed { idx, freq ->
                    val valueDb = bands.getOrElse(idx) { 0 }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = freq,
                            style = SonoraTheme.monoStyle,
                            color = if (settings.enabled) palette.text else palette.muted,
                            modifier = Modifier.weight(0.22f)
                        )
                        Slider(
                            enabled = settings.enabled,
                            value = valueDb.toFloat(),
                            onValueChange = { onBandChange(idx, it.roundToInt()) },
                            valueRange = EqMath.MIN_DB.toFloat()..EqMath.MAX_DB.toFloat(),
                            steps = (EqMath.MAX_DB - EqMath.MIN_DB) - 1,
                            colors = SliderDefaults.colors(
                                thumbColor = if (settings.enabled) palette.accent else palette.muted,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.bg
                            ),
                            modifier = Modifier.weight(0.60f)
                        )
                        Text(
                            text = if (valueDb > 0) "+${valueDb}dB" else "${valueDb}dB",
                            style = SonoraTheme.monoStyle,
                            color = if (settings.enabled && valueDb != 0) palette.accent else palette.muted,
                            modifier = Modifier.weight(0.18f)
                        )
                    }
                }
            }
        }
    }
}
