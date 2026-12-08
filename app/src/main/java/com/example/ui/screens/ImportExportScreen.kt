package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.CsvBackupManager
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.UserSettings
import com.example.ui.components.ErrorBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.viewmodel.GoldEdgeUiBundle

@Composable
fun ImportExportScreen(
    bundle: GoldEdgeUiBundle,
    onConfirmCsvImport: (List<Trade>) -> Unit,
    onConfirmBackupRestore: (List<Trade>, List<Strategy>, UserSettings?) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val tradingColors = LocalTradingColors.current

    var csvPreview by remember { mutableStateOf<CsvBackupManager.CsvImportPreview?>(null) }
    var backupPreview by remember { mutableStateOf<CsvBackupManager.BackupRestorePreview?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }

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

    // SAF CSV Import -> Preview first!
    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                csvPreview = CsvBackupManager.parseCsvForPreview(content, bundle.allTrades, bundle.settings)
                localError = null
            } catch (e: Exception) {
                localError = "Could not read CSV file: ${e.localizedMessage}"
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
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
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
            title = "Import / Export & Cloud Backup",
            subtitle = "IST-validated CSV/Excel trade exchange & complete database backup/restore",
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
                    modifier = Modifier.weight(1f).testTag("export_csv_button"),
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export CSV")
                }
                OutlinedButton(
                    onClick = { exportExcelLauncher.launch("gold_edge_trades_ist.xls") },
                    modifier = Modifier.weight(1f).testTag("export_excel_button"),
                ) {
                    Icon(Icons.Filled.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export Excel")
                }
            }
        }

        // Import CSV Section with Validation & Preview
        TerminalCard(modifier = Modifier.fillMaxWidth()) {
            Text("Import Trades from CSV", style = MaterialTheme.typography.titleMedium, color = tradingColors.gold)
            Spacer(Modifier.height(4.dp))
            Text(
                "Interprets local timestamps in Asia/Kolkata (IST), validates column mappings, flags duplicates, and previews before saving. Never overwrites existing trades.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { importCsvLauncher.launch(arrayOf("text/*", "text/csv", "application/vnd.ms-excel", "*/*")) },
                modifier = Modifier.fillMaxWidth().testTag("import_csv_button"),
            ) {
                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Select CSV File to Preview & Validate")
            }

            csvPreview?.let { preview ->
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = tradingColors.cardBorder)
                Spacer(Modifier.height(10.dp))
                Text("Import Preview", style = MaterialTheme.typography.titleSmall, color = tradingColors.gold)
                Text(
                    text = "Detected columns (${preview.detectedColumns.size}): ${preview.detectedColumns.take(8).joinToString(", ")}${if (preview.detectedColumns.size > 8) "…" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill("${preview.validNonDuplicateTrades.size} Ready", tradingColors.profit, tradingColors.profitContainer)
                    StatusPill("${preview.duplicateCount} Duplicates Skipped", tradingColors.breakeven, tradingColors.goldContainer)
                    StatusPill("${preview.invalidCount} Invalid", tradingColors.loss, tradingColors.lossContainer)
                }
                Spacer(Modifier.height(8.dp))
                preview.rows.take(10).forEach { row ->
                    val statusText = when {
                        row.error != null -> "Row ${row.rowNumber} ERROR: ${row.error}"
                        row.duplicateWarning -> "Row ${row.rowNumber} DUPLICATE: ${row.rawSummary}"
                        else -> "Row ${row.rowNumber} OK: ${row.rawSummary}"
                    }
                    val color = when {
                        row.error != null -> tradingColors.loss
                        row.duplicateWarning -> tradingColors.breakeven
                        else -> tradingColors.profit
                    }
                    Text(statusText, style = MaterialTheme.typography.bodySmall, color = color)
                }
                if (preview.rows.size > 10) {
                    Text("…and ${preview.rows.size - 10} more rows.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onConfirmCsvImport(preview.validNonDuplicateTrades)
                            csvPreview = null
                        },
                        enabled = preview.validNonDuplicateTrades.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Confirm Import (${preview.validNonDuplicateTrades.size})")
                    }
                    TextButton(onClick = { csvPreview = null }) { Text("Cancel") }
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
                    modifier = Modifier.weight(1f).testTag("backup_json_button"),
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Backup JSON")
                }
                OutlinedButton(
                    onClick = { restoreJsonBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.weight(1f).testTag("restore_json_button"),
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
                            modifier = Modifier.weight(1f),
                        ) { Text("Confirm Restore") }
                        TextButton(onClick = { backupPreview = null }) { Text("Cancel") }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
