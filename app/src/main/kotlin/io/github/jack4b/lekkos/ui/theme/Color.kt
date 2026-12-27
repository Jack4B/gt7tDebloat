package io.github.jack4b.lekkos.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// Zwykle kolory daje tapeta. Te palety działają na Androidzie 10 i 11 oraz po wyłączeniu przełącznika:
// neutralna szarość i jeden akcent.
internal val LightColors = lightColorScheme(
    primary = Color(0xFF0B5F59),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E8EA),
    onPrimaryContainer = Color(0xFF1A1D1F),
    inversePrimary = Color(0xFF82D5C9),
    secondary = Color(0xFF50585C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFE4E7),
    onSecondaryContainer = Color(0xFF2A3033),
    tertiary = Color(0xFF3F5F7C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE6F0),
    onTertiaryContainer = Color(0xFF27435B),
    background = Color(0xFFF7F8F9),
    onBackground = Color(0xFF1A1D1F),
    surface = Color(0xFFF7F8F9),
    onSurface = Color(0xFF1A1D1F),
    surfaceVariant = Color(0xFFDFE3E6),
    onSurfaceVariant = Color(0xFF454C50),
    outline = Color(0xFF737B80),
    outlineVariant = Color(0xFFC5CACE),
    inverseSurface = Color(0xFF2C3033),
    inverseOnSurface = Color(0xFFEEF0F2),
    surfaceBright = Color(0xFFF7F8F9),
    surfaceDim = Color(0xFFD7DADD),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF1F3),
    surfaceContainer = Color(0xFFE9ECEE),
    surfaceContainerHigh = Color(0xFFE3E7E9),
    surfaceContainerHighest = Color(0xFFDCE0E3),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF82D5C9),
    onPrimary = Color(0xFF003732),
    primaryContainer = Color(0xFF23292C),
    onPrimaryContainer = Color(0xFFE6EAEC),
    inversePrimary = Color(0xFF0B5F59),
    secondary = Color(0xFFB9C3C8),
    onSecondary = Color(0xFF242B2F),
    secondaryContainer = Color(0xFF323A3E),
    onSecondaryContainer = Color(0xFFDDE4E8),
    tertiary = Color(0xFFACCAE5),
    onTertiary = Color(0xFF133349),
    tertiaryContainer = Color(0xFF2B4358),
    onTertiaryContainer = Color(0xFFD3E6F8),
    background = Color(0xFF101214),
    onBackground = Color(0xFFE2E5E7),
    surface = Color(0xFF101214),
    onSurface = Color(0xFFE2E5E7),
    surfaceVariant = Color(0xFF40474B),
    onSurfaceVariant = Color(0xFFBDC4C8),
    outline = Color(0xFF889095),
    outlineVariant = Color(0xFF40474B),
    inverseSurface = Color(0xFFE2E5E7),
    inverseOnSurface = Color(0xFF2C3033),
    surfaceBright = Color(0xFF363A3D),
    surfaceDim = Color(0xFF101214),
    surfaceContainerLowest = Color(0xFF0B0D0E),
    surfaceContainerLow = Color(0xFF181B1D),
    surfaceContainer = Color(0xFF1D2022),
    surfaceContainerHigh = Color(0xFF272B2D),
    surfaceContainerHighest = Color(0xFF323638),
)

/** Zgaszone piksele zamiast ciemnej szarości. Karty zachowują odcień palety, więc tapeta działa i tutaj. */
internal fun ColorScheme.amoled(): ColorScheme {
    fun Color.dimmed() = lerp(this, Color.Black, 0.2f)
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = surfaceContainerLow.dimmed(),
        surfaceContainer = surfaceContainer.dimmed(),
        surfaceContainerHigh = surfaceContainerHigh.dimmed(),
        surfaceContainerHighest = surfaceContainerHighest.dimmed(),
    )
}

@Immutable
data class Tone(val container: Color, val content: Color)

/** Znaczenie ryzyka nie może zależeć od tapety, więc te kolory nie biorą udziału w Dynamic Color. */
@Immutable
data class RiskColors(val safe: Tone, val recommended: Tone, val advanced: Tone, val expert: Tone)

internal val LightRisk = RiskColors(
    safe = Tone(Color(0xFFCFEFD6), Color(0xFF0B5227)),
    recommended = Tone(Color(0xFFD8E5FC), Color(0xFF123F7D)),
    advanced = Tone(Color(0xFFFBE5B8), Color(0xFF5C3F00)),
    expert = Tone(Color(0xFFFDDBD1), Color(0xFF7C2412)),
)

internal val DarkRisk = RiskColors(
    safe = Tone(Color(0xFF12371F), Color(0xFF8FDBA4)),
    recommended = Tone(Color(0xFF16304F), Color(0xFFA5C8FA)),
    advanced = Tone(Color(0xFF3F2F06), Color(0xFFF0C665)),
    expert = Tone(Color(0xFF4B1D12), Color(0xFFFFB4A0)),
)
