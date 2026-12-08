package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class TradingColors(
    val profit: Color,
    val profitContainer: Color,
    val loss: Color,
    val lossContainer: Color,
    val breakeven: Color,
    val gold: Color,
    val goldContainer: Color,
    val info: Color,
    val cardBorder: Color,
    val chartGrid: Color,
    val terminalCanvas: Color,
)

private val DarkTradingColors = TradingColors(
    profit = ProfitEmerald,
    profitContainer = ProfitEmeraldMuted,
    loss = LossCrimson,
    lossContainer = LossCrimsonMuted,
    breakeven = NeutralAmber,
    gold = BrushedGold,
    goldContainer = BrushedGoldContainer,
    info = InfoCyan,
    cardBorder = ObsidianBorder,
    chartGrid = Color(0xFF1F2937),
    terminalCanvas = ObsidianVoid,
)

private val LightTradingColors = TradingColors(
    profit = ProfitEmeraldLight,
    profitContainer = Color(0xFFD1FAE5),
    loss = LossCrimsonLight,
    lossContainer = Color(0xFFFEE2E2),
    breakeven = Color(0xFFD97706),
    gold = GoldAccentLight,
    goldContainer = GoldContainerLight,
    info = Color(0xFF0284C7),
    cardBorder = IvoryBorder,
    chartGrid = Color(0xFFE2E8F0),
    terminalCanvas = IvoryBase,
)

val LocalTradingColors = staticCompositionLocalOf { DarkTradingColors }

private val GoldEdgeDarkColorScheme = darkColorScheme(
    primary = BrushedGold,
    onPrimary = OnBrushedGold,
    primaryContainer = BrushedGoldContainer,
    onPrimaryContainer = BrushedGold,
    secondary = ProfitEmerald,
    onSecondary = Color(0xFF022C22),
    secondaryContainer = ProfitEmeraldMuted,
    onSecondaryContainer = ProfitEmerald,
    tertiary = InfoCyan,
    onTertiary = Color(0xFF082F49),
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
    outlineVariant = Color(0xFF1E2736),
    error = LossCrimson,
    onError = Color.White,
    errorContainer = LossCrimsonMuted,
    onErrorContainer = Color(0xFFFCA5A5),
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
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = IvoryBase,
    onBackground = TextPrimaryLight,
    surface = IvorySurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = IvoryElevated,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLow = IvorySurface,
    surfaceContainer = IvoryElevated,
    surfaceContainerHigh = Color(0xFFE8EDF3),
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
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) GoldEdgeDarkColorScheme else GoldEdgeLightColorScheme
    val tradingColors = if (darkTheme) DarkTradingColors else LightTradingColors

    CompositionLocalProvider(LocalTradingColors provides tradingColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GoldEdgeTypography,
            content = content,
        )
    }
}
