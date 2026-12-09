package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class CoiaExtendedColors(
    val healthy: Color,
    val healthyContainer: Color,
    val preventive: Color,
    val preventiveContainer: Color,
    val critical: Color,
    val criticalContainer: Color,
    val simulated: Color,
    val simulatedContainer: Color,
    val isDark: Boolean
)

val LocalCoiaColors = staticCompositionLocalOf {
    CoiaExtendedColors(
        healthy = HealthyEmerald,
        healthyContainer = Color(0xFFD1FAE5),
        preventive = PreventiveAmber,
        preventiveContainer = Color(0xFFFEF3C7),
        critical = CriticalRed,
        criticalContainer = Color(0xFFFEE2E2),
        simulated = SimulatorViolet,
        simulatedContainer = Color(0xFFEDE9FE),
        isDark = false
    )
}

private val CoiaDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = Color(0xFF042235),
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = TealAccent,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = TealContainer,
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = AmberTelemetry,
    onTertiary = Color(0xFF2E1A00),
    background = ObsidianBg,
    onBackground = MistWhite,
    surface = SlateSurface,
    onSurface = MistWhite,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = CoolGrayText,
    outline = SlateOutline,
    outlineVariant = Color(0xFF1E2D45),
    error = CriticalRedDark,
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

private val CoiaLightColorScheme = lightColorScheme(
    primary = OceanBlue,
    onPrimary = Color.White,
    primaryContainer = SoftSkyContainer,
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = EmeraldAccent,
    onSecondary = Color.White,
    secondaryContainer = SoftTealContainer,
    onSecondaryContainer = Color(0xFF134E4A),
    tertiary = PreventiveAmber,
    onTertiary = Color.White,
    background = DaylightBg,
    onBackground = InkDark,
    surface = DaylightSurface,
    onSurface = InkDark,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = SlateMutedText,
    outline = DaylightOutline,
    outlineVariant = Color(0xFFE2E8F0),
    error = CriticalRed,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val CoiaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CoiaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) CoiaDarkColorScheme else CoiaLightColorScheme
    val extendedColors = if (darkTheme) {
        CoiaExtendedColors(
            healthy = HealthyEmeraldDark,
            healthyContainer = Color(0xFF064E3B),
            preventive = PreventiveAmberDark,
            preventiveContainer = Color(0xFF78350F),
            critical = CriticalRedDark,
            criticalContainer = Color(0xFF7F1D1D),
            simulated = SimulatorVioletDark,
            simulatedContainer = Color(0xFF4C1D95),
            isDark = true
        )
    } else {
        CoiaExtendedColors(
            healthy = HealthyEmerald,
            healthyContainer = Color(0xFFD1FAE5),
            preventive = PreventiveAmber,
            preventiveContainer = Color(0xFFFEF3C7),
            critical = CriticalRed,
            criticalContainer = Color(0xFFFEE2E2),
            simulated = SimulatorViolet,
            simulatedContainer = Color(0xFFEDE9FE),
            isDark = false
        )
    }

    CompositionLocalProvider(LocalCoiaColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CoiaTypography,
            shapes = CoiaShapes,
            content = content
        )
    }
}
