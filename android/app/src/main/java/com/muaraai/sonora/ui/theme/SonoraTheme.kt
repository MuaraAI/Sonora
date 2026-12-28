package com.muaraai.sonora.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muaraai.sonora.R

@Immutable
data class SonoraPalette(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentInk: Color,
    val warn: Color,
    val border: Color,
    val borderStrong: Color,
    val isDark: Boolean
)

val SonoraDarkPalette = SonoraPalette(
    bg = Color(0xFF0F1115),
    surface = Color(0xFF171A20),
    surfaceAlt = Color(0xFF1E232B),
    text = Color(0xFFF0EEE9),
    muted = Color(0xFFA3A8B2),
    accent = Color(0xFF2DC49A),
    accentInk = Color(0xFF0B0E11),
    warn = Color(0xFFF59E0B),
    border = Color(0xFF3B4250),
    borderStrong = Color(0xFF6B7588),
    isDark = true
)

val SonoraAmoledPalette = SonoraDarkPalette.copy(
    bg = Color(0xFF000000),
    surface = Color(0xFF0A0C0F),
    surfaceAlt = Color(0xFF14181F),
    border = Color(0xFF2E3540)
)

val SonoraLightPalette = SonoraPalette(
    bg = Color(0xFFF5F3EE),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFEAE6DD),
    text = Color(0xFF14171D),
    muted = Color(0xFF4B5260),
    accent = Color(0xFF0B6B50),
    accentInk = Color(0xFFFFFFFF),
    warn = Color(0xFFA14308),
    border = Color(0xFFD2CDC2),
    borderStrong = Color(0xFF6E6A63),
    isDark = false
)

val LocalSonoraPalette = staticCompositionLocalOf { SonoraDarkPalette }

private val SonoraDisplayFont = FontFamily(
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold)
)

private val SonoraBodyFont = FontFamily(
    Font(R.font.ibm_plex_sans_regular, FontWeight.Normal)
)

private val SonoraUiFont = FontFamily(
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold)
)

private val SonoraMonoFont = FontFamily(
    Font(R.font.ibm_plex_mono_regular, FontWeight.Normal)
)

object SonoraTheme {
    val colors: SonoraPalette
        @Composable get() = LocalSonoraPalette.current

    val strings: SonoraStrings
        @Composable get() = LocalSonoraStrings.current

    val monoStyle: TextStyle = TextStyle(
        fontFamily = SonoraMonoFont,
        fontFeatureSettings = "tnum",
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
}

private val SonoraTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SonoraDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.56).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = SonoraDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.44).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = SonoraDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = SonoraDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.16).sp
    ),
    titleSmall = TextStyle(
        fontFamily = SonoraUiFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = SonoraBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = SonoraBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = SonoraBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = SonoraUiFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = SonoraUiFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

private val SonoraShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun SonoraTheme(
    darkTheme: Boolean = true,
    amoled: Boolean = false,
    language: AppLanguage = AppLanguage.EN,
    content: @Composable () -> Unit
) {
    val palette = when {
        darkTheme && amoled -> SonoraAmoledPalette
        darkTheme -> SonoraDarkPalette
        else -> SonoraLightPalette
    }
    val strings = stringsFor(language)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentInk,
            secondary = palette.surfaceAlt,
            onSecondary = palette.text,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.muted,
            outline = palette.border
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentInk,
            secondary = palette.surfaceAlt,
            onSecondary = palette.text,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.surface,
            onSurface = palette.text,
            surfaceVariant = palette.surfaceAlt,
            onSurfaceVariant = palette.muted,
            outline = palette.border
        )
    }

    CompositionLocalProvider(
        LocalSonoraPalette provides palette,
        LocalSonoraStrings provides strings
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SonoraTypography,
            shapes = SonoraShapes,
            content = content
        )
    }
}
