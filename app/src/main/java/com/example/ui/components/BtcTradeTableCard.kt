package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.analytics.IstTimeEngine
import com.example.autobacktest.AutoBacktestValidator
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeStatus
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily

/**
 * Dedicated BTC Backtesting Trade History format with the exact 11 requested fields:
 * 1. Date  2. Day  3. Symbol  4. Direction (BUY/SELL)  5. Entry Price  6. Target Price
 * 7. Entry Time (12h AM/PM IST)  8. Exit Time (12h AM/PM IST)  9. Holding Duration
 * 10. Risk Reward (fixed 1:2 — never 1:2:2)  11. Result (WIN / LOSS / BREAK EVEN)
 *
 * Intentionally omits mandatory Qty, separate SL, and Closed P&L columns.
 */
@Composable
fun BtcTradeHistoryTable(
    trades: List<Trade>,
    onOpenTrade: (Trade) -> Unit,
    onEditTrade: (Trade) -> Unit,
    onDeleteTrade: (Trade) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current

    TerminalCard(
        borderColor = tradingColors.gold.copy(alpha = 0.35f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("btc_trade_history_table"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "BTC Backtesting Ledger (1:2 Fixed)",
                    style = MaterialTheme.typography.titleMedium,
                    color = tradingColors.gold,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "11-column BTC format · IST 12-hour AM/PM · No mandatory Qty / SL / P&L",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusPill(
                text = "1:2 FIXED",
                color = tradingColors.holographicBlue,
                containerColor = tradingColors.holographicBlue.copy(alpha = 0.14f),
            )
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Row(modifier = Modifier.padding(vertical = 6.dp)) {
                BtcCell("DATE", 88.dp, header = true)
                BtcCell("DAY", 78.dp, header = true)
                BtcCell("SYMBOL", 84.dp, header = true)
                BtcCell("DIR", 58.dp, header = true)
                BtcCell("ENTRY", 92.dp, header = true)
                BtcCell("TARGET", 92.dp, header = true)
                BtcCell("ENTRY TIME", 96.dp, header = true)
                BtcCell("EXIT TIME", 96.dp, header = true)
                BtcCell("DURATION", 78.dp, header = true)
                BtcCell("R:R", 54.dp, header = true)
                BtcCell("RESULT", 96.dp, header = true)
                BtcCell("ACTIONS", 96.dp, header = true)
            }
            HorizontalDivider(color = tradingColors.cardBorder)

            trades.forEach { trade ->
                val displayDate = IstTimeEngine.formatDateDdMmYyyy(trade.entryDateIst)
                val weekday = IstTimeEngine.weekdayName(
                    IstTimeEngine.fromEpochMillis(trade.entryEpochMillis).dayOfWeekMon1
                ).take(3).uppercase()
                val dirColor = if (trade.directionEnum() == TradeDirection.BUY) tradingColors.profit else tradingColors.loss
                val resultColor = when (trade.statusEnum()) {
                    TradeStatus.WIN -> tradingColors.profit
                    TradeStatus.LOSS -> tradingColors.loss
                    TradeStatus.BREAKEVEN -> tradingColors.breakeven
                }
                val resultLabel = when (trade.statusEnum()) {
                    TradeStatus.WIN -> "WIN"
                    TradeStatus.LOSS -> "LOSS"
                    TradeStatus.BREAKEVEN -> "BREAK EVEN"
                }
                val entryPriceStr = if (trade.entryPrice > 0.0) String.format("%.2f", trade.entryPrice) else "—"
                val targetPriceVal = trade.targetPrice ?: trade.takeProfit
                val targetPriceStr = if (targetPriceVal != null && targetPriceVal > 0.0) String.format("%.2f", targetPriceVal) else "—"
                val entryTimeStr = IstTimeEngine.formatStoredTime12Hour(trade.entryTimeIst, trade.entryEpochMillis)
                val exitTimeStr = IstTimeEngine.formatStoredTime12Hour(trade.exitTimeIst, trade.exitEpochMillis)
                val durationStr = IstTimeEngine.formatDuration(trade.holdingDurationSeconds)
                val rrStr = AutoBacktestValidator.normalizeBtcFixedRiskReward(trade.riskRewardDisplay)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clickable { onOpenTrade(trade) }
                        .padding(vertical = 6.dp)
                        .testTag("btc_trade_row_${trade.tradeCode}"),
                ) {
                    BtcCell(displayDate, 88.dp)
                    BtcCell(weekday, 78.dp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BtcCell(trade.instrument.ifBlank { "BTCUSDT" }, 84.dp, color = tradingColors.gold)
                    BtcCell(trade.directionEnum().label, 58.dp, color = dirColor)
                    BtcCell(entryPriceStr, 92.dp)
                    BtcCell(targetPriceStr, 92.dp, color = tradingColors.holographicBlue)
                    BtcCell(entryTimeStr, 96.dp)
                    BtcCell(exitTimeStr, 96.dp)
                    BtcCell(durationStr, 78.dp)
                    BtcCell(rrStr, 54.dp, color = tradingColors.gold)
                    BtcCell(resultLabel, 96.dp, color = resultColor)
                    Row(modifier = Modifier.width(96.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onEditTrade(trade) }) {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = "Edit BTC trade",
                                tint = tradingColors.gold,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(onClick = { onDeleteTrade(trade) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete BTC trade",
                                tint = tradingColors.loss,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.35f))
            }
        }
    }
}

@Composable
private fun BtcCell(
    text: String,
    width: Dp,
    header: Boolean = false,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Text(
        text = text,
        style = if (header) MaterialTheme.typography.labelSmall
        else MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
        fontWeight = if (header) FontWeight.Bold else FontWeight.Medium,
        color = if (header) MaterialTheme.colorScheme.onSurfaceVariant else color,
        maxLines = 1,
        modifier = Modifier
            .width(width)
            .padding(end = 6.dp),
    )
}
