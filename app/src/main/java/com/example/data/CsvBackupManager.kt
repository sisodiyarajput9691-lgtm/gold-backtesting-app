package com.example.data

import com.example.analytics.AchievedRrStatus
import com.example.analytics.IstTimeEngine
import com.example.analytics.RiskRewardParser
import com.example.model.ScreenshotStage
import com.example.model.SessionKey
import com.example.model.Strategy
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeExit
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeScreenshot
import com.example.model.TradeStatus
import com.example.model.UserSettings
import java.util.Locale
import kotlin.math.abs

/**
 * Handles RFC-4180 CSV import/export (Excel-compatible UTF-8 with BOM),
 * Excel SpreadsheetML (.xls) export, flexible backtest CSV column mapping,
 * and full JSON backup/restore with IST timestamp validation and duplicate detection.
 */
object CsvBackupManager {

    val CSV_HEADERS = listOf(
        "trade_id", "instrument", "strategy", "setup", "direction", "status",
        "entry_date_ist", "entry_time_ist", "exit_date_ist", "exit_time_ist",
        "entry_price", "exit_price", "stop_loss", "take_profit", "mfe", "mae",
        "risk_amount", "risk_percent", "reward_amount", "actual_pnl", "r_multiple",
        "planned_rr", "realized_rr", "session", "entry_reason", "exit_reason",
        "notes", "rule_followed", "tags"
    )

    enum class CsvTargetField(val label: String, val required: Boolean = false) {
        DATE("Date (IST)", required = true),
        DAY("Day (Optional)"),
        RESULT("Result / Outcome", required = true),
        ENTRY_TIME("Entry Time (IST)"),
        HOLD_TIME("Hold Time"),
        EXIT_TIME("Exit Time (IST)"),
        RTR_ACHIEVE("RTR / Achieved R:R"),
        INSTRUMENT("Instrument"),
        STRATEGY("Strategy"),
        DIRECTION("Direction"),
        ACTUAL_PNL("Actual P&L ($)"),
        PLANNED_RR("Planned R:R"),
    }

    data class CsvColumnMapping(
        val assignments: Map<CsvTargetField, Int?> = emptyMap(),
        val autoDetected: Boolean = true,
        val needsManualMapping: Boolean = false,
        val missingRequiredFields: List<String> = emptyList(),
    )

    data class ImportRowPreview(
        val rowNumber: Int,
        val trade: Trade?,
        val error: String? = null,
        val duplicateWarning: Boolean = false,
        val rawSummary: String = "",
        val warning: String? = null,
        val isMissingValues: Boolean = false,
        val isInvalidDate: Boolean = false,
        val isInvalidRr: Boolean = false,
    )

    data class CsvImportPreview(
        val detectedColumns: List<String>,
        val rows: List<ImportRowPreview>,
        val validNonDuplicateTrades: List<Trade>,
        val duplicateCount: Int,
        val invalidCount: Int,
        val delimiterUsed: Char = ',',
        val columnMapping: CsvColumnMapping = CsvColumnMapping(),
        val totalRecordsFound: Int = 0,
        val missingValuesCount: Int = 0,
        val invalidDateCount: Int = 0,
        val invalidRrCount: Int = 0,
        val fileName: String = "",
    )

    data class BackupRestorePreview(
        val trades: List<Trade>,
        val newTrades: List<Trade>,
        val duplicateTradesCount: Int,
        val strategies: List<Strategy>,
        val settings: UserSettings?,
        val error: String? = null,
    )

    // --- Export CSV (Excel UTF-8 BOM compatible) ---

    fun exportTradesToCsv(trades: List<Trade>, includeUtf8Bom: Boolean = true): String {
        val sb = StringBuilder()
        if (includeUtf8Bom) sb.append('\uFEFF')
        sb.appendLine(CSV_HEADERS.joinToString(","))
        trades.forEach { t ->
            val values = listOf(
                t.tradeCode,
                t.instrument,
                t.strategyName,
                t.setupName,
                t.direction,
                t.status,
                t.entryDateIst,
                t.entryTimeIst,
                t.exitDateIst,
                t.exitTimeIst,
                t.entryPrice.toString(),
                t.exitPrice.toString(),
                t.stopLoss?.toString() ?: "",
                t.takeProfit?.toString() ?: "",
                t.mfe?.toString() ?: "",
                t.mae?.toString() ?: "",
                t.riskAmount.toString(),
                t.riskPercent.toString(),
                t.rewardAmount.toString(),
                t.actualPnl.toString(),
                t.rMultiple.toString(),
                t.plannedRR.toString(),
                t.realizedRR.toString(),
                t.sessionName,
                t.entryReason,
                t.exitReason,
                t.notes,
                if (t.ruleFollowed) "Yes" else "No",
                t.tags.joinToString(";"),
            )
            sb.appendLine(values.joinToString(",") { escapeCsvField(it) })
        }
        return sb.toString()
    }

    /**
     * Generates a Microsoft Excel 2003+ XML Spreadsheet (.xls) workbook containing
     * both Trades and Summary sheets, readable directly by Microsoft Excel, LibreOffice, and Google Sheets.
     */
    fun exportTradesToExcelXml(trades: List<Trade>): String {
        fun xmlEscape(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<?mso-application progid="Excel.Sheet"?>""")
        sb.appendLine("""<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">""")
        sb.appendLine("""  <Worksheet ss:Name="XAUUSD Trades (IST)">""")
        sb.appendLine("""    <Table>""")
        sb.append("      <Row>")
        CSV_HEADERS.forEach { h ->
            sb.append("""<Cell><Data ss:Type="String">${xmlEscape(h)}</Data></Cell>""")
        }
        sb.appendLine("</Row>")
        trades.forEach { t ->
            val cols = listOf(
                "String" to t.tradeCode,
                "String" to t.instrument,
                "String" to t.strategyName,
                "String" to t.setupName,
                "String" to t.direction,
                "String" to t.status,
                "String" to t.entryDateIst,
                "String" to t.entryTimeIst,
                "String" to t.exitDateIst,
                "String" to t.exitTimeIst,
                "Number" to t.entryPrice.toString(),
                "Number" to t.exitPrice.toString(),
                "String" to (t.stopLoss?.toString() ?: ""),
                "String" to (t.takeProfit?.toString() ?: ""),
                "String" to (t.mfe?.toString() ?: ""),
                "String" to (t.mae?.toString() ?: ""),
                "Number" to t.riskAmount.toString(),
                "Number" to t.riskPercent.toString(),
                "Number" to t.rewardAmount.toString(),
                "Number" to t.actualPnl.toString(),
                "Number" to t.rMultiple.toString(),
                "Number" to t.plannedRR.toString(),
                "Number" to t.realizedRR.toString(),
                "String" to t.sessionName,
                "String" to t.entryReason,
                "String" to t.exitReason,
                "String" to t.notes,
                "String" to if (t.ruleFollowed) "Yes" else "No",
                "String" to t.tags.joinToString(";"),
            )
            sb.append("      <Row>")
            cols.forEach { (type, value) ->
                sb.append("""<Cell><Data ss:Type="$type">${xmlEscape(value)}</Data></Cell>""")
            }
            sb.appendLine("</Row>")
        }
        sb.appendLine("""    </Table>""")
        sb.appendLine("""  </Worksheet>""")
        sb.appendLine("""</Workbook>""")
        return sb.toString()
    }

    // --- CSV Delimiter & Header Auto-Detection ---

    fun detectDelimiter(cleanedContent: String): Char {
        val sampleLines = cleanedContent
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(8)
            .toList()
        if (sampleLines.isEmpty()) return ','

        val candidates = listOf(',', ';', '\t')
        var bestDelimiter = ','
        var bestScore = -1

        for (delim in candidates) {
            val counts = sampleLines.map { line -> countFieldsOutsideQuotes(line, delim) }
            val headerCount = counts.firstOrNull() ?: 1
            if (headerCount >= 2) {
                val matchingRows = counts.count { it == headerCount }
                val score = headerCount * 10 + matchingRows * 5
                if (score > bestScore) {
                    bestScore = score
                    bestDelimiter = delim
                }
            }
        }
        return bestDelimiter
    }

    private fun countFieldsOutsideQuotes(line: String, delimiter: Char): Int {
        var inQuotes = false
        var count = 1
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (!inQuotes && c == delimiter) {
                count++
            }
            i++
        }
        return count
    }

    private fun normalizeHeaderKey(header: String): String =
        header.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

    fun autoDetectColumnMapping(rawHeaders: List<String>): CsvColumnMapping {
        val normalizedMap = rawHeaders.mapIndexed { idx, h ->
            normalizeHeaderKey(h) to idx
        }.toMap()

        fun findCol(vararg aliases: String): Int? {
            for (alias in aliases) {
                val key = normalizeHeaderKey(alias)
                if (normalizedMap.containsKey(key)) return normalizedMap[key]
            }
            return null
        }

        val assignments = linkedMapOf<CsvTargetField, Int?>(
            CsvTargetField.DATE to findCol("entry_date_ist", "entry_date", "date", "trade_date", "opendate"),
            CsvTargetField.DAY to findCol("day", "weekday", "day_of_week"),
            CsvTargetField.RESULT to findCol("status", "result", "outcome", "trade_result"),
            CsvTargetField.ENTRY_TIME to findCol("entry_time_ist", "entry_time", "open_time", "start_time", "time"),
            CsvTargetField.HOLD_TIME to findCol("hold_time", "holding_time", "duration", "hold_duration", "holding_duration"),
            CsvTargetField.EXIT_TIME to findCol("exit_time_ist", "exit_time", "close_time", "end_time"),
            CsvTargetField.RTR_ACHIEVE to findCol("rtr_achive", "rtr_achieve", "achieved_rr", "rr_achieved", "rtr", "achieved_r", "rtr_ratio"),
            CsvTargetField.INSTRUMENT to findCol("instrument", "symbol", "pair", "asset"),
            CsvTargetField.STRATEGY to findCol("strategy", "strategy_name", "system"),
            CsvTargetField.DIRECTION to findCol("direction", "side", "type", "bias"),
            CsvTargetField.ACTUAL_PNL to findCol("actual_pnl", "pnl", "profit", "net_pnl", "profit_loss"),
            CsvTargetField.PLANNED_RR to findCol("planned_rr", "target_rr"),
        )

        return evaluateColumnMapping(assignments, rawHeaders.size, autoDetected = true)
    }

    private fun evaluateColumnMapping(
        assignments: Map<CsvTargetField, Int?>,
        headerCount: Int,
        autoDetected: Boolean,
    ): CsvColumnMapping {
        val missing = mutableListOf<String>()
        if (assignments[CsvTargetField.DATE] == null) {
            missing.add(CsvTargetField.DATE.label)
        }
        val hasResultOrPnl = assignments[CsvTargetField.RESULT] != null ||
            assignments[CsvTargetField.ACTUAL_PNL] != null
        if (!hasResultOrPnl) {
            missing.add("Result / Outcome (or Actual P&L)")
        }
        val needsManual = headerCount < 2 || missing.isNotEmpty()
        return CsvColumnMapping(
            assignments = assignments,
            autoDetected = autoDetected,
            needsManualMapping = needsManual,
            missingRequiredFields = missing,
        )
    }

    private val recognizedOutcomeTokens = setOf(
        "win", "w", "profit", "p", "gain",
        "loss", "l", "sl", "stoploss",
        "breakeven", "break_even", "breakeven", "break even", "be",
        "partial_profit_break_even", "partial_be",
    )

    // --- CSV Import Parsing, Mapping, IST Validation & Duplicate Detection ---

    fun parseCsvForPreview(
        csvContent: String,
        existingTrades: List<Trade>,
        settings: UserSettings,
        customMapping: Map<CsvTargetField, Int?>? = null,
        fileName: String = "",
        progressCallback: ((Float) -> Unit)? = null,
    ): CsvImportPreview {
        val cleaned = csvContent.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            progressCallback?.invoke(1f)
            return CsvImportPreview(
                detectedColumns = emptyList(),
                rows = emptyList(),
                validNonDuplicateTrades = emptyList(),
                duplicateCount = 0,
                invalidCount = 0,
                fileName = fileName,
            )
        }

        val delimiter = detectDelimiter(cleaned)
        val records = parseCsvRecords(cleaned, delimiter)
        if (records.size < 2) {
            progressCallback?.invoke(1f)
            val headers = records.firstOrNull()?.map { it.trim() }.orEmpty()
            return CsvImportPreview(
                detectedColumns = headers,
                rows = emptyList(),
                validNonDuplicateTrades = emptyList(),
                duplicateCount = 0,
                invalidCount = 0,
                delimiterUsed = delimiter,
                columnMapping = evaluateColumnMapping(
                    autoDetectColumnMapping(headers).assignments,
                    headers.size,
                    autoDetected = customMapping == null,
                ),
                fileName = fileName,
            )
        }

        val rawHeaders = records.first().map { it.trim() }
        val normalizedMap = rawHeaders.mapIndexed { idx, h ->
            normalizeHeaderKey(h) to idx
        }.toMap()

        val mapping = if (customMapping != null) {
            evaluateColumnMapping(customMapping, rawHeaders.size, autoDetected = false)
        } else {
            autoDetectColumnMapping(rawHeaders)
        }

        fun findLegacyCol(vararg aliases: String): Int? {
            for (a in aliases) {
                val key = normalizeHeaderKey(a)
                if (normalizedMap.containsKey(key)) return normalizedMap[key]
            }
            return null
        }

        val existingKeys = existingTrades.map { duplicateFingerprint(it) }.toMutableSet()
        val existingCodes = existingTrades
            .map { it.tradeCode.trim().uppercase(Locale.US) }
            .filter { it.isNotBlank() }
            .toMutableSet()

        val previews = mutableListOf<ImportRowPreview>()
        val validNonDup = mutableListOf<Trade>()
        var dupCount = 0
        var invalidCount = 0
        var missingValuesCount = 0
        var invalidDateCount = 0
        var invalidRrCount = 0
        var seqCounter = existingTrades.size + 1

        fun nextUniqueTradeCode(): String {
            while (true) {
                val candidate = String.format(Locale.US, "GE-%04d", seqCounter++)
                if (candidate.uppercase(Locale.US) !in existingCodes) {
                    existingCodes.add(candidate.uppercase(Locale.US))
                    return candidate
                }
            }
        }

        val dataRows = records.drop(1)
        val totalDataRows = dataRows.size.coerceAtLeast(1)
        var nonEmptyRecords = 0

        dataRows.forEachIndexed { i, cols ->
            if (i % 50 == 0 || i == dataRows.lastIndex) {
                progressCallback?.invoke(((i + 1).toFloat() / totalDataRows.toFloat()).coerceIn(0f, 1f))
            }
            val rowNum = i + 2
            if (cols.all { it.isBlank() }) return@forEachIndexed
            nonEmptyRecords++

            fun mappedCell(field: CsvTargetField): String {
                val idx = mapping.assignments[field] ?: return ""
                return cols.getOrNull(idx)?.trim() ?: ""
            }

            fun legacyCell(vararg aliases: String): String {
                val idx = findLegacyCol(*aliases) ?: return ""
                return cols.getOrNull(idx)?.trim() ?: ""
            }

            val rawEntryDate = mappedCell(CsvTargetField.DATE)
            val rawDayLabel = mappedCell(CsvTargetField.DAY)
            val rawResult = mappedCell(CsvTargetField.RESULT)
            val rawEntryTime = mappedCell(CsvTargetField.ENTRY_TIME)
            val rawHoldTime = mappedCell(CsvTargetField.HOLD_TIME)
            val rawExitTime = mappedCell(CsvTargetField.EXIT_TIME)
            val rawRtrAchieve = mappedCell(CsvTargetField.RTR_ACHIEVE)
            val rawActualPnl = mappedCell(CsvTargetField.ACTUAL_PNL)
            val rawExitDate = legacyCell("exit_date_ist", "exit_date", "close_date")

            val normEntryDate = IstTimeEngine.normalizeDateString(rawEntryDate)
            if (rawEntryDate.isBlank()) {
                missingValuesCount++
                invalidDateCount++
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Missing trade DATE",
                        rawSummary = cols.take(5).joinToString(" | "),
                        isMissingValues = true,
                        isInvalidDate = true,
                    )
                )
                return@forEachIndexed
            }
            if (normEntryDate == null) {
                invalidDateCount++
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Invalid IST date '$rawEntryDate'",
                        rawSummary = cols.take(5).joinToString(" | "),
                        isInvalidDate = true,
                    )
                )
                return@forEachIndexed
            }

            val normExitDate = if (rawExitDate.isNotBlank()) {
                val parsed = IstTimeEngine.normalizeDateString(rawExitDate)
                if (parsed == null) {
                    invalidDateCount++
                    invalidCount++
                    previews.add(
                        ImportRowPreview(
                            rowNumber = rowNum,
                            trade = null,
                            error = "Invalid exit date '$rawExitDate'",
                            rawSummary = cols.take(5).joinToString(" | "),
                            isInvalidDate = true,
                        )
                    )
                    return@forEachIndexed
                }
                parsed
            } else {
                normEntryDate
            }

            val entryTimeColumnMapped = mapping.assignments[CsvTargetField.ENTRY_TIME] != null
            if (entryTimeColumnMapped && rawEntryTime.isBlank()) {
                missingValuesCount++
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Missing ENTRY TIME",
                        rawSummary = cols.take(5).joinToString(" | "),
                        isMissingValues = true,
                    )
                )
                return@forEachIndexed
            }

            val entryHms = if (rawEntryTime.isBlank()) {
                Triple(9, 0, 0)
            } else {
                IstTimeEngine.parseFlexibleCsvTimeToHms(rawEntryTime)
            }
            if (entryHms == null) {
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Invalid ENTRY TIME '$rawEntryTime'",
                        rawSummary = cols.take(5).joinToString(" | "),
                    )
                )
                return@forEachIndexed
            }
            val entryTimeCanonical = String.format(Locale.US, "%02d:%02d:%02d", entryHms.first, entryHms.second, entryHms.third)
            val entryIst = IstTimeEngine.parseIstDateTime(normEntryDate, entryTimeCanonical)
            if (entryIst == null) {
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Unable to resolve IST entry timestamp ($normEntryDate $entryTimeCanonical)",
                        rawSummary = cols.take(5).joinToString(" | "),
                    )
                )
                return@forEachIndexed
            }

            val holdSec = if (rawHoldTime.isNotBlank()) {
                val parsedHold = IstTimeEngine.parseHoldDurationSeconds(rawHoldTime)
                if (parsedHold == null) {
                    invalidCount++
                    previews.add(
                        ImportRowPreview(
                            rowNumber = rowNum,
                            trade = null,
                            error = "Invalid HOLD TIME '$rawHoldTime'",
                            rawSummary = cols.take(5).joinToString(" | "),
                        )
                    )
                    return@forEachIndexed
                }
                parsedHold
            } else null

            val exitIst = if (rawExitTime.isNotBlank()) {
                val exitHms = IstTimeEngine.parseFlexibleCsvTimeToHms(rawExitTime)
                if (exitHms == null) {
                    invalidCount++
                    previews.add(
                        ImportRowPreview(
                            rowNumber = rowNum,
                            trade = null,
                            error = "Invalid EXIT TIME '$rawExitTime'",
                            rawSummary = cols.take(5).joinToString(" | "),
                        )
                    )
                    return@forEachIndexed
                }
                val exitTimeCanonical = String.format(Locale.US, "%02d:%02d:%02d", exitHms.first, exitHms.second, exitHms.third)
                val sameDayCandidate = IstTimeEngine.parseIstDateTime(normExitDate, exitTimeCanonical)
                if (sameDayCandidate == null) {
                    invalidCount++
                    previews.add(
                        ImportRowPreview(
                            rowNumber = rowNum,
                            trade = null,
                            error = "Unable to resolve IST exit timestamp",
                            rawSummary = cols.take(5).joinToString(" | "),
                        )
                    )
                    return@forEachIndexed
                }
                if (sameDayCandidate.epochMillis < entryIst.epochMillis) {
                    // Check if overnight rollover aligns with explicit Hold Time when exit date column wasn't supplied
                    val overnightCandidate = if (rawExitDate.isBlank() && holdSec != null && holdSec > 0L) {
                        val nextDay = IstTimeEngine.addDaysToIstDate(normEntryDate, 1)
                        IstTimeEngine.parseIstDateTime(nextDay, exitTimeCanonical)?.takeIf { ov ->
                            abs((ov.epochMillis - entryIst.epochMillis) / 1000L - holdSec) <= 120L
                        }
                    } else null

                    if (overnightCandidate == null) {
                        invalidCount++
                        previews.add(
                            ImportRowPreview(
                                rowNumber = rowNum,
                                trade = null,
                                error = "Exit timestamp (${sameDayCandidate.dateString} ${sameDayCandidate.time12Hour} IST) is earlier than entry timestamp",
                                rawSummary = cols.take(5).joinToString(" | "),
                            )
                        )
                        return@forEachIndexed
                    }
                    overnightCandidate
                } else {
                    sameDayCandidate
                }
            } else if (holdSec != null) {
                IstTimeEngine.addSecondsToIst(entryIst, holdSec)
            } else {
                entryIst
            }

            // Monetary vs Non-Monetary detection
            val parsedActualPnl: Double? = if (rawActualPnl.isNotBlank()) {
                val p = rawActualPnl.toDoubleOrNull()
                if (p == null || !p.isFinite()) {
                    invalidCount++
                    previews.add(
                        ImportRowPreview(
                            rowNumber = rowNum,
                            trade = null,
                            error = "Invalid numeric actual_pnl '$rawActualPnl'",
                            rawSummary = cols.take(5).joinToString(" | "),
                        )
                    )
                    return@forEachIndexed
                }
                p
            } else null

            val hasMonetaryPnl = parsedActualPnl != null
            val actualPnl = parsedActualPnl ?: 0.0

            val normalizedResultToken = rawResult.trim().lowercase(Locale.US).replace("-", "_")
            if (rawResult.isBlank() && !hasMonetaryPnl) {
                missingValuesCount++
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Missing trade RESULT (PROFIT / WIN / LOSS / BREAKEVEN)",
                        rawSummary = cols.take(5).joinToString(" | "),
                        isMissingValues = true,
                    )
                )
                return@forEachIndexed
            }
            if (rawResult.isNotBlank() && normalizedResultToken !in recognizedOutcomeTokens) {
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Unrecognized trade RESULT '$rawResult'",
                        rawSummary = cols.take(5).joinToString(" | "),
                    )
                )
                return@forEachIndexed
            }

            val status = if (rawResult.isNotBlank()) {
                TradeStatus.fromString(rawResult)
            } else {
                when {
                    actualPnl > 0.0 -> TradeStatus.WIN
                    actualPnl < 0.0 -> TradeStatus.LOSS
                    else -> TradeStatus.BREAKEVEN
                }
            }

            val entryPrice = legacyCell("entry_price", "open_price").toDoubleOrNull() ?: 0.0
            val exitPrice = legacyCell("exit_price", "close_price").toDoubleOrNull() ?: 0.0
            val riskAmount = legacyCell("risk_amount", "risk").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            val rawLegacyRMult = legacyCell("r_multiple", "r", "result_r").toDoubleOrNull()
            val rawLegacyRealizedRr = legacyCell("realized_rr").toDoubleOrNull()

            // Parse Achieved R:R strictly without guessing or discarding the valid trade row
            val rtrColMapped = mapping.assignments[CsvTargetField.RTR_ACHIEVE] != null
            val parsedRtr = if (rtrColMapped || rawRtrAchieve.isNotBlank()) {
                RiskRewardParser.parseAchievedRr(rawRtrAchieve)
            } else if (rawLegacyRealizedRr != null && rawLegacyRealizedRr > 0.0) {
                RiskRewardParser.parseAchievedRr("1:$rawLegacyRealizedRr")
            } else {
                RiskRewardParser.parseAchievedRr("")
            }

            var rowMissingFlag = false
            var rowInvalidRrFlag = false
            val rowWarnings = mutableListOf<String>()

            when (parsedRtr.status) {
                AchievedRrStatus.MISSING -> {
                    if (rtrColMapped) {
                        missingValuesCount++
                        rowMissingFlag = true
                    }
                }
                AchievedRrStatus.INVALID -> {
                    invalidRrCount++
                    rowInvalidRrFlag = true
                    rowWarnings.add(parsedRtr.warningNote ?: "Malformed R:R '${parsedRtr.rawText}'")
                }
                AchievedRrStatus.VALID -> {
                    if (parsedRtr.isOutlier && parsedRtr.warningNote != null) {
                        rowWarnings.add(parsedRtr.warningNote)
                    }
                }
            }

            if (rawDayLabel.isNotBlank()) {
                val expectedDay = IstTimeEngine.weekdayName(entryIst.dayOfWeekMon1)
                if (!expectedDay.equals(rawDayLabel.trim(), ignoreCase = true) &&
                    !IstTimeEngine.weekdayShort(entryIst.dayOfWeekMon1).equals(rawDayLabel.trim(), ignoreCase = true)
                ) {
                    rowWarnings.add("CSV Day '$rawDayLabel' differs from IST ${expectedDay}")
                }
            }

            val rMultiple = rawLegacyRMult
                ?: if (hasMonetaryPnl && riskAmount > 0.0) actualPnl / riskAmount else (parsedRtr.value ?: 0.0)
            val realizedRrVal = parsedRtr.value ?: rawLegacyRealizedRr ?: 0.0
            val confirmedNetR: Double? = rawLegacyRMult
                ?: if (hasMonetaryPnl && riskAmount > 0.0) actualPnl / riskAmount else null

            val rawDir = mappedCell(CsvTargetField.DIRECTION)
            val direction = if (rawDir.isNotBlank()) TradeDirection.fromString(rawDir) else TradeDirection.BUY

            val rawSession = legacyCell("session", "session_name")
            val session = if (rawSession.isNotBlank()) {
                SessionKey.fromString(rawSession).code
            } else {
                IstTimeEngine.detectSessionForIstMinute(entryIst.minuteOfDay, settings).code
            }

            val explicitCode = legacyCell("trade_id", "trade_code", "id")
            val code = explicitCode.ifBlank { nextUniqueTradeCode() }
            val durationSec = holdSec ?: IstTimeEngine.calculateHoldingDurationSeconds(entryIst.epochMillis, exitIst.epochMillis)
            val overnight = IstTimeEngine.isOvernightIst(entryIst.epochMillis, exitIst.epochMillis)
            val ruleFollowedRaw = legacyCell("rule_followed", "rules_followed").lowercase(Locale.US)
            val ruleFollowed = !(ruleFollowedRaw == "no" || ruleFollowedRaw == "false" || ruleFollowedRaw == "0")
            val tags = legacyCell("tags").split(";", "|").map { it.trim() }.filter { it.isNotBlank() }.take(15)

            val trade = Trade(
                tradeCode = code,
                instrument = mappedCell(CsvTargetField.INSTRUMENT).ifBlank { settings.defaultInstrument },
                strategyName = mappedCell(CsvTargetField.STRATEGY).ifBlank {
                    legacyCell("setup", "setup_name").ifBlank { "XAUUSD Backtest" }
                },
                setupName = legacyCell("setup", "setup_name"),
                direction = direction.name,
                status = status.name,
                lifecycleStatus = if (status == TradeStatus.BREAKEVEN) {
                    TradeLifecycleStatus.BREAK_EVEN.name
                } else {
                    TradeLifecycleStatus.CLOSED.name
                },
                entryEpochMillis = entryIst.epochMillis,
                exitEpochMillis = exitIst.epochMillis,
                entryDateIst = entryIst.dateString,
                entryTimeIst = entryIst.timeString,
                exitDateIst = exitIst.dateString,
                exitTimeIst = exitIst.timeString,
                holdingDurationSeconds = durationSec,
                overnightTrade = overnight,
                entryPrice = entryPrice,
                exitPrice = exitPrice,
                stopLoss = legacyCell("stop_loss", "sl").toDoubleOrNull(),
                takeProfit = legacyCell("take_profit", "tp").toDoubleOrNull(),
                mfe = legacyCell("mfe").toDoubleOrNull(),
                mae = legacyCell("mae").toDoubleOrNull(),
                riskAmount = riskAmount,
                riskPercent = legacyCell("risk_percent", "risk_pct").toDoubleOrNull() ?: settings.defaultRiskPercent,
                rewardAmount = legacyCell("reward_amount", "reward").toDoubleOrNull() ?: 0.0,
                actualPnl = actualPnl,
                rMultiple = rMultiple,
                plannedRR = mappedCell(CsvTargetField.PLANNED_RR).toDoubleOrNull() ?: 0.0,
                realizedRR = realizedRrVal,
                sessionName = session,
                entryReason = legacyCell("entry_reason"),
                exitReason = legacyCell("exit_reason"),
                notes = legacyCell("notes", "comment"),
                ruleFollowed = ruleFollowed,
                tags = tags,
                achievedRrRaw = parsedRtr.rawText,
                achievedRrValue = parsedRtr.value,
                achievedRrStatus = parsedRtr.status.name,
                netRValue = confirmedNetR,
                hasMonetaryPnl = hasMonetaryPnl,
                originalResultText = rawResult.ifBlank { status.name },
            )

            val fp = duplicateFingerprint(trade)
            val isExplicitCodeDup = explicitCode.isNotBlank() && explicitCode.uppercase(Locale.US) in existingCodes
            val isDup = fp in existingKeys || isExplicitCodeDup
            if (isDup) {
                dupCount++
            } else {
                existingKeys.add(fp)
                if (explicitCode.isNotBlank()) existingCodes.add(explicitCode.uppercase(Locale.US))
                validNonDup.add(trade)
            }

            val valueSummary = if (hasMonetaryPnl) {
                "${trade.direction} · ${trade.actualPnl}"
            } else {
                "${trade.status} · R:R ${parsedRtr.rawText.ifBlank { "—" }}"
            }
            previews.add(
                ImportRowPreview(
                    rowNumber = rowNum,
                    trade = trade,
                    duplicateWarning = isDup,
                    rawSummary = "${trade.tradeCode} · ${IstTimeEngine.formatDateDdMmYyyy(trade.entryDateIst)} ${entryIst.time12Hour} IST · $valueSummary",
                    warning = rowWarnings.takeIf { it.isNotEmpty() }?.joinToString("; "),
                    isMissingValues = rowMissingFlag,
                    isInvalidRr = rowInvalidRrFlag,
                )
            )
        }

        progressCallback?.invoke(1f)
        return CsvImportPreview(
            detectedColumns = rawHeaders,
            rows = previews,
            validNonDuplicateTrades = validNonDup,
            duplicateCount = dupCount,
            invalidCount = invalidCount,
            delimiterUsed = delimiter,
            columnMapping = mapping,
            totalRecordsFound = nonEmptyRecords,
            missingValuesCount = missingValuesCount,
            invalidDateCount = invalidDateCount,
            invalidRrCount = invalidRrCount,
            fileName = fileName,
        )
    }

    // --- Full Database JSON Backup & Restore (Pure Kotlin, JVM & Android compatible) ---

    fun exportFullBackupJson(
        trades: List<Trade>,
        strategies: List<Strategy>,
        settings: UserSettings,
    ): String {
        val settingsObj = linkedMapOf<String, Any?>(
            "initialBalance" to settings.initialBalance,
            "defaultInstrument" to settings.defaultInstrument,
            "defaultCurrency" to settings.defaultCurrency,
            "timezone" to "Asia/Kolkata",
            "defaultRiskPercent" to settings.defaultRiskPercent,
            "contractMultiplier" to settings.contractMultiplier,
            "asiaStartMinute" to settings.asiaStartMinute,
            "asiaEndMinute" to settings.asiaEndMinute,
            "londonStartMinute" to settings.londonStartMinute,
            "londonEndMinute" to settings.londonEndMinute,
            "newYorkStartMinute" to settings.newYorkStartMinute,
            "newYorkEndMinute" to settings.newYorkEndMinute,
            "customSessionName" to settings.customSessionName,
            "customStartMinute" to settings.customStartMinute,
            "customEndMinute" to settings.customEndMinute,
            "timeBucketMode" to settings.timeBucketMode,
            "customIntervalMinutes" to settings.customIntervalMinutes,
            "breakevenMode" to settings.breakevenMode,
            "winRateDenominatorMode" to settings.winRateDenominatorMode,
            "darkThemeEnabled" to settings.darkThemeEnabled,
        )

        val stratList = strategies.map { s ->
            linkedMapOf<String, Any?>(
                "name" to s.name,
                "description" to s.description,
                "setupRules" to s.setupRules,
                "exitRules" to s.exitRules,
                "riskParameters" to s.riskParameters,
                "notes" to s.notes,
                "defaultRiskPercent" to s.defaultRiskPercent,
                "defaultPlannedRR" to s.defaultPlannedRR,
                "assetType" to s.assetTypeEnum().code,
            )
        }

        val tradeList = trades.map { t ->
            linkedMapOf<String, Any?>(
                "tradeCode" to t.tradeCode,
                "instrument" to t.instrument,
                "strategyName" to t.strategyName,
                "setupName" to t.setupName,
                "timeframe" to t.timeframe,
                "direction" to t.direction,
                "status" to t.status,
                "lifecycleStatus" to t.lifecycleStatus,
                "entryEpochMillis" to t.entryEpochMillis,
                "exitEpochMillis" to t.exitEpochMillis,
                "entryDateIst" to t.entryDateIst,
                "entryTimeIst" to t.entryTimeIst,
                "exitDateIst" to t.exitDateIst,
                "exitTimeIst" to t.exitTimeIst,
                "holdingDurationSeconds" to t.holdingDurationSeconds,
                "overnightTrade" to t.overnightTrade,
                "entryPrice" to t.entryPrice,
                "exitPrice" to t.exitPrice,
                "stopLoss" to t.stopLoss,
                "takeProfit" to t.takeProfit,
                "initialPositionSize" to t.initialPositionSize,
                "mfe" to t.mfe,
                "mae" to t.mae,
                "riskAmount" to t.riskAmount,
                "riskPercent" to t.riskPercent,
                "rewardAmount" to t.rewardAmount,
                "actualPnl" to t.actualPnl,
                "rMultiple" to t.rMultiple,
                "plannedRR" to t.plannedRR,
                "realizedRR" to t.realizedRR,
                "sessionName" to t.sessionName,
                "entryReason" to t.entryReason,
                "exitReason" to t.exitReason,
                "notes" to t.notes,
                "mistakes" to t.mistakes,
                "tradeQuality" to t.tradeQuality,
                "emotionalState" to t.emotionalState,
                "ruleFollowed" to t.ruleFollowed,
                "tags" to t.tags,
                "achievedRrRaw" to t.achievedRrRaw,
                "achievedRrValue" to t.achievedRrValue,
                "achievedRrStatus" to t.achievedRrStatus,
                "netRValue" to t.netRValue,
                "hasMonetaryPnl" to t.hasMonetaryPnl,
                "originalResultText" to t.originalResultText,
                "importBatchId" to t.importBatchId,
                "assetType" to t.assetTypeEnum().code,
                "targetPrice" to t.targetPrice,
                "riskRewardDisplay" to t.riskRewardDisplay,
                "uniqueFingerprint" to t.uniqueFingerprint,
                "sourceType" to t.sourceType,
                "exits" to t.exits.map { ex ->
                    linkedMapOf<String, Any?>(
                        "sequenceOrder" to ex.sequenceOrder,
                        "closedVolume" to ex.closedVolume,
                        "closedFraction" to ex.closedFraction,
                        "exitPrice" to ex.exitPrice,
                        "exitEpochMillis" to ex.exitEpochMillis,
                        "exitDateIst" to ex.exitDateIst,
                        "exitTimeIst" to ex.exitTimeIst,
                        "individualExitR" to ex.individualExitR,
                        "weightedRContribution" to ex.weightedRContribution,
                        "realizedPnl" to ex.realizedPnl,
                        "exitReason" to ex.exitReason,
                        "auditNote" to ex.auditNote,
                    )
                },
                "screenshots" to t.screenshots.map { s ->
                    linkedMapOf<String, Any?>(
                        "localPath" to s.localPath,
                        "stage" to s.stage,
                        "sha256Hash" to s.sha256Hash,
                        "mimeType" to s.mimeType,
                        "widthPx" to s.widthPx,
                        "heightPx" to s.heightPx,
                        "fileSizeBytes" to s.fileSizeBytes,
                        "caption" to s.caption,
                    )
                },
            ).filterValues { it != null }
        }

        val root = linkedMapOf<String, Any?>(
            "app" to "Gold Edge",
            "schemaVersion" to 3,
            "timezone" to IstTimeEngine.IST_ZONE_ID,
            "exportedAtEpochMillis" to IstTimeEngine.nowEpochMillis(),
            "settings" to settingsObj,
            "strategies" to stratList,
            "trades" to tradeList,
        )
        return toJsonString(root, indentLevel = 0)
    }

    fun parseBackupJsonForPreview(
        jsonText: String,
        existingTrades: List<Trade>,
    ): BackupRestorePreview {
        return try {
            @Suppress("UNCHECKED_CAST")
            val root = SimpleJsonParser(jsonText).parseValue() as? Map<String, Any?>
                ?: throw IllegalArgumentException("Root JSON must be an object")

            val existingKeys = existingTrades.map { duplicateFingerprint(it) }.toSet()

            fun Map<String, Any?>.str(key: String, def: String = ""): String =
                (this[key] as? String) ?: def

            fun Map<String, Any?>.dbl(key: String, def: Double = 0.0): Double =
                (this[key] as? Number)?.toDouble() ?: def

            fun Map<String, Any?>.optDbl(key: String): Double? =
                (this[key] as? Number)?.toDouble()

            fun Map<String, Any?>.lng(key: String, def: Long = 0L): Long =
                (this[key] as? Number)?.toLong() ?: def

            fun Map<String, Any?>.bool(key: String, def: Boolean = false): Boolean =
                (this[key] as? Boolean) ?: def

            @Suppress("UNCHECKED_CAST")
            val parsedSettings = (root["settings"] as? Map<String, Any?>)?.let { s ->
                UserSettings(
                    initialBalance = s.dbl("initialBalance", 10000.0).coerceAtLeast(1.0),
                    defaultInstrument = s.str("defaultInstrument", "XAUUSD"),
                    defaultCurrency = s.str("defaultCurrency", "USD"),
                    timezone = "Asia/Kolkata",
                    defaultRiskPercent = s.dbl("defaultRiskPercent", 1.0),
                    contractMultiplier = s.dbl("contractMultiplier", 1.0),
                    asiaStartMinute = s.lng("asiaStartMinute", 210L),
                    asiaEndMinute = s.lng("asiaEndMinute", 750L),
                    londonStartMinute = s.lng("londonStartMinute", 750L),
                    londonEndMinute = s.lng("londonEndMinute", 1110L),
                    newYorkStartMinute = s.lng("newYorkStartMinute", 1050L),
                    newYorkEndMinute = s.lng("newYorkEndMinute", 180L),
                    customSessionName = s.str("customSessionName", "London-NY Overlap"),
                    customStartMinute = s.lng("customStartMinute", 1050L),
                    customEndMinute = s.lng("customEndMinute", 1290L),
                    timeBucketMode = s.str("timeBucketMode", "HOURLY"),
                    customIntervalMinutes = s.lng("customIntervalMinutes", 60L),
                    breakevenMode = s.str("breakevenMode", "IGNORE"),
                    winRateDenominatorMode = s.str("winRateDenominatorMode", "ALL_TRADES"),
                    darkThemeEnabled = s.bool("darkThemeEnabled", true),
                )
            }

            val parsedStrategies = mutableListOf<Strategy>()
            val stratArr = (root["strategies"] as? List<*>) ?: emptyList<Any?>()
            for (item in stratArr) {
                @Suppress("UNCHECKED_CAST")
                val obj = item as? Map<String, Any?> ?: continue
                parsedStrategies.add(
                    Strategy(
                        name = obj.str("name", "Restored Strategy"),
                        description = obj.str("description", ""),
                        setupRules = obj.str("setupRules", ""),
                        exitRules = obj.str("exitRules", ""),
                        riskParameters = obj.str("riskParameters", ""),
                        notes = obj.str("notes", ""),
                        defaultRiskPercent = obj.dbl("defaultRiskPercent", 1.0),
                        defaultPlannedRR = obj.dbl("defaultPlannedRR", 2.0),
                        assetType = obj.str("assetType", com.example.model.AssetType.GOLD.code),
                    )
                )
            }

            val parsedTrades = mutableListOf<Trade>()
            val newTrades = mutableListOf<Trade>()
            var dupes = 0
            val tradeArr = (root["trades"] as? List<*>) ?: emptyList<Any?>()
            tradeArr.forEachIndexed { i, item ->
                @Suppress("UNCHECKED_CAST")
                val obj = item as? Map<String, Any?> ?: return@forEachIndexed
                val tags = (obj["tags"] as? List<*>)
                    ?.mapNotNull { (it as? String)?.takeIf { s -> s.isNotBlank() } }
                    ?: emptyList()
                val entryMs = obj.lng("entryEpochMillis", 0L)
                val exitMs = obj.lng("exitEpochMillis", entryMs).coerceAtLeast(entryMs)
                val entryComp = IstTimeEngine.fromEpochMillis(entryMs)
                val exitComp = IstTimeEngine.fromEpochMillis(exitMs)

                val parsedExits = (obj["exits"] as? List<*>)?.mapIndexedNotNull { eIdx, rawExit ->
                    @Suppress("UNCHECKED_CAST")
                    val ex = rawExit as? Map<String, Any?> ?: return@mapIndexedNotNull null
                    TradeExit(
                        sequenceOrder = ex.lng("sequenceOrder", (eIdx + 1).toLong()).toInt(),
                        closedVolume = ex.dbl("closedVolume", 0.0),
                        closedFraction = ex.dbl("closedFraction", 0.0),
                        exitPrice = ex.dbl("exitPrice", 0.0),
                        exitEpochMillis = ex.lng("exitEpochMillis", exitMs),
                        exitDateIst = ex.str("exitDateIst", exitComp.dateString),
                        exitTimeIst = ex.str("exitTimeIst", exitComp.timeString),
                        individualExitR = ex.dbl("individualExitR", 0.0),
                        weightedRContribution = ex.dbl("weightedRContribution", 0.0),
                        realizedPnl = ex.dbl("realizedPnl", 0.0),
                        exitReason = ex.str("exitReason", ""),
                        auditNote = ex.str("auditNote", ""),
                    )
                }.orEmpty()

                val parsedShots = (obj["screenshots"] as? List<*>)?.mapNotNull { rawShot ->
                    @Suppress("UNCHECKED_CAST")
                    val sh = rawShot as? Map<String, Any?> ?: return@mapNotNull null
                    val path = sh.str("localPath", "")
                    if (path.isBlank()) return@mapNotNull null
                    TradeScreenshot(
                        localPath = path,
                        stage = ScreenshotStage.fromString(sh.str("stage", "SETUP")).name,
                        sha256Hash = sh.str("sha256Hash", ""),
                        mimeType = sh.str("mimeType", "image/png"),
                        widthPx = sh.lng("widthPx", 0L).toInt(),
                        heightPx = sh.lng("heightPx", 0L).toInt(),
                        fileSizeBytes = sh.lng("fileSizeBytes", 0L),
                        caption = sh.str("caption", ""),
                    )
                }.orEmpty()

                val trade = Trade(
                    tradeCode = obj.str("tradeCode", "GE-${i + 1}"),
                    instrument = obj.str("instrument", "XAUUSD"),
                    strategyName = obj.str("strategyName", "Restored Strategy"),
                    setupName = obj.str("setupName", ""),
                    timeframe = obj.str("timeframe", "M15"),
                    direction = TradeDirection.fromString(obj.str("direction", "BUY")).name,
                    status = TradeStatus.fromString(obj.str("status", "WIN")).name,
                    lifecycleStatus = TradeLifecycleStatus.fromString(obj.str("lifecycleStatus", "CLOSED")).name,
                    entryEpochMillis = entryMs,
                    exitEpochMillis = exitMs,
                    entryDateIst = obj.str("entryDateIst", entryComp.dateString),
                    entryTimeIst = obj.str("entryTimeIst", entryComp.timeString),
                    exitDateIst = obj.str("exitDateIst", exitComp.dateString),
                    exitTimeIst = obj.str("exitTimeIst", exitComp.timeString),
                    holdingDurationSeconds = IstTimeEngine.calculateHoldingDurationSeconds(entryMs, exitMs),
                    overnightTrade = IstTimeEngine.isOvernightIst(entryMs, exitMs),
                    entryPrice = obj.dbl("entryPrice", 0.0),
                    exitPrice = obj.dbl("exitPrice", 0.0),
                    stopLoss = obj.optDbl("stopLoss"),
                    takeProfit = obj.optDbl("takeProfit"),
                    initialPositionSize = obj.dbl("initialPositionSize", 1.0).coerceAtLeast(0.0001),
                    mfe = obj.optDbl("mfe"),
                    mae = obj.optDbl("mae"),
                    riskAmount = obj.dbl("riskAmount", 0.0),
                    riskPercent = obj.dbl("riskPercent", 1.0),
                    rewardAmount = obj.dbl("rewardAmount", 0.0),
                    actualPnl = obj.dbl("actualPnl", 0.0),
                    rMultiple = obj.dbl("rMultiple", 0.0),
                    plannedRR = obj.dbl("plannedRR", 0.0),
                    realizedRR = obj.dbl("realizedRR", 0.0),
                    sessionName = obj.str("sessionName", SessionKey.LONDON.code),
                    entryReason = obj.str("entryReason", ""),
                    exitReason = obj.str("exitReason", ""),
                    notes = obj.str("notes", ""),
                    mistakes = obj.str("mistakes", ""),
                    tradeQuality = obj.str("tradeQuality", "A"),
                    emotionalState = obj.str("emotionalState", "Calm"),
                    ruleFollowed = obj.bool("ruleFollowed", true),
                    tags = tags,
                    achievedRrRaw = obj.str("achievedRrRaw", ""),
                    achievedRrValue = obj.optDbl("achievedRrValue"),
                    achievedRrStatus = obj.str("achievedRrStatus", ""),
                    netRValue = obj.optDbl("netRValue"),
                    hasMonetaryPnl = obj.bool("hasMonetaryPnl", true),
                    originalResultText = obj.str("originalResultText", ""),
                    importBatchId = obj.str("importBatchId", ""),
                    assetType = obj.str("assetType", com.example.model.AssetType.GOLD.code),
                    targetPrice = obj.optDbl("targetPrice"),
                    riskRewardDisplay = obj.str("riskRewardDisplay", ""),
                    uniqueFingerprint = obj.str("uniqueFingerprint", ""),
                    sourceType = obj.str("sourceType", "MANUAL"),
                    exits = parsedExits,
                    screenshots = parsedShots,
                )
                parsedTrades.add(trade)
                if (duplicateFingerprint(trade) in existingKeys) {
                    dupes++
                } else {
                    newTrades.add(trade)
                }
            }

            BackupRestorePreview(
                trades = parsedTrades,
                newTrades = newTrades,
                duplicateTradesCount = dupes,
                strategies = parsedStrategies,
                settings = parsedSettings,
            )
        } catch (e: Exception) {
            BackupRestorePreview(
                trades = emptyList(),
                newTrades = emptyList(),
                duplicateTradesCount = 0,
                strategies = emptyList(),
                settings = null,
                error = "Invalid backup JSON: ${e.localizedMessage ?: "Parse error"}",
            )
        }
    }

    private fun escapeJsonString(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun toJsonString(value: Any?, indentLevel: Int): String {
        val indent = "  ".repeat(indentLevel)
        val childIndent = "  ".repeat(indentLevel + 1)
        return when (value) {
            null -> "null"
            is Boolean -> value.toString()
            is Double -> if (value.isFinite()) value.toString() else "0.0"
            is Float -> if (value.isFinite()) value.toString() else "0.0"
            is Number -> value.toString()
            is String -> escapeJsonString(value)
            is Map<*, *> -> {
                if (value.isEmpty()) return "{}"
                val entries = value.entries.joinToString(",\n") { (k, v) ->
                    "$childIndent${escapeJsonString(k.toString())}: ${toJsonString(v, indentLevel + 1)}"
                }
                "{\n$entries\n$indent}"
            }
            is List<*> -> {
                if (value.isEmpty()) return "[]"
                val items = value.joinToString(",\n") { item ->
                    "$childIndent${toJsonString(item, indentLevel + 1)}"
                }
                "[\n$items\n$indent]"
            }
            else -> escapeJsonString(value.toString())
        }
    }

    private class SimpleJsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '${src[pos]}' at position $pos")
            }
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                if (pos >= src.length || src[pos] != '"') throw IllegalArgumentException("Expected object key at $pos")
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                val v = parseValue()
                map[key] = v
                skipWs()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWs()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (!src.startsWith(expected, pos)) throw IllegalArgumentException("Expected '$expected' at $pos")
            pos += expected.length
            return result
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val numStr = src.substring(start, pos)
            return if (isFloat) numStr.toDouble() else numStr.toLongOrNull() ?: numStr.toDouble()
        }
    }

    fun duplicateFingerprint(t: Trade): String = when {
        t.uniqueFingerprint.isNotBlank() -> t.uniqueFingerprint.trim()
        t.hasMonetaryPnl ->
            "${t.assetTypeEnum().code}|${t.instrument.uppercase(Locale.US)}|${t.entryEpochMillis}|${t.exitEpochMillis}|${t.direction}|${String.format(Locale.US, "%.2f", t.entryPrice)}|${String.format(Locale.US, "%.2f", t.actualPnl)}"
        else ->
            "NM|${t.assetTypeEnum().code}|${t.instrument.uppercase(Locale.US)}|${t.entryEpochMillis}|${t.exitEpochMillis}|${t.status}|${t.strategyName.uppercase(Locale.US)}|${t.achievedRrRaw.trim()}"
    }

    private fun escapeCsvField(field: String): String {
        val needsQuotes = field.contains(',') || field.contains('"') || field.contains('\n') || field.contains('\r')
        return if (needsQuotes) {
            "\"${field.replace("\"", "\"\"")}\""
        } else {
            field
        }
    }

    private fun parseCsvRecords(input: String, delimiter: Char = ','): List<List<String>> {
        val records = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < input.length && input[i + 1] == '"') {
                        currentField.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    currentField.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(currentField.toString())
                        currentField.clear()
                    }
                    '\r' -> {
                        // handle \r\n
                        if (i + 1 < input.length && input[i + 1] == '\n') i++
                        currentRow.add(currentField.toString())
                        currentField.clear()
                        records.add(currentRow.toList())
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow.add(currentField.toString())
                        currentField.clear()
                        records.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> currentField.append(c)
                }
            }
            i++
        }
        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentField.toString())
            records.add(currentRow.toList())
        }
        return records
    }
}
