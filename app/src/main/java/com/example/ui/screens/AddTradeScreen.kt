package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.analytics.AchievedRrStatus
import com.example.analytics.IstTimeEngine
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.ui.components.ErrorBanner
import com.example.ui.components.IstDatePickerDialog
import com.example.ui.components.IstTimePickerDialog
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import java.util.Locale
import kotlin.math.abs

@Composable
fun AddTradeScreen(
    editingTrade: Trade?,
    nextTradeCode: String,
    strategies: List<Strategy>,
    settings: UserSettings,
    isSaving: Boolean,
    onSaveTrade: (Trade, Boolean, Boolean) -> Unit, // (trade, isEdit, addAnother)
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val tradingColors = LocalTradingColors.current
    val nowIst = remember { IstTimeEngine.nowIst() }
    val isEditMode = editingTrade != null

    // Form state initialized from editingTrade or clean defaults
    var tradeCode by remember(editingTrade) { mutableStateOf(editingTrade?.tradeCode ?: nextTradeCode) }
    var instrument by remember(editingTrade) { mutableStateOf(editingTrade?.instrument ?: settings.defaultInstrument) }
    var selectedStrategyId by remember(editingTrade) { mutableStateOf(editingTrade?.strategyId ?: strategies.firstOrNull()?.id.orEmpty()) }
    var strategyName by remember(editingTrade) {
        mutableStateOf(editingTrade?.strategyName ?: strategies.firstOrNull()?.name ?: "Trader Casa")
    }
    var setupName by remember(editingTrade) { mutableStateOf(editingTrade?.setupName ?: "") }
    var timeframe by remember(editingTrade) { mutableStateOf(editingTrade?.timeframe ?: "M15") }
    var initialPositionSize by remember(editingTrade) { mutableStateOf((editingTrade?.initialPositionSize ?: 1.0).toString()) }
    var direction by remember(editingTrade) { mutableStateOf(editingTrade?.directionEnum() ?: TradeDirection.BUY) }
    var status by remember(editingTrade) { mutableStateOf(editingTrade?.statusEnum() ?: TradeStatus.WIN) }

    // Exact IST entry & exit timestamps displayed in 12-hour AM/PM format
    var entryDateIst by remember(editingTrade) {
        mutableStateOf(editingTrade?.entryDateIst?.ifBlank { nowIst.dateString } ?: nowIst.dateString)
    }
    var entryTimeIst by remember(editingTrade) {
        mutableStateOf(
            editingTrade?.let { IstTimeEngine.formatStoredTime12Hour(it.entryTimeIst, it.entryEpochMillis) }
                ?: "01:00 PM"
        )
    }
    var exitDateIst by remember(editingTrade) {
        mutableStateOf(editingTrade?.exitDateIst?.ifBlank { nowIst.dateString } ?: nowIst.dateString)
    }
    var exitTimeIst by remember(editingTrade) {
        mutableStateOf(
            editingTrade?.let { IstTimeEngine.formatStoredTime12Hour(it.exitTimeIst, it.exitEpochMillis) }
                ?: "02:30 PM"
        )
    }

    var showEntryDatePicker by remember { mutableStateOf(false) }
    var showEntryTimePicker by remember { mutableStateOf(false) }
    var showExitDatePicker by remember { mutableStateOf(false) }
    var showExitTimePicker by remember { mutableStateOf(false) }

    // Price levels
    var entryPrice by remember(editingTrade) { mutableStateOf(editingTrade?.entryPrice?.takeIf { it > 0 }?.toString() ?: "") }
    var exitPrice by remember(editingTrade) { mutableStateOf(editingTrade?.exitPrice?.takeIf { it > 0 }?.toString() ?: "") }
    var stopLoss by remember(editingTrade) { mutableStateOf(editingTrade?.stopLoss?.toString() ?: "") }
    var takeProfit by remember(editingTrade) { mutableStateOf(editingTrade?.takeProfit?.toString() ?: "") }
    var mfe by remember(editingTrade) { mutableStateOf(editingTrade?.mfe?.toString() ?: "") }
    var mae by remember(editingTrade) { mutableStateOf(editingTrade?.mae?.toString() ?: "") }

    // Risk & Reward
    val defaultRiskAmt = remember(settings) { settings.initialBalance * (settings.defaultRiskPercent / 100.0) }
    var riskAmount by remember(editingTrade) {
        mutableStateOf(
            editingTrade?.riskAmount?.toString() ?: String.format(Locale.US, "%.2f", defaultRiskAmt)
        )
    }
    var riskPercent by remember(editingTrade) {
        mutableStateOf(editingTrade?.riskPercent?.toString() ?: settings.defaultRiskPercent.toString())
    }
    var rewardAmount by remember(editingTrade) { mutableStateOf(editingTrade?.rewardAmount?.toString() ?: "") }
    var actualPnl by remember(editingTrade) {
        mutableStateOf(
            when {
                editingTrade == null -> ""
                !editingTrade.hasMonetaryPnl && editingTrade.actualPnl == 0.0 -> ""
                else -> editingTrade.actualPnl.toString()
            }
        )
    }
    var rMultiple by remember(editingTrade) {
        mutableStateOf(
            when {
                editingTrade == null -> ""
                !editingTrade.hasMonetaryPnl && editingTrade.rMultiple == 0.0 -> ""
                else -> editingTrade.rMultiple.toString()
            }
        )
    }
    var plannedRR by remember(editingTrade) { mutableStateOf(editingTrade?.plannedRR?.toString() ?: "2.0") }
    var realizedRR by remember(editingTrade) {
        mutableStateOf(
            when {
                editingTrade == null -> ""
                editingTrade.achievedRrStatus == AchievedRrStatus.INVALID.name ||
                    editingTrade.achievedRrStatus == AchievedRrStatus.MISSING.name -> ""
                editingTrade.achievedRrValue != null && editingTrade.achievedRrValue > 0.0 -> editingTrade.achievedRrValue.toString()
                editingTrade.realizedRR > 0.0 -> editingTrade.realizedRR.toString()
                else -> ""
            }
        )
    }

    // Additional Info
    var sessionKey by remember(editingTrade) {
        mutableStateOf(
            if (editingTrade != null) SessionKey.fromString(editingTrade.sessionName)
            else IstTimeEngine.detectSessionForIstMinute(780, settings)
        )
    }
    var autoDetectSession by remember(editingTrade) { mutableStateOf(editingTrade == null) }
    var entryReason by remember(editingTrade) { mutableStateOf(editingTrade?.entryReason ?: "") }
    var exitReason by remember(editingTrade) { mutableStateOf(editingTrade?.exitReason ?: "") }
    var notes by remember(editingTrade) { mutableStateOf(editingTrade?.notes ?: "") }
    var mistakes by remember(editingTrade) { mutableStateOf(editingTrade?.mistakes ?: "") }
    var tradeQuality by remember(editingTrade) { mutableStateOf(editingTrade?.tradeQuality ?: "A") }
    var emotionalState by remember(editingTrade) { mutableStateOf(editingTrade?.emotionalState ?: "Calm") }
    var ruleFollowed by remember(editingTrade) { mutableStateOf(editingTrade?.ruleFollowed ?: true) }
    var tagsText by remember(editingTrade) { mutableStateOf(editingTrade?.tags?.joinToString(", ") ?: "") }
    var screenshotUri by remember(editingTrade) { mutableStateOf(editingTrade?.screenshotUri) }

    var validationError by remember { mutableStateOf<String?>(null) }
    var showStrategyDropdown by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            } catch (_: Exception) {
                // Non-persistable URI still works for current session
            }
            screenshotUri = uri.toString()
        }
    }

    // Live IST time parsing & holding duration calculation
    val parsedEntry = remember(entryDateIst, entryTimeIst) {
        IstTimeEngine.parseIstDateTime(entryDateIst, entryTimeIst)
    }
    val parsedExit = remember(exitDateIst, exitTimeIst) {
        IstTimeEngine.parseIstDateTime(exitDateIst, exitTimeIst)
    }
    val holdingSeconds = remember(parsedEntry, parsedExit) {
        if (parsedEntry != null && parsedExit != null) {
            IstTimeEngine.calculateHoldingDurationSeconds(parsedEntry.epochMillis, parsedExit.epochMillis)
        } else -1L
    }
    val isOvernight = remember(parsedEntry, parsedExit) {
        parsedEntry != null && parsedExit != null &&
            IstTimeEngine.isOvernightIst(parsedEntry.epochMillis, parsedExit.epochMillis)
    }

    LaunchedEffect(parsedEntry, autoDetectSession) {
        if (autoDetectSession && parsedEntry != null) {
            sessionKey = IstTimeEngine.detectSessionForIstMinute(parsedEntry.minuteOfDay, settings)
        }
    }

    fun autoEstimateFromPrices() {
        val ep = entryPrice.toDoubleOrNull() ?: return
        val xp = exitPrice.toDoubleOrNull() ?: return
        val sl = stopLoss.toDoubleOrNull()
        val tp = takeProfit.toDoubleOrNull()
        val mult = settings.contractMultiplier.coerceAtLeast(0.0001)
        val priceDelta = if (direction == TradeDirection.BUY) xp - ep else ep - xp
        val estPnl = priceDelta * mult
        actualPnl = String.format(Locale.US, "%.2f", estPnl)

        val riskVal = riskAmount.toDoubleOrNull()?.takeIf { it > 0.0 }
            ?: sl?.let { abs(ep - it) * mult }?.takeIf { it > 0.0 }

        if (riskVal != null && riskVal > 0.0) {
            val estR = estPnl / riskVal
            rMultiple = String.format(Locale.US, "%.2f", estR)
            realizedRR = String.format(Locale.US, "%.2f", estR)
        }
        if (sl != null && tp != null) {
            val slDist = abs(ep - sl)
            val tpDist = abs(tp - ep)
            if (slDist > 0.0) {
                plannedRR = String.format(Locale.US, "%.2f", tpDist / slDist)
                val rAmt = riskAmount.toDoubleOrNull() ?: (slDist * mult)
                rewardAmount = String.format(Locale.US, "%.2f", rAmt * (tpDist / slDist))
            }
        }
        status = when {
            estPnl > 0.0 -> TradeStatus.WIN
            estPnl < 0.0 -> TradeStatus.LOSS
            else -> TradeStatus.BREAKEVEN
        }
    }

    fun buildAndValidateTrade(): Trade? {
        if (strategyName.isBlank()) {
            validationError = "Strategy name is required."
            return null
        }
        if (instrument.isBlank()) {
            validationError = "Trading instrument (e.g. XAUUSD) is required."
            return null
        }
        val eIst = IstTimeEngine.parseIstDateTime(entryDateIst, entryTimeIst)
        if (eIst == null) {
            validationError = "Invalid IST Entry Date (yyyy-MM-dd) or Time (hh:mm AM/PM, e.g., 09:05 AM)."
            return null
        }
        val xIst = IstTimeEngine.parseIstDateTime(exitDateIst, exitTimeIst)
        if (xIst == null) {
            validationError = "Invalid IST Exit Date (yyyy-MM-dd) or Time (hh:mm AM/PM, e.g., 02:45 PM)."
            return null
        }
        if (xIst.epochMillis < eIst.epochMillis) {
            validationError = "Exit timestamp (${xIst.dateString} ${xIst.time12Hour} IST) cannot be earlier than entry timestamp."
            return null
        }
        val isNonMonetaryEdit = editingTrade != null && !editingTrade.hasMonetaryPnl
        val epParsed = entryPrice.toDoubleOrNull()
        val xpParsed = exitPrice.toDoubleOrNull()
        if (isNonMonetaryEdit) {
            if ((epParsed != null && epParsed < 0.0) || (xpParsed != null && xpParsed < 0.0)) {
                validationError = "Entry Price and Exit Price cannot be negative."
                return null
            }
        } else if (epParsed == null || epParsed < 0.0 || xpParsed == null || xpParsed < 0.0) {
            validationError = "Valid non-negative Entry Price and Exit Price are required."
            return null
        }
        val ep = epParsed ?: 0.0
        val xp = xpParsed ?: 0.0

        val pnlParsed = actualPnl.toDoubleOrNull()
        if (pnlParsed == null && !isNonMonetaryEdit) {
            validationError = "Actual P&L ($) is required (enter 0 for breakeven)."
            return null
        }
        val resolvedHasMonetaryPnl = if (isNonMonetaryEdit) {
            pnlParsed != null && actualPnl.trim().isNotEmpty()
        } else {
            true
        }
        val pnl = pnlParsed ?: 0.0

        val riskAmt = riskAmount.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val riskPct = riskPercent.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
        val explicitRealizedRr = realizedRR.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        val rMult = rMultiple.toDoubleOrNull()
            ?: if (resolvedHasMonetaryPnl && riskAmt > 0.0) pnl / riskAmt else (explicitRealizedRr ?: 0.0)
        val pRR = plannedRR.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
        val rRR = explicitRealizedRr ?: realizedRR.toDoubleOrNull() ?: rMult
        val rewAmt = rewardAmount.toDoubleOrNull()?.coerceAtLeast(0.0) ?: (riskAmt * pRR)

        val newAchievedStatus: String?
        val newAchievedValue: Double?
        val newAchievedRaw: String
        val newNetRValue: Double?
        when {
            explicitRealizedRr != null -> {
                newAchievedStatus = AchievedRrStatus.VALID.name
                newAchievedValue = explicitRealizedRr
                newAchievedRaw = String.format(Locale.US, "1:%.2f", explicitRealizedRr)
                newNetRValue = if (editingTrade?.netRValue != null) explicitRealizedRr else editingTrade?.netRValue
            }
            editingTrade != null && editingTrade.achievedRrStatus == AchievedRrStatus.INVALID.name && realizedRR.isBlank() -> {
                newAchievedStatus = AchievedRrStatus.INVALID.name
                newAchievedValue = null
                newAchievedRaw = editingTrade.achievedRrRaw
                newNetRValue = editingTrade.netRValue
            }
            editingTrade != null && editingTrade.achievedRrStatus == AchievedRrStatus.MISSING.name && realizedRR.isBlank() -> {
                newAchievedStatus = AchievedRrStatus.MISSING.name
                newAchievedValue = null
                newAchievedRaw = editingTrade.achievedRrRaw
                newNetRValue = editingTrade.netRValue
            }
            rRR > 0.0 -> {
                newAchievedStatus = AchievedRrStatus.VALID.name
                newAchievedValue = rRR
                newAchievedRaw = String.format(Locale.US, "1:%.2f", rRR)
                newNetRValue = editingTrade?.netRValue
            }
            else -> {
                newAchievedStatus = if (resolvedHasMonetaryPnl) null else AchievedRrStatus.MISSING.name
                newAchievedValue = null
                newAchievedRaw = ""
                newNetRValue = editingTrade?.netRValue
            }
        }

        validationError = null
        val durationSec = IstTimeEngine.calculateHoldingDurationSeconds(eIst.epochMillis, xIst.epochMillis)
        val overnight = IstTimeEngine.isOvernightIst(eIst.epochMillis, xIst.epochMillis)
        val parsedTags = tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() }.take(15)

        val initVol = initialPositionSize.toDoubleOrNull()?.coerceAtLeast(0.0001) ?: 1.0
        val lifecycle = when {
            editingTrade != null && editingTrade.exits.isNotEmpty() -> editingTrade.lifecycleStatus
            status == TradeStatus.BREAKEVEN -> com.example.model.TradeLifecycleStatus.BREAK_EVEN.name
            else -> com.example.model.TradeLifecycleStatus.CLOSED.name
        }

        return Trade(
            id = editingTrade?.id.orEmpty(),
            tradeCode = tradeCode.trim().ifBlank { nextTradeCode },
            instrument = instrument.trim().uppercase(Locale.US),
            strategyId = selectedStrategyId,
            strategyName = strategyName.trim(),
            setupName = setupName.trim(),
            timeframe = timeframe.trim().ifBlank { "M15" },
            direction = direction.name,
            status = status.name,
            lifecycleStatus = lifecycle,
            entryEpochMillis = eIst.epochMillis,
            exitEpochMillis = xIst.epochMillis,
            entryDateIst = eIst.dateString,
            entryTimeIst = eIst.timeString,
            exitDateIst = xIst.dateString,
            exitTimeIst = xIst.timeString,
            holdingDurationSeconds = durationSec,
            overnightTrade = overnight,
            entryPrice = ep,
            exitPrice = xp,
            stopLoss = stopLoss.toDoubleOrNull(),
            takeProfit = takeProfit.toDoubleOrNull(),
            initialPositionSize = initVol,
            mfe = mfe.toDoubleOrNull(),
            mae = mae.toDoubleOrNull(),
            riskAmount = riskAmt,
            riskPercent = riskPct,
            rewardAmount = rewAmt,
            actualPnl = pnl,
            rMultiple = rMult,
            plannedRR = pRR,
            realizedRR = rRR,
            achievedRrRaw = newAchievedRaw,
            achievedRrValue = newAchievedValue,
            achievedRrStatus = newAchievedStatus.orEmpty(),
            netRValue = newNetRValue,
            hasMonetaryPnl = resolvedHasMonetaryPnl,
            originalResultText = editingTrade?.originalResultText.orEmpty(),
            importBatchId = editingTrade?.importBatchId.orEmpty(),
            tradeClassification = editingTrade?.tradeClassification.orEmpty(),
            commission = editingTrade?.commission ?: 0.0,
            swap = editingTrade?.swap ?: 0.0,
            otherCosts = editingTrade?.otherCosts ?: 0.0,
            grossRealizedPnl = editingTrade?.grossRealizedPnl,
            netRealizedPnl = editingTrade?.netRealizedPnl,
            netRMultiple = editingTrade?.netRMultiple,
            stopLossMovedToBe = editingTrade?.stopLossMovedToBe ?: false,
            breakEvenSlPrice = editingTrade?.breakEvenSlPrice,
            trailingStopLoss = editingTrade?.trailingStopLoss,
            marketConditions = editingTrade?.marketConditions.orEmpty(),
            screenshotTimezoneConfirmed = editingTrade?.screenshotTimezoneConfirmed ?: true,
            sessionName = sessionKey.code,
            entryReason = entryReason.trim(),
            exitReason = exitReason.trim(),
            notes = notes.trim(),
            mistakes = mistakes.trim(),
            tradeQuality = tradeQuality,
            emotionalState = emotionalState,
            ruleFollowed = ruleFollowed,
            screenshotUri = screenshotUri,
            tags = parsedTags,
            exits = editingTrade?.exits.orEmpty(),
            screenshots = editingTrade?.screenshots.orEmpty(),
            extractionRecords = editingTrade?.extractionRecords.orEmpty(),
            tradeNoteItems = editingTrade?.tradeNoteItems.orEmpty(),
        )
    }

    fun resetForAnother() {
        setupName = ""
        entryPrice = ""
        exitPrice = ""
        stopLoss = ""
        takeProfit = ""
        mfe = ""
        mae = ""
        actualPnl = ""
        rMultiple = ""
        realizedRR = ""
        entryReason = ""
        exitReason = ""
        notes = ""
        screenshotUri = null
        validationError = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("add_trade_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = if (isEditMode) "Edit Trade ${editingTrade?.tradeCode}" else "Log Backtest Trade",
            subtitle = "Manual Trader Casa XAUUSD entry · All times stored in Asia/Kolkata (IST)",
        )

        if (validationError != null) {
            ErrorBanner(message = validationError!!, onDismiss = { validationError = null })
        }

        // 1. Basic Information
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Basic Information", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = tradeCode,
                    onValueChange = { tradeCode = it },
                    label = { Text("Trade ID") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = instrument,
                    onValueChange = { instrument = it },
                    label = { Text("Instrument") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = strategyName,
                    onValueChange = {
                        strategyName = it
                        selectedStrategyId = strategies.firstOrNull { s -> s.name.equals(it, ignoreCase = true) }?.id.orEmpty()
                    },
                    label = { Text("Strategy Name *") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("strategy_name_input"),
                )
                if (strategies.isNotEmpty()) {
                    OutlinedButton(onClick = { showStrategyDropdown = true }) {
                        Text("Pick")
                    }
                    DropdownMenu(expanded = showStrategyDropdown, onDismissRequest = { showStrategyDropdown = false }) {
                        strategies.forEach { strat ->
                            DropdownMenuItem(
                                text = { Text(strat.name) },
                                onClick = {
                                    strategyName = strat.name
                                    selectedStrategyId = strat.id
                                    riskPercent = strat.defaultRiskPercent.toString()
                                    plannedRR = strat.defaultPlannedRR.toString()
                                    showStrategyDropdown = false
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = setupName,
                    onValueChange = { setupName = it },
                    label = { Text("Setup Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = timeframe,
                    onValueChange = { timeframe = it.uppercase(Locale.US) },
                    label = { Text("Timeframe") },
                    singleLine = true,
                    modifier = Modifier.width(104.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            DecimalField(
                label = "Initial Position Size (e.g., 1.0 lot)",
                value = initialPositionSize,
                onValueChange = { initialPositionSize = it },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))

            Text("Direction & Result", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TradeDirection.entries.forEach { dir ->
                    FilterChip(
                        selected = direction == dir,
                        onClick = { direction = dir },
                        label = { Text(dir.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = if (dir == TradeDirection.BUY) tradingColors.profitContainer else tradingColors.lossContainer,
                            selectedLabelColor = if (dir == TradeDirection.BUY) tradingColors.profit else tradingColors.loss,
                        ),
                    )
                }
                Spacer(Modifier.width(8.dp))
                TradeStatus.entries.forEach { st ->
                    val selColor = when (st) {
                        TradeStatus.WIN -> tradingColors.profit
                        TradeStatus.LOSS -> tradingColors.loss
                        TradeStatus.BREAKEVEN -> tradingColors.breakeven
                    }
                    FilterChip(
                        selected = status == st,
                        onClick = { status = st },
                        label = { Text(st.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = selColor.copy(alpha = 0.2f),
                            selectedLabelColor = selColor,
                        ),
                    )
                }
            }
        }

        // 2. Exact IST Time Tracking (12-Hour AM/PM)
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Exact Time Tracking (IST · 12h AM/PM)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
                if (isOvernight) {
                    StatusPill("OVERNIGHT", tradingColors.info, tradingColors.info.copy(alpha = 0.16f))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = entryDateIst,
                    onValueChange = { entryDateIst = it },
                    label = { Text("Entry Date") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { showEntryDatePicker = true },
                            modifier = Modifier.testTag("entry_date_picker_button"),
                        ) {
                            Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick entry date", tint = tradingColors.gold)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("entry_date_input"),
                )
                OutlinedTextField(
                    value = entryTimeIst,
                    onValueChange = { entryTimeIst = it },
                    label = { Text("Entry Time (AM/PM)") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { showEntryTimePicker = true },
                            modifier = Modifier.testTag("entry_time_picker_button"),
                        ) {
                            Icon(Icons.Filled.AccessTime, contentDescription = "Pick entry time", tint = tradingColors.gold)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("entry_time_input"),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = exitDateIst,
                    onValueChange = { exitDateIst = it },
                    label = { Text("Exit Date") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { showExitDatePicker = true },
                            modifier = Modifier.testTag("exit_date_picker_button"),
                        ) {
                            Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick exit date", tint = tradingColors.gold)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("exit_date_input"),
                )
                OutlinedTextField(
                    value = exitTimeIst,
                    onValueChange = { exitTimeIst = it },
                    label = { Text("Exit Time (AM/PM)") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { showExitTimePicker = true },
                            modifier = Modifier.testTag("exit_time_picker_button"),
                        ) {
                            Icon(Icons.Filled.AccessTime, contentDescription = "Pick exit time", tint = tradingColors.gold)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("exit_time_input"),
                )
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Computed Holding Duration", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (holdingSeconds >= 0) IstTimeEngine.formatDuration(holdingSeconds) else "Invalid (Exit < Entry)",
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
                            color = if (holdingSeconds >= 0) tradingColors.gold else tradingColors.loss,
                        )
                    }
                    if (parsedEntry != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Entry Day & Time (IST)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isOvernight) {
                                    Icon(Icons.Filled.NightsStay, contentDescription = null, tint = tradingColors.info, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    text = "${IstTimeEngine.weekdayShort(parsedEntry.dayOfWeekMon1)} · ${parsedEntry.time12Hour} IST",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showEntryDatePicker) {
            IstDatePickerDialog(
                initialDateIst = entryDateIst,
                onConfirm = { picked ->
                    entryDateIst = picked
                    showEntryDatePicker = false
                },
                onDismiss = { showEntryDatePicker = false },
            )
        }
        if (showEntryTimePicker) {
            IstTimePickerDialog(
                title = "Select Entry Time",
                initialTimeText = entryTimeIst,
                onConfirm = { picked ->
                    entryTimeIst = picked
                    showEntryTimePicker = false
                },
                onDismiss = { showEntryTimePicker = false },
            )
        }
        if (showExitDatePicker) {
            IstDatePickerDialog(
                initialDateIst = exitDateIst,
                onConfirm = { picked ->
                    exitDateIst = picked
                    showExitDatePicker = false
                },
                onDismiss = { showExitDatePicker = false },
            )
        }
        if (showExitTimePicker) {
            IstTimePickerDialog(
                title = "Select Exit Time",
                initialTimeText = exitTimeIst,
                onConfirm = { picked ->
                    exitTimeIst = picked
                    showExitTimePicker = false
                },
                onDismiss = { showExitTimePicker = false },
            )
        }

        // 3. Price Information
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Price Levels (XAUUSD)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
                TextButton(onClick = { autoEstimateFromPrices() }) {
                    Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Auto-Calc (×${settings.contractMultiplier})")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val nonMonetaryEdit = editingTrade != null && !editingTrade.hasMonetaryPnl
                DecimalField(
                    if (nonMonetaryEdit) "Entry Price" else "Entry Price *",
                    entryPrice,
                    { entryPrice = it },
                    Modifier.weight(1f).testTag("entry_price_input"),
                )
                DecimalField(
                    if (nonMonetaryEdit) "Exit Price" else "Exit Price *",
                    exitPrice,
                    { exitPrice = it },
                    Modifier.weight(1f).testTag("exit_price_input"),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DecimalField("Stop Loss", stopLoss, { stopLoss = it }, Modifier.weight(1f))
                DecimalField("Take Profit", takeProfit, { takeProfit = it }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DecimalField("MFE (Optional)", mfe, { mfe = it }, Modifier.weight(1f))
                DecimalField("MAE (Optional)", mae, { mae = it }, Modifier.weight(1f))
            }
        }

        // 4. Risk & Reward (Full Manual Override)
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Risk & Reward (Manual Override Supported)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            if (editingTrade != null && editingTrade.achievedRrStatus == AchievedRrStatus.INVALID.name && realizedRR.isBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Imported R:R raw text: '${editingTrade.achievedRrRaw}' (INVALID) — enter a valid numeric Realized R:R below to fix, or leave blank to preserve the raw record.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tradingColors.loss,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val pnlLabel = if (editingTrade != null && !editingTrade.hasMonetaryPnl) {
                    "Actual P&L (${settings.defaultCurrency}, optional)"
                } else {
                    "Actual P&L (${settings.defaultCurrency}) *"
                }
                DecimalField(pnlLabel, actualPnl, { actualPnl = it }, Modifier.weight(1f).testTag("actual_pnl_input"))
                DecimalField("Result (R-Multiple)", rMultiple, { rMultiple = it }, Modifier.weight(1f).testTag("r_multiple_input"))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DecimalField("Risk Amount", riskAmount, { riskAmount = it }, Modifier.weight(1f))
                DecimalField("Risk %", riskPercent, { riskPercent = it }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DecimalField("Planned R:R", plannedRR, { plannedRR = it }, Modifier.weight(1f))
                DecimalField("Realized R:R", realizedRR, { realizedRR = it }, Modifier.weight(1f))
                DecimalField("Reward Amt", rewardAmount, { rewardAmount = it }, Modifier.weight(1f))
            }
        }

        // 5. Session, Journal Notes, Screenshot & Tags
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Session & Journal Context", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SessionKey.entries.forEach { sk ->
                    FilterChip(
                        selected = sessionKey == sk,
                        onClick = {
                            autoDetectSession = false
                            sessionKey = sk
                        },
                        label = {
                            Text(
                                when (sk) {
                                    SessionKey.ASIA -> "Asia"
                                    SessionKey.LONDON -> "London"
                                    SessionKey.NEW_YORK -> "NY"
                                    SessionKey.CUSTOM -> "Custom"
                                },
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = entryReason,
                onValueChange = { entryReason = it },
                label = { Text("Entry Reason") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = exitReason,
                onValueChange = { exitReason = it },
                label = { Text("Exit Reason") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Trade Notes") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = mistakes,
                onValueChange = { mistakes = it },
                label = { Text("Mistakes / Lessons Learned") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 1,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = tradeQuality,
                    onValueChange = { tradeQuality = it },
                    label = { Text("Quality (A+/A/B/C)") },
                    singleLine = true,
                    modifier = Modifier.weight(0.45f),
                )
                OutlinedTextField(
                    value = emotionalState,
                    onValueChange = { emotionalState = it },
                    label = { Text("Emotional State") },
                    singleLine = true,
                    modifier = Modifier.weight(0.55f),
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text("Tags (comma separated, e.g., fvg, sweep, news)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Trading Plan Rule Followed?", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (ruleFollowed) "Yes — Executed per checklist" else "No — Rule deviation",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ruleFollowed) tradingColors.profit else tradingColors.loss,
                    )
                }
                Switch(checked = ruleFollowed, onCheckedChange = { ruleFollowed = it })
            }

            Spacer(Modifier.height(10.dp))

            // Optional Screenshot Upload via Zero-Permission Android Photo Picker
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (screenshotUri == null) "Attach Chart Screenshot" else "Change Screenshot")
                }
                if (screenshotUri != null) {
                    IconButton(onClick = { screenshotUri = null }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove screenshot", tint = tradingColors.loss)
                    }
                }
            }
            if (!screenshotUri.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, tradingColors.cardBorder),
                ) {
                    AsyncImage(
                        model = screenshotUri,
                        contentDescription = "Attached trade chart screenshot",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }
            }
        }

        // Action Buttons: Save Trade / Save & Add Another / Cancel
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = {
                    val trade = buildAndValidateTrade() ?: return@Button
                    onSaveTrade(trade, isEditMode, false)
                },
                enabled = !isSaving,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("save_trade_button"),
            ) {
                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isEditMode) "Update Trade" else "Save Trade")
            }
            if (!isEditMode) {
                OutlinedButton(
                    onClick = {
                        val trade = buildAndValidateTrade() ?: return@OutlinedButton
                        onSaveTrade(trade, false, true)
                        resetForAnother()
                    },
                    enabled = !isSaving,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_and_add_another_button"),
                ) {
                    Text("Save & Add Another")
                }
            }
        }
        TextButton(
            onClick = onCancel,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("Cancel")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DecimalField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw ->
            if (raw.isEmpty() || raw == "-" || raw == "." || raw == "-." || raw.matches(Regex("^-?\\d*\\.?\\d*$"))) {
                onValueChange(raw)
            }
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}
