package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.model.AssetType
import com.example.model.Strategy
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GoldEdgeUiBundle
import java.util.Locale

@Composable
fun StrategyManagementScreen(
    bundle: GoldEdgeUiBundle,
    onSaveStrategy: (Strategy) -> Unit,
    onDeleteStrategy: (Strategy) -> Unit,
    onFilterByStrategy: (String?, String) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val currency = bundle.settings.defaultCurrency
    var editingStrategy by remember { mutableStateOf<Strategy?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("strategy_management_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Strategy Management & Comparison",
            subtitle = "Strict strategyId isolation · 25 quantitative metrics per strategy · Partial Profit + BE counted in Break Even while preserving financial profit",
            badge = "${bundle.strategyPerformances.size} Strategies",
        )

        Button(
            onClick = {
                editingStrategy = null
                showEditorDialog = true
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("create_strategy_button"),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Create New Gold Strategy")
        }

        // Side-by-Side Comparison Matrix when >= 2 strategies exist
        if (bundle.strategyPerformances.size >= 2) {
            TerminalCard(modifier = Modifier.fillMaxWidth()) {
                Text("Side-by-Side Comparison (Strictly Isolated)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    Row(modifier = Modifier.padding(vertical = 6.dp)) {
                        CompCell("Strategy", 130.dp, header = true)
                        CompCell("Trades", 52.dp, header = true)
                        CompCell("W/L/BE", 72.dp, header = true)
                        CompCell("P+BE", 46.dp, header = true)
                        CompCell("Win %", 62.dp, header = true)
                        CompCell("PF", 56.dp, header = true)
                        CompCell("Net P&L", 92.dp, header = true)
                        CompCell("Avg R", 62.dp, header = true)
                        CompCell("Exp (R)", 66.dp, header = true)
                        CompCell("Max DD", 82.dp, header = true)
                        CompCell("Best Hr", 88.dp, header = true)
                    }
                    HorizontalDivider(color = tradingColors.cardBorder)
                    bundle.strategyPerformances.forEach { sp ->
                        val netColor = if (sp.netProfit >= 0) tradingColors.profit else tradingColors.loss
                        Row(modifier = Modifier.padding(vertical = 6.dp)) {
                            CompCell(sp.strategyName, 130.dp)
                            CompCell("${sp.totalTrades}", 52.dp)
                            CompCell("${sp.winningTrades}/${sp.losingTrades}/${sp.breakevenTrades}", 72.dp)
                            CompCell("${sp.partialProfitBeTrades}", 46.dp, color = tradingColors.breakeven)
                            CompCell(AnalyticsEngine.formatPercent(sp.winRate), 62.dp)
                            CompCell(AnalyticsEngine.formatProfitFactor(sp.profitFactor, sp.profitFactorInfinite), 56.dp, color = tradingColors.gold)
                            CompCell(AnalyticsEngine.formatCurrency(sp.netProfit, currency, true), 92.dp, color = netColor)
                            CompCell(AnalyticsEngine.formatR(sp.averageRMultiple), 62.dp, color = netColor)
                            CompCell(AnalyticsEngine.formatR(sp.expectancyR), 66.dp, color = netColor)
                            CompCell("-${AnalyticsEngine.formatPercent(sp.maxDrawdownPercent, 1)}", 82.dp, color = tradingColors.loss)
                            CompCell(sp.bestEntryHour, 88.dp)
                        }
                        HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.35f))
                    }
                }
            }
        }

        if (bundle.strategyPerformances.isEmpty()) {
            TerminalCard(modifier = Modifier.fillMaxWidth()) {
                Text("No strategies defined yet.", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Create your first XAUUSD strategy above with setup rules and risk parameters, or log a trade with a strategy name.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            bundle.strategyPerformances.forEach { perf ->
                val backingStrategy = bundle.strategies.firstOrNull { it.id == perf.strategyId }
                val netColor = if (perf.netProfit >= 0) tradingColors.profit else tradingColors.loss
                TerminalCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(perf.strategyName, style = MaterialTheme.typography.titleLarge)
                                StatusPill(
                                    text = perf.assetType,
                                    color = if (perf.assetType == AssetType.BTC.code) tradingColors.holographicBlue else tradingColors.gold,
                                    containerColor = if (perf.assetType == AssetType.BTC.code) tradingColors.holographicBlue.copy(alpha = 0.14f) else tradingColors.goldContainer,
                                )
                            }
                            if (perf.description.isNotBlank()) {
                                Text(perf.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = "Win Rate Basis: ${perf.winRateDenominatorLabel} (n=${perf.resolvedDenominator})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (backingStrategy != null && !bundle.demoModeActive) {
                            Row {
                                IconButton(onClick = {
                                    editingStrategy = backingStrategy
                                    showEditorDialog = true
                                }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Edit strategy", tint = tradingColors.gold)
                                }
                                IconButton(onClick = { onDeleteStrategy(backingStrategy) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete strategy", tint = tradingColors.loss)
                                }
                            }
                        }
                    }

                    // Row 1: Outcome Counts (incl. Break Even & Partial Profit + BE)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPill("TOTAL ${perf.totalTrades}", tradingColors.gold, tradingColors.goldContainer)
                        StatusPill("WIN ${perf.winningTrades}", tradingColors.profit, tradingColors.profitContainer)
                        StatusPill("LOSS ${perf.losingTrades}", tradingColors.loss, tradingColors.lossContainer)
                        StatusPill("BE ${perf.breakevenTrades}", tradingColors.breakeven, tradingColors.goldContainer)
                        if (perf.partialProfitBeTrades > 0) {
                            StatusPill("PARTIAL+BE ${perf.partialProfitBeTrades}", tradingColors.breakeven, tradingColors.goldContainer)
                        }
                        if (perf.openTradesCount > 0) {
                            StatusPill("OPEN ${perf.openTradesCount}", tradingColors.info, tradingColors.info.copy(alpha = 0.16f))
                        }
                    }

                    // Row 2: Rates
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StratStat("Win Rate", AnalyticsEngine.formatPercent(perf.winRate), tradingColors.profit)
                        StratStat("Loss Rate", AnalyticsEngine.formatPercent(perf.lossRate), tradingColors.loss)
                        StratStat("BE Rate", AnalyticsEngine.formatPercent(perf.breakevenRate), tradingColors.breakeven)
                        StratStat("PF", AnalyticsEngine.formatProfitFactor(perf.profitFactor, perf.profitFactorInfinite), tradingColors.gold)
                    }

                    // Row 3: Financial P&L Breakdown (Gross Profit, Gross Loss, Net Profit, Costs)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StratStat("Gross Profit", AnalyticsEngine.formatCurrency(perf.grossProfit, currency, true), tradingColors.profit)
                        StratStat("Gross Loss", "-${AnalyticsEngine.formatCurrency(perf.grossLossAbs, currency)}", tradingColors.loss)
                        StratStat("Net Profit", AnalyticsEngine.formatCurrency(perf.netProfit, currency, true), netColor)
                    }

                    // Row 4: R-Metrics & Expectancy
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StratStat("Avg R", AnalyticsEngine.formatR(perf.averageRMultiple), netColor)
                        StratStat("Expectancy", "${AnalyticsEngine.formatR(perf.expectancyR)} (${AnalyticsEngine.formatCurrency(perf.expectancyDollar, currency, true)})", netColor)
                        StratStat("Avg R:R", if (perf.averageRiskReward > 0) String.format(Locale.US, "1:%.2f", perf.averageRiskReward) else "—")
                    }

                    // Row 5: Risk, Drawdown & Streaks
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StratStat("Max DD", "-${AnalyticsEngine.formatCurrency(perf.maxDrawdownDollar, currency)} (${AnalyticsEngine.formatPercent(perf.maxDrawdownPercent, 1)})", tradingColors.loss)
                        StratStat("Max W/L Streak", "${perf.maxWinningStreak}W / ${perf.maxLosingStreak}L")
                        StratStat("Costs", AnalyticsEngine.formatCurrency(perf.totalTradingCosts, currency))
                    }

                    // Row 6: Timing & Edge Profile
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StratStat("Best Day", perf.bestTradingDay, tradingColors.profit)
                        StratStat("Worst Day", perf.worstTradingDay, tradingColors.loss)
                        StratStat("Avg Hold", IstTimeEngine.formatDuration(perf.averageHoldingSeconds))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StratStat("Best Session", perf.bestSession, tradingColors.profit)
                        StratStat("Worst Session", perf.worstSession, tradingColors.loss)
                        StratStat("Best Entry Hour", perf.bestEntryHour)
                    }

                    // Row 7: Monthly & Yearly Performance Breakdown
                    if (perf.monthlyPerformance.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.5f))
                        Spacer(Modifier.height(6.dp))
                        Text("Monthly Performance", style = MaterialTheme.typography.labelSmall, color = tradingColors.gold)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            perf.monthlyPerformance.takeLast(6).forEach { m ->
                                val mc = if (m.netPnl >= 0.0) tradingColors.profit else tradingColors.loss
                                StatusPill(
                                    text = "${m.yearMonth}: ${AnalyticsEngine.formatCurrency(m.netPnl, currency, true)} (${AnalyticsEngine.formatR(m.netR)})",
                                    color = mc,
                                    containerColor = if (m.netPnl >= 0.0) tradingColors.profitContainer else tradingColors.lossContainer,
                                )
                            }
                        }
                    }
                    if (perf.yearlyPerformance.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Yearly Summary", style = MaterialTheme.typography.labelSmall, color = tradingColors.gold)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            perf.yearlyPerformance.forEach { y ->
                                val yc = if (y.netPnl >= 0.0) tradingColors.profit else tradingColors.loss
                                StatusPill(
                                    text = "${y.year}: ${y.totalTrades}T · ${AnalyticsEngine.formatCurrency(y.netPnl, currency, true)} (${AnalyticsEngine.formatR(y.netR)})",
                                    color = yc,
                                    containerColor = if (y.netPnl >= 0.0) tradingColors.profitContainer else tradingColors.lossContainer,
                                )
                            }
                        }
                    }

                    if (perf.setupRules.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Entry / Setup Rules", style = MaterialTheme.typography.labelSmall, color = tradingColors.gold)
                        Text(perf.setupRules, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (perf.exitRules.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Exit / Partial Rules", style = MaterialTheme.typography.labelSmall, color = tradingColors.gold)
                        Text(perf.exitRules, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (perf.riskParameters.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Risk Parameters", style = MaterialTheme.typography.labelSmall, color = tradingColors.gold)
                        Text(perf.riskParameters, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!backingStrategy?.notes.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Strategy Notes", style = MaterialTheme.typography.labelSmall, color = tradingColors.gold)
                        Text(backingStrategy!!.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            val strictId = perf.strategyId.takeIf { it.isNotBlank() && !it.startsWith("implicit_") }
                            onFilterByStrategy(strictId, perf.strategyName)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Isolate '${perf.strategyName}' on Dashboard")
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showEditorDialog) {
        StrategyEditorDialog(
            initial = editingStrategy,
            onDismiss = { showEditorDialog = false },
            onSave = { s ->
                onSaveStrategy(s)
                showEditorDialog = false
            },
        )
    }
}

@Composable
private fun StratStat(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold), color = color)
    }
}

@Composable
private fun CompCell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    header: Boolean = false,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Text(
        text = text,
        style = if (header) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
        fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
        color = if (header) MaterialTheme.colorScheme.onSurfaceVariant else color,
        maxLines = 1,
        modifier = Modifier
            .width(width)
            .padding(end = 6.dp),
    )
}

@Composable
private fun StrategyEditorDialog(
    initial: Strategy?,
    onDismiss: () -> Unit,
    onSave: (Strategy) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var desc by remember { mutableStateOf(initial?.description ?: "") }
    var rules by remember { mutableStateOf(initial?.setupRules ?: "") }
    var exitRules by remember { mutableStateOf(initial?.exitRules ?: "") }
    var riskParams by remember { mutableStateOf(initial?.riskParameters ?: "") }
    var stratNotes by remember { mutableStateOf(initial?.notes ?: "") }
    var defRisk by remember { mutableStateOf((initial?.defaultRiskPercent ?: 1.0).toString()) }
    var defRR by remember { mutableStateOf((initial?.defaultPlannedRR ?: 2.0).toString()) }
    var assetType by remember { mutableStateOf(initial?.assetTypeEnum() ?: AssetType.GOLD) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Create Trading Strategy" else "Edit Strategy") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Linked Asset", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AssetType.GOLD, AssetType.BTC).forEach { asset ->
                        FilterChip(
                            selected = assetType == asset,
                            onClick = { assetType = asset },
                            label = { Text(asset.label) },
                        )
                    }
                }
                if (initial == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                assetType = AssetType.GOLD
                                name = "Trader Casa"
                                desc = "XAUUSD structured backtesting playbook with partial exits."
                                rules = "1. Mark session liquidity\n2. Confirm structure shift\n3. Enter retracement with defined SL"
                                exitRules = "Close 50% at 1:1R, trail remainder to 2R–3R or structural target."
                                riskParams = "1.0% fixed risk per trade, max 2 trades/session."
                                defRR = "2.0"
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Gold Template", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                assetType = AssetType.BTC
                                name = "BTC 1:2 Strategy"
                                desc = "Fixed 1:2 Risk-Reward BTC backtesting strategy."
                                rules = "1. Confirm BTC structure\n2. Record Entry, Target & IST times"
                                exitRules = "Fixed 1:2 target or Break Even / Stop."
                                riskParams = "Fixed 1:2 strategy ratio."
                                defRR = "2.0"
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("BTC 1:2 Template", maxLines = 1)
                        }
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Strategy Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = rules, onValueChange = { rules = it }, label = { Text("Entry Rules Checklist") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = exitRules, onValueChange = { exitRules = it }, label = { Text("Exit & Partial Management Rules") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = riskParams, onValueChange = { riskParams = it }, label = { Text("Risk Rules") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = stratNotes, onValueChange = { stratNotes = it }, label = { Text("Notes") }, minLines = 1, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = defRisk,
                        onValueChange = { defRisk = it },
                        label = { Text("Default Risk %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = defRR,
                        onValueChange = { defRR = it },
                        label = { Text("Target R:R") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            Strategy(
                                id = initial?.id.orEmpty(),
                                name = name.trim(),
                                description = desc.trim(),
                                setupRules = rules.trim(),
                                exitRules = exitRules.trim(),
                                riskParameters = riskParams.trim(),
                                notes = stratNotes.trim(),
                                defaultRiskPercent = defRisk.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 1.0,
                                defaultPlannedRR = defRR.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 2.0,
                                assetType = assetType.code,
                            )
                        )
                    }
                },
                enabled = name.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
