package com.example.data

import com.example.analytics.IstTimeEngine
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

/**
 * Handles RFC-4180 CSV import/export (Excel-compatible UTF-8 with BOM),
 * Excel SpreadsheetML (.xls) export, and full JSON backup/restore
 * with IST timestamp validation and duplicate detection.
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

    data class ImportRowPreview(
        val rowNumber: Int,
        val trade: Trade?,
        val error: String? = null,
        val duplicateWarning: Boolean = false,
        val rawSummary: String = "",
    )

    data class CsvImportPreview(
        val detectedColumns: List<String>,
        val rows: List<ImportRowPreview>,
        val validNonDuplicateTrades: List<Trade>,
        val duplicateCount: Int,
        val invalidCount: Int,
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

    // --- CSV Import Parsing, Mapping, IST Validation & Duplicate Detection ---

    fun parseCsvForPreview(
        csvContent: String,
        existingTrades: List<Trade>,
        settings: UserSettings,
    ): CsvImportPreview {
        val cleaned = csvContent.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return CsvImportPreview(emptyList(), emptyList(), emptyList(), 0, 0)
        }
        val records = parseCsvRecords(cleaned)
        if (records.size < 2) {
            return CsvImportPreview(records.firstOrNull().orEmpty(), emptyList(), emptyList(), 0, 0)
        }

        val rawHeaders = records.first().map { it.trim() }
        val normalizedMap = rawHeaders.mapIndexed { idx, h ->
            h.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "") to idx
        }.toMap()

        fun findCol(vararg aliases: String): Int? {
            for (a in aliases) {
                val key = a.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                if (normalizedMap.containsKey(key)) return normalizedMap[key]
            }
            return null
        }

        val existingKeys = existingTrades.map { duplicateFingerprint(it) }.toMutableSet()
        val existingCodes = existingTrades.map { it.tradeCode.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }.toSet()

        val previews = mutableListOf<ImportRowPreview>()
        val validNonDup = mutableListOf<Trade>()
        var dupCount = 0
        var invalidCount = 0
        var seqCounter = existingTrades.size + 1

        records.drop(1).forEachIndexed { i, cols ->
            val rowNum = i + 2
            if (cols.all { it.isBlank() }) return@forEachIndexed

            fun cell(vararg aliases: String): String {
                val idx = findCol(*aliases) ?: return ""
                return cols.getOrNull(idx)?.trim() ?: ""
            }

            val rawEntryDate = cell("entry_date_ist", "entry_date", "date", "trade_date")
            val rawEntryTime = cell("entry_time_ist", "entry_time", "open_time").ifBlank { "09:00:00" }
            val rawExitDate = cell("exit_date_ist", "exit_date", "close_date").ifBlank { rawEntryDate }
            val rawExitTime = cell("exit_time_ist", "exit_time", "close_time").ifBlank { rawEntryTime }

            val normEntryDate = IstTimeEngine.normalizeDateString(rawEntryDate)
            val normExitDate = IstTimeEngine.normalizeDateString(rawExitDate)
            val normEntryTime = IstTimeEngine.normalizeTimeString(rawEntryTime)
            val normExitTime = IstTimeEngine.normalizeTimeString(rawExitTime)

            if (normEntryDate == null || normExitDate == null || normEntryTime == null || normExitTime == null) {
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Invalid IST date/time format (entry='$rawEntryDate $rawEntryTime', exit='$rawExitDate $rawExitTime')",
                        rawSummary = cols.take(5).joinToString(" | "),
                    )
                )
                return@forEachIndexed
            }

            val entryIst = IstTimeEngine.parseIstDateTime(normEntryDate, normEntryTime)
            val exitIst = IstTimeEngine.parseIstDateTime(normExitDate, normExitTime)
            if (entryIst == null || exitIst == null) {
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Unable to parse IST timestamps",
                        rawSummary = cols.take(5).joinToString(" | "),
                    )
                )
                return@forEachIndexed
            }

            if (exitIst.epochMillis < entryIst.epochMillis) {
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Exit timestamp (${exitIst.dateString} ${exitIst.time12Hour} IST) is earlier than entry timestamp",
                        rawSummary = cols.take(5).joinToString(" | "),
                    )
                )
                return@forEachIndexed
            }

            val actualPnl = cell("actual_pnl", "pnl", "profit", "net_pnl").toDoubleOrNull()
            val entryPrice = cell("entry_price", "open_price").toDoubleOrNull() ?: 0.0
            val exitPrice = cell("exit_price", "close_price").toDoubleOrNull() ?: 0.0
            if (actualPnl == null) {
                invalidCount++
                previews.add(
                    ImportRowPreview(
                        rowNumber = rowNum,
                        trade = null,
                        error = "Missing or invalid numeric actual_pnl value",
                        rawSummary = cols.take(5).joinToString(" | "),
                    )
                )
                return@forEachIndexed
            }

            val riskAmount = cell("risk_amount", "risk").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            val rMultiple = cell("r_multiple", "r", "result_r").toDoubleOrNull()
                ?: if (riskAmount > 0.0) actualPnl / riskAmount else 0.0

            val rawStatus = cell("status", "result", "outcome")
            val status = if (rawStatus.isNotBlank()) {
                TradeStatus.fromString(rawStatus)
            } else {
                when {
                    actualPnl > 0.0 -> TradeStatus.WIN
                    actualPnl < 0.0 -> TradeStatus.LOSS
                    else -> TradeStatus.BREAKEVEN
                }
            }

            val direction = TradeDirection.fromString(cell("direction", "side", "type"))
            val rawSession = cell("session", "session_name")
            val session = if (rawSession.isNotBlank()) {
                SessionKey.fromString(rawSession).code
            } else {
                IstTimeEngine.detectSessionForIstMinute(entryIst.minuteOfDay, settings).code
            }

            val code = cell("trade_id", "trade_code", "id").ifBlank {
                String.format(Locale.US, "GE-%04d", seqCounter++)
            }
            val durationSec = IstTimeEngine.calculateHoldingDurationSeconds(entryIst.epochMillis, exitIst.epochMillis)
            val overnight = IstTimeEngine.isOvernightIst(entryIst.epochMillis, exitIst.epochMillis)
            val ruleFollowedRaw = cell("rule_followed", "rules_followed").lowercase(Locale.US)
            val ruleFollowed = !(ruleFollowedRaw == "no" || ruleFollowedRaw == "false" || ruleFollowedRaw == "0")
            val tags = cell("tags").split(";", "|").map { it.trim() }.filter { it.isNotBlank() }.take(15)

            val trade = Trade(
                tradeCode = code,
                instrument = cell("instrument", "symbol", "pair").ifBlank { settings.defaultInstrument },
                strategyName = cell("strategy", "strategy_name").ifBlank { "Imported Strategy" },
                setupName = cell("setup", "setup_name"),
                direction = direction.name,
                status = status.name,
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
                stopLoss = cell("stop_loss", "sl").toDoubleOrNull(),
                takeProfit = cell("take_profit", "tp").toDoubleOrNull(),
                mfe = cell("mfe").toDoubleOrNull(),
                mae = cell("mae").toDoubleOrNull(),
                riskAmount = riskAmount,
                riskPercent = cell("risk_percent", "risk_pct").toDoubleOrNull() ?: settings.defaultRiskPercent,
                rewardAmount = cell("reward_amount", "reward").toDoubleOrNull() ?: 0.0,
                actualPnl = actualPnl,
                rMultiple = rMultiple,
                plannedRR = cell("planned_rr").toDoubleOrNull() ?: 0.0,
                realizedRR = cell("realized_rr").toDoubleOrNull() ?: rMultiple,
                sessionName = session,
                entryReason = cell("entry_reason"),
                exitReason = cell("exit_reason"),
                notes = cell("notes", "comment"),
                ruleFollowed = ruleFollowed,
                tags = tags,
            )

            val fp = duplicateFingerprint(trade)
            val isDup = fp in existingKeys || trade.tradeCode.trim().uppercase(Locale.US) in existingCodes
            if (isDup) {
                dupCount++
            } else {
                existingKeys.add(fp)
                validNonDup.add(trade)
            }
            previews.add(
                ImportRowPreview(
                    rowNumber = rowNum,
                    trade = trade,
                    duplicateWarning = isDup,
                    rawSummary = "${trade.tradeCode} · ${trade.entryDateIst} ${entryIst.time12Hour} IST · ${trade.direction} · ${trade.actualPnl}",
                )
            )
        }

        return CsvImportPreview(
            detectedColumns = rawHeaders,
            rows = previews,
            validNonDuplicateTrades = validNonDup,
            duplicateCount = dupCount,
            invalidCount = invalidCount,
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
            "schemaVersion" to 2,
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

    fun duplicateFingerprint(t: Trade): String =
        "${t.instrument.uppercase(Locale.US)}|${t.entryEpochMillis}|${t.exitEpochMillis}|${t.direction}|${String.format(Locale.US, "%.2f", t.entryPrice)}|${String.format(Locale.US, "%.2f", t.actualPnl)}"

    private fun escapeCsvField(field: String): String {
        val needsQuotes = field.contains(',') || field.contains('"') || field.contains('\n') || field.contains('\r')
        return if (needsQuotes) {
            "\"${field.replace("\"", "\"\"")}\""
        } else {
            field
        }
    }

    private fun parseCsvRecords(input: String): List<List<String>> {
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
                    ',' -> {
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
