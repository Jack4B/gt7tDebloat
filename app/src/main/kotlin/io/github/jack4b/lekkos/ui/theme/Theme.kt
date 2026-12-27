package io.github.jack4b.lekkos.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.jack4b.lekkos.R
import io.github.jack4b.lekkos.core.analysis.Explainer
import io.github.jack4b.lekkos.core.model.Risk
import io.github.jack4b.lekkos.core.report.Lang
import io.github.jack4b.lekkos.core.report.Texts
import io.github.jack4b.lekkos.data.Settings
import io.github.jack4b.lekkos.data.ThemeMode

private val Onest = FontFamily(
    Font(R.font.onest_regular, FontWeight.Normal),
    Font(R.font.onest_medium, FontWeight.Medium),
    Font(R.font.onest_semibold, FontWeight.SemiBold),
    Font(R.font.onest_bold, FontWeight.Bold),
)

private val AppTypography = Typography().run {
    fun TextStyle.onest(weight: FontWeight? = null) = copy(fontFamily = Onest, fontWeight = weight ?: fontWeight)
    copy(
        displayLarge = displayLarge.onest(FontWeight.Bold),
        displayMedium = displayMedium.onest(FontWeight.Bold),
        displaySmall = displaySmall.onest(FontWeight.Bold),
        headlineLarge = headlineLarge.onest(FontWeight.SemiBold),
        headlineMedium = headlineMedium.onest(FontWeight.SemiBold),
        headlineSmall = headlineSmall.onest(FontWeight.SemiBold),
        titleLarge = titleLarge.onest(FontWeight.SemiBold),
        titleMedium = titleMedium.onest(FontWeight.SemiBold),
        titleSmall = titleSmall.onest(FontWeight.SemiBold),
        bodyLarge = bodyLarge.onest(),
        bodyMedium = bodyMedium.onest(),
        bodySmall = bodySmall.onest(),
        labelLarge = labelLarge.onest(FontWeight.SemiBold),
        labelMedium = labelMedium.onest(FontWeight.Medium),
        labelSmall = labelSmall.onest(FontWeight.Medium),
    )
}

private val LocalRiskColors = staticCompositionLocalOf { DarkRisk }
private val LocalTexts = staticCompositionLocalOf { Texts(Lang.PL) }
private val LocalExplainer = staticCompositionLocalOf { Explainer(Lang.PL) }

object LekkosTheme {
    /** Teksty wspólne z raportami; język zawsze zgodny z wybranymi zasobami. */
    val texts: Texts
        @Composable @ReadOnlyComposable get() = LocalTexts.current

    val explainer: Explainer
        @Composable @ReadOnlyComposable get() = LocalExplainer.current

    @Composable
    @ReadOnlyComposable
    fun tone(risk: Risk?): Tone {
        val colors = LocalRiskColors.current
        return when (risk) {
            Risk.SAFE -> colors.safe
            Risk.RECOMMENDED -> colors.recommended
            Risk.ADVANCED -> colors.advanced
            Risk.EXPERT -> colors.expert
            Risk.PROTECTED, null -> Tone(
                MaterialTheme.colorScheme.surfaceContainerHighest,
                MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK, ThemeMode.AMOLED -> true
    ThemeMode.LIGHT -> false
}

@Composable
fun LekkosTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = settings.theme.isDark()
    val context = LocalContext.current
    val dynamic = settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val base = when {
        dynamic && dark -> dynamicDarkColorScheme(context)
        dynamic -> dynamicLightColorScheme(context)
        dark -> DarkColors
        else -> LightColors
    }
    val lang = if (stringResource(R.string.lang_code) == "en") Lang.EN else Lang.PL
    CompositionLocalProvider(
        LocalRiskColors provides if (dark) DarkRisk else LightRisk,
        LocalTexts provides remember(lang) { Texts(lang) },
        LocalExplainer provides remember(lang) { Explainer(lang) },
    ) {
        MaterialExpressiveTheme(
            colorScheme = if (settings.theme == ThemeMode.AMOLED) base.amoled() else base,
            typography = AppTypography,
            content = content,
        )
    }
}
