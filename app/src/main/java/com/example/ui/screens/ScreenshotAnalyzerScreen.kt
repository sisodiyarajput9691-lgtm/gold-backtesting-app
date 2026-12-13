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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.foundation.clickable
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.ai.AiAnalysisPhase
import com.example.ai.AiErrorCategory
import com.example.ai.AppCheckDiagnostics
import com.example.ai.AppCheckVerificationState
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
    analysisPhase: AiAnalysisPhase,
    appCheckDiag: AppCheckDiagnostics,
    onAnalyzeScreenshots: (List<Pair<Uri, ScreenshotStage>>, String?, Boolean) -> Unit,
    onRetryAnalysis: () -> Unit,
    onCancelAnalysis: () -> Unit = {},
    onContinueManually: () -> Unit,
    onOpenAppCheckSettings: () -> Unit,
    onResetPhase: () -> Unit,
    onAttachOnlyToExisting: (String, List<Uri>, ScreenshotStage) -> Unit,
    onCancel: () -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val selections = remember { mutableStateListOf<PendingScreenshotSelection>() }
    var attachToExisting by remember { mutableStateOf(false) }
    var selectedExistingTrade by remember { mutableStateOf<Trade?>(null) }
    var showExistingTradeMenu by remember { mutableStateOf(false) }
    var forceRescan by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(isAnalyzing) {
        if (isAnalyzing) {
            elapsedSeconds = 0
            while (true) {
                delay(1000L)
                elapsedSeconds++
            }
        } else {
            elapsedSeconds = 0
        }
    }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onResetPhase()
            val defaultStageOrder = listOf(
                ScreenshotStage.SETUP,
                ScreenshotStage.ENTRY,
                ScreenshotStage.MANAGEMENT,
                ScreenshotStage.PARTIAL_EXIT,
                ScreenshotStage.FINAL_EXIT,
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
            .padding(16.dp)
            .testTag("screenshot_analyzer_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Gemini Vision Analyzer",
            subtitle = "Upload 1–8 Trader Casa XAUUSD screenshots (Setup, Entry, Management, Partial Exit, Final Exit, Result) for multi-stage high-res AI extraction",
            badge = "GEMINI VISION",
        )

        // Live Firebase AI Logic & App Check Status Banner
        val appCheckFailed = appCheckDiag.verificationState == AppCheckVerificationState.FAILED
        val bannerAccent = if (appCheckFailed) tradingColors.loss else tradingColors.profit
        val bannerContainer = if (appCheckFailed) tradingColors.lossContainer.copy(alpha = 0.22f) else tradingColors.profitContainer.copy(alpha = 0.16f)
        TerminalCard(
            borderColor = bannerAccent.copy(alpha = 0.55f),
            containerColor = bannerContainer,
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (appCheckFailed) Icons.Filled.Security else Icons.Filled.VerifiedUser,
                    contentDescription = "Gemini Vision App Check Status",
                    tint = bannerAccent,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (appCheckFailed) "App Check Registration Needed" else "Gemini Vision Active",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = bannerAccent,
                        )
                        StatusPill(
                            text = appCheckDiag.verificationState.badge,
                            color = bannerAccent,
                            containerColor = if (appCheckFailed) tradingColors.lossContainer else tradingColors.profitContainer,
                        )
                    }
                    Text(
                        text = "Optimized Vision Pipeline (1600px RGB_565 + SHA-256 Verified Cache + Max-2 Targeted Zoom Crops) · Model: gemini-4-hydrogen (failover: gemini-3.5-flash-lite) · App Check: ${appCheckDiag.providerInstalled}. Unreadable fields remain MISSING — never fabricated.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (appCheckFailed && BuildConfig.DEBUG) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = onOpenAppCheckSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("banner_open_app_check_setup_button"),
                        ) {
                            Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Debug App Check Token Setup")
                        }
                    }
                }
            }
        }

        // Real-Time Analysis Progress & Error State Card (Never fakes 100%)
        when (analysisPhase) {
            is AiAnalysisPhase.Ready -> Unit

            is AiAnalysisPhase.PreparingScreenshots -> {
                TerminalCard(
                    borderColor = tradingColors.gold,
                    containerColor = tradingColors.goldContainer.copy(alpha = 0.22f),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = tradingColors.gold,
                            )
                            Text(
                                text = "Uploading & Validating Screenshot ${analysisPhase.current} of ${analysisPhase.total}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tradingColors.gold,
                            )
                        }
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp)),
                            color = tradingColors.gold,
                        )
                        Text(
                            text = "Copying into private storage, verifying image format/size, and computing SHA-256 duplicate fingerprint…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            is AiAnalysisPhase.AnalyzingWithGemini -> {
                TerminalCard(
                    borderColor = tradingColors.info,
                    containerColor = tradingColors.info.copy(alpha = 0.14f),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = tradingColors.info,
                            )
                            Text(
                                text = "Gemini Analyzing Screenshot ${analysisPhase.current} of ${analysisPhase.total}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tradingColors.info,
                            )
                        }
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp)),
                            color = tradingColors.info,
                        )
                        Text(
                            text = "Streaming structured JSON from ${analysisPhase.modelName}" +
                                (analysisPhase.stageLabel.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
                                " · Elapsed: ${elapsedSeconds}s",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onCancelAnalysis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cancel_active_analysis_button"),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel Scan (${elapsedSeconds}s)")
                        }
                    }
                }
            }

            is AiAnalysisPhase.Completed -> {
                TerminalCard(
                    borderColor = if (analysisPhase.hasConflicts) tradingColors.breakeven else tradingColors.profit,
                    containerColor = tradingColors.profitContainer.copy(alpha = 0.18f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tradingColors.profit, modifier = Modifier.size(20.dp))
                        Text(
                            text = when {
                                analysisPhase.hasConflicts -> "Analysis completed with conflicting values — review required."
                                analysisPhase.isPartialExtraction -> "Partial extraction completed — review & complete missing fields."
                                else -> "Gemini Vision analysis completed."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            is AiAnalysisPhase.Error -> {
                TerminalCard(
                    borderColor = tradingColors.loss,
                    containerColor = tradingColors.lossContainer.copy(alpha = 0.28f),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = "Analysis error",
                                tint = tradingColors.loss,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = analysisPhase.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = tradingColors.loss,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = analysisPhase.category.badge,
                                color = tradingColors.loss,
                                containerColor = tradingColors.lossContainer,
                            )
                        }
                        Text(
                            text = analysisPhase.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (analysisPhase.technicalDetail.isNotBlank()) {
                            Text(
                                text = "Diagnostic: ${analysisPhase.technicalDetail}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (analysisPhase.category == AiErrorCategory.APP_CHECK_FAILED && BuildConfig.DEBUG) {
                            OutlinedButton(
                                onClick = onOpenAppCheckSettings,
                                enabled = !isAnalyzing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("open_debug_token_setup_button"),
                            ) {
                                Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Copy Debug Token & Register in Settings")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (analysisPhase.canRetry) {
                                Button(
                                    onClick = onRetryAnalysis,
                                    enabled = !isAnalyzing,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = tradingColors.gold,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("retry_gemini_analysis_button"),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (analysisPhase.category == AiErrorCategory.APP_CHECK_FAILED) {
                                            "Verify & Retry"
                                        } else {
                                            "Retry Gemini"
                                        }
                                    )
                                }
                            }
                            if (analysisPhase.canContinueManually) {
                                OutlinedButton(
                                    onClick = onContinueManually,
                                    enabled = !isAnalyzing,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("continue_manual_review_button"),
                                ) {
                                    Icon(Icons.Filled.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Enter Manually")
                                }
                            }
                        }
                    }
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
                    text = "Supports PNG, JPG, JPEG, and WebP via Android Photo Picker (max 15 MB per image). Multiple screenshots from one trade are analyzed individually and merged into ONE verified trade.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        enabled = !isAnalyzing,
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
                            enabled = !isAnalyzing,
                            onClick = {
                                selections.clear()
                                onResetPhase()
                            },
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
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { previewIndex = idx },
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
                                        enabled = !isAnalyzing,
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
                                        ScreenshotStage.MANAGEMENT,
                                        ScreenshotStage.PARTIAL_EXIT,
                                        ScreenshotStage.FINAL_EXIT,
                                        ScreenshotStage.RESULT,
                                    ).forEach { stage ->
                                        FilterChip(
                                            enabled = !isAnalyzing,
                                            selected = item.stage == stage,
                                            onClick = { selections[idx] = item.copy(stage = stage) },
                                            label = { Text(stage.label.replace(" Screenshot", ""), style = MaterialTheme.typography.labelSmall) },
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
                        text = "Ready to analyze",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Pick your Trader Casa / TradingView / MT5 XAUUSD screenshots to start.",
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
                            enabled = !isAnalyzing,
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
                            enabled = !isAnalyzing,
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
                                enabled = !isAnalyzing,
                                onClick = { showExistingTradeMenu = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                val t = selectedExistingTrade
                                Text(
                                    text = if (t != null) {
                                        "${t.tradeCode} · ${t.direction} · ${IstTimeEngine.formatDateDdMmYyyy(t.entryDateIst)} ${IstTimeEngine.formatTime24Hour(t.entryTimeIst, t.entryEpochMillis)} IST"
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
                                                Text("${t.tradeCode} · ${t.direction} · ${IstTimeEngine.formatDateDdMmYyyy(t.entryDateIst)} · ${t.strategyName}")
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

        // Verified Cache Bypass Option
        if (selections.isNotEmpty() && !attachToExisting) {
            TerminalCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Force Fresh Gemini Scan", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Bypass SHA-256 verified extraction cache and re-run live Gemini Vision",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = forceRescan,
                        enabled = !isAnalyzing,
                        onCheckedChange = { forceRescan = it },
                        modifier = Modifier.testTag("force_rescan_switch"),
                    )
                }
            }
        }

        // Primary Action Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = {
                    if (isAnalyzing) onCancelAnalysis() else onCancel()
                },
                modifier = Modifier
                    .weight(0.35f)
                    .height(50.dp)
                    .testTag("analyzer_cancel_button"),
            ) {
                Text(if (isAnalyzing) "Stop" else "Cancel")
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
                            forceRescan,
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
                    Text("Scanning (${elapsedSeconds}s)…")
                } else {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (attachToExisting) "Attach Screenshots" else "Analyze with Gemini")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    val pIdx = previewIndex
    if (pIdx != null && selections.isNotEmpty()) {
        val viewerShots = selections.mapIndexed { idx, sel ->
            com.example.model.TradeScreenshot(
                id = "pending_$idx",
                localPath = sel.uri.toString(),
                stage = sel.stage.name,
            )
        }
        com.example.ui.components.FullScreenScreenshotViewer(
            screenshots = viewerShots,
            initialIndex = pIdx.coerceIn(0, viewerShots.lastIndex),
            title = "Selected Chart",
            onDismiss = { previewIndex = null },
        )
    }
}
