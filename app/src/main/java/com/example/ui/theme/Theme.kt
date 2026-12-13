package com.example.ui.theme

import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@Immutable
data class TradingColors(
    val profit: Color,
    val profitContainer: Color,
    val loss: Color,
    val lossContainer: Color,
    val breakeven: Color,
    val gold: Color,
    val goldBright: Color,
    val goldContainer: Color,
    val info: Color,
    val holoBlue: Color,
    val holoCyan: Color,
    val holoContainer: Color,
    val titaniumTop: Color,
    val titaniumBottom: Color,
    val titaniumGlass: Color,
    val specularHighlight: Color,
    val cardBorder: Color,
    val chartGrid: Color,
    val terminalCanvas: Color,
    val isDark: Boolean,
) {
    val holographicBlue: Color get() = holoBlue
}

private val DarkTradingColors = TradingColors(
    profit = ProfitEmerald,
    profitContainer = ProfitEmeraldMuted,
    loss = LossCrimson,
    lossContainer = LossCrimsonMuted,
    breakeven = NeutralAmber,
    gold = BrushedGold,
    goldBright = BrushedGoldBright,
    goldContainer = BrushedGoldContainer,
    info = HolographicBlue,
    holoBlue = HolographicBlue,
    holoCyan = HolographicCyan,
    holoContainer = HolographicContainer,
    titaniumTop = TitaniumSheenTop,
    titaniumBottom = TitaniumSheenBottom,
    titaniumGlass = TitaniumGlass,
    specularHighlight = TitaniumSpecular,
    cardBorder = ObsidianBorder,
    chartGrid = Color(0xFF1E293B),
    terminalCanvas = ObsidianVoid,
    isDark = true,
)

private val LightTradingColors = TradingColors(
    profit = ProfitEmeraldLight,
    profitContainer = Color(0xFFD1FAE5),
    loss = LossCrimsonLight,
    lossContainer = Color(0xFFFEE2E2),
    breakeven = Color(0xFFD97706),
    gold = GoldAccentLight,
    goldBright = Color(0xFFB4810B),
    goldContainer = GoldContainerLight,
    info = HoloBlueLight,
    holoBlue = HoloBlueLight,
    holoCyan = Color(0xFF0EA5E9),
    holoContainer = HoloContainerLight,
    titaniumTop = Color(0xFFFFFFFF),
    titaniumBottom = Color(0xFFF1F5FA),
    titaniumGlass = Color(0xE6FFFFFF),
    specularHighlight = Color(0x88FFFFFF),
    cardBorder = IvoryBorder,
    chartGrid = Color(0xFFE2E8F0),
    terminalCanvas = IvoryBase,
    isDark = false,
)

val LocalTradingColors = staticCompositionLocalOf { DarkTradingColors }

/**
 * Exposes effective reduced-motion preference (either system animator scale == 0 or user setting)
 * for smooth mid-range device (Vivo T2x 5G) and accessibility support.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

private val GoldEdgeDarkColorScheme = darkColorScheme(
    primary = BrushedGold,
    onPrimary = OnBrushedGold,
    primaryContainer = BrushedGoldContainer,
    onPrimaryContainer = BrushedGoldBright,
    secondary = ProfitEmerald,
    onSecondary = Color(0xFF022C22),
    secondaryContainer = ProfitEmeraldMuted,
    onSecondaryContainer = ProfitEmerald,
    tertiary = HolographicBlue,
    onTertiary = Color(0xFF062336),
    tertiaryContainer = HolographicContainer,
    onTertiaryContainer = HolographicCyan,
    background = ObsidianVoid,
    onBackground = TextPrimaryDark,
    surface = ObsidianBase,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurface,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLow = ObsidianBase,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianElevated,
    outline = ObsidianBorder,
    outlineVariant = Color(0xFF1C273A),
    error = LossCrimson,
    onError = Color.White,
    errorContainer = LossCrimsonMuted,
    onErrorContainer = Color(0xFFFFB4C0),
)

private val GoldEdgeLightColorScheme = lightColorScheme(
    primary = GoldAccentLight,
    onPrimary = Color.White,
    primaryContainer = GoldContainerLight,
    onPrimaryContainer = Color(0xFF451A03),
    secondary = ProfitEmeraldLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = HoloBlueLight,
    onTertiary = Color.White,
    tertiaryContainer = HoloContainerLight,
    onTertiaryContainer = Color(0xFF0C4A6E),
    background = IvoryBase,
    onBackground = TextPrimaryLight,
    surface = IvorySurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = IvoryElevated,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLow = IvorySurface,
    surfaceContainer = IvoryElevated,
    surfaceContainerHigh = Color(0xFFE6ECF4),
    outline = IvoryBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = LossCrimsonLight,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

@Composable
fun GoldEdgeTheme(
    darkTheme: Boolean = true,
    reducedMotionOverride: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemReducedMotion = remember(context) {
        runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f,
            )
            scale == 0f
        }.getOrDefault(false)
    }
    val effectiveReducedMotion = reducedMotionOverride || systemReducedMotion
    val colorScheme = if (darkTheme) GoldEdgeDarkColorScheme else GoldEdgeLightColorScheme
    val tradingColors = if (darkTheme) DarkTradingColors else LightTradingColors

    CompositionLocalProvider(
        LocalTradingColors provides tradingColors,
        LocalReducedMotion provides effectiveReducedMotion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GoldEdgeTypography,
            content = content,
        )
    }
}
