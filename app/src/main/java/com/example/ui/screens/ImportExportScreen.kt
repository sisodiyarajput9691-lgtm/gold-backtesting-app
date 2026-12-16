package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.analytics.IstTimeEngine
import com.example.data.CsvBackupManager
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.UserSettings
import com.example.ui.components.ErrorBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.CsvImportUiState
import com.example.viewmodel.GoldEdgeUiBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PreviewRowFilter(val label: String) {
    ALL("All"),
    ISSUES("Warnings / Errors"),
    DUPLICATES("Duplicates"),
    VALID("Valid"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportExportScreen(
    bundle: GoldEdgeUiBundle,
    csvImportState: CsvImportUiState = CsvImportUiState(),
    isSaving: Boolean = false,
    onParseCsvFile: (fileName: String, content: String) -> Unit = { _, _ -> },
    onUpdateCsvMapping: (CsvBackupManager.CsvTargetField, Int?) -> Unit = { _, _ -> },
    onClearCsvPreview: () -> Unit = {},
    onConfirmCsvPreviewImport: () -> Unit = {},
    onConfirmBackupRestore: (List<Trade>, List<Strategy>, UserSettings?) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tradingColors = LocalTradingColors.current

    var backupPreview by remember { mutableStateOf<CsvBackupManager.BackupRestorePreview?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showColumnMapper by remember { mutableStateOf(false) }
    var rowFilter by remember { mutableStateOf(PreviewRowFilter.ALL) }

    // SAF CSV Export
    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = CsvBackupManager.exportTradesToCsv(bundle.allTrades)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("Exported ${bundle.allTrades.size} trades to CSV")
            } catch (e: Exception) {
                localError = "CSV export failed: ${e.localizedMessage}"
            }
        }
    }

    // SAF Excel SpreadsheetML (.xls) Export
    val exportExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.ms-excel")
    ) { uri ->
        if (uri != null) {
            try {
                val xls = CsvBackupManager.exportTradesToExcelXml(bundle.allTrades)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(xls.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("Exported ${bundle.allTrades.size} trades to Excel workbook (.xls)")
            } catch (e: Exception) {
                localError = "Excel export failed: ${e.localizedMessage}"
            }
        }
    }

    // SAF CSV Import -> Non-blocking read & background parse preview
    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val (fileName, content) = withContext(Dispatchers.IO) {
                        val resolvedName = resolveDisplayName(context, uri)
                        val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                            stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        } ?: ""
                        resolvedName to text
                    }
                    localError = null
                    showColumnMapper = false
                    rowFilter = PreviewRowFilter.ALL
                    onParseCsvFile(fileName, content)
                } catch (e: Exception) {
                    localError = "Could not read CSV file: ${e.localizedMessage ?: "Unsupported file"}"
                }
            }
        }
    }

    // SAF Full JSON Backup Export
    val exportJsonBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = CsvBackupManager.exportFullBackupJson(bundle.allTrades, bundle.strategies, bundle.settings)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                onShowMessage("Complete Gold Edge database backup saved")
            } catch (e: Exception) {
                localError = "Backup export failed: ${e.localizedMessage}"
            }
        }
    }

    // SAF Full JSON Backup Restore -> Preview first!
    val restoreJsonBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                backupPreview = CsvBackupManager.parseBackupJsonForPreview(content, bundle.allTrades)
                localError = null
            } catch (e: Exception) {
                localError = "Could not read backup JSON: ${e.localizedMessage}"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("import_export_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionHeader(
            title = "Import / Export & Local Backup",
            subtitle = "IST-validated CSV/Excel trade exchange, column mapper & complete database backup/restore",
        )

        if (localError != null) {
            ErrorBanner(message = localError!!, onDismiss = { localError = null })
        }

        // Export Trades Section
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Export Trade Ledger", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Export all ${bundle.allTrades.size} saved XAUUSD trades with Asia/Kolkata timestamps.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { exportCsvLauncher.launch("gold_edge_trades_ist.csv") },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("export_csv_button"),
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export CSV")
                }
                OutlinedButton(
                    onClick = { exportExcelLauncher.launch("gold_edge_trades_ist.xls") },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("export_excel_button"),
                ) {
                    Icon(Icons.Filled.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export Excel")
                }
            }
        }

        // Import CSV Section with Validation, Column Mapping & Preview
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Import Backtest CSV", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Supports comma, semicolon, and tab CSVs with Asia/Kolkata (IST) dates, Hold Time, flexible time formats, Achieved R:R validation, duplicate detection, and manual column mapping.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    importCsvLauncher.launch(
                        arrayOf("text/*", "text/csv", "text/comma-separated-values", "application/csv", "application/vnd.ms-excel", "*/*")
                    )
                },
                enabled = !csvImportState.isParsing && !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("import_csv_button"),
            ) {
                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Select CSV File to Preview & Validate")
            }

            if (csvImportState.isParsing) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Parsing ${csvImportState.fileName} (${(csvImportState.progressPercent * 100).toInt()}%)…",
                    style = MaterialTheme.typography.labelMedium,
                    color = tradingColors.gold,
                )
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { csvImportState.progressPercent.coerceIn(0f, 1f) },
                    color = tradingColors.gold,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                )
            }

            if (csvImportState.error != null) {
                Spacer(Modifier.height(10.dp))
                ErrorBanner(
                    message = csvImportState.error,
                    onDismiss = onClearCsvPreview,
                )
            }

            csvImportState.preview?.let { preview ->
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = tradingColors.cardBorder)
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Import Preview · ${preview.fileName.ifBlank { csvImportState.fileName }}",
                            style = MaterialTheme.typography.titleSmall,
                            color = tradingColors.gold,
                        )
                        val delimLabel = when (preview.delimiterUsed) {
                            ';' -> "Semicolon (;)"
                            '\t' -> "Tab (\\t)"
                            else -> "Comma (,)"
                        }
                        Text(
                            text = "Delimiter: $delimLabel · Columns (${preview.detectedColumns.size}): ${preview.detectedColumns.take(7).joinToString(", ")}${if (preview.detectedColumns.size > 7) "…" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showColumnMapper = !showColumnMapper },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("toggle_column_mapper_button"),
                ) {
                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (showColumnMapper || preview.columnMapping.needsManualMapping) {
                            "Hide Column Mapping"
                        } else {
                            "Adjust Column Mapping (${preview.columnMapping.assignments.count { it.value != null }} mapped)"
                        }
                    )
                }

                if (showColumnMapper || preview.columnMapping.needsManualMapping) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, tradingColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (preview.columnMapping.missingRequiredFields.isNotEmpty()) {
                                Text(
                                    text = "Required columns needed: ${preview.columnMapping.missingRequiredFields.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tradingColors.loss,
                                )
                            } else {
                                Text(
                                    text = "Verify or reassign CSV column mappings before importing:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            CsvBackupManager.CsvTargetField.entries.forEach { field ->
                                val assignedIdx = preview.columnMapping.assignments[field]
                                val assignedLabel = assignedIdx?.let { idx ->
                                    val header = preview.detectedColumns.getOrNull(idx) ?: "Column ${idx + 1}"
                                    "#${idx + 1}: $header"
                                } ?: "Not Mapped"
                                var menuExpanded by remember { mutableStateOf(false) }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (field.required) "${field.label} *" else field.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.weight(0.46f),
                                    )
                                    Box(modifier = Modifier.weight(0.54f)) {
                                        OutlinedButton(
                                            onClick = { menuExpanded = true },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("map_col_${field.name.lowercase()}"),
                                        ) {
                                            Text(
                                                text = assignedLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Not Mapped") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onUpdateCsvMapping(field, null)
                                                },
                                            )
                                            preview.detectedColumns.forEachIndexed { colIdx, colName ->
                                                DropdownMenuItem(
                                                    text = { Text("#${colIdx + 1}: ${colName.ifBlank { "(Unnamed)" }}") },
                                                    onClick = {
                                                        menuExpanded = false
                                                        onUpdateCsvMapping(field, colIdx)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusPill("${preview.totalRecordsFound} Total", tradingColors.info, tradingColors.info.copy(alpha = 0.14f))
                    StatusPill("${preview.validNonDuplicateTrades.size} Valid Ready", tradingColors.profit, tradingColors.profitContainer)
                    StatusPill("${preview.duplicateCount} Duplicates", tradingColors.breakeven, tradingColors.goldContainer)
                    StatusPill("${preview.invalidCount} Invalid", tradingColors.loss, tradingColors.lossContainer)
                    StatusPill("${preview.missingValuesCount} Missing Values", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
                    if (preview.invalidDateCount > 0) {
                        StatusPill("${preview.invalidDateCount} Invalid Dates", tradingColors.loss, tradingColors.lossContainer)
                    }
                    if (preview.invalidRrCount > 0) {
                        StatusPill("${preview.invalidRrCount} Invalid R:R", tradingColors.breakeven, tradingColors.goldContainer)
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PreviewRowFilter.entries.forEach { rf ->
                        FilterChip(
                            selected = rowFilter == rf,
                            onClick = { rowFilter = rf },
                            label = { Text(rf.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                val filteredRows = remember(preview.rows, rowFilter) {
                    when (rowFilter) {
                        PreviewRowFilter.ALL -> preview.rows
                        PreviewRowFilter.ISSUES -> preview.rows.filter { it.error != null || it.warning != null || it.isInvalidRr || it.isInvalidDate }
                        PreviewRowFilter.DUPLICATES -> preview.rows.filter { it.duplicateWarning }
                        PreviewRowFilter.VALID -> preview.rows.filter { it.error == null && !it.duplicateWarning }
                    }
                }

                if (filteredRows.isEmpty()) {
                    Text(
                        text = "No rows match this preview filter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    filteredRows.take(25).forEach { row ->
                        val statusText = when {
                            row.error != null -> "Row ${row.rowNumber} ERROR: ${row.error}"
                            row.duplicateWarning -> "Row ${row.rowNumber} DUPLICATE: ${row.rawSummary}"
                            row.warning != null -> "Row ${row.rowNumber} WARN (${row.warning}): ${row.rawSummary}"
                            else -> "Row ${row.rowNumber} OK: ${row.rawSummary}"
                        }
                        val color = when {
                            row.error != null -> tradingColors.loss
                            row.duplicateWarning || row.warning != null -> tradingColors.breakeven
                            else -> tradingColors.profit
                        }
                        Text(statusText, style = MaterialTheme.typography.bodySmall, color = color)
                    }
                    if (filteredRows.size > 25) {
                        Text(
                            text = "…and ${filteredRows.size - 25} more matching rows.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onConfirmCsvPreviewImport,
                        enabled = !isSaving && preview.validNonDuplicateTrades.isNotEmpty() && !preview.columnMapping.needsManualMapping,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("confirm_csv_import_button"),
                    ) {
                        Text("Confirm Import (${preview.validNonDuplicateTrades.size})")
                    }
                    TextButton(
                        onClick = onClearCsvPreview,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Cancel")
                    }
                }
            }
        }

        // Complete Database Backup & Restore
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Complete Database Backup & Restore (JSON)", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Saves or restores all trades, strategies, and IST session settings safely without overwriting existing trade entries.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { exportJsonBackupLauncher.launch("gold_edge_backup.json") },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("backup_json_button"),
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Backup JSON")
                }
                OutlinedButton(
                    onClick = { restoreJsonBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("restore_json_button"),
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore JSON")
                }
            }

            backupPreview?.let { bp ->
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = tradingColors.cardBorder)
                Spacer(Modifier.height(8.dp))
                if (bp.error != null) {
                    ErrorBanner(message = bp.error)
                } else {
                    Text(
                        "Backup ready: ${bp.newTrades.size} new trades (${bp.duplicateTradesCount} duplicates skipped), ${bp.strategies.size} strategies, ${if (bp.settings != null) "settings included" else "no settings"}.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onConfirmBackupRestore(bp.newTrades, bp.strategies, bp.settings)
                                backupPreview = null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp),
                        ) { Text("Confirm Restore") }
                        TextButton(
                            onClick = { backupPreview = null },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text("Cancel") }
                    }
                }
            }
        }

        // Persistent CSV Import History
        TerminalCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("csv_import_history_card"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.History, contentDescription = null, tint = tradingColors.gold, modifier = Modifier.size(18.dp))
                    Text("CSV Import History (${bundle.importHistory.size})", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
                }
            }
            Spacer(Modifier.height(6.dp))
            if (bundle.importHistory.isEmpty()) {
                Text(
                    text = "No CSV imports recorded yet. Completed imports will be logged here with IST timestamps and counts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    bundle.importHistory.take(15).forEach { entry ->
                        val dateDisplay = IstTimeEngine.formatDateDdMmYyyy(entry.importedDateIst)
                        val timeDisplay = IstTimeEngine.formatStoredTime12Hour(entry.importedTimeIst, entry.importedAtEpochMillis)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, tradingColors.cardBorder),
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
                                        text = entry.fileName,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val isWarn = entry.status.contains("WARN", ignoreCase = true)
                                    StatusPill(
                                        text = entry.status,
                                        color = if (isWarn) tradingColors.breakeven else tradingColors.profit,
                                        containerColor = if (isWarn) tradingColors.goldContainer else tradingColors.profitContainer,
                                    )
                                }
                                Text(
                                    text = "$dateDisplay $timeDisplay IST · Imported ${entry.importedCount}/${entry.totalRowsFound} · Dup ${entry.skippedDuplicatesCount} · Invalid ${entry.invalidCount}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (entry.notes.isNotBlank()) {
                                    Text(
                                        text = entry.notes,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tradingColors.breakeven,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "backtest_import.csv"
    } catch (_: Exception) {
        uri.lastPathSegment?.substringAfterLast('/') ?: "backtest_import.csv"
    }
}

