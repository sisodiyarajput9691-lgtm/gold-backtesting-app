package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.analytics.IstTimeEngine
import com.example.model.ScreenshotStage
import com.example.model.Trade
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeUiBundle

private data class PendingScreenshotSelection(
    val uri: Uri,
    val stage: ScreenshotStage,
)

@Composable
fun ScreenshotAnalyzerScreen(
    bundle: GoldEdgeUiBundle,
    isAnalyzing: Boolean,
    onAnalyzeScreenshots: (List<Pair<Uri, ScreenshotStage>>, String?) -> Unit,
    onAttachOnlyToExisting: (String, List<Uri>, ScreenshotStage) -> Unit,
    onCancel: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val selections = remember { mutableStateListOf<PendingScreenshotSelection>() }
    var attachToExisting by remember { mutableStateOf(false) }
    var selectedExistingTrade by remember { mutableStateOf<Trade?>(null) }
    var showExistingTradeMenu by remember { mutableStateOf(false) }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val defaultStageOrder = listOf(
                ScreenshotStage.SETUP,
                ScreenshotStage.ENTRY,
                ScreenshotStage.PARTIAL_EXIT,
                ScreenshotStage.RESULT,
            )
            uris.forEach { uri ->
                if (selections.none { it.uri == uri }) {
                    val stage = defaultStageOrder[selections.size.coerceAtMost(defaultStageOrder.lastIndex)]
                    selections.add(PendingScreenshotSelection(uri, stage))
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "AI Screenshot Analyzer",
            subtitle = "Upload 1–8 XAUUSD screenshots (Setup, Entry, Partial Exit, Result) to prepare one verified trade",
            badge = "MULTI-SHOT",
        )

        // Honest AI Engine Status Banner
        TerminalCard(
            borderColor = tradingColors.gold.copy(alpha = 0.5f),
            containerColor = tradingColors.goldContainer.copy(alpha = 0.22f),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = "AI Engine Status",
                    tint = tradingColors.gold,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Strict No-Guessing Pipeline Active",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tradingColors.gold,
                        )
                        StatusPill(
                            text = "LOCAL ASSISTED",
                            color = tradingColors.gold,
                            containerColor = tradingColors.goldContainer,
                        )
                    }
                    Text(
                        text = "Live Gemini Vision extraction requires authorizing Firebase AI Logic. Until authorized, GOLD EDGE never invents or guesses chart prices — it copies your screenshots into private storage, runs SHA-256 duplicate checks, and prepares a structured review form for your confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Photo Picker Card
        TerminalCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "1. Select Backtesting Screenshots",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Supports PNG, JPG, JPEG, and WebP via Android Photo Picker (no broad storage permission required). Multiple screenshots combine into ONE trade lifecycle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            multiPhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tradingColors.gold,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_screenshots_button"),
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (selections.isEmpty()) "Select Screenshots" else "Add More (${selections.size}/8)")
                    }
                    if (selections.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { selections.clear() },
                            modifier = Modifier.testTag("clear_screenshots_button"),
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }
        }

        // Selected Screenshots Preview + Stage Tagging
        if (selections.isNotEmpty()) {
            TerminalCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "2. Tag Screenshot Stages (${selections.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        StatusPill(
                            text = "1 UNIFIED TRADE",
                            color = tradingColors.info,
                            containerColor = tradingColors.info.copy(alpha = 0.15f),
                        )
                    }

                    selections.forEachIndexed { idx, item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, tradingColors.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    AsyncImage(
                                        model = item.uri,
                                        contentDescription = "Selected screenshot ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Screenshot #${idx + 1}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = "Stage: ${item.stage.label}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tradingColors.gold,
                                        )
                                    }
                                    IconButton(
                                        onClick = { selections.removeAt(idx) },
                                        modifier = Modifier.testTag("remove_shot_$idx"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove screenshot ${idx + 1}",
                                            tint = tradingColors.loss,
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    listOf(
                                        ScreenshotStage.SETUP,
                                        ScreenshotStage.ENTRY,
                                        ScreenshotStage.PARTIAL_EXIT,
                                        ScreenshotStage.RESULT,
                                    ).forEach { stage ->
                                        FilterChip(
                                            selected = item.stage == stage,
                                            onClick = { selections[idx] = item.copy(stage = stage) },
                                            label = { Text(stage.label, style = MaterialTheme.typography.labelSmall) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = tradingColors.goldContainer,
                                                selectedLabelColor = tradingColors.gold,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            TerminalCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        tint = tradingColors.gold.copy(alpha = 0.7f),
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        text = "No screenshots selected yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Pick your TradingView / MT5 / broker XAUUSD screenshots to start.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Destination Mode: New Trade vs Attach to Existing Trade
        if (bundle.allTrades.isNotEmpty()) {
            TerminalCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "3. Trade Linking",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !attachToExisting,
                            onClick = {
                                attachToExisting = false
                                selectedExistingTrade = null
                            },
                            label = { Text("Create New Trade") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tradingColors.goldContainer,
                                selectedLabelColor = tradingColors.gold,
                            ),
                        )
                        FilterChip(
                            selected = attachToExisting,
                            onClick = {
                                attachToExisting = true
                                if (selectedExistingTrade == null) {
                                    selectedExistingTrade = bundle.allTrades.maxByOrNull { it.entryEpochMillis }
                                }
                            },
                            label = { Text("Attach to Existing Trade") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tradingColors.goldContainer,
                                selectedLabelColor = tradingColors.gold,
                            ),
                        )
                    }

                    if (attachToExisting) {
                        Box {
                            OutlinedButton(
                                onClick = { showExistingTradeMenu = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                val t = selectedExistingTrade
                                Text(
                                    text = if (t != null) {
                                        "${t.tradeCode} · ${t.direction} · ${t.entryDateIst} ${IstTimeEngine.formatStoredTime12Hour(t.entryTimeIst)}"
                                    } else {
                                        "Choose Existing Trade"
                                    }
                                )
                            }
                            DropdownMenu(
                                expanded = showExistingTradeMenu,
                                onDismissRequest = { showExistingTradeMenu = false },
                            ) {
                                bundle.allTrades
                                    .sortedByDescending { it.entryEpochMillis }
                                    .take(25)
                                    .forEach { t ->
                                        DropdownMenuItem(
                                            text = {
                                                Text("${t.tradeCode} · ${t.direction} · ${t.entryDateIst} · ${t.strategyName}")
                                            },
                                            onClick = {
                                                selectedExistingTrade = t
                                                showExistingTradeMenu = false
                                            },
                                        )
                                    }
                            }
                        }
                    }
                }
            }
        }

        // Primary Action Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(0.35f)
                    .height(50.dp)
                    .testTag("analyzer_cancel_button"),
            ) {
                Text("Cancel")
            }
            Button(
                enabled = selections.isNotEmpty() && !isAnalyzing && (!attachToExisting || selectedExistingTrade != null),
                onClick = {
                    if (attachToExisting && selectedExistingTrade != null) {
                        val target = selectedExistingTrade!!
                        onAttachOnlyToExisting(
                            target.id,
                            selections.map { it.uri },
                            selections.first().stage,
                        )
                    } else {
                        onAnalyzeScreenshots(
                            selections.map { it.uri to it.stage },
                            null,
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = tradingColors.gold,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .weight(0.65f)
                    .height(50.dp)
                    .testTag("analyze_prepare_review_button"),
            ) {
                if (isAnalyzing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Preparing...")
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (attachToExisting) "Attach Screenshots" else "Analyze & Review")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
