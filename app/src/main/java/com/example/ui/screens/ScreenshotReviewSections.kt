package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ai.FieldConfidence
import com.example.ai.FieldSource
import com.example.ai.ScreenshotReviewDraft
import com.example.analytics.AnalyticsEngine
import com.example.analytics.PartialExitEngine
import com.example.model.TradeClassification
import com.example.model.TradeScreenshot
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import java.io.File
import java.util.Locale

/**
 * Editable UI row model for a Partial Exit leg inside Review & Confirm Trade Screen (Section D).
 */
data class EditablePartialExitRow(
    val id: String,
    val closedVolume: String,
    val exitPrice: String,
    val exitTimeIst: String,
    val exitReason: String,
    val isBreakEvenExit: Boolean,
)

@Composable
fun ReviewProvenanceBadgeRow(
    fieldKey: String,
    draft: ScreenshotReviewDraft,
    userEdited: Boolean,
) {
    val tradingColors = LocalTradingColors.current
    val source = if (userEdited) FieldSource.USER_ENTERED else (draft.fieldSources[fieldKey] ?: FieldSource.UNKNOWN)
    val conf = draft.fieldConfidences[fieldKey]
    val (color, container) = when (source) {
        FieldSource.VISUALLY_EXTRACTED -> tradingColors.profit to tradingColors.profitContainer
        FieldSource.CALCULATED -> tradingColors.info to tradingColors.info.copy(alpha = 0.16f)
        FieldSource.USER_ENTERED -> tradingColors.gold to tradingColors.goldContainer
        FieldSource.UNCERTAIN -> tradingColors.breakeven to tradingColors.goldContainer
        FieldSource.CONFLICTING -> tradingColors.loss to tradingColors.lossContainer
        FieldSource.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusPill(text = source.label, color = color, containerColor = container)
        if (!userEdited && conf != null && conf != FieldConfidence.UNKNOWN) {
            StatusPill(
                text = "CONF: ${conf.label}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }
    }
}

@Composable
fun ReviewSectionTitle(
    code: String,
    title: String,
    subtitle: String? = null,
) {
    val tradingColors = LocalTradingColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusPill(
                text = "SECTION $code",
                color = tradingColors.gold,
                containerColor = tradingColors.goldContainer,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ReviewPartialExitsSectionCard(
    partialRows: List<EditablePartialExitRow>,
    entryPrice: Double?,
    initialLotSize: Double,
    liveSummary: PartialExitEngine.PartialExitSummary?,
    onAddRow: (isBreakEvenPreset: Boolean) -> Unit,
    onUpdateRow: (Int, EditablePartialExitRow) -> Unit,
    onRemoveRow: (Int) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    TerminalCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ReviewSectionTitle(
                code = "D",
                title = "Partial Exit Details",
                subtitle = "Record partial profit bookings and remaining Break Even SL / TP / SL closures (sum <= initial lots)",
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onAddRow(false) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("review_add_partial_exit_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Partial Leg")
                }
                OutlinedButton(
                    onClick = { onAddRow(true) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("review_add_be_leg_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add BE SL Leg")
                }
            }

            if (partialRows.isEmpty()) {
                Text(
                    text = "No multi-leg partial exits added. Single exit (Section F) or Open Trade (Section E) will be used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                partialRows.forEachIndexed { idx, row ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, tradingColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Exit Leg #${idx + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = tradingColors.gold,
                                )
                                IconButton(
                                    onClick = { onRemoveRow(idx) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove exit leg ${idx + 1}", tint = tradingColors.loss)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = row.closedVolume,
                                    onValueChange = { onUpdateRow(idx, row.copy(closedVolume = it)) },
                                    label = { Text("Lots") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = row.exitPrice,
                                    onValueChange = { onUpdateRow(idx, row.copy(exitPrice = it)) },
                                    label = { Text("Exit Price") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = row.exitTimeIst,
                                    onValueChange = { onUpdateRow(idx, row.copy(exitTimeIst = it)) },
                                    label = { Text("Time (HH:MM:SS)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = row.exitReason,
                                    onValueChange = { onUpdateRow(idx, row.copy(exitReason = it)) },
                                    label = { Text("Reason") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Checkbox(
                                    checked = row.isBreakEvenExit,
                                    onCheckedChange = { checked ->
                                        val updatedPrice = if (checked && entryPrice != null && entryPrice > 0.0) {
                                            String.format(Locale.US, "%.2f", entryPrice)
                                        } else row.exitPrice
                                        val updatedReason = if (checked && row.exitReason.isBlank()) "BE SL Hit" else row.exitReason
                                        onUpdateRow(idx, row.copy(isBreakEvenExit = checked, exitPrice = updatedPrice, exitReason = updatedReason))
                                    },
                                )
                                Text(
                                    text = "Closed at Break Even Stop Loss (Entry Price)",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }

            if (liveSummary != null) {
                if (!liveSummary.isValid && liveSummary.validationError != null) {
                    Text(
                        text = liveSummary.validationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = tradingColors.loss,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    Text(
                        text = "Closed: ${String.format(Locale.US, "%.2f", liveSummary.totalClosedVolume)} / ${String.format(Locale.US, "%.2f", initialLotSize)} lots (${String.format(Locale.US, "%.1f%%", liveSummary.closedPercentage)}) · Weighted Gross R: ${AnalyticsEngine.formatR(liveSummary.totalRealizedR)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        color = tradingColors.gold,
                    )
                }
            }
        }
    }
}

@Composable
fun ReviewRemainingAndClassificationCards(
    initialLotSize: Double,
    closedLotSize: Double,
    remainingLotSize: Double,
    classification: TradeClassification,
    grossR: Double,
    netR: Double,
    grossPnl: Double,
    netPnl: Double,
    totalCosts: Double,
    currency: String,
    stopLossMovedToBe: Boolean,
) {
    val tradingColors = LocalTradingColors.current
    val closedFraction = if (initialLotSize > 0.0) (closedLotSize / initialLotSize).coerceIn(0.0, 1.0) else 0.0

    // Section E — Remaining Position Details
    TerminalCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReviewSectionTitle(
                code = "E",
                title = "Remaining Position Details",
                subtitle = if (remainingLotSize > 1e-6) "Trade still has open lots — will save cleanly as OPEN without fabricating final exit" else "Position fully closed (0.00 lots remaining)",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Closed: ${String.format(Locale.US, "%.2f", closedLotSize)} lots",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = tradingColors.gold,
                )
                Text(
                    text = "Remaining Open: ${String.format(Locale.US, "%.2f", remainingLotSize)} lots",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = if (remainingLotSize > 1e-6) tradingColors.info else tradingColors.profit,
                )
            }
            LinearProgressIndicator(
                progress = { closedFraction.toFloat() },
                color = tradingColors.gold,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
            if (stopLossMovedToBe && remainingLotSize > 1e-6) {
                Text(
                    text = "Note: SL moved to Break Even, but remaining position is still OPEN — will NOT be classified as Break Even until closed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = tradingColors.info,
                )
            }
        }
    }

    // Section G — Break Even Classification
    val (classColor, classBg) = classificationColors(classification, tradingColors)
    TerminalCard(borderColor = classColor.copy(alpha = 0.6f)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReviewSectionTitle(
                code = "G",
                title = "Break Even & Outcome Classification",
                subtitle = "Automatic 9-category classification enforcing User's Partial Profit + Break Even rule",
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = classification.label.uppercase(Locale.US),
                    color = classColor,
                    containerColor = classBg,
                )
                val bucketLabel = classification.strategyBucket()?.label?.uppercase(Locale.US) ?: "OPEN / UNRESOLVED"
                StatusPill(
                    text = "STRATEGY BUCKET: $bucketLabel",
                    color = tradingColors.gold,
                    containerColor = tradingColors.goldContainer,
                )
            }
            if (classification == TradeClassification.PARTIAL_PROFIT_BREAK_EVEN) {
                Text(
                    text = "User's BE Rule Active: Counted as BREAK EVEN in strategy counts (NOT Win/Loss), while preserving realized profit (${AnalyticsEngine.formatR(grossR)} / ${AnalyticsEngine.formatCurrency(netPnl, currency, showSign = true)}) in financial & expectancy statistics.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tradingColors.gold,
                )
            }
            HorizontalDivider(color = tradingColors.cardBorder)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Gross: ${AnalyticsEngine.formatCurrency(grossPnl, currency, true)} (${AnalyticsEngine.formatR(grossR)})",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                )
                Text(
                    text = "Costs: -${AnalyticsEngine.formatCurrency(totalCosts, currency)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                    color = tradingColors.loss,
                )
            }
            Text(
                text = "Net Realized: ${AnalyticsEngine.formatCurrency(netPnl, currency, true)}  ·  Net R: ${AnalyticsEngine.formatR(netR)}",
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold),
                color = if (netPnl >= 0.0) tradingColors.profit else tradingColors.loss,
            )
        }
    }
}

@Composable
fun ReviewProvenanceAndGallerySection(
    draft: ScreenshotReviewDraft,
    onAddMoreScreenshots: () -> Unit,
    onRemoveScreenshot: (String) -> Unit,
    onZoomScreenshot: (String) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val extractedCount = draft.fieldSources.values.count { it == FieldSource.VISUALLY_EXTRACTED }
    val calculatedCount = draft.fieldSources.values.count { it == FieldSource.CALCULATED }
    val missingCount = draft.missingFields.size
    val conflictCount = draft.conflicts.size

    TerminalCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ReviewSectionTitle(
                code = "I",
                title = "Extraction Confidence & Provenance",
                subtitle = "Model: ${draft.modelUsed.ifBlank { "Gemini Vision" }} · ${draft.extractionPassCount} pass(es) · Raw AI JSON preserved for audit",
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill("$extractedCount EXTRACTED", tradingColors.profit, tradingColors.profitContainer)
                StatusPill("$calculatedCount CALCULATED", tradingColors.info, tradingColors.info.copy(alpha = 0.16f))
                StatusPill("$missingCount MISSING", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
                if (conflictCount > 0) {
                    StatusPill("$conflictCount CONFLICTING", tradingColors.loss, tradingColors.lossContainer)
                }
            }

            draft.performanceMetrics?.let { perf ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = tradingColors.holographicBlue.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, tradingColors.holographicBlue.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Scan Telemetry · ${perf.totalMs} ms total",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = tradingColors.holographicBlue,
                            )
                            if (perf.cacheHits > 0) {
                                StatusPill(
                                    text = "${perf.cacheHits} CACHE HIT",
                                    color = tradingColors.profit,
                                    containerColor = tradingColors.profitContainer,
                                )
                            }
                        }
                        Text(
                            text = "Decode: ${perf.decodeAndPrepMs}ms · Pass 1 AI: ${perf.pass1InferenceMs}ms · Pass 2 Zoom: ${perf.pass2CropAndInferenceMs}ms · Parse/Merge: ${perf.parseAndMergeMs}ms · Max Input: ${perf.maxInputDimensionPx}px",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (draft.conflicts.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = tradingColors.lossContainer.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, tradingColors.loss.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = tradingColors.loss, modifier = Modifier.size(16.dp))
                            Text("Conflicts Requiring Manual Verification", style = MaterialTheme.typography.labelLarge, color = tradingColors.loss)
                        }
                        draft.conflicts.forEach { conflict ->
                            Text("• ${conflict.detail}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (draft.fieldEvidence.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Source Attribution", style = MaterialTheme.typography.labelMedium, color = tradingColors.gold)
                    draft.fieldEvidence.entries.take(10).forEach { (key, notes) ->
                        Text(
                            text = "• $key: ${notes.joinToString(" | ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = tradingColors.cardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Attached Screenshots (${draft.screenshots.size})", style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = onAddMoreScreenshots) {
                    Text("Add Screenshot")
                }
            }
            if (draft.screenshots.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    draft.screenshots.forEach { shot: TradeScreenshot ->
                        val model: Any = if (shot.localPath.startsWith("/")) File(shot.localPath) else shot.localPath
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, tradingColors.cardBorder),
                        ) {
                            Box(modifier = Modifier.size(92.dp)) {
                                AsyncImage(
                                    model = model,
                                    contentDescription = shot.stageEnum().label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable { onZoomScreenshot(shot.localPath) },
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth(),
                                ) {
                                    Text(
                                        text = shot.stageEnum().label.replace(" Screenshot", ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveScreenshot(shot.id) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(26.dp),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove", tint = tradingColors.loss, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun classificationColors(
    classification: TradeClassification,
    tradingColors: com.example.ui.theme.TradingColors,
): Pair<Color, Color> = when (classification) {
    TradeClassification.WIN,
    TradeClassification.PARTIAL_PROFIT_WIN -> tradingColors.profit to tradingColors.profitContainer

    TradeClassification.LOSS,
    TradeClassification.PARTIAL_PROFIT_LOSS,
    TradeClassification.PARTIAL_LOSS -> tradingColors.loss to tradingColors.lossContainer

    TradeClassification.BREAK_EVEN,
    TradeClassification.PARTIAL_PROFIT_BREAK_EVEN -> tradingColors.breakeven to tradingColors.goldContainer

    TradeClassification.OPEN -> tradingColors.info to tradingColors.info.copy(alpha = 0.16f)
    TradeClassification.UNKNOWN -> tradingColors.breakeven to tradingColors.goldContainer
}
