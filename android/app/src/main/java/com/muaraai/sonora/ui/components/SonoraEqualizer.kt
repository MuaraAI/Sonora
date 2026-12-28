package com.muaraai.sonora.ui.components

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.muaraai.sonora.ui.theme.SonoraTheme

/**
 * Calm 5-bar animated equalizer derived from the Sonora S Equalizer logo.
 * Runs at low motion intensity when [isAnimating] is true and rests neatly when paused.
 */
@Composable
fun SonoraEqualizerIndicator(
    isAnimating: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 16.dp,
    barWidth: Dp = 2.5.dp,
    spacing: Dp = 2.dp,
    barColor: Color = SonoraTheme.colors.accent,
    centerColor: Color = SonoraTheme.colors.text
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val restFractions = floatArrayOf(0.45f, 0.65f, 0.92f, 0.65f, 0.45f)
    val transition = if (isAnimating && !reducedMotion) rememberInfiniteTransition(label = "sonoraEq") else null

    val fractions = List(5) { idx ->
        if (transition != null) {
            val minF = if (idx == 2) 0.38f else 0.25f
            val maxF = if (idx == 2) 1.0f else if (idx == 1 || idx == 3) 0.85f else 0.65f
            val duration = 420 + (idx % 3) * 140
            transition.animateFloat(
                initialValue = minF,
                targetValue = maxF,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = duration, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "eqBar$idx"
            ).value
        } else {
            restFractions[idx]
        }
    }

    Row(
        modifier = modifier.height(height),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing)
    ) {
        fractions.forEachIndexed { idx, frac ->
            val color = when (idx) {
                2 -> centerColor
                0, 4 -> barColor.copy(alpha = 0.65f)
                else -> barColor
            }
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(height * frac)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}
