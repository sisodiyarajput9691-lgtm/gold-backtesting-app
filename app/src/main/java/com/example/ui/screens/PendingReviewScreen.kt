package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import com.example.analytics.IstTimeEngine
import com.example.autobacktest.AutoBacktestValidator
import com.example.model.AssetType
import com.example.model.PendingReviewTrade
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeStatus
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale
import java.util.UUID

@Composable
fun PendingReviewScreen(
    pendingItems: List<PendingReviewTrade>,
    onConfirmAndSave: (PendingReviewTrade, Trade) -> Unit,
    onReject: (PendingReviewTrade) -> Unit,
    onBack: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    var editingItem by remember { mutableStateOf<PendingReviewTrade?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("pending_review_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionHeader(
                title = "Pending Review Queue",
                subtitle = "${pendingItems.size} AI-detected trade(s) requiring verification before entering your permanent ledger",
                badge = "STRICT VALIDATION",
            )
        }

        if (pendingItems.isEmpty()) {
            item {
                TerminalCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Queue is clear.", style = MaterialTheme.typography.titleMedium, color = tradingColors.profit)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Uncertain, incomplete, or conflicting trades detected during Auto Backtesting appear here with field provenance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = onBack, modifier = Modifier.height(48.dp)) {
                        Text("Back to Auto Backtesting")
                    }
                }
            }
        } else {
            items(pendingItems, key = { it.id }) { item ->
                val isBtc = item.assetTypeEnum() == AssetType.BTC
                TerminalCard(
                    borderColor = tradingColors.breakeven.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${item.instrument} · ${item.direction.ifBlank { "DIR?" }} · ${item.status.ifBlank { "RESULT?" }}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tradingColors.gold,
                            )
                            Text(
                                text = "${IstTimeEngine.formatDateDdMmYyyy(item.entryDateIst)} · Detected ${IstTimeEngine.formatStoredTime12Hour(item.detectedTimeIst)} IST",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            text = "${(item.confidence * 100).toInt()}% CONF",
                            color = if (item.confidence >= 0.78) tradingColors.profit else tradingColors.breakeven,
                            containerColor = if (item.confidence >= 0.78) tradingColors.profitContainer else tradingColors.goldContainer,
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = item.reviewReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = tradingColors.breakeven,
                    )

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = buildString {
                            append("Entry: ${item.entryPrice?.toString() ?: "MISSING"}")
                            if (isBtc) {
                                append("  |  Target: ${item.targetPrice?.toString() ?: "MISSING"}")
                                append("  |  R:R: ${AutoBacktestValidator.normalizeBtcFixedRiskReward(item.riskRewardDisplay)}")
                            } else {
                                append("  |  Exit: ${item.exitPrice?.toString() ?: "MISSING"}")
                                item.actualPnl?.let { append("  |  P&L: $it") }
                            }
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    )
                    Text(
                        text = "In: ${item.entryTimeIst.ifBlank { "MISSING" }}  |  Out: ${item.exitTimeIst.ifBlank { "MISSING" }}  |  Model: ${item.sourceModel.ifBlank { "Gemini" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (item.missingFields.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Missing: ${item.missingFields.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tradingColors.loss,
                        )
                    }
                    if (item.conflictNotes.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        item.conflictNotes.forEach { note ->
                            Text(
                                text = "• Conflict: $note",
                                style = MaterialTheme.typography.labelSmall,
                                color = tradingColors.loss,
                            )
                        }
                    }

                    if (item.fieldProvenanceSummary.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Provenance: ${item.fieldProvenanceSummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { editingItem = item },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("review_edit_confirm_${item.id.take(6)}"),
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Verify & Save")
                        }
                        OutlinedButton(
                            onClick = { onReject(item) },
                            modifier = Modifier
                                .weight(0.75f)
                                .height(48.dp)
                                .testTag("review_reject_${item.id.take(6)}"),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, tint = tradingColors.loss)
                            Spacer(Modifier.width(4.dp))
                            Text("Reject", color = tradingColors.loss)
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { target ->
        PendingTradeConfirmDialog(
            item = target,
            onDismiss = { editingItem = null },
            onSave = { confirmed ->
                onConfirmAndSave(target, confirmed)
                editingItem = null
            },
        )
    }
}

@Composable
private fun PendingTradeConfirmDialog(
    item: PendingReviewTrade,
    onDismiss: () -> Unit,
    onSave: (Trade) -> Unit,
) {
    val isBtc = item.assetTypeEnum() == AssetType.BTC
    var direction by remember { mutableStateOf(TradeDirection.fromString(item.direction)) }
    var status by remember { mutableStateOf(TradeStatus.fromString(item.status)) }
    var symbol by remember { mutableStateOf(item.instrument) }
    var entryPrice by remember { mutableStateOf(item.entryPrice?.toString().orEmpty()) }
    var targetOrExitPrice by remember {
        mutableStateOf((if (isBtc) item.targetPrice else item.exitPrice)?.toString().orEmpty())
    }
    var entryDate by remember { mutableStateOf(item.entryDateIst.ifBlank { IstTimeEngine.nowIst().dateString }) }
    var entryTime by remember { mutableStateOf(item.entryTimeIst.ifBlank { "09:30:00" }) }
    var exitTime by remember { mutableStateOf(item.exitTimeIst.ifBlank { "10:00:00" }) }
    var pnl by remember { mutableStateOf(item.actualPnl?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verify ${if (isBtc) "BTC (1:2)" else "Gold"} Trade") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = symbol, onValueChange = { symbol = it }, label = { Text("Symbol") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TradeDirection.entries.forEach { d ->
                        FilterChip(selected = direction == d, onClick = { direction = d }, label = { Text(d.label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TradeStatus.entries.forEach { st ->
                        FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st.label) })
                    }
                }
                OutlinedTextField(
                    value = entryPrice,
                    onValueChange = { entryPrice = it },
                    label = { Text("Entry Price *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = targetOrExitPrice,
                    onValueChange = { targetOrExitPrice = it },
                    label = { Text(if (isBtc) "Target Price *" else "Exit Price *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
                OutlinedTextField(value = entryDate, onValueChange = { entryDate = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true)
                OutlinedTextField(value = entryTime, onValueChange = { entryTime = it }, label = { Text("Entry Time (HH:mm:ss IST)") }, singleLine = true)
                OutlinedTextField(value = exitTime, onValueChange = { exitTime = it }, label = { Text("Exit Time (HH:mm:ss IST)") }, singleLine = true)
                if (!isBtc) {
                    OutlinedTextField(
                        value = pnl,
                        onValueChange = { pnl = it },
                        label = { Text("Actual P&L (optional)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            val ePrice = entryPrice.toDoubleOrNull()
            val tOrX = targetOrExitPrice.toDoubleOrNull()
            Button(
                onClick = {
                    val eIst = IstTimeEngine.parseIstDateTime(entryDate, entryTime)
                    val xIst = IstTimeEngine.parseIstDateTime(entryDate, exitTime)
                    val now = System.currentTimeMillis()
                    val eMs = eIst?.epochMillis ?: now
                    val xMs = (xIst?.epochMillis ?: eMs).coerceAtLeast(eMs)
                    val fp = AutoBacktestValidator.buildUniqueFingerprint(
                        assetType = item.assetTypeEnum(),
                        symbol = symbol,
                        direction = direction.name,
                        entryPrice = ePrice,
                        entryDateIst = eIst?.dateString ?: entryDate,
                        entryTimeIst = eIst?.timeString ?: entryTime,
                        strategyName = item.strategyName,
                    )
                    val trade = Trade(
                        id = UUID.randomUUID().toString(),
                        tradeCode = "AB-${UUID.randomUUID().toString().take(6).uppercase(Locale.US)}",
                        instrument = symbol.trim().uppercase(Locale.US),
                        strategyId = item.strategyId,
                        strategyName = item.strategyName.ifBlank { if (isBtc) "BTC 1:2 Strategy" else "Trader Casa" },
                        direction = direction.name,
                        status = status.name,
                        lifecycleStatus = TradeLifecycleStatus.CLOSED.name,
                        entryEpochMillis = eMs,
                        exitEpochMillis = xMs,
                        entryDateIst = eIst?.dateString ?: entryDate,
                        entryTimeIst = eIst?.timeString ?: entryTime,
                        exitDateIst = xIst?.dateString ?: entryDate,
                        exitTimeIst = xIst?.timeString ?: exitTime,
                        holdingDurationSeconds = IstTimeEngine.calculateHoldingDurationSeconds(eMs, xMs),
                        overnightTrade = IstTimeEngine.isOvernightIst(eMs, xMs),
                        entryPrice = ePrice ?: 0.0,
                        exitPrice = if (isBtc && status == TradeStatus.WIN) (tOrX ?: ePrice ?: 0.0) else (tOrX ?: ePrice ?: 0.0),
                        takeProfit = if (isBtc) tOrX else null,
                        targetPrice = if (isBtc) tOrX else null,
                        actualPnl = pnl.toDoubleOrNull() ?: 0.0,
                        hasMonetaryPnl = pnl.toDoubleOrNull() != null,
                        rMultiple = if (isBtc) when (status) {
                            TradeStatus.WIN -> 2.0
                            TradeStatus.LOSS -> -1.0
                            TradeStatus.BREAKEVEN -> 0.0
                        } else 0.0,
                        plannedRR = if (isBtc) 2.0 else 2.0,
                        riskRewardDisplay = if (isBtc) AutoBacktestValidator.BTC_FIXED_RISK_REWARD else item.riskRewardDisplay,
                        uniqueFingerprint = fp,
                        assetType = item.assetTypeEnum().code,
                        sourceType = "AUTO_BACKTEST",
                        screenshotUri = item.screenshotPath,
                        createdAtMillis = now,
                        updatedAtMillis = now,
                    )
                    onSave(trade)
                },
                enabled = ePrice != null && ePrice > 0.0 && tOrX != null && tOrX > 0.0,
            ) {
                Text("Confirm & Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
