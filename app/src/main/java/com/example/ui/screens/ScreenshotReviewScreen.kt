package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ai.ScreenshotReviewDraft
import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeClassification
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.ui.components.ErrorBanner
import com.example.ui.components.IstDatePickerDialog
import com.example.ui.components.IstTimePickerDialog
import com.example.ui.components.SectionHeader
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * Redesigned Review & Confirm Trade Screen implementing Sections A through I (Part 11):
 * A. Trade Identification
 * B. Entry Details (IST DD-MM-YYYY + HH:MM:SS + Timezone Confirmation)
 * C. Stop Loss & Take Profit (Initial Risk Distance, BE SL & Trailing SL)
 * D. Partial Exit Details (Interactive multi-leg editor with BE SL leg toggle)
 * E. Remaining Position Details (Supports saving OPEN trades without fabricating exit)
 * F. Final Trade Result (Gross P&L, Commission, Swap, Other Costs, Net P&L, Gross & Net R)
 * G. Break Even Classification (Live 9-category badge enforcing User's Partial Profit + BE Rule)
 * H. Strategy Attribution (Strict strategyId binding + journal fields)
 * I. Extraction Confidence & Provenance (Audit trail & screenshot gallery)
 */
@Composable
fun ScreenshotReviewScreen(
    draft: ScreenshotReviewDraft?,
    nextTradeCode: String,
    strategies: List<Strategy>,
    settings: UserSettings,
    lastStrategyName: String,
    isSaving: Boolean,
    onAddMoreScreenshots: (List<Uri>) -> Unit,
    onRemoveScreenshot: (String) -> Unit,
    onAttachToDuplicateTrade: (String, List<TradeScreenshot>) -> Unit,
    onConfirmSaveTrade: (Trade) -> Unit,
    onCancel: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current

    if (draft == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("No screenshot draft ready for review.", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onCancel) { Text("Back to Screenshot Analyzer") }
        }
        return
    }

    val nowIst = remember { IstTimeEngine.nowIst() }
    val defaultStratName = draft.strategyName?.takeIf { it.isNotBlank() }
        ?: lastStrategyName.ifBlank { strategies.firstOrNull()?.name ?: "Trader Casa" }
    val matchedInitialStrat = strategies.firstOrNull { it.name.equals(defaultStratName, ignoreCase = true) }

    // Section A: Identification
    var tradeCode by remember(draft) { mutableStateOf(nextTradeCode) }
    var symbol by remember(draft) { mutableStateOf(draft.symbol ?: settings.defaultInstrument) }
    var timeframe by remember(draft) { mutableStateOf(draft.timeframe ?: "M15") }
    var direction by remember(draft) { mutableStateOf(draft.direction ?: TradeDirection.BUY) }

    // Section B: Entry Details (IST DD-MM-YYYY + HH:MM:SS)
    var entryPriceText by remember(draft) { mutableStateOf(draft.entryPrice?.let { fmt2(it) } ?: "") }
    var entryDateText by remember(draft) {
        mutableStateOf(draft.tradeDateIst?.let { IstTimeEngine.formatDateDdMmYyyy(it) } ?: nowIst.dateDdMmYyyy)
    }
    var entryTimeText by remember(draft) {
        mutableStateOf(draft.entryTimeIst?.let { IstTimeEngine.formatTime24Hour(it) } ?: nowIst.timeString)
    }
    var initialLotSizeText by remember(draft) { mutableStateOf(draft.positionSize?.let { trimDec(it) } ?: "1.0") }
    var riskAmountText by remember(draft) { mutableStateOf(draft.riskAmount?.let { fmt2(it) } ?: "") }
    var riskPercentText by remember(draft) {
        mutableStateOf(draft.riskPercent?.let { trimDec(it) } ?: trimDec(settings.defaultRiskPercent))
    }
    var sessionCode by remember(draft) { mutableStateOf(draft.sessionCode ?: SessionKey.LONDON.code) }
    var timezoneConfirmed by remember(draft) { mutableStateOf(!draft.needsTimezoneConfirmation) }

    // Section C: Stop Loss & Take Profit + Management
    var stopLossText by remember(draft) { mutableStateOf(draft.stopLoss?.let { fmt2(it) } ?: "") }
    var takeProfitText by remember(draft) { mutableStateOf(draft.takeProfit?.let { fmt2(it) } ?: "") }
    var slMovedToBe by remember(draft) { mutableStateOf(draft.stopLossMovedToBe) }
    var beSlPriceText by remember(draft) { mutableStateOf(draft.breakEvenSlPrice?.let { fmt2(it) } ?: "") }
    var trailingSlText by remember(draft) { mutableStateOf(draft.trailingStopLoss?.let { fmt2(it) } ?: "") }

    // Section D: Partial Exit Rows
    val partialRows = remember(draft) {
        mutableStateListOf<EditablePartialExitRow>().apply {
            draft.partialExits.forEach { pe ->
                add(
                    EditablePartialExitRow(
                        id = UUID.randomUUID().toString(),
                        closedVolume = pe.closedVolume?.let { trimDec(it) } ?: "",
                        exitPrice = pe.exitPrice?.let { fmt2(it) } ?: "",
                        exitTimeIst = pe.exitTimeIst?.let { IstTimeEngine.formatTime24Hour(it) } ?: entryTimeText,
                        exitReason = pe.exitReason ?: if (pe.isBreakEvenExit) "BE SL Hit" else "Partial Exit",
                        isBreakEvenExit = pe.isBreakEvenExit,
                    )
                )
            }
        }
    }

    // Section E & F: Single Exit & Costs / Result
    var isOpenTrade by remember(draft) { mutableStateOf(draft.isSetupOnlyScreenshot && draft.exitPrice == null && draft.partialExits.isEmpty()) }
    var exitPriceText by remember(draft) { mutableStateOf(draft.exitPrice?.let { fmt2(it) } ?: "") }
    var exitDateText by remember(draft) {
        mutableStateOf(draft.exitDateIst?.let { IstTimeEngine.formatDateDdMmYyyy(it) } ?: entryDateText)
    }
    var exitTimeText by remember(draft) {
        mutableStateOf(draft.exitTimeIst?.let { IstTimeEngine.formatTime24Hour(it) } ?: "")
    }
    var grossPnlText by remember(draft) { mutableStateOf((draft.grossPnl ?: draft.profitLoss)?.let { fmt2(it) } ?: "") }
    var commissionText by remember(draft) { mutableStateOf(draft.commission?.let { fmt2(it) } ?: "0.00") }
    var swapText by remember(draft) { mutableStateOf(draft.swap?.let { fmt2(it) } ?: "0.00") }
    var otherCostsText by remember(draft) { mutableStateOf(draft.otherCosts?.let { fmt2(it) } ?: "0.00") }

    // Section H: Strategy & Journal
    var selectedStrategyId by remember(draft) { mutableStateOf(matchedInitialStrat?.id.orEmpty()) }
    var strategyName by remember(draft) { mutableStateOf(matchedInitialStrat?.name ?: defaultStratName) }
    var setupQuality by remember(draft) { mutableStateOf(draft.setupQuality ?: "A") }
    var emotionalState by remember(draft) { mutableStateOf(draft.emotionalState ?: "Calm") }
    var entryReason by remember(draft) { mutableStateOf(draft.entryReason.orEmpty()) }
    var exitReason by remember(draft) { mutableStateOf(draft.exitReason.orEmpty()) }
    var marketConditions by remember(draft) { mutableStateOf(draft.marketConditions.orEmpty()) }
    var mistakes by remember(draft) { mutableStateOf(draft.mistakes.orEmpty()) }
    var notes by remember(draft) { mutableStateOf(draft.notes.orEmpty()) }
    var ruleFollowed by remember(draft) { mutableStateOf(true) }

    // Pickers & Modals
    var editedFields by remember(draft) { mutableStateOf(setOf<String>()) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showEntryDatePicker by remember { mutableStateOf(false) }
    var showExitDatePicker by remember { mutableStateOf(false) }
    var showEntryTimePicker by remember { mutableStateOf(false) }
    var showExitTimePicker by remember { mutableStateOf(false) }
    var zoomedImagePath by remember { mutableStateOf<String?>(null) }

    val addMorePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) onAddMoreScreenshots(uris)
    }

    // Live Derived Math & Classification Preview
    val entryVal = entryPriceText.toDoubleOrNull()
    val slVal = stopLossText.toDoubleOrNull()
    val tpVal = takeProfitText.toDoubleOrNull()
    val exitVal = exitPriceText.toDoubleOrNull()
    val initLotsVal = initialLotSizeText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
    val commVal = commissionText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val swapVal = swapText.toDoubleOrNull() ?: 0.0
    val otherCostsVal = otherCostsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val riskAmtVal = riskAmountText.toDoubleOrNull()?.takeIf { it > 0.0 }
        ?: PartialExitEngine.computeInitialRiskAmount(entryVal ?: 0.0, slVal, initLotsVal, settings.contractMultiplier)
        ?: ((riskPercentText.toDoubleOrNull() ?: settings.defaultRiskPercent) / 100.0 * settings.initialBalance)
    val initialRiskDist = if (entryVal != null && slVal != null) abs(entryVal - slVal).takeIf { it > 0.0 } else null
    val plannedRR = if (entryVal != null && slVal != null && tpVal != null && initialRiskDist != null) {
        val rewardDist = if (direction == TradeDirection.BUY) tpVal - entryVal else entryVal - tpVal
        if (rewardDist > 0.0) rewardDist / initialRiskDist else null
    } else null

    val partialInputs = partialRows.mapNotNull { row ->
        val vol = row.closedVolume.toDoubleOrNull() ?: return@mapNotNull null
        val px = row.exitPrice.toDoubleOrNull() ?: return@mapNotNull null
        PartialExitEngine.ExitInput(
            id = row.id,
            closedVolume = vol,
            exitPrice = px,
            exitDateIst = IstTimeEngine.normalizeDateString(exitDateText) ?: nowIst.dateString,
            exitTimeIst = IstTimeEngine.normalizeTimeString(row.exitTimeIst) ?: "00:00:00",
            exitReason = row.exitReason,
            isBreakEvenExit = row.isBreakEvenExit,
        )
    }

    val effectiveExitInputs = when {
        partialInputs.isNotEmpty() -> partialInputs
        !isOpenTrade && exitVal != null && exitVal > 0.0 -> listOf(
            PartialExitEngine.ExitInput(
                closedVolume = initLotsVal,
                exitPrice = exitVal,
                exitDateIst = IstTimeEngine.normalizeDateString(exitDateText) ?: nowIst.dateString,
                exitTimeIst = IstTimeEngine.normalizeTimeString(exitTimeText) ?: "00:00:00",
                explicitRealizedPnl = grossPnlText.toDoubleOrNull(),
                exitReason = exitReason.ifBlank { "Final Exit" },
                isBreakEvenExit = slMovedToBe && entryVal != null && abs(exitVal - entryVal) <= PartialExitEngine.BREAKEVEN_PRICE_TOLERANCE,
            )
        )
        else -> emptyList()
    }

    val liveSummary = remember(
        direction, entryVal, slVal, initLotsVal, riskAmtVal, effectiveExitInputs,
        commVal, swapVal, otherCostsVal, slMovedToBe, beSlPriceText, isOpenTrade,
    ) {
        PartialExitEngine.evaluateExits(
            tradeId = "preview",
            direction = direction,
            entryPrice = entryVal ?: 0.0,
            stopLoss = slVal,
            initialPositionSize = initLotsVal,
            initialRiskAmount = riskAmtVal,
            exits = effectiveExitInputs,
            commission = commVal,
            swap = swapVal,
            otherCosts = otherCostsVal,
            contractMultiplier = settings.contractMultiplier,
            stopLossMovedToBe = slMovedToBe,
            breakEvenSlPrice = beSlPriceText.toDoubleOrNull(),
            isKnownOpenTrade = isOpenTrade || partialInputs.isNotEmpty(),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("screenshot_review_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Review & Confirm Trade",
            subtitle = "Verify extracted, calculated, and missing fields before saving to local Room journal",
            badge = "CONFIRMATION REQUIRED",
        )

        validationError?.let { ErrorBanner(message = it, onDismiss = { validationError = null }) }

        // Duplicate Warning Card
        if (draft.duplicateMatches.isNotEmpty()) {
            TerminalCard(
                borderColor = tradingColors.breakeven,
                containerColor = tradingColors.goldContainer.copy(alpha = 0.25f),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = tradingColors.gold)
                        Text("Possible Duplicate Trade Detected", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = tradingColors.gold)
                    }
                    draft.duplicateMatches.forEach { dup ->
                        Text("• ${dup.reason}", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(
                            onClick = { onAttachToDuplicateTrade(dup.existingTrade.id, draft.screenshots) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Attach Screenshots to ${dup.existingTrade.tradeCode} Instead")
                        }
                    }
                }
            }
        }

        // SECTION A — Trade Identification
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReviewSectionTitle(code = "A", title = "Trade Identification")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tradeCode,
                        onValueChange = { tradeCode = it },
                        label = { Text("Trade ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = symbol,
                        onValueChange = {
                            symbol = it.uppercase(Locale.US)
                            editedFields = editedFields + "symbol"
                        },
                        label = { Text("Symbol") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                ReviewProvenanceBadgeRow("symbol", draft, "symbol" in editedFields)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = timeframe,
                        onValueChange = {
                            timeframe = it.uppercase(Locale.US)
                            editedFields = editedFields + "timeframe"
                        },
                        label = { Text("Timeframe") },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f),
                    )
                    Row(
                        modifier = Modifier.weight(1.1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TradeDirection.entries.forEach { dir ->
                            val selected = direction == dir
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    direction = dir
                                    editedFields = editedFields + "direction"
                                },
                                label = { Text(dir.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (dir == TradeDirection.BUY) tradingColors.profitContainer else tradingColors.lossContainer,
                                    selectedLabelColor = if (dir == TradeDirection.BUY) tradingColors.profit else tradingColors.loss,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                ReviewProvenanceBadgeRow("direction", draft, "direction" in editedFields)
            }
        }

        // SECTION B — Entry Details (IST DD-MM-YYYY + HH:MM:SS)
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReviewSectionTitle(
                    code = "B",
                    title = "Entry Details (IST)",
                    subtitle = "Date format DD-MM-YYYY · Time format HH:MM:SS (24-hour Asia/Kolkata)",
                )

                if (draft.needsTimezoneConfirmation && !timezoneConfirmed) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = tradingColors.goldContainer.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, tradingColors.gold),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(checked = timezoneConfirmed, onCheckedChange = { timezoneConfirmed = it })
                            Text(
                                text = "Screenshot clock showed '${draft.chartTimezoneDetected ?: "Unknown"}'. Confirm entry/exit times below are in Asia/Kolkata (IST).",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = entryPriceText,
                        onValueChange = {
                            entryPriceText = it
                            editedFields = editedFields + "entry_price"
                        },
                        label = { Text("Entry Price *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("review_entry_price_input"),
                    )
                    OutlinedTextField(
                        value = initialLotSizeText,
                        onValueChange = {
                            initialLotSizeText = it
                            editedFields = editedFields + "position_size"
                        },
                        label = { Text("Initial Lots *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                ReviewProvenanceBadgeRow("entry_price", draft, "entry_price" in editedFields)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = entryDateText,
                        onValueChange = {
                            entryDateText = it
                            editedFields = editedFields + "trade_date"
                        },
                        label = { Text("Date (DD-MM-YYYY)") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showEntryDatePicker = true }) {
                                Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick entry date")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = entryTimeText,
                        onValueChange = {
                            entryTimeText = it
                            editedFields = editedFields + "entry_time"
                        },
                        label = { Text("Time (HH:MM:SS)") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showEntryTimePicker = true }) {
                                Icon(Icons.Filled.Schedule, contentDescription = "Pick entry time")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                ReviewProvenanceBadgeRow("entry_time", draft, "entry_time" in editedFields)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = riskAmountText,
                        onValueChange = { riskAmountText = it },
                        label = { Text("Risk Amt (${settings.defaultCurrency})") },
                        placeholder = { Text(fmt2(riskAmtVal)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = riskPercentText,
                        onValueChange = {
                            riskPercentText = it
                            editedFields = editedFields + "risk_percent"
                        },
                        label = { Text("Risk %") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }

                // Session Chips (auto-detected from IST entry time)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SessionKey.entries.forEach { sess ->
                        FilterChip(
                            selected = sessionCode == sess.code,
                            onClick = {
                                sessionCode = sess.code
                                editedFields = editedFields + "session"
                            },
                            label = { Text(sess.label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }
        }

        // SECTION C — Stop Loss & Take Profit + BE / Trailing Management
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReviewSectionTitle(code = "C", title = "Stop Loss & Take Profit")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stopLossText,
                        onValueChange = {
                            stopLossText = it
                            editedFields = editedFields + "stop_loss"
                        },
                        label = { Text("Initial Stop Loss") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = takeProfitText,
                        onValueChange = {
                            takeProfitText = it
                            editedFields = editedFields + "take_profit"
                        },
                        label = { Text("Take Profit") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                ReviewProvenanceBadgeRow("stop_loss", draft, "stop_loss" in editedFields)

                if (initialRiskDist != null || plannedRR != null) {
                    Text(
                        text = buildString {
                            initialRiskDist?.let { append("Initial Risk Distance: ${fmt2(it)} pts") }
                            plannedRR?.let {
                                if (isNotEmpty()) append("  ·  ")
                                append("Planned R:R = 1 : ${fmt2(it)}")
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = tradingColors.info,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Stop Loss Moved to Break Even", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = slMovedToBe,
                        onCheckedChange = { checked ->
                            slMovedToBe = checked
                            if (checked && beSlPriceText.isBlank() && entryVal != null) {
                                beSlPriceText = fmt2(entryVal)
                            }
                        },
                    )
                }
                if (slMovedToBe) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = beSlPriceText,
                            onValueChange = { beSlPriceText = it },
                            label = { Text("BE SL Price") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = trailingSlText,
                            onValueChange = { trailingSlText = it },
                            label = { Text("Trailing SL (optional)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // SECTION D — Partial Exit Details
        ReviewPartialExitsSectionCard(
            partialRows = partialRows,
            entryPrice = entryVal,
            initialLotSize = initLotsVal,
            liveSummary = if (partialRows.isNotEmpty()) liveSummary else null,
            onAddRow = { isBePreset ->
                val remaining = (initLotsVal - partialInputs.sumOf { it.closedVolume }).coerceAtLeast(0.01)
                val suggestedVol = if (partialRows.isEmpty()) remaining * 0.5 else remaining
                partialRows.add(
                    EditablePartialExitRow(
                        id = UUID.randomUUID().toString(),
                        closedVolume = trimDec(suggestedVol),
                        exitPrice = if (isBePreset && entryVal != null) fmt2(entryVal) else (exitPriceText.ifBlank { entryPriceText }),
                        exitTimeIst = exitTimeText.ifBlank { entryTimeText },
                        exitReason = if (isBePreset) "BE SL Hit" else "Partial Profit",
                        isBreakEvenExit = isBePreset,
                    )
                )
                isOpenTrade = false
            },
            onUpdateRow = { idx, updated -> partialRows[idx] = updated },
            onRemoveRow = { idx -> partialRows.removeAt(idx) },
        )

        // SECTION F — Final Trade Result & Trading Costs (when single exit or costs entered)
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReviewSectionTitle(
                    code = "F",
                    title = "Final Trade Result & Costs",
                    subtitle = "Gross P&L − Commission − Swap − Other Costs = Net Realized P&L",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Trade is still OPEN (no final exit yet)", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = isOpenTrade,
                        onCheckedChange = { isOpenTrade = it },
                        modifier = Modifier.testTag("review_open_trade_switch"),
                    )
                }

                if (!isOpenTrade && partialRows.isEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = exitPriceText,
                            onValueChange = {
                                exitPriceText = it
                                editedFields = editedFields + "exit_price"
                            },
                            label = { Text("Final Exit Price") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = grossPnlText,
                            onValueChange = {
                                grossPnlText = it
                                editedFields = editedFields + "profit_loss"
                            },
                            label = { Text("Gross P&L (${settings.defaultCurrency})") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = exitDateText,
                            onValueChange = { exitDateText = it },
                            label = { Text("Exit Date (DD-MM-YYYY)") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = { showExitDatePicker = true }) {
                                    Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick exit date")
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = exitTimeText,
                            onValueChange = {
                                exitTimeText = it
                                editedFields = editedFields + "exit_time"
                            },
                            label = { Text("Exit Time (HH:MM:SS)") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = { showExitTimePicker = true }) {
                                    Icon(Icons.Filled.Schedule, contentDescription = "Pick exit time")
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = commissionText,
                        onValueChange = { commissionText = it },
                        label = { Text("Commission") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = swapText,
                        onValueChange = { swapText = it },
                        label = { Text("Swap") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = otherCostsText,
                        onValueChange = { otherCostsText = it },
                        label = { Text("Other") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // SECTIONS E & G — Remaining Position + Live 9-Category Break Even Classification
        ReviewRemainingAndClassificationCards(
            initialLotSize = initLotsVal,
            closedLotSize = liveSummary.totalClosedVolume,
            remainingLotSize = liveSummary.remainingVolume,
            classification = liveSummary.classification,
            grossR = liveSummary.totalRealizedR,
            netR = liveSummary.netRealizedR,
            grossPnl = liveSummary.grossRealizedPnl,
            netPnl = liveSummary.totalRealizedPnl,
            totalCosts = liveSummary.totalTradingCosts,
            currency = settings.defaultCurrency,
            stopLossMovedToBe = slMovedToBe,
        )

        // SECTION H — Strategy Attribution & Journal Context
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReviewSectionTitle(
                    code = "H",
                    title = "Strategy Attribution & Journal",
                    subtitle = "Strictly bound to Strategy ID — trades never mix across strategies",
                )

                if (strategies.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        strategies.forEach { strat ->
                            val selected = selectedStrategyId == strat.id ||
                                (selectedStrategyId.isBlank() && strategyName.equals(strat.name, ignoreCase = true))
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedStrategyId = strat.id
                                    strategyName = strat.name
                                },
                                label = { Text(strat.name, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = strategyName,
                    onValueChange = { newName ->
                        strategyName = newName
                        val matched = strategies.firstOrNull { it.name.equals(newName.trim(), ignoreCase = true) }
                        selectedStrategyId = matched?.id.orEmpty()
                    },
                    label = { Text("Strategy Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = setupQuality,
                        onValueChange = { setupQuality = it },
                        label = { Text("Setup Grade") },
                        singleLine = true,
                        modifier = Modifier.weight(0.6f),
                    )
                    OutlinedTextField(
                        value = emotionalState,
                        onValueChange = { emotionalState = it },
                        label = { Text("Emotion") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = entryReason,
                    onValueChange = { entryReason = it },
                    label = { Text("Entry Setup / Reason") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = exitReason,
                    onValueChange = { exitReason = it },
                    label = { Text("Exit Reason") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = marketConditions,
                    onValueChange = { marketConditions = it },
                    label = { Text("Market Conditions") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = mistakes,
                    onValueChange = { mistakes = it },
                    label = { Text("Mistakes / Execution Deviations") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("User Notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Trading Rules Followed", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = ruleFollowed, onCheckedChange = { ruleFollowed = it })
                }
            }
        }

        // SECTION I — Extraction Confidence, Provenance & Attached Screenshots
        ReviewProvenanceAndGallerySection(
            draft = draft,
            onAddMoreScreenshots = {
                addMorePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onRemoveScreenshot = onRemoveScreenshot,
            onZoomScreenshot = { path -> zoomedImagePath = path },
        )

        // Primary Save / Cancel Action Bar (NEVER auto-saves!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                enabled = !isSaving,
                onClick = onCancel,
                modifier = Modifier
                    .weight(0.35f)
                    .height(52.dp)
                    .testTag("review_cancel_button"),
            ) {
                Text("Discard")
            }
            Button(
                enabled = !isSaving && liveSummary.isValid,
                onClick = {
                    val parsedEntryPrice = entryPriceText.toDoubleOrNull()
                    if (parsedEntryPrice == null || parsedEntryPrice <= 0.0) {
                        validationError = "Please enter a valid Entry Price."
                        return@Button
                    }
                    val normEntryDate = IstTimeEngine.normalizeDateString(entryDateText)
                    val normEntryTime = IstTimeEngine.normalizeTimeString(entryTimeText)
                    val entryIst = if (normEntryDate != null && normEntryTime != null) {
                        IstTimeEngine.parseIstDateTime(normEntryDate, normEntryTime)
                    } else null
                    if (entryIst == null) {
                        validationError = "Please enter a valid IST entry date (DD-MM-YYYY) and time (HH:MM:SS)."
                        return@Button
                    }
                    val normExitDate = IstTimeEngine.normalizeDateString(exitDateText) ?: entryIst.dateString
                    val normExitTime = IstTimeEngine.normalizeTimeString(exitTimeText) ?: entryIst.timeString
                    val exitIst = IstTimeEngine.parseIstDateTime(normExitDate, normExitTime) ?: entryIst

                    val resolvedTradeId = UUID.randomUUID().toString()
                    val durationSec = if (exitIst.epochMillis >= entryIst.epochMillis && !isOpenTrade) {
                        IstTimeEngine.calculateHoldingDurationSeconds(entryIst.epochMillis, exitIst.epochMillis)
                    } else 0L

                    val finalClassification = when {
                        effectiveExitInputs.isEmpty() && isOpenTrade -> TradeClassification.OPEN
                        effectiveExitInputs.isEmpty() -> TradeClassification.UNKNOWN
                        else -> liveSummary.classification
                    }
                    val finalStatus = finalClassification.strategyBucket() ?: TradeStatus.BREAKEVEN
                    val finalLifecycle = when (finalClassification) {
                        TradeClassification.OPEN -> if (liveSummary.totalClosedVolume > 0.0) TradeLifecycleStatus.PARTIALLY_CLOSED else TradeLifecycleStatus.OPEN
                        TradeClassification.BREAK_EVEN,
                        TradeClassification.PARTIAL_PROFIT_BREAK_EVEN -> TradeLifecycleStatus.BREAK_EVEN
                        TradeClassification.UNKNOWN -> TradeLifecycleStatus.OPEN
                        else -> TradeLifecycleStatus.CLOSED
                    }

                    val tradeToSave = Trade(
                        id = resolvedTradeId,
                        tradeCode = tradeCode.trim().ifBlank { nextTradeCode },
                        instrument = symbol.trim().ifBlank { settings.defaultInstrument },
                        strategyId = selectedStrategyId,
                        strategyName = strategyName.trim().ifBlank { "Trader Casa" },
                        timeframe = timeframe.trim().ifBlank { "M15" },
                        direction = direction.name,
                        status = finalStatus.name,
                        lifecycleStatus = finalLifecycle.name,
                        tradeClassification = finalClassification.name,
                        entryEpochMillis = entryIst.epochMillis,
                        exitEpochMillis = exitIst.epochMillis,
                        entryDateIst = entryIst.dateString,
                        entryTimeIst = entryIst.timeString,
                        exitDateIst = exitIst.dateString,
                        exitTimeIst = exitIst.timeString,
                        holdingDurationSeconds = durationSec,
                        overnightTrade = IstTimeEngine.isOvernightIst(entryIst.epochMillis, exitIst.epochMillis),
                        entryPrice = parsedEntryPrice,
                        exitPrice = liveSummary.weightedAverageExitPrice ?: exitVal ?: parsedEntryPrice,
                        stopLoss = slVal,
                        takeProfit = tpVal,
                        initialPositionSize = initLotsVal,
                        stopLossMovedToBe = slMovedToBe,
                        breakEvenSlPrice = beSlPriceText.toDoubleOrNull(),
                        trailingStopLoss = trailingSlText.toDoubleOrNull(),
                        riskAmount = riskAmtVal,
                        riskPercent = riskPercentText.toDoubleOrNull() ?: settings.defaultRiskPercent,
                        actualPnl = liveSummary.totalRealizedPnl,
                        grossRealizedPnl = liveSummary.grossRealizedPnl,
                        commission = commVal,
                        swap = swapVal,
                        otherCosts = otherCostsVal,
                        netRealizedPnl = liveSummary.totalRealizedPnl,
                        rMultiple = liveSummary.totalRealizedR,
                        netRMultiple = liveSummary.netRealizedR,
                        plannedRR = plannedRR ?: draft.extractedRiskReward ?: 0.0,
                        realizedRR = liveSummary.totalRealizedR,
                        sessionName = sessionCode,
                        entryReason = entryReason.trim(),
                        exitReason = exitReason.trim(),
                        marketConditions = marketConditions.trim(),
                        screenshotTimezoneConfirmed = timezoneConfirmed,
                        notes = notes.trim(),
                        mistakes = mistakes.trim(),
                        tradeQuality = setupQuality.trim().ifBlank { "A" },
                        emotionalState = emotionalState.trim().ifBlank { "Calm" },
                        ruleFollowed = ruleFollowed,
                        screenshotUri = draft.screenshots.firstOrNull()?.localPath,
                        exits = liveSummary.computedExits.map { it.copy(tradeId = resolvedTradeId) },
                        screenshots = draft.screenshots.map { it.copy(tradeId = resolvedTradeId) },
                        extractionRecords = draft.rawExtractionRecords.map { it.copy(tradeId = resolvedTradeId) },
                        createdAtMillis = System.currentTimeMillis(),
                        updatedAtMillis = System.currentTimeMillis(),
                    )
                    onConfirmSaveTrade(tradeToSave)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = tradingColors.gold,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .weight(0.65f)
                    .height(52.dp)
                    .testTag("confirm_save_review_trade_button"),
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (liveSummary.remainingVolume > 1e-6 || isOpenTrade) "Save Open Trade" else "Confirm & Save Trade")
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showEntryDatePicker) {
        IstDatePickerDialog(
            initialDateIst = IstTimeEngine.normalizeDateString(entryDateText) ?: nowIst.dateString,
            onConfirm = { picked ->
                entryDateText = IstTimeEngine.formatDateDdMmYyyy(picked)
                showEntryDatePicker = false
            },
            onDismiss = { showEntryDatePicker = false },
        )
    }
    if (showExitDatePicker) {
        IstDatePickerDialog(
            initialDateIst = IstTimeEngine.normalizeDateString(exitDateText) ?: nowIst.dateString,
            onConfirm = { picked ->
                exitDateText = IstTimeEngine.formatDateDdMmYyyy(picked)
                showExitDatePicker = false
            },
            onDismiss = { showExitDatePicker = false },
        )
    }
    if (showEntryTimePicker) {
        IstTimePickerDialog(
            title = "Entry Time (IST)",
            initialTimeText = entryTimeText,
            onConfirm = { picked ->
                entryTimeText = IstTimeEngine.formatTime24Hour(picked)
                val normDate = IstTimeEngine.normalizeDateString(entryDateText) ?: nowIst.dateString
                IstTimeEngine.parseIstDateTime(normDate, entryTimeText)?.let { comp ->
                    sessionCode = IstTimeEngine.detectSessionForIstMinute(comp.minuteOfDay, settings).code
                }
                showEntryTimePicker = false
            },
            onDismiss = { showEntryTimePicker = false },
        )
    }
    if (showExitTimePicker) {
        IstTimePickerDialog(
            title = "Exit Time (IST)",
            initialTimeText = exitTimeText.ifBlank { entryTimeText },
            onConfirm = { picked ->
                exitTimeText = IstTimeEngine.formatTime24Hour(picked)
                showExitTimePicker = false
            },
            onDismiss = { showExitTimePicker = false },
        )
    }
    if (zoomedImagePath != null) {
        val path = zoomedImagePath!!
        val model: Any = if (path.startsWith("/")) File(path) else path
        AlertDialog(
            onDismissRequest = { zoomedImagePath = null },
            title = { Text("Original Screenshot") },
            text = {
                AsyncImage(
                    model = model,
                    contentDescription = "Zoomed screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            },
            confirmButton = { TextButton(onClick = { zoomedImagePath = null }) { Text("Close") } },
        )
    }
}

private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)

private fun trimDec(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString()
    else String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
