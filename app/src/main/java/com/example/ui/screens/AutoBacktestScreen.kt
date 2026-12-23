package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.StopScreenShare
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.analytics.IstTimeEngine
import com.example.autobacktest.ActivityLogLevel
import com.example.autobacktest.AutoBacktestCaptureService
import com.example.autobacktest.AutoBacktestEngine
import com.example.autobacktest.AutoBacktestStatus
import com.example.model.AssetType
import com.example.ui.components.ErrorBanner
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun AutoBacktestScreen(
    bundle: GoldEdgeUiBundle,
    onOpenPendingReview: () -> Unit,
    onOpenAppCheckSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val tradingColors = LocalTradingColors.current
    val liveState by AutoBacktestEngine.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        AutoBacktestEngine.ensureInitialized(context)
    }

    val matchingStrategies = remember(bundle.strategies, liveState.selectedAsset) {
        val exact = bundle.strategies.filter { it.assetTypeEnum() == liveState.selectedAsset }
        if (exact.isNotEmpty()) exact else bundle.strategies
    }

    LaunchedEffect(matchingStrategies, liveState.selectedAsset) {
        if (liveState.selectedStrategyName.isBlank() && matchingStrategies.isNotEmpty()) {
            val first = matchingStrategies.first()
            AutoBacktestEngine.selectAssetAndStrategy(liveState.selectedAsset, first.id, first.name)
        }
    }

    var pendingLaunchAfterNotification by remember { mutableStateOf(false) }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val startIntent = AutoBacktestCaptureService.buildStartIntent(context, result.resultCode, data)
            ContextCompat.startForegroundService(context, startIntent)
        } else {
            AutoBacktestEngine.onPermissionDenied()
            onShowMessage("Screen capture permission was not granted.")
        }
    }

    fun requestMediaProjection() {
        AutoBacktestEngine.onPermissionRequestStarted()
        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (pendingLaunchAfterNotification) {
            pendingLaunchAfterNotification = false
            if (!granted) {
                onShowMessage("Notification permission denied — ongoing capture status may be hidden.")
            }
            requestMediaProjection()
        }
    }

    fun startAutoBacktesting() {
        if (bundle.demoModeActive) {
            onShowMessage("Disable Demo Mode before starting live AI Auto Backtesting.")
            return
        }
        val needsNotifPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsNotifPerm) {
            pendingLaunchAfterNotification = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestMediaProjection()
        }
    }

    val statusColor = when (liveState.status) {
        AutoBacktestStatus.RUNNING -> tradingColors.profit
        AutoBacktestStatus.PAUSED -> tradingColors.breakeven
        AutoBacktestStatus.ERROR -> tradingColors.loss
        AutoBacktestStatus.REQUESTING_PERMISSION -> tradingColors.holographicBlue
        AutoBacktestStatus.IDLE, AutoBacktestStatus.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val isRunning = liveState.status == AutoBacktestStatus.RUNNING
    val isPaused = liveState.status == AutoBacktestStatus.PAUSED
    val isActiveSession = isRunning || isPaused

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("auto_backtest_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "AI Auto Backtesting",
            subtitle = "Live MediaProjection screen understanding via Firebase AI Logic · Zero silent capture · IST 12h AM/PM",
            badge = liveState.status.label.uppercase(),
        )

        if (liveState.geminiLastError != null) {
            ErrorBanner(message = liveState.geminiLastError!!)
            if (liveState.geminiLastError!!.contains("403") || liveState.geminiLastError!!.contains("App Check", ignoreCase = true)) {
                OutlinedButton(
                    onClick = onOpenAppCheckSettings,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text("Open App Check Diagnostics in Settings")
                }
            }
        }

        // Control Center Card
        TerminalCard(
            glowAccent = if (isRunning) tradingColors.profit else tradingColors.gold,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (liveState.screenCaptureActive) Icons.Filled.ScreenShare else Icons.Filled.StopScreenShare,
                            contentDescription = "Screen capture status",
                            tint = statusColor,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = liveState.status.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = statusColor,
                            )
                            Text(
                                text = "Gemini: ${liveState.geminiConnectedLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    StatusPill(
                        text = if (liveState.screenCaptureActive) "CAPTURE ON" else "CAPTURE OFF",
                        color = if (liveState.screenCaptureActive) tradingColors.profit else MaterialTheme.colorScheme.onSurfaceVariant,
                        containerColor = if (liveState.screenCaptureActive) tradingColors.profitContainer else MaterialTheme.colorScheme.surfaceVariant,
                    )
                }

                // Asset Mode Selection (BTC vs Gold)
                Text(
                    text = "Backtesting Asset Mode",
                    style = MaterialTheme.typography.labelSmall,
                    color = tradingColors.gold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AssetType.BTC, AssetType.GOLD).forEach { asset ->
                        FilterChip(
                            selected = liveState.selectedAsset == asset,
                            onClick = {
                                if (!isActiveSession) {
                                    val defaultStrat = bundle.strategies.firstOrNull { it.assetTypeEnum() == asset }
                                    AutoBacktestEngine.selectAssetAndStrategy(
                                        asset = asset,
                                        strategyId = defaultStrat?.id.orEmpty(),
                                        strategyName = defaultStrat?.name ?: if (asset == AssetType.BTC) "BTC 1:2 Strategy" else "Trader Casa",
                                    )
                                }
                            },
                            label = {
                                Text(if (asset == AssetType.BTC) "BTC (1:2 Fixed)" else "Gold / XAUUSD")
                            },
                            enabled = !isActiveSession,
                            modifier = Modifier.testTag("autobacktest_asset_${asset.code.lowercase()}"),
                        )
                    }
                }

                // Strategy Selector
                if (matchingStrategies.isNotEmpty()) {
                    Text(
                        text = "Active Strategy",
                        style = MaterialTheme.typography.labelSmall,
                        color = tradingColors.gold,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        matchingStrategies.forEach { strat ->
                            FilterChip(
                                selected = liveState.selectedStrategyName.equals(strat.name, ignoreCase = true),
                                onClick = {
                                    if (!isActiveSession) {
                                        AutoBacktestEngine.selectAssetAndStrategy(liveState.selectedAsset, strat.id, strat.name)
                                    }
                                },
                                label = { Text(strat.name, style = MaterialTheme.typography.labelSmall) },
                                enabled = !isActiveSession,
                            )
                        }
                    }
                }

                // Primary Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!isActiveSession) {
                        Button(
                            onClick = { startAutoBacktesting() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tradingColors.gold,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("autobacktest_start_button"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Start Auto Backtesting")
                        }
                    } else {
                        Button(
                            onClick = {
                                AutoBacktestCaptureService.sendAction(
                                    context,
                                    if (isPaused) AutoBacktestCaptureService.ACTION_RESUME else AutoBacktestCaptureService.ACTION_PAUSE,
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isPaused) tradingColors.profit else tradingColors.breakeven,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("autobacktest_pause_resume_button"),
                        ) {
                            Icon(
                                if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isPaused) "Resume" else "Pause")
                        }
                        OutlinedButton(
                            onClick = {
                                AutoBacktestCaptureService.sendAction(context, AutoBacktestCaptureService.ACTION_STOP)
                            },
                            modifier = Modifier
                                .weight(0.7f)
                                .height(48.dp)
                                .testTag("autobacktest_stop_button"),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, tint = tradingColors.loss, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop", color = tradingColors.loss)
                        }
                    }
                }
            }
        }

        // Pending Review Alert Card
        if (bundle.pendingReviews.isNotEmpty()) {
            TerminalCard(
                borderColor = tradingColors.breakeven.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${bundle.pendingReviews.size} Trade(s) Pending Review",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tradingColors.breakeven,
                        )
                        Text(
                            text = "Incomplete, low-confidence, or conflicting AI extractions awaiting your confirmation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onOpenPendingReview,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("open_pending_review_button"),
                    ) {
                        Icon(Icons.Filled.FactCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Review")
                    }
                }
            }
        }

        // Offline Retry Queue Indicator
        if (liveState.retryQueueCount > 0) {
            TerminalCard(
                borderColor = tradingColors.loss.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.CloudOff, contentDescription = null, tint = tradingColors.loss)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "${liveState.retryQueueCount} frame(s) queued offline",
                                style = MaterialTheme.typography.titleSmall,
                                color = tradingColors.loss,
                            )
                            Text(
                                text = "Stored safely locally — retries automatically on reconnect.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { AutoBacktestEngine.triggerManualRetryQueueFlush() },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Retry")
                    }
                }
            }
        }

        // 6 Live Session Counters
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Detected",
                value = "${liveState.stats.detectedTrades}",
                subValue = "Gemini frames: ${liveState.stats.framesAnalyzedByGemini}",
                valueColor = tradingColors.holographicBlue,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Verified",
                value = "${liveState.stats.verifiedTrades}",
                subValue = "Saved: ${liveState.stats.savedTrades}",
                valueColor = tradingColors.profit,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Pending Review",
                value = "${bundle.pendingReviews.size}",
                subValue = "Session queued: ${liveState.stats.pendingReviewTrades}",
                valueColor = tradingColors.breakeven,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Dup Skipped",
                value = "${liveState.stats.duplicatesSkipped}",
                subValue = "Static skip: ${liveState.stats.framesSkippedStatic}",
                valueColor = tradingColors.gold,
                modifier = Modifier.weight(1f),
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiMetricCard(
                label = "Session Time",
                value = IstTimeEngine.formatDuration(liveState.stats.elapsedSeconds),
                subValue = "Last frame: ${liveState.lastCapturedFrameTimeIst}",
                valueColor = tradingColors.holographicBlue,
                modifier = Modifier.weight(1f),
            )
            KpiMetricCard(
                label = "Last AI Check",
                value = liveState.lastAnalysisTimeIst,
                subValue = "Captured: ${liveState.stats.framesCaptured}",
                valueColor = tradingColors.gold,
                modifier = Modifier.weight(1f),
            )
        }

        // Open Trade Context Tracker
        if (liveState.currentOpenContextSummary.isNotBlank()) {
            TerminalCard(modifier = Modifier.fillMaxWidth()) {
                Text("Active Open Position Context", style = MaterialTheme.typography.labelSmall, color = tradingColors.holographicBlue)
                Spacer(Modifier.height(4.dp))
                Text(liveState.currentOpenContextSummary, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily))
                Text(
                    "Not saved yet — waiting for confirmed closed-position evidence.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Genuine Real-Time Activity Log
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Live Activity Log (Real Events · IST)", style = MaterialTheme.typography.titleSmall, color = tradingColors.gold)
                if (liveState.activityLog.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { AutoBacktestEngine.clearLogs() },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Clear")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (liveState.activityLog.isEmpty()) {
                Text(
                    text = "No events yet. Tap Start Auto Backtesting and approve screen capture to begin live monitoring.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                liveState.activityLog.take(30).forEach { entry ->
                    val color = when (entry.level) {
                        ActivityLogLevel.SUCCESS -> tradingColors.profit
                        ActivityLogLevel.WARNING -> tradingColors.breakeven
                        ActivityLogLevel.ERROR -> tradingColors.loss
                        ActivityLogLevel.INFO -> MaterialTheme.colorScheme.onSurface
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = entry.timeLabelIst,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = entry.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = color,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HorizontalDivider(color = tradingColors.cardBorder.copy(alpha = 0.25f))
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}
