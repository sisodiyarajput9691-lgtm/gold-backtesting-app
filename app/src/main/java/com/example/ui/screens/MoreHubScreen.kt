package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.SectionHeader
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeDestination
import com.example.viewmodel.GoldEdgeUiBundle

private data class MoreModuleItem(
    val destination: GoldEdgeDestination,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
)

/**
 * Quantum Titanium X launcher hub for the 5th bottom tab ("More"), giving 1-tap access to
 * all institutional backtesting modules without crowding bottom navigation.
 */
@Composable
fun MoreHubScreen(
    bundle: GoldEdgeUiBundle,
    onNavigate: (GoldEdgeDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current

    val modules = listOf(
        MoreModuleItem(
            GoldEdgeDestination.AI_AUTO_BACKTEST,
            "AI Auto Backtesting",
            "Live screen monitoring via Gemini AI",
            Icons.Filled.ScreenShare,
            tradingColors.holographicBlue,
        ),
        MoreModuleItem(
            GoldEdgeDestination.PENDING_REVIEW,
            "Pending Review (${bundle.pendingReviews.size})",
            "Verify uncertain or incomplete AI trades",
            Icons.Filled.FactCheck,
            tradingColors.breakeven,
        ),
        MoreModuleItem(
            GoldEdgeDestination.SCREENSHOT_ANALYZER,
            "Gemini Vision Scanner",
            "Scan 1–8 TradingView / MT5 screenshots",
            Icons.Filled.AutoAwesome,
            tradingColors.gold,
        ),
        MoreModuleItem(
            GoldEdgeDestination.ADD_TRADE,
            "Manual Trade Entry",
            "Log XAUUSD trade with IST timestamps",
            Icons.Filled.AddCircle,
            tradingColors.profit,
        ),
        MoreModuleItem(
            GoldEdgeDestination.PERFORMANCE_HEATMAP,
            "Performance Heatmap",
            "Weekday, Session, Strategy, BUY/SELL & Monthly",
            Icons.Filled.GridView,
            tradingColors.holographicBlue,
        ),
        MoreModuleItem(
            GoldEdgeDestination.EQUITY_CURVE,
            "Equity & Drawdown Analyzer",
            "Trade, Daily, Weekly & Monthly curves",
            Icons.Filled.ShowChart,
            tradingColors.gold,
        ),
        MoreModuleItem(
            GoldEdgeDestination.DRAWDOWN_ANALYSIS,
            "Drawdown Deep Dive",
            "Peak-to-trough depth & recovery tracker",
            Icons.Filled.TrendingDown,
            tradingColors.loss,
        ),
        MoreModuleItem(
            GoldEdgeDestination.TIME_ANALYSIS,
            "Time Analysis (IST)",
            "Hourly / 30m entry & holding edge",
            Icons.Filled.Schedule,
            tradingColors.holographicBlue,
        ),
        MoreModuleItem(
            GoldEdgeDestination.DAY_ANALYSIS,
            "Weekday Analysis",
            "Monday–Sunday edge breakdown",
            Icons.Filled.DateRange,
            tradingColors.gold,
        ),
        MoreModuleItem(
            GoldEdgeDestination.SESSION_ANALYSIS,
            "Session Analysis (IST)",
            "Asia, London, New York & Custom",
            Icons.Filled.Public,
            tradingColors.profit,
        ),
        MoreModuleItem(
            GoldEdgeDestination.STREAK_ANALYSIS,
            "Streak Analysis",
            "Win, loss & breakeven run clusters",
            Icons.Filled.LocalFireDepartment,
            tradingColors.loss,
        ),
        MoreModuleItem(
            GoldEdgeDestination.TRADING_CALENDAR,
            "Trading Calendar",
            "Daily P&L & R calendar heat grid",
            Icons.Filled.CalendarMonth,
            tradingColors.gold,
        ),
        MoreModuleItem(
            GoldEdgeDestination.STRATEGY_MANAGEMENT,
            "Strategy Management",
            "Isolated 25-metric playbooks (${bundle.strategies.size})",
            Icons.Filled.Layers,
            tradingColors.holographicBlue,
        ),
        MoreModuleItem(
            GoldEdgeDestination.IMPORT_EXPORT,
            "Import / Export & Backup",
            "CSV, Excel & full JSON backup",
            Icons.Filled.ImportExport,
            tradingColors.profit,
        ),
        MoreModuleItem(
            GoldEdgeDestination.SETTINGS,
            "Settings & Diagnostics",
            "IST sessions, Reduced Motion & App Check",
            Icons.Filled.Settings,
            tradingColors.gold,
        ),
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("more_hub_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            SectionHeader(
                title = "Trading Modules & Tools",
                subtitle = "All ${modules.size} GOLD EDGE institutional suites · ${bundle.allTrades.size} local trades",
                badge = "QUANTUM HUB",
            )
        }

        items(modules.chunked(2)) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pair.forEach { mod ->
                    TerminalCard(
                        borderColor = mod.accent.copy(alpha = 0.35f),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onNavigate(mod.destination) }
                            .testTag("more_tile_${mod.destination.name.lowercase()}"),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                imageVector = mod.icon,
                                contentDescription = mod.title,
                                tint = mod.accent,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = mod.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                            Text(
                                text = mod.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
