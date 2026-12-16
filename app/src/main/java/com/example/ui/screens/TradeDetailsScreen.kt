package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.analytics.AchievedRrStatus
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.analytics.RiskRewardParser
import com.example.model.ScreenshotStage
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.ui.components.ErrorBanner
import com.example.ui.components.IstDatePickerDialog
import com.example.ui.components.IstTimePickerDialog
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import java.io.File
import java.util.Locale

@Composable
fun TradeDetailsScreen(
    trade: Trade?,
    settings: UserSettings,
    isDemoMode: Boolean,
    onBack: () -> Unit,
    onEditTrade: (Trade) -> Unit,
    onDeleteTrade: (Trade) -> Unit,
    onSavePartialExits: (Trade, List<PartialExitEngine.ExitInput>) -> Unit,
    onAttachScreenshots: (String, List<Uri>, ScreenshotStage) -> Unit,
    onDeleteScreenshot: (TradeScreenshot) -> Unit,
) {
    val tradingColors = LocalTradingColors.current

    if (trade == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Trade not found.", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onBack) { Text("Back to Trade History") }
        }
        return
    }

    val exitSummary = remember(trade) { PartialExitEngine.summarizeTrade(trade) }
    val resolvedRr = remember(trade) { RiskRewardParser.resolveTradeAchievedRr(trade) }
    var showAddExitDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var attachStage by remember { mutableStateOf(ScreenshotStage.RESULT) }
    var zoomedImagePath by remember { mutableStateOf<String?>(null) }

    val attachPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAttachScreenshots(trade.id, uris, attachStage)
        }
    }

    val outcomeColor = when (trade.statusEnum()) {
        TradeStatus.WIN -> tradingColors.profit
        TradeStatus.LOSS -> tradingColors.loss
        TradeStatus.BREAKEVEN -> tradingColors.breakeven
    }
    val outcomeContainer = when (trade.statusEnum()) {
        TradeStatus.WIN -> tradingColors.profitContainer
        TradeStatus.LOSS -> tradingColors.lossContainer
        TradeStatus.BREAKEVEN -> tradingColors.goldContainer
    }
    val dirColor = if (trade.directionEnum() == TradeDirection.BUY) tradingColors.profit else tradingColors.loss
    val dirContainer = if (trade.directionEnum() == TradeDirection.BUY) tradingColors.profitContainer else tradingColors.lossContainer

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Top navigation & primary actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("trade_details_back_button"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(
                        text = "${trade.tradeCode} · ${trade.instrument}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${trade.strategyName} · ${trade.timeframe} · ${trade.sessionName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row {
                IconButton(
                    onClick = { onEditTrade(trade) },
                    modifier = Modifier.testTag("trade_details_edit_button"),
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit trade", tint = tradingColors.gold)
                }
                if (!isDemoMode) {
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.testTag("trade_details_delete_button"),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete trade", tint = tradingColors.loss)
                    }
                }
            }
        }

        // Outcome & Lifecycle Summary Card
        val classification = trade.classificationEnum()
        val (clsColor, clsContainer) = classificationColors(classification, tradingColors)
        TerminalCard(borderColor = clsColor.copy(alpha = 0.45f)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(trade.directionEnum().label, dirColor, dirContainer)
                    StatusPill(classification.shortBadge, clsColor, clsContainer)
                    StatusPill(
                        text = trade.lifecycleStatusEnum().label.uppercase(Locale.US),
                        color = tradingColors.info,
                        containerColor = tradingColors.info.copy(alpha = 0.16f),
                    )
                    if (trade.stopLossMovedToBe) {
                        StatusPill(
                            text = "SL @ BE",
                            color = tradingColors.breakeven,
                            containerColor = tradingColors.goldContainer,
                        )
                    }
                    if (trade.trailingStopLoss != null) {
                        StatusPill(
                            text = "TRAILING SL",
                            color = tradingColors.info,
                            containerColor = tradingColors.info.copy(alpha = 0.16f),
                        )
                    }
                    if (trade.originalResultText.isNotBlank() && !trade.originalResultText.equals(trade.status, ignoreCase = true)) {
                        StatusPill(
                            text = "SRC ${trade.originalResultText.uppercase(Locale.US)}",
                            color = tradingColors.holographicBlue,
                            containerColor = tradingColors.holographicBlue.copy(alpha = 0.14f),
                        )
                    }
                    StatusPill(
                        text = "Grade ${trade.tradeQuality}",
                        color = tradingColors.gold,
                        containerColor = tradingColors.goldContainer,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Net Realized P&L", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (trade.hasMonetaryPnl) {
                            Text(
                                text = AnalyticsEngine.formatCurrency(trade.actualPnl, settings.defaultCurrency, showSign = true),
                                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                color = if (trade.actualPnl > 0.0) tradingColors.profit else if (trade.actualPnl < 0.0) tradingColors.loss else outcomeColor,
                            )
                        } else {
                            Text(
                                text = "Not Recorded",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Non-monetary R:R backtest record",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        if (trade.hasMonetaryPnl) {
                            Text("Realized R (Gross / Net)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val costsTotal = trade.totalTradingCosts()
                            val netRVal = if (costsTotal > 0.0) trade.effectiveNetR() else trade.rMultiple
                            Text(
                                text = if (costsTotal > 0.0) {
                                    "${AnalyticsEngine.formatR(trade.rMultiple)} / ${AnalyticsEngine.formatR(netRVal)}"
                                } else {
                                    AnalyticsEngine.formatR(trade.rMultiple)
                                },
                                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                color = if (trade.rMultiple > 0.0) tradingColors.profit else if (trade.rMultiple < 0.0) tradingColors.loss else outcomeColor,
                            )
                        } else {
                            Text("Achieved R:R", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = when (resolvedRr.status) {
                                    AchievedRrStatus.VALID -> AnalyticsEngine.formatRrRatio(resolvedRr.value)
                                    AchievedRrStatus.INVALID -> "Invalid ('${resolvedRr.rawText}')"
                                    AchievedRrStatus.MISSING -> "Missing"
                                },
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                                color = when (resolvedRr.status) {
                                    AchievedRrStatus.VALID -> if (resolvedRr.isOutlier) tradingColors.breakeven else tradingColors.profit
                                    AchievedRrStatus.INVALID -> tradingColors.loss
                                    AchievedRrStatus.MISSING -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }

                if (trade.totalTradingCosts() > 0.0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricMini("Gross P&L", AnalyticsEngine.formatCurrency(trade.effectiveGrossPnl(), settings.defaultCurrency, showSign = true))
                        MetricMini("Costs", "-${AnalyticsEngine.formatCurrency(trade.totalTradingCosts(), settings.defaultCurrency)}")
                        MetricMini("Comm/Swap", "${String.format(Locale.US, "%.2f", trade.commission)}/${String.format(Locale.US, "%.2f", trade.swap)}")
                    }
                }

                HorizontalDivider(color = tradingColors.cardBorder)

                // Key Execution Specs Grid
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricMini("Entry Price", if (trade.entryPrice > 0.0) String.format(Locale.US, "%.2f", trade.entryPrice) else "—")
                    MetricMini("Avg Exit", (exitSummary.weightedAverageExitPrice ?: trade.exitPrice).takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.2f", it) } ?: "—")
                    MetricMini("Stop Loss", trade.stopLoss?.let { String.format(Locale.US, "%.2f", it) } ?: "—")
                    MetricMini("Take Profit", trade.takeProfit?.let { String.format(Locale.US, "%.2f", it) } ?: "—")
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricMini(
                        "Entry (IST)",
                        "${IstTimeEngine.formatDateDdMmYyyy(trade.entryDateIst)} ${IstTimeEngine.formatTime24Hour(trade.entryTimeIst, trade.entryEpochMillis)}",
                    )
                    MetricMini(
                        "Exit (IST)",
                        if (trade.exitEpochMillis > 0L) {
                            "${IstTimeEngine.formatDateDdMmYyyy(trade.exitDateIst)} ${IstTimeEngine.formatTime24Hour(trade.exitTimeIst, trade.exitEpochMillis)}"
                        } else "OPEN",
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetricMini("Holding Duration", IstTimeEngine.formatDuration(trade.holdingDurationSeconds))
                    MetricMini(
                        "Initial Risk",
                        if (trade.hasMonetaryPnl || trade.riskAmount > 0.0) AnalyticsEngine.formatCurrency(trade.riskAmount, settings.defaultCurrency) else "—",
                    )
                    MetricMini(
                        "Planned / Achieved R:R",
                        "${if (trade.plannedRR > 0.0) AnalyticsEngine.formatRrRatio(trade.plannedRR) else "—"} / ${
                            when (resolvedRr.status) {
                                AchievedRrStatus.VALID -> AnalyticsEngine.formatRrRatio(resolvedRr.value)
                                AchievedRrStatus.INVALID -> "Invalid"
                                AchievedRrStatus.MISSING -> "—"
                            }
                        }",
                    )
                }
            }
        }

        // Partial Exit Lifecycle & Position Progress Card
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Partial Exit Ledger (${trade.exits.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Realized R = Sum(Closed Fraction × Individual Exit R)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!isDemoMode) {
                        Button(
                            onClick = { showAddExitDialog = true },
                            enabled = exitSummary.remainingVolume > 1e-6 || trade.exits.isEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tradingColors.gold,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier.testTag("add_partial_exit_button"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Exit")
                        }
                    }
                }

                // Closed vs Remaining Volume Bar
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Closed: ${String.format(Locale.US, "%.1f%%", exitSummary.closedPercentage)} (${trimVol(exitSummary.totalClosedVolume)} / ${trimVol(exitSummary.initialPositionSize)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = tradingColors.gold,
                        )
                        Text(
                            text = "Remaining: ${String.format(Locale.US, "%.1f%%", exitSummary.remainingPercentage)} (${trimVol(exitSummary.remainingVolume)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (exitSummary.closedPercentage / 100.0).toFloat().coerceIn(0f, 1f) },
                        color = tradingColors.gold,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }

                if (trade.exits.isEmpty()) {
                    Text(
                        text = "Single full exit recorded at ${String.format(Locale.US, "%.2f", trade.exitPrice)}. Tap 'Add Exit' to split this trade into tracked partial exits.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    trade.exits.sortedBy { it.sequenceOrder }.forEachIndexed { idx, ex ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, tradingColors.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "Exit #${idx + 1} · ${String.format(Locale.US, "%.0f%%", ex.closedFraction * 100.0)} (${trimVol(ex.closedVolume)}) @ ${String.format(Locale.US, "%.2f", ex.exitPrice)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (ex.isBreakEvenExit) {
                                            StatusPill("BE SL", tradingColors.breakeven, tradingColors.goldContainer)
                                        }
                                    }
                                    Text(
                                        text = "${IstTimeEngine.formatDateDdMmYyyy(ex.exitDateIst)} ${IstTimeEngine.formatTime24Hour(ex.exitTimeIst, ex.exitEpochMillis)} IST · ${ex.exitReason.ifBlank { "Partial Exit" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "Leg R: ${AnalyticsEngine.formatR(ex.individualExitR)}  ·  Weighted: ${AnalyticsEngine.formatR(ex.weightedRContribution)}  ·  P&L: ${AnalyticsEngine.formatCurrency(ex.realizedPnl, settings.defaultCurrency, showSign = true)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = if (ex.weightedRContribution >= 0.0) tradingColors.profit else tradingColors.loss,
                                    )
                                }
                                if (!isDemoMode) {
                                    IconButton(
                                        onClick = {
                                            val remaining = trade.exits
                                                .sortedBy { it.sequenceOrder }
                                                .filterIndexed { i, _ -> i != idx }
                                                .map { e ->
                                                    PartialExitEngine.ExitInput(
                                                        id = e.id,
                                                        closedVolume = e.closedVolume,
                                                        exitPrice = e.exitPrice,
                                                        exitEpochMillis = e.exitEpochMillis,
                                                        exitDateIst = e.exitDateIst,
                                                        exitTimeIst = e.exitTimeIst,
                                                        explicitIndividualR = e.individualExitR,
                                                        explicitRealizedPnl = e.realizedPnl,
                                                        exitType = e.exitType,
                                                        isBreakEvenExit = e.isBreakEvenExit,
                                                        exitReason = e.exitReason,
                                                        auditNote = e.auditNote,
                                                    )
                                                }
                                            onSavePartialExits(trade, remaining)
                                        },
                                        modifier = Modifier.testTag("delete_exit_$idx"),
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Delete exit #${idx + 1}", tint = tradingColors.loss, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Screenshots Gallery Card
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Trade Screenshots (${trade.screenshots.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (!isDemoMode) {
                        OutlinedButton(
                            onClick = {
                                attachPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("details_attach_screenshot_button"),
                        ) {
                            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Attach")
                        }
                    }
                }

                if (!isDemoMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            ScreenshotStage.SETUP,
                            ScreenshotStage.ENTRY,
                            ScreenshotStage.MANAGEMENT,
                            ScreenshotStage.PARTIAL_EXIT,
                            ScreenshotStage.FINAL_EXIT,
                            ScreenshotStage.RESULT,
                        ).forEach { stage ->
                            FilterChip(
                                selected = attachStage == stage,
                                onClick = { attachStage = stage },
                                label = { Text("Next: ${stage.label.replace(" Screenshot", "")}", style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }

                val shotsToRender = trade.screenshots.ifEmpty {
                    trade.screenshotUri?.takeIf { it.isNotBlank() }?.let { path ->
                        listOf(TradeScreenshot(id = "legacy", tradeId = trade.id, localPath = path, stage = ScreenshotStage.SETUP.name))
                    }.orEmpty()
                }

                if (shotsToRender.isEmpty()) {
                    Text(
                        text = "No screenshots attached yet. Tap 'Attach' to store Setup, Entry, Partial Exit, or Result charts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        shotsToRender.forEach { shot ->
                            val model: Any = if (shot.localPath.startsWith("/")) File(shot.localPath) else shot.localPath
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, tradingColors.cardBorder),
                            ) {
                                Box(modifier = Modifier.size(120.dp)) {
                                    AsyncImage(
                                        model = model,
                                        contentDescription = "Trade screenshot (${shot.stageEnum().label})",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clickable { zoomedImagePath = shot.localPath },
                                    )
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = shot.stageEnum().label,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                            maxLines = 1,
                                        )
                                    }
                                    if (!isDemoMode && shot.id != "legacy") {
                                        IconButton(
                                            onClick = { onDeleteScreenshot(shot) },
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(28.dp),
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "Remove screenshot", tint = tradingColors.loss, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Psychology, Rules & Journal Notes
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Journal & Psychology",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                DetailRow("Setup", trade.setupName.ifBlank { "—" })
                DetailRow("Rule Followed", if (trade.ruleFollowed) "Yes" else "No")
                DetailRow("Emotional State", trade.emotionalState.ifBlank { "—" })
                DetailRow("Entry Reason", trade.entryReason.ifBlank { "—" })
                DetailRow("Exit Reason", trade.exitReason.ifBlank { "—" })
                DetailRow("Mistakes / Lessons", trade.mistakes.ifBlank { "—" })
                DetailRow("Notes", trade.notes.ifBlank { "—" })
                if (trade.tags.isNotEmpty()) {
                    DetailRow("Tags", trade.tags.joinToString(", "))
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showAddExitDialog) {
        AddPartialExitDialog(
            trade = trade,
            remainingVolume = if (trade.exits.isEmpty()) trade.initialPositionSize else exitSummary.remainingVolume,
            settings = settings,
            onDismiss = { showAddExitDialog = false },
            onConfirmAdd = { newInput ->
                val existingInputs = trade.exits.sortedBy { it.sequenceOrder }.map { ex ->
                    PartialExitEngine.ExitInput(
                        id = ex.id,
                        closedVolume = ex.closedVolume,
                        exitPrice = ex.exitPrice,
                        exitEpochMillis = ex.exitEpochMillis,
                        exitDateIst = ex.exitDateIst,
                        exitTimeIst = ex.exitTimeIst,
                        explicitIndividualR = ex.individualExitR,
                        explicitRealizedPnl = ex.realizedPnl,
                        exitType = ex.exitType,
                        isBreakEvenExit = ex.isBreakEvenExit,
                        exitReason = ex.exitReason,
                        auditNote = ex.auditNote,
                    )
                }
                onSavePartialExits(trade, existingInputs + newInput)
                showAddExitDialog = false
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${trade.tradeCode}?") },
            text = { Text("This removes the trade, all its partial exit records, and its attached screenshots from the local database.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteTrade(trade)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tradingColors.loss),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (zoomedImagePath != null) {
        val viewerShots = trade.screenshots.ifEmpty {
            trade.screenshotUri?.takeIf { it.isNotBlank() }?.let { path ->
                listOf(TradeScreenshot(id = "legacy", tradeId = trade.id, localPath = path, stage = ScreenshotStage.SETUP.name))
            }.orEmpty()
        }
        val initialIdx = viewerShots.indexOfFirst { it.localPath == zoomedImagePath }.coerceAtLeast(0)
        com.example.ui.components.FullScreenScreenshotViewer(
            screenshots = viewerShots,
            initialIndex = initialIdx,
            title = "${trade.tradeCode} · Chart",
            onDismiss = { zoomedImagePath = null },
        )
    }
}

@Composable
private fun AddPartialExitDialog(
    trade: Trade,
    remainingVolume: Double,
    settings: UserSettings,
    onDismiss: () -> Unit,
    onConfirmAdd: (PartialExitEngine.ExitInput) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    var closedVolumeText by remember { mutableStateOf(trimVol((remainingVolume * 0.5).coerceAtLeast(0.01))) }
    var exitPriceText by remember { mutableStateOf(String.format(Locale.US, "%.2f", trade.exitPrice.takeIf { it > 0.0 } ?: trade.entryPrice)) }
    var exitDate by remember { mutableStateOf(trade.exitDateIst.ifBlank { trade.entryDateIst }) }
    var exitTime by remember { mutableStateOf(IstTimeEngine.formatStoredTime12Hour(trade.exitTimeIst)) }
    var exitReason by remember { mutableStateOf("1:1 Partial") }
    var isBreakEvenExit by remember { mutableStateOf(false) }
    var auditNote by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val volVal = closedVolumeText.toDoubleOrNull() ?: 0.0
    val priceVal = exitPriceText.toDoubleOrNull()
    val initVol = trade.initialPositionSize.coerceAtLeast(0.0001)
    val fraction = (volVal / initVol).coerceIn(0.0, 1.0)
    val indivR = if (priceVal != null) {
        PartialExitEngine.computeIndividualExitR(trade.directionEnum(), trade.entryPrice, trade.stopLoss, priceVal)
    } else null
    val weightedR = indivR?.let { it * fraction }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Partial Exit") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Remaining open volume: ${trimVol(remainingVolume)} of ${trimVol(initVol)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tradingColors.gold,
                )
                errorMsg?.let { ErrorBanner(message = it, onDismiss = { errorMsg = null }) }

                // Quick percentage buttons
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(25 to 0.25, 50 to 0.50, 100 to 1.0).forEach { (pct, mult) ->
                        OutlinedButton(
                            onClick = { closedVolumeText = trimVol(remainingVolume * mult) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("$pct%", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                OutlinedTextField(
                    value = closedVolumeText,
                    onValueChange = { closedVolumeText = it },
                    label = { Text("Closed Volume") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = exitPriceText,
                    onValueChange = { exitPriceText = it },
                    label = { Text("Exit Price") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = exitDate,
                        onValueChange = { exitDate = it },
                        label = { Text("Date (IST)") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showDatePicker = true }) {
                                Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick exit date", modifier = Modifier.size(18.dp))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = exitTime,
                        onValueChange = { exitTime = it },
                        label = { Text("Time (12h)") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showTimePicker = true }) {
                                Icon(Icons.Filled.Schedule, contentDescription = "Pick exit time", modifier = Modifier.size(18.dp))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("1:1 Partial", "TP Hit", "SL Hit", "BE SL Hit", "Manual Close").forEach { preset ->
                        FilterChip(
                            selected = exitReason == preset,
                            onClick = {
                                exitReason = preset
                                if (preset == "BE SL Hit") {
                                    isBreakEvenExit = true
                                    exitPriceText = String.format(Locale.US, "%.2f", trade.entryPrice)
                                }
                            },
                            label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Checkbox(
                        checked = isBreakEvenExit,
                        onCheckedChange = { checked ->
                            isBreakEvenExit = checked
                            if (checked) {
                                exitPriceText = String.format(Locale.US, "%.2f", trade.entryPrice)
                                if (exitReason == "1:1 Partial") exitReason = "BE SL Hit"
                            }
                        },
                    )
                    Text(
                        text = "Closed at Break Even SL (triggers Partial+BE rule if earlier partial profit was booked)",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }

                OutlinedTextField(
                    value = auditNote,
                    onValueChange = { auditNote = it },
                    label = { Text("Audit Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (indivR != null && weightedR != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = "Preview: ${String.format(Locale.US, "%.0f%%", fraction * 100.0)} × ${AnalyticsEngine.formatR(indivR)} = ${AnalyticsEngine.formatR(weightedR)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = if (weightedR >= 0.0) tradingColors.profit else tradingColors.loss,
                            )
                            if (trade.riskAmount > 0.0) {
                                Text(
                                    text = "Est. Leg P&L: ${AnalyticsEngine.formatCurrency(weightedR * trade.riskAmount, settings.defaultCurrency, showSign = true)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val v = closedVolumeText.toDoubleOrNull()
                    val p = exitPriceText.toDoubleOrNull()
                    if (v == null || v <= 0.0) {
                        errorMsg = "Closed volume must be greater than zero."
                        return@Button
                    }
                    if (v > remainingVolume + 1e-6) {
                        errorMsg = "Closed volume exceeds remaining open volume (${trimVol(remainingVolume)})."
                        return@Button
                    }
                    if (p == null || p <= 0.0) {
                        errorMsg = "Please enter a valid exit price."
                        return@Button
                    }
                    val normD = IstTimeEngine.normalizeDateString(exitDate)
                    val normT = IstTimeEngine.normalizeTimeString(exitTime)
                    val parsedIst = if (normD != null && normT != null) IstTimeEngine.parseIstDateTime(normD, normT) else null
                    if (parsedIst == null) {
                        errorMsg = "Enter a valid IST date and 12-hour AM/PM time."
                        return@Button
                    }
                    val input = PartialExitEngine.ExitInput(
                        closedVolume = v,
                        exitPrice = p,
                        exitEpochMillis = parsedIst.epochMillis,
                        exitDateIst = parsedIst.dateString,
                        exitTimeIst = parsedIst.timeString,
                        exitType = if (isBreakEvenExit) "BE_SL" else "PARTIAL",
                        isBreakEvenExit = isBreakEvenExit,
                        exitReason = exitReason.trim(),
                        auditNote = auditNote.trim(),
                    )
                    if (PartialExitEngine.isDuplicateExit(trade.exits, input)) {
                        errorMsg = "An identical partial exit at this timestamp and price already exists."
                        return@Button
                    }
                    onConfirmAdd(input)
                },
                modifier = Modifier.testTag("confirm_add_partial_exit_button"),
            ) { Text("Save Exit") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )

    if (showDatePicker) {
        IstDatePickerDialog(
            initialDateIst = exitDate,
            onConfirm = {
                exitDate = it
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }
    if (showTimePicker) {
        IstTimePickerDialog(
            title = "Partial Exit Time (IST)",
            initialTimeText = exitTime,
            onConfirm = {
                exitTime = it
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
        )
    }
}

@Composable
private fun MetricMini(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold))
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun trimVol(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString()
    else String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
