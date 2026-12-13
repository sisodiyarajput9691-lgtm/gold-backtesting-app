package com.example.ui.screens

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
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ai.AppCheckDiagnostics
import com.example.ai.AppCheckVerificationState
import com.example.analytics.IstTimeEngine
import com.example.data.local.ScreenshotStorageManager
import com.example.model.BreakevenMode
import com.example.model.TimeBucketMode
import com.example.model.UserSettings
import com.example.model.WinRateDenominatorMode
import com.example.ui.components.DebugAppCheckDiagnosticCard
import com.example.ui.components.IstTimePickerDialog
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun SettingsScreen(
    bundle: GoldEdgeUiBundle,
    storageStats: ScreenshotStorageManager.StorageStats,
    appCheckDiag: AppCheckDiagnostics,
    hasPendingRetryScreenshots: Boolean,
    onSaveSettings: (UserSettings) -> Unit,
    onToggleDemoMode: (Boolean) -> Unit,
    onToggleAiStrictMode: (Boolean) -> Unit,
    onToggleAiDuplicateCheck: (Boolean) -> Unit,
    onToggleReducedMotion: (Boolean) -> Unit = {},
    onClearExtractionCache: () -> Unit = {},
    onCleanupOrphanScreenshots: () -> Unit,
    onOpenBackupRestore: () -> Unit,
    onVerifyAppCheck: () -> Unit,
    onVerifyAndRetryGemini: () -> Unit,
    onRefreshDebugTokenSnapshot: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val s = bundle.settings

    var initialBalance by remember(s) { mutableStateOf(s.initialBalance.toString()) }
    var defaultInstrument by remember(s) { mutableStateOf(s.defaultInstrument) }
    var defaultCurrency by remember(s) { mutableStateOf(s.defaultCurrency) }
    var defaultRiskPct by remember(s) { mutableStateOf(s.defaultRiskPercent.toString()) }
    var contractMultiplier by remember(s) { mutableStateOf(s.contractMultiplier.toString()) }

    var asiaStart by remember(s) { mutableStateOf(IstTimeEngine.formatMinuteOfDay(s.asiaStartMinute)) }
    var asiaEnd by remember(s) { mutableStateOf(IstTimeEngine.formatMinuteOfDay(s.asiaEndMinute)) }
    var londonStart by remember(s) { mutableStateOf(IstTimeEngine.formatMinuteOfDay(s.londonStartMinute)) }
    var londonEnd by remember(s) { mutableStateOf(IstTimeEngine.formatMinuteOfDay(s.londonEndMinute)) }
    var nyStart by remember(s) { mutableStateOf(IstTimeEngine.formatMinuteOfDay(s.newYorkStartMinute)) }
    var nyEnd by remember(s) { mutableStateOf(IstTimeEngine.formatMinuteOfDay(s.newYorkEndMinute)) }
    var customName by remember(s) { mutableStateOf(s.customSessionName) }
    var customStart by remember(s) { mutableStateOf(IstTimeEngine.formatMinuteOfDay(s.customStartMinute)) }
    var customEnd by remember(s) { mutableStateOf(IstTimeEngine.formatMinuteOfDay(s.customEndMinute)) }

    var timeBucketMode by remember(s) { mutableStateOf(s.timeBucketModeEnum()) }
    var customInterval by remember(s) { mutableStateOf(s.customIntervalMinutes.toString()) }
    var breakevenMode by remember(s) { mutableStateOf(s.breakevenModeEnum()) }
    var winRateMode by remember(s) { mutableStateOf(s.winRateDenominatorEnum()) }
    var darkTheme by remember(s) { mutableStateOf(s.darkThemeEnabled) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Journal & Analytics Settings",
            subtitle = "Stored locally with Room SQLite · Timezone fixed to Asia/Kolkata (IST, UTC+05:30)",
        )

        // DEBUG-ONLY Phone-Friendly App Check Token Setup (strictly omitted in release builds)
        if (BuildConfig.DEBUG) {
            DebugAppCheckDiagnosticCard(
                diagnostics = appCheckDiag,
                hasPendingRetryScreenshots = hasPendingRetryScreenshots,
                onVerifyAppCheck = onVerifyAppCheck,
                onVerifyAndRetryGemini = onVerifyAndRetryGemini,
                onRefreshSnapshot = onRefreshDebugTokenSnapshot,
                onShowMessage = onShowMessage,
            )
        }

        // Account & Risk Defaults
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Account & Backtest Defaults", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = initialBalance,
                    onValueChange = { initialBalance = it },
                    label = { Text("Initial Balance") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = defaultCurrency,
                    onValueChange = { defaultCurrency = it },
                    label = { Text("Currency (USD/INR)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = defaultInstrument,
                    onValueChange = { defaultInstrument = it },
                    label = { Text("Default Instrument") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = defaultRiskPct,
                    onValueChange = { defaultRiskPct = it },
                    label = { Text("Default Risk %") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = contractMultiplier,
                onValueChange = { contractMultiplier = it },
                label = { Text("XAUUSD $/Point Auto-Calc Multiplier (Configurable)") },
                supportingText = { Text("Used only when tapping Auto-Calc on entry form. Never assumed universally.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Timezone: Asia/Kolkata (IST, UTC+05:30) — Locked for deterministic Trader Casa backtesting",
                style = MaterialTheme.typography.bodySmall,
                color = tradingColors.gold,
            )
        }

        // Editable IST Session Boundaries (DST-aware)
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Trading Session Boundaries (IST · 12h AM/PM)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Text(
                "Edit freely when US/UK Daylight Saving Time shifts London or New York hours. Overnight windows (e.g., 05:30 PM → 03:00 AM) are supported.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            SessionTimeRow("Asian Session", asiaStart, asiaEnd, { asiaStart = it }, { asiaEnd = it })
            Spacer(Modifier.height(8.dp))
            SessionTimeRow("London Session", londonStart, londonEnd, { londonStart = it }, { londonEnd = it })
            Spacer(Modifier.height(8.dp))
            SessionTimeRow("New York Session", nyStart, nyEnd, { nyStart = it }, { nyEnd = it })
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = customName,
                onValueChange = { customName = it },
                label = { Text("Custom Session Label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            SessionTimeRow("Custom Window", customStart, customEnd, { customStart = it }, { customEnd = it })
        }

        // Analytics Engine Rules
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Calculation Engine Preferences", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            Text("Default Time Analysis Granularity", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeBucketMode.entries.forEach { mode ->
                    FilterChip(
                        selected = timeBucketMode == mode,
                        onClick = { timeBucketMode = mode },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tradingColors.goldContainer,
                            selectedLabelColor = tradingColors.gold,
                        ),
                    )
                }
            }
            if (timeBucketMode == TimeBucketMode.CUSTOM) {
                OutlinedTextField(
                    value = customInterval,
                    onValueChange = { customInterval = it },
                    label = { Text("Custom Interval (15–240 minutes)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(10.dp))
            Text("Breakeven Streak Treatment", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BreakevenMode.entries.forEach { bm ->
                    FilterChip(
                        selected = breakevenMode == bm,
                        onClick = { breakevenMode = bm },
                        label = { Text(bm.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tradingColors.goldContainer,
                            selectedLabelColor = tradingColors.gold,
                        ),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Win/Loss Rate Denominator", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WinRateDenominatorMode.entries.forEach { wm ->
                    FilterChip(
                        selected = winRateMode == wm,
                        onClick = { winRateMode = wm },
                        label = { Text(wm.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tradingColors.goldContainer,
                            selectedLabelColor = tradingColors.gold,
                        ),
                    )
                }
            }
        }

        // Theme, Demo Mode & Backup
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Appearance & Data Safety", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Dark Terminal Theme (Default)", style = MaterialTheme.typography.titleSmall)
                    Text("Obsidian charcoal surface with gold & emerald accents", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = darkTheme, onCheckedChange = { darkTheme = it })
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Reduced Motion (Vivo T2x / 60Hz Battery Mode)", style = MaterialTheme.typography.titleSmall)
                    Text("Disables non-essential chart reveal animations for instant rendering", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = bundle.appPreferences.reducedMotionEnabled,
                    onCheckedChange = onToggleReducedMotion,
                    modifier = Modifier.testTag("settings_reduced_motion_switch"),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Isolated Demo Preview Mode", style = MaterialTheme.typography.titleSmall)
                    Text("Preview all charts with sample XAUUSD data without touching real trades", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = bundle.demoModeActive, onCheckedChange = onToggleDemoMode)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onOpenBackupRestore,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open CSV / Excel / JSON Backup & Restore")
            }
        }

        // Save Button
        Button(
            onClick = {
                val updated = s.copy(
                    initialBalance = initialBalance.toDoubleOrNull()?.coerceAtLeast(1.0) ?: s.initialBalance,
                    defaultInstrument = defaultInstrument.trim().ifBlank { "XAUUSD" },
                    defaultCurrency = defaultCurrency.trim().ifBlank { "USD" },
                    timezone = "Asia/Kolkata",
                    defaultRiskPercent = defaultRiskPct.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: s.defaultRiskPercent,
                    contractMultiplier = contractMultiplier.toDoubleOrNull()?.coerceAtLeast(0.0001) ?: s.contractMultiplier,
                    asiaStartMinute = IstTimeEngine.parseMinuteOfDay(asiaStart) ?: s.asiaStartMinute,
                    asiaEndMinute = IstTimeEngine.parseMinuteOfDay(asiaEnd) ?: s.asiaEndMinute,
                    londonStartMinute = IstTimeEngine.parseMinuteOfDay(londonStart) ?: s.londonStartMinute,
                    londonEndMinute = IstTimeEngine.parseMinuteOfDay(londonEnd) ?: s.londonEndMinute,
                    newYorkStartMinute = IstTimeEngine.parseMinuteOfDay(nyStart) ?: s.newYorkStartMinute,
                    newYorkEndMinute = IstTimeEngine.parseMinuteOfDay(nyEnd) ?: s.newYorkEndMinute,
                    customSessionName = customName.trim().ifBlank { "Custom" },
                    customStartMinute = IstTimeEngine.parseMinuteOfDay(customStart) ?: s.customStartMinute,
                    customEndMinute = IstTimeEngine.parseMinuteOfDay(customEnd) ?: s.customEndMinute,
                    timeBucketMode = timeBucketMode.name,
                    customIntervalMinutes = customInterval.toLongOrNull()?.coerceIn(15L, 240L) ?: s.customIntervalMinutes,
                    breakevenMode = breakevenMode.name,
                    winRateDenominatorMode = winRateMode.name,
                    darkThemeEnabled = darkTheme,
                )
                onSaveSettings(updated)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("save_settings_button"),
        ) {
            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Save Settings")
        }

        // AI Screenshot Analyzer Configuration
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = tradingColors.gold, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("AI Screenshot Analyzer", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
                }
                StatusPill("GEMINI VISION", tradingColors.profit, tradingColors.profitContainer)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Live Gemini Vision active via Firebase AI Logic (Primary: gemini-4-hydrogen · Failover: gemini-3.5-flash-lite). No API key embedded in APK; no Google Sign-In or Firestore required.",
                style = MaterialTheme.typography.bodySmall,
                color = tradingColors.profit,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "App Check: ${appCheckDiag.providerInstalled} · ${appCheckDiag.verificationState.badge}" +
                    (appCheckDiag.lastError?.takeIf { appCheckDiag.verificationState == AppCheckVerificationState.FAILED }?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = when (appCheckDiag.verificationState) {
                    AppCheckVerificationState.VERIFIED -> tradingColors.profit
                    AppCheckVerificationState.FAILED -> tradingColors.loss
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Strict No-Guessing Mode", style = MaterialTheme.typography.titleSmall)
                    Text("Always mark unreadable fields as UNKNOWN instead of estimating", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = bundle.appPreferences.aiStrictNoGuessingMode,
                    onCheckedChange = onToggleAiStrictMode,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Automatic Duplicate Detection", style = MaterialTheme.typography.titleSmall)
                    Text("Match SHA-256 screenshot hashes and entry fingerprints before saving", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = bundle.appPreferences.aiAutoDuplicateCheck,
                    onCheckedChange = onToggleAiDuplicateCheck,
                )
            }
        }

        // Screenshot Storage Management
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Storage, contentDescription = null, tint = tradingColors.gold, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Screenshot Storage & Local Room DB", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Private screenshots stored: ${storageStats.fileCount} file(s) · ${ScreenshotStorageManager.formatBytes(storageStats.totalBytes)}",
                style = MaterialTheme.typography.bodyMedium,
                color = tradingColors.gold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "All trades, partial exits, strategies, screenshots, and verified SHA-256 extraction cache are stored privately on-device using Room SQLite v4 + DataStore. No login or cloud database is required.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onClearExtractionCache,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clear_extraction_cache_button"),
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Clear Verified Gemini Extraction Cache")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onCleanupOrphanScreenshots,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cleanup_orphan_screenshots_button"),
            ) {
                Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Clean Up Unreferenced Screenshot Files")
            }
        }

        // Application Information
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = tradingColors.gold, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Application Information", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            Text("GOLD EDGE · Quantum Titanium X (AI XAUUSD Trading Intelligence)", style = MaterialTheme.typography.bodySmall)
            Text("Package: com.aistudio.goldedge.vxkrmn", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Timezone: Asia/Kolkata (IST) · 12h AM/PM · Room v4 + Gemini Vision + AI Coach", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SessionTimeRow(
    label: String,
    start: String,
    end: String,
    onStartChange: (String) -> Unit,
    onEndChange: (String) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = start,
                onValueChange = onStartChange,
                label = { Text("Start (AM/PM)") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { showStartPicker = true }) {
                        Icon(
                            imageVector = Icons.Filled.AccessTime,
                            contentDescription = "Pick $label start time",
                            tint = tradingColors.gold,
                        )
                    }
                },
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = end,
                onValueChange = onEndChange,
                label = { Text("End (AM/PM)") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { showEndPicker = true }) {
                        Icon(
                            imageVector = Icons.Filled.AccessTime,
                            contentDescription = "Pick $label end time",
                            tint = tradingColors.gold,
                        )
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showStartPicker) {
        IstTimePickerDialog(
            title = "$label Start",
            initialTimeText = start,
            onConfirm = { picked ->
                onStartChange(picked)
                showStartPicker = false
            },
            onDismiss = { showStartPicker = false },
        )
    }
    if (showEndPicker) {
        IstTimePickerDialog(
            title = "$label End",
            initialTimeText = end,
            onConfirm = { picked ->
                onEndChange(picked)
                showEndPicker = false
            },
            onDismiss = { showEndPicker = false },
        )
    }
}
