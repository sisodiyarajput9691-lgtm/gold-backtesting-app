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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import com.example.ai.FieldSource
import com.example.ai.ScreenshotReviewDraft
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.model.ScreenshotStage
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import com.example.ui.components.ErrorBanner
import com.example.ui.components.IstDatePickerDialog
import com.example.ui.components.IstTimePickerDialog
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import java.io.File
import java.util.Locale
import kotlin.math.abs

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
            Text("No screenshot draft active.", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onCancel) { Text("Back to Analyzer") }
        }
        return
    }

    val nowIst = remember { IstTimeEngine.nowIst() }
    val defaultStrategy = remember(strategies, lastStrategyName) {
        strategies.firstOrNull { it.name.equals(lastStrategyName, ignoreCase = true) }?.name
            ?: strategies.firstOrNull()?.name
            ?: "Trader Casa"
    }

    var isEditFocused by remember { mutableStateOf(true) }
    var tradeCode by remember { mutableStateOf(nextTradeCode) }
    var instrument by remember { mutableStateOf(draft.symbol ?: settings.defaultInstrument.ifBlank { "XAUUSD" }) }
    var strategyName by remember { mutableStateOf(draft.strategyName ?: defaultStrategy) }
    var setupName by remember { mutableStateOf("") }
    var timeframe by remember { mutableStateOf(draft.timeframe ?: "M15") }
    var direction by remember { mutableStateOf(draft.direction ?: TradeDirection.BUY) }
    var entryDate by remember { mutableStateOf(draft.tradeDateIst ?: nowIst.dateString) }
    var entryTime by remember {
        mutableStateOf(
            draft.entryTimeIst?.let { IstTimeEngine.formatStoredTime12Hour(it) }
                ?: IstTimeEngine.formatTime12Hour(nowIst.hour, nowIst.minute)
        )
    }
    var exitDate by remember { mutableStateOf(draft.exitDateIst ?: draft.tradeDateIst ?: nowIst.dateString) }
    var exitTime by remember {
        mutableStateOf(
            draft.exitTimeIst?.let { IstTimeEngine.formatStoredTime12Hour(it) }
                ?: IstTimeEngine.formatTime12Hour(nowIst.hour, nowIst.minute)
        )
    }
    var entryPriceText by remember { mutableStateOf(draft.entryPrice?.toString() ?: "") }
    var exitPriceText by remember { mutableStateOf(draft.exitPrice?.toString() ?: "") }
    var stopLossText by remember { mutableStateOf(draft.stopLoss?.toString() ?: "") }
    var takeProfitText by remember { mutableStateOf(draft.takeProfit?.toString() ?: "") }
    var positionSizeText by remember { mutableStateOf((draft.positionSize ?: 1.0).toString()) }
    var riskAmountText by remember {
        val effRiskPct = draft.riskPercent ?: settings.defaultRiskPercent
        val defaultRisk = (settings.initialBalance * (effRiskPct / 100.0)).coerceAtLeast(1.0)
        mutableStateOf(String.format(Locale.US, "%.2f", defaultRisk))
    }
    var actualPnlText by remember { mutableStateOf(draft.profitLoss?.toString() ?: "") }
    var sessionCode by remember { mutableStateOf(draft.sessionCode ?: SessionKey.LONDON.code) }
    var tradeQuality by remember { mutableStateOf(draft.setupQuality ?: "A") }
    var emotionalState by remember { mutableStateOf(draft.emotionalState ?: "Calm") }
    var mistakes by remember { mutableStateOf(draft.mistakes ?: "") }
    var entryReason by remember { mutableStateOf("") }
    var exitReason by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(draft.notes ?: "") }
    var tagsText by remember { mutableStateOf("gemini-vision") }
    var ruleFollowed by remember { mutableStateOf(true) }

    var validationError by remember { mutableStateOf<String?>(null) }
    var showStrategyMenu by remember { mutableStateOf(false) }
    var showEntryDatePicker by remember { mutableStateOf(false) }
    var showExitDatePicker by remember { mutableStateOf(false) }
    var showEntryTimePicker by remember { mutableStateOf(false) }
    var showExitTimePicker by remember { mutableStateOf(false) }
    var zoomedScreenshotPath by remember { mutableStateOf<String?>(null) }

    val addMorePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) onAddMoreScreenshots(uris)
    }

    // Live calculated preview (strictly marked CALCULATED)
    val parsedEntry = entryPriceText.toDoubleOrNull()
    val parsedExit = exitPriceText.toDoubleOrNull()
    val parsedSl = stopLossText.toDoubleOrNull()
    val parsedTp = takeProfitText.toDoubleOrNull()
    val parsedRisk = riskAmountText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val parsedPnl = actualPnlText.toDoubleOrNull()

    val derivedRFromPrices = if (parsedEntry != null && parsedSl != null && parsedExit != null) {
        PartialExitEngine.computeIndividualExitR(direction, parsedEntry, parsedSl, parsedExit)
    } else null
    val derivedRFromPnl = if (parsedPnl != null && parsedRisk > 0.0) parsedPnl / parsedRisk else null
    val effectiveR = derivedRFromPrices ?: derivedRFromPnl ?: 0.0
    val effectivePnl = parsedPnl ?: if (derivedRFromPrices != null && parsedRisk > 0.0) derivedRFromPrices * parsedRisk else 0.0
    val derivedPlannedRR = if (parsedEntry != null && parsedSl != null && parsedTp != null) {
        val riskD = abs(parsedEntry - parsedSl)
        val rewD = if (direction == TradeDirection.BUY) parsedTp - parsedEntry else parsedEntry - parsedTp
        if (riskD > 0.0001 && rewD > 0.0) rewD / riskD else 0.0
    } else 0.0

    val extractedCount = draft.fieldSources.values.count { it == FieldSource.VISUALLY_EXTRACTED }
    val calculatedCount = draft.fieldSources.values.count { it == FieldSource.CALCULATED }
    val missingCount = draft.missingFields.size
    val conflictCount = draft.conflicts.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(
            title = "Review & Confirm Trade",
            subtitle = "Verify all fields below — nothing is saved until you tap Confirm & Save",
            badge = "${draft.screenshots.size} SHOT(S)",
        )

        // Honest AI Status Card
        if (draft.aiStatusTitle.isNotBlank()) {
            TerminalCard(
                borderColor = tradingColors.gold.copy(alpha = 0.5f),
                containerColor = tradingColors.goldContainer.copy(alpha = 0.18f),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = tradingColors.gold, modifier = Modifier.size(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = draft.aiStatusTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tradingColors.gold,
                        )
                        Text(
                            text = draft.aiStatusDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Provenance Summary Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusPill("EXTRACTED: $extractedCount", tradingColors.profit, tradingColors.profitContainer)
            StatusPill("CALCULATED: $calculatedCount", tradingColors.info, tradingColors.info.copy(alpha = 0.16f))
            StatusPill("MISSING: $missingCount", tradingColors.breakeven, tradingColors.goldContainer)
            if (draft.uncertainFields.isNotEmpty()) {
                StatusPill("UNCERTAIN: ${draft.uncertainFields.size}", tradingColors.breakeven, tradingColors.goldContainer)
            }
            if (conflictCount > 0) {
                StatusPill("CONFLICT: $conflictCount", tradingColors.loss, tradingColors.lossContainer)
            }
        }

        // Per-Field Screenshot Supporting Evidence & Chart Levels Card
        if (draft.fieldEvidence.isNotEmpty() || draft.visiblePriceLevels.isNotEmpty() || draft.chartMarkers.isNotEmpty()) {
            TerminalCard(
                borderColor = tradingColors.info.copy(alpha = 0.45f),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Screenshot Attribution & Chart Context",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tradingColors.info,
                    )
                    draft.fieldEvidence.entries.take(10).forEach { (fieldKey, evidenceList) ->
                        val status = draft.fieldSources[fieldKey]?.label ?: "EXTRACTED"
                        val conf = draft.fieldConfidences[fieldKey]?.label
                        val confSuffix = if (conf != null && conf != "UNKNOWN") " · $conf" else ""
                        Text(
                            text = "• ${fieldKey.replace("_", " ").uppercase(Locale.US)} [$status$confSuffix]: ${evidenceList.joinToString(" | ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (draft.visiblePriceLevels.isNotEmpty()) {
                        Text(
                            text = "Visible Levels: ${draft.visiblePriceLevels.joinToString(" · ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tradingColors.gold,
                        )
                    }
                    if (draft.chartMarkers.isNotEmpty()) {
                        Text(
                            text = "Chart Markers: ${draft.chartMarkers.joinToString(" · ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Cross-Screenshot Conflict Warning Card
        if (draft.conflicts.isNotEmpty()) {
            TerminalCard(
                borderColor = tradingColors.loss,
                containerColor = tradingColors.lossContainer.copy(alpha = 0.3f),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = "Conflict warning", tint = tradingColors.loss, modifier = Modifier.size(18.dp))
                        Text("Cross-Screenshot Conflicts Detected", style = MaterialTheme.typography.titleSmall, color = tradingColors.loss, fontWeight = FontWeight.Bold)
                    }
                    draft.conflicts.forEach { c ->
                        Text("• ${c.detail}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        // Duplicate Warning Card
        if (draft.duplicateMatches.isNotEmpty()) {
            TerminalCard(
                borderColor = tradingColors.breakeven,
                containerColor = tradingColors.goldContainer.copy(alpha = 0.25f),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Warning, contentDescription = "Duplicate warning", tint = tradingColors.breakeven, modifier = Modifier.size(18.dp))
                        Text("Potential Duplicate Trade Detected", style = MaterialTheme.typography.titleSmall, color = tradingColors.breakeven, fontWeight = FontWeight.Bold)
                    }
                    draft.duplicateMatches.forEach { dup ->
                        Text("• ${dup.reason}", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(
                            onClick = { onAttachToDuplicateTrade(dup.existingTrade.id, draft.screenshots) },
                            modifier = Modifier.testTag("attach_duplicate_${dup.existingTrade.tradeCode}"),
                        ) {
                            Text("Attach Screenshots to ${dup.existingTrade.tradeCode} Instead")
                        }
                    }
                }
            }
        }

        // Screenshots Strip
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Attached Screenshots (${draft.screenshots.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(
                        onClick = {
                            addMorePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.testTag("review_add_another_screenshot_button"),
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Screenshot")
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    draft.screenshots.forEach { shot ->
                        val model: Any = if (shot.localPath.startsWith("/")) File(shot.localPath) else shot.localPath
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, tradingColors.cardBorder),
                        ) {
                            Box(modifier = Modifier.size(96.dp)) {
                                AsyncImage(
                                    model = model,
                                    contentDescription = "Screenshot ${shot.stageEnum().label}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable { zoomedScreenshotPath = shot.localPath },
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
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                        maxLines = 1,
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveScreenshot(shot.id) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(26.dp),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove screenshot", tint = tradingColors.loss, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        validationError?.let { ErrorBanner(message = it, onDismiss = { validationError = null }) }

        // Editable Trade Form
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Trade Record Details",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedButton(
                        onClick = { isEditFocused = !isEditFocused },
                        modifier = Modifier.testTag("review_toggle_edit_button"),
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isEditFocused) "Editing Active" else "Edit Information")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tradeCode,
                        onValueChange = { tradeCode = it },
                        label = { Text("Trade Code") },
                        enabled = isEditFocused,
                        singleLine = true,
                        modifier = Modifier.weight(0.45f),
                    )
                    OutlinedTextField(
                        value = instrument,
                        onValueChange = { instrument = it.uppercase(Locale.US) },
                        label = { Text("Symbol (${draft.fieldSources["symbol"]?.label ?: "Missing"})") },
                        enabled = isEditFocused,
                        singleLine = true,
                        modifier = Modifier.weight(0.55f),
                    )
                }

                // Direction + Strategy
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = direction == TradeDirection.BUY,
                        onClick = { if (isEditFocused) direction = TradeDirection.BUY },
                        label = { Text("BUY / LONG") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tradingColors.profitContainer,
                            selectedLabelColor = tradingColors.profit,
                        ),
                    )
                    FilterChip(
                        selected = direction == TradeDirection.SELL,
                        onClick = { if (isEditFocused) direction = TradeDirection.SELL },
                        label = { Text("SELL / SHORT") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tradingColors.lossContainer,
                            selectedLabelColor = tradingColors.loss,
                        ),
                    )
                    Spacer(Modifier.weight(1f))
                    Box {
                        OutlinedButton(
                            onClick = { if (isEditFocused) showStrategyMenu = true },
                        ) {
                            Text(strategyName, maxLines = 1)
                        }
                        DropdownMenu(
                            expanded = showStrategyMenu,
                            onDismissRequest = { showStrategyMenu = false },
                        ) {
                            val options = (listOf("Trader Casa") + strategies.map { it.name }).distinct()
                            options.forEach { name ->
                                DropdownMenuItem(
                                    text = { Text(name) },
                                    onClick = {
                                        strategyName = name
                                        showStrategyMenu = false
                                    },
                                )
                            }
                        }
                    }
                }

                // Timeframe chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("M1", "M5", "M15", "M30", "H1", "H4", "D1").forEach { tf ->
                        FilterChip(
                            selected = timeframe.equals(tf, ignoreCase = true),
                            onClick = { if (isEditFocused) timeframe = tf },
                            label = { Text(tf, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tradingColors.goldContainer,
                                selectedLabelColor = tradingColors.gold,
                            ),
                        )
                    }
                }

                // Entry & Exit IST Date + 12h AM/PM Time
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = entryDate,
                        onValueChange = { entryDate = it },
                        label = { Text("Entry Date (IST)") },
                        enabled = isEditFocused,
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { if (isEditFocused) showEntryDatePicker = true }) {
                                Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick entry date")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = entryTime,
                        onValueChange = { entryTime = it },
                        label = { Text("Entry Time (12h)") },
                        enabled = isEditFocused,
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { if (isEditFocused) showEntryTimePicker = true }) {
                                Icon(Icons.Filled.Schedule, contentDescription = "Pick entry time")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = exitDate,
                        onValueChange = { exitDate = it },
                        label = { Text("Exit Date (IST)") },
                        enabled = isEditFocused,
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { if (isEditFocused) showExitDatePicker = true }) {
                                Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick exit date")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = exitTime,
                        onValueChange = { exitTime = it },
                        label = { Text("Exit Time (12h)") },
                        enabled = isEditFocused,
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { if (isEditFocused) showExitTimePicker = true }) {
                                Icon(Icons.Filled.Schedule, contentDescription = "Pick exit time")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Prices
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = entryPriceText,
                        onValueChange = { entryPriceText = it },
                        label = { Text("Entry Price") },
                        enabled = isEditFocused,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = exitPriceText,
                        onValueChange = { exitPriceText = it },
                        label = { Text("Exit Price") },
                        enabled = isEditFocused,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stopLossText,
                        onValueChange = { stopLossText = it },
                        label = { Text("Stop Loss") },
                        enabled = isEditFocused,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = takeProfitText,
                        onValueChange = { takeProfitText = it },
                        label = { Text("Take Profit") },
                        enabled = isEditFocused,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = positionSizeText,
                        onValueChange = { positionSizeText = it },
                        label = { Text("Position Size") },
                        enabled = isEditFocused,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = riskAmountText,
                        onValueChange = { riskAmountText = it },
                        label = { Text("Risk (${settings.defaultCurrency})") },
                        enabled = isEditFocused,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = actualPnlText,
                        onValueChange = { actualPnlText = it },
                        label = { Text("Actual P&L") },
                        enabled = isEditFocused,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }

                // Calculated Preview Bar
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Calculated Realized R", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = AnalyticsEngine.formatR(effectiveR),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    effectiveR > 0.005 -> tradingColors.profit
                                    effectiveR < -0.005 -> tradingColors.loss
                                    else -> tradingColors.breakeven
                                },
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Planned R:R", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = if (derivedPlannedRR > 0.0) String.format(Locale.US, "1 : %.2f", derivedPlannedRR) else "—",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Est. P&L", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = AnalyticsEngine.formatCurrency(effectivePnl, settings.defaultCurrency, showSign = true),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                // Session Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SessionKey.entries.forEach { sk ->
                        FilterChip(
                            selected = sessionCode == sk.code,
                            onClick = { if (isEditFocused) sessionCode = sk.code },
                            label = { Text(sk.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tradingColors.goldContainer,
                                selectedLabelColor = tradingColors.gold,
                            ),
                        )
                    }
                }

                // Trade Quality + Emotional State
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Quality:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf("A+", "A", "B", "C").forEach { q ->
                        FilterChip(
                            selected = tradeQuality == q,
                            onClick = { if (isEditFocused) tradeQuality = q },
                            label = { Text(q, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Emotion:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf("Calm", "Focused", "FOMO", "Fearful", "Overconfident").forEach { em ->
                        FilterChip(
                            selected = emotionalState == em,
                            onClick = { if (isEditFocused) emotionalState = em },
                            label = { Text(em, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                OutlinedTextField(
                    value = setupName,
                    onValueChange = { setupName = it },
                    label = { Text("Setup Name") },
                    enabled = isEditFocused,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = entryReason,
                    onValueChange = { entryReason = it },
                    label = { Text("Entry Reason") },
                    enabled = isEditFocused,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = exitReason,
                    onValueChange = { exitReason = it },
                    label = { Text("Exit Reason") },
                    enabled = isEditFocused,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = mistakes,
                    onValueChange = { mistakes = it },
                    label = { Text("Mistakes / Lessons") },
                    enabled = isEditFocused,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Journal Notes") },
                    enabled = isEditFocused,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("Tags (comma separated)") },
                    enabled = isEditFocused,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = ruleFollowed,
                        onCheckedChange = { if (isEditFocused) ruleFollowed = it },
                    )
                    Text("Trading plan & rules followed", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // Mandatory 4-action footer: Confirm & Save / Add Another Screenshot / Cancel
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(0.35f)
                    .height(50.dp)
                    .testTag("review_cancel_button"),
            ) {
                Text("Reject")
            }
            Button(
                enabled = !isSaving,
                onClick = {
                    val normEntryDate = IstTimeEngine.normalizeDateString(entryDate)
                    val normExitDate = IstTimeEngine.normalizeDateString(exitDate)
                    val normEntryTime = IstTimeEngine.normalizeTimeString(entryTime)
                    val normExitTime = IstTimeEngine.normalizeTimeString(exitTime)
                    if (normEntryDate == null || normExitDate == null || normEntryTime == null || normExitTime == null) {
                        validationError = "Please enter valid IST dates (yyyy-MM-dd) and 12-hour AM/PM times."
                        return@Button
                    }
                    val eIst = IstTimeEngine.parseIstDateTime(normEntryDate, normEntryTime)
                    val xIst = IstTimeEngine.parseIstDateTime(normExitDate, normExitTime)
                    if (eIst == null || xIst == null) {
                        validationError = "Unable to parse IST entry or exit timestamps."
                        return@Button
                    }
                    if (xIst.epochMillis < eIst.epochMillis) {
                        validationError = "Exit timestamp cannot be earlier than entry timestamp."
                        return@Button
                    }
                    val entryP = entryPriceText.toDoubleOrNull()
                    if (entryP == null || entryP <= 0.0) {
                        validationError = "Please enter a valid Entry Price before confirming."
                        return@Button
                    }
                    val exitP = exitPriceText.toDoubleOrNull() ?: entryP
                    val initVol = positionSizeText.toDoubleOrNull()?.coerceAtLeast(0.0001) ?: 1.0
                    val status = when {
                        abs(effectiveR) < 0.005 && abs(effectivePnl) < 0.01 -> TradeStatus.BREAKEVEN
                        effectiveR > 0.005 || effectivePnl > 0.01 -> TradeStatus.WIN
                        else -> TradeStatus.LOSS
                    }
                    val lifecycle = when {
                        exitPriceText.isBlank() && actualPnlText.isBlank() -> TradeLifecycleStatus.OPEN
                        status == TradeStatus.BREAKEVEN -> TradeLifecycleStatus.BREAK_EVEN
                        else -> TradeLifecycleStatus.CLOSED
                    }
                    val detectedSession = sessionCode.ifBlank {
                        IstTimeEngine.detectSessionForIstMinute(eIst.minuteOfDay, settings).code
                    }
                    val matchedStrategyId = strategies.firstOrNull {
                        it.name.equals(strategyName, ignoreCase = true)
                    }?.id.orEmpty()

                    val trade = Trade(
                        tradeCode = tradeCode.ifBlank { nextTradeCode },
                        instrument = instrument.ifBlank { "XAUUSD" },
                        strategyId = matchedStrategyId,
                        strategyName = strategyName.ifBlank { "Trader Casa" },
                        setupName = setupName.trim(),
                        timeframe = timeframe.ifBlank { "M15" },
                        direction = direction.name,
                        status = status.name,
                        lifecycleStatus = lifecycle.name,
                        entryEpochMillis = eIst.epochMillis,
                        exitEpochMillis = xIst.epochMillis,
                        entryDateIst = eIst.dateString,
                        entryTimeIst = eIst.timeString,
                        exitDateIst = xIst.dateString,
                        exitTimeIst = xIst.timeString,
                        holdingDurationSeconds = IstTimeEngine.calculateHoldingDurationSeconds(eIst.epochMillis, xIst.epochMillis),
                        overnightTrade = IstTimeEngine.isOvernightIst(eIst.epochMillis, xIst.epochMillis),
                        entryPrice = entryP,
                        exitPrice = exitP,
                        stopLoss = parsedSl,
                        takeProfit = parsedTp,
                        initialPositionSize = initVol,
                        riskAmount = parsedRisk,
                        riskPercent = draft.riskPercent ?: settings.defaultRiskPercent,
                        rewardAmount = if (derivedPlannedRR > 0.0) parsedRisk * derivedPlannedRR else 0.0,
                        actualPnl = effectivePnl,
                        rMultiple = effectiveR,
                        plannedRR = derivedPlannedRR,
                        realizedRR = effectiveR,
                        sessionName = detectedSession,
                        entryReason = entryReason.trim(),
                        exitReason = exitReason.trim(),
                        notes = notes.trim(),
                        mistakes = mistakes.trim(),
                        tradeQuality = tradeQuality,
                        emotionalState = emotionalState,
                        ruleFollowed = ruleFollowed,
                        screenshotUri = draft.screenshots.firstOrNull()?.localPath,
                        tags = tagsText.split(",").map { it.trim() }.filter { it.isNotBlank() },
                        screenshots = draft.screenshots,
                    )
                    validationError = null
                    onConfirmSaveTrade(trade)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = tradingColors.gold,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .weight(0.65f)
                    .height(50.dp)
                    .testTag("review_confirm_save_button"),
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (isSaving) "Saving..." else "Confirm & Save Trade")
            }
        }

        Spacer(Modifier.height(20.dp))
    }

    if (showEntryDatePicker) {
        IstDatePickerDialog(
            initialDateIst = entryDate,
            onConfirm = { picked ->
                entryDate = picked
                if (exitDate.isBlank()) exitDate = picked
                showEntryDatePicker = false
            },
            onDismiss = { showEntryDatePicker = false },
        )
    }
    if (showExitDatePicker) {
        IstDatePickerDialog(
            initialDateIst = exitDate,
            onConfirm = { picked ->
                exitDate = picked
                showExitDatePicker = false
            },
            onDismiss = { showExitDatePicker = false },
        )
    }
    if (showEntryTimePicker) {
        IstTimePickerDialog(
            title = "Entry Time (IST)",
            initialTimeText = entryTime,
            onConfirm = { picked ->
                entryTime = picked
                showEntryTimePicker = false
            },
            onDismiss = { showEntryTimePicker = false },
        )
    }
    if (showExitTimePicker) {
        IstTimePickerDialog(
            title = "Exit Time (IST)",
            initialTimeText = exitTime,
            onConfirm = { picked ->
                exitTime = picked
                showExitTimePicker = false
            },
            onDismiss = { showExitTimePicker = false },
        )
    }
    if (zoomedScreenshotPath != null) {
        val path = zoomedScreenshotPath!!
        val model: Any = if (path.startsWith("/")) File(path) else path
        AlertDialog(
            onDismissRequest = { zoomedScreenshotPath = null },
            title = { Text("Screenshot Preview") },
            text = {
                AsyncImage(
                    model = model,
                    contentDescription = "Zoomed trade screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            },
            confirmButton = {
                TextButton(onClick = { zoomedScreenshotPath = null }) { Text("Close") }
            },
        )
    }
}
