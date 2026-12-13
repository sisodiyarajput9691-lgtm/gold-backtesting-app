package com.example.ai

import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.model.ScreenshotStage
import com.example.model.SessionKey
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeLifecycleStatus
import com.example.model.TradeScreenshot
import com.example.model.UserSettings
import java.util.Locale
import kotlin.math.abs

/**
 * Provenance classification for every field shown in the Screenshot Review screen.
 * Strictly separates visually extracted values from calculated values, user inputs,
 * uncertain values, cross-screenshot conflicts, and unknown/missing fields.
 */
enum class FieldSource(val label: String) {
    VISUALLY_EXTRACTED("Extracted"),
    CALCULATED("Calculated"),
    USER_ENTERED("User-Entered"),
    UNCERTAIN("Uncertain"),
    CONFLICTING("Conflict"),
    UNKNOWN("Missing"),
}

enum class FieldConfidence(val label: String) {
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low"),
    UNKNOWN("Unknown");

    companion object {
        fun fromString(raw: String?): FieldConfidence =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: UNKNOWN
    }
}

data class ExtractedPartialExit(
    val closedVolume: Double? = null,
    val closedPercentage: Double? = null,
    val exitPrice: Double? = null,
    val exitTimeIst: String? = null,
    val realizedPnl: Double? = null,
    val exitReason: String? = null,
)

/**
 * Canonical structured extraction payload matching the GOLD EDGE v2.1 vision JSON schema.
 * Null or "UNKNOWN" values are preserved honestly — no value is ever fabricated.
 */
data class StructuredScreenshotExtraction(
    val screenshotIndex: Int = 0,
    val symbol: String? = null,
    val direction: String? = null,
    val entryPrice: Double? = null,
    val stopLoss: Double? = null,
    val takeProfit: Double? = null,
    val exitPrice: Double? = null,
    val tradeDate: String? = null,
    val entryTime: String? = null,
    val exitTime: String? = null,
    val positionSize: Double? = null,
    val profitLoss: Double? = null,
    val session: String? = null,
    val timeframe: String? = null,
    val screenshotType: ScreenshotStage = ScreenshotStage.UNKNOWN,
    val partialExits: List<ExtractedPartialExit> = emptyList(),
    val confidence: Map<String, FieldConfidence> = emptyMap(),
    val missingFields: List<String> = emptyList(),
    val conflicts: List<String> = emptyList(),
)

data class FieldConflict(
    val fieldName: String,
    val displayLabel: String,
    val distinctValues: List<String>,
    val detail: String,
)

data class DuplicateTradeMatch(
    val existingTrade: Trade,
    val reason: String,
    val matchedByHash: Boolean,
)

/**
 * Unified trade draft prepared from 1..N screenshots for mandatory user confirmation.
 * Nothing is saved to Room until the user explicitly confirms in ScreenshotReviewScreen.
 */
data class ScreenshotReviewDraft(
    val screenshots: List<TradeScreenshot>,
    val targetExistingTradeId: String? = null,
    val symbol: String? = null,
    val direction: TradeDirection? = null,
    val timeframe: String? = null,
    val entryPrice: Double? = null,
    val stopLoss: Double? = null,
    val takeProfit: Double? = null,
    val exitPrice: Double? = null,
    val positionSize: Double? = null,
    val profitLoss: Double? = null,
    val tradeDateIst: String? = null,
    val entryTimeIst: String? = null,
    val exitDateIst: String? = null,
    val exitTimeIst: String? = null,
    val sessionCode: String? = null,
    val calculatedPlannedRR: Double? = null,
    val calculatedRealizedR: Double? = null,
    val calculatedDurationSeconds: Long? = null,
    val partialExits: List<ExtractedPartialExit> = emptyList(),
    val fieldSources: Map<String, FieldSource> = emptyMap(),
    val fieldConfidences: Map<String, FieldConfidence> = emptyMap(),
    val missingFields: List<String> = emptyList(),
    val uncertainFields: List<String> = emptyList(),
    val conflicts: List<FieldConflict> = emptyList(),
    val duplicateMatches: List<DuplicateTradeMatch> = emptyList(),
    val aiEngineMode: AiEngineMode = AiEngineMode.LOCAL_ASSISTED_NO_CLOUD,
    val aiStatusTitle: String = "",
    val aiStatusDetail: String = "",
    val strictNoGuessingApplied: Boolean = true,
)

enum class AiEngineMode(val label: String) {
    LIVE_GEMINI_VISION("Gemini Vision (Firebase AI Logic)"),
    LOCAL_ASSISTED_NO_CLOUD("Local Assisted (Awaiting AI Logic Authorization)"),
}

/**
 * Abstraction for analyzing 1..N trade screenshots into a unified [ScreenshotReviewDraft].
 * Implementations MUST obey strict no-guessing rules and never write directly to Room.
 */
interface ScreenshotAnalyzerService {
    val engineMode: AiEngineMode
    suspend fun analyzeScreenshots(
        screenshots: List<TradeScreenshot>,
        existingTrades: List<Trade>,
        settings: UserSettings,
        targetExistingTradeId: String? = null,
        strictNoGuessing: Boolean = true,
        autoDuplicateCheck: Boolean = true,
    ): ScreenshotReviewDraft
}

/**
 * Honest offline-first local implementation used while Firebase AI Logic (Gemini Vision)
 * has not yet been authorized by the user.
 *
 * Strictly obeys GOLD EDGE v2.1 anti-hallucination rules:
 * - Never invents prices, timestamps, directions, or P&L.
 * - Marks all unverified visual fields as UNKNOWN / Missing so the user can enter & confirm them.
 * - Performs real SHA-256 duplicate screenshot detection against existing Room trades.
 * - Supports multi-screenshot lifecycle grouping (Setup, Entry, Partial Exit, Result).
 */
class LocalAssistedScreenshotAnalyzer : ScreenshotAnalyzerService {

    override val engineMode: AiEngineMode = AiEngineMode.LOCAL_ASSISTED_NO_CLOUD

    override suspend fun analyzeScreenshots(
        screenshots: List<TradeScreenshot>,
        existingTrades: List<Trade>,
        settings: UserSettings,
        targetExistingTradeId: String?,
        strictNoGuessing: Boolean,
        autoDuplicateCheck: Boolean,
    ): ScreenshotReviewDraft {
        val emptyExtractions = screenshots.mapIndexed { idx, shot ->
            StructuredScreenshotExtraction(
                screenshotIndex = idx,
                screenshotType = shot.stageEnum(),
                missingFields = ScreenshotExtractionEngine.ALL_TRACKED_FIELDS,
            )
        }
        val merged = ScreenshotExtractionEngine.mergeMultiScreenshotExtractions(
            screenshots = screenshots,
            extractions = emptyExtractions,
            existingTrades = if (autoDuplicateCheck) existingTrades else emptyList(),
            settings = settings,
            targetExistingTradeId = targetExistingTradeId,
        )
        return merged.copy(
            aiEngineMode = AiEngineMode.LOCAL_ASSISTED_NO_CLOUD,
            aiStatusTitle = "Live Gemini Vision Not Yet Enabled",
            aiStatusDetail = "Firebase AI Logic authorization is required for automatic OCR/vision chart reading. " +
                "To guarantee zero guessed or fabricated values, all chart fields below are marked Missing for manual entry. " +
                "Your ${screenshots.size} screenshot(s) are safely stored in app-private storage and ready to save with this trade.",
            strictNoGuessingApplied = strictNoGuessing,
        )
    }
}

/**
 * Deterministic, pure-Kotlin engine for:
 * 1. Parsing and validating structured vision JSON responses (runs in JVM unit tests & Android).
 * 2. Merging multiple screenshots of the same trade into ONE unified trade draft.
 * 3. Detecting cross-screenshot conflicts instead of silently guessing.
 * 4. Separating visually extracted vs. calculated vs. missing/uncertain fields.
 * 5. Detecting duplicate screenshots (SHA-256) and duplicate trades (entry fingerprint).
 */
object ScreenshotExtractionEngine {

    val ALL_TRACKED_FIELDS = listOf(
        "symbol",
        "direction",
        "entry_price",
        "stop_loss",
        "take_profit",
        "exit_price",
        "trade_date",
        "entry_time",
        "exit_time",
        "position_size",
        "profit_loss",
        "session",
        "timeframe",
    )

    private val FIELD_LABELS = mapOf(
        "symbol" to "Symbol",
        "direction" to "Direction",
        "entry_price" to "Entry Price",
        "stop_loss" to "Stop Loss",
        "take_profit" to "Take Profit",
        "exit_price" to "Exit Price",
        "trade_date" to "Trade Date (IST)",
        "entry_time" to "Entry Time (IST)",
        "exit_time" to "Exit Time (IST)",
        "position_size" to "Position Size",
        "profit_loss" to "Profit / Loss",
        "session" to "Session",
        "timeframe" to "Timeframe",
    )

    /**
     * Parses a structured vision JSON string into [StructuredScreenshotExtraction].
     * Rejects invalid/non-numeric strings safely (treats "UNKNOWN", "", "N/A", "null" as null).
     * Strips markdown code fences if a vision model wraps JSON in ```json ... ```.
     */
    fun parseStructuredJson(
        rawJson: String,
        screenshotIndex: Int = 0,
    ): Result<StructuredScreenshotExtraction> {
        val cleaned = stripCodeFences(rawJson).trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Vision JSON payload is empty."))
        }
        return try {
            @Suppress("UNCHECKED_CAST")
            val root = PureJsonParser(cleaned).parseValue() as? Map<String, Any?>
                ?: return Result.failure(IllegalArgumentException("Root JSON must be an object."))

            val symbol = cleanText(root["symbol"])?.uppercase(Locale.US)
            val directionRaw = cleanText(root["direction"])?.uppercase(Locale.US)
            val direction = when (directionRaw) {
                "BUY", "LONG" -> TradeDirection.BUY.name
                "SELL", "SHORT" -> TradeDirection.SELL.name
                else -> null
            }

            val entryPrice = parseStrictPositiveDouble(root["entry_price"])
            val stopLoss = parseStrictPositiveDouble(root["stop_loss"])
            val takeProfit = parseStrictPositiveDouble(root["take_profit"])
            val exitPrice = parseStrictPositiveDouble(root["exit_price"])
            val positionSize = parseStrictPositiveDouble(root["position_size"])
            val profitLoss = parseStrictSignedDouble(root["profit_loss"])

            val rawDate = cleanText(root["trade_date"])
            val tradeDate = rawDate?.let { IstTimeEngine.normalizeDateString(it) }

            val rawEntryTime = cleanText(root["entry_time"])
            val entryTime = rawEntryTime?.let { IstTimeEngine.normalizeTimeString(it) }

            val rawExitTime = cleanText(root["exit_time"])
            val exitTime = rawExitTime?.let { IstTimeEngine.normalizeTimeString(it) }

            val rawSession = cleanText(root["session"])
            val session = rawSession?.let { SessionKey.fromString(it).code }

            val timeframe = cleanText(root["timeframe"])?.uppercase(Locale.US)
            val stage = parseStage(cleanText(root["screenshot_type"]))

            @Suppress("UNCHECKED_CAST")
            val confidenceMap = (root["confidence"] as? Map<String, Any?>)?.mapNotNull { (k, v) ->
                val conf = FieldConfidence.fromString(v?.toString())
                k.lowercase(Locale.US) to conf
            }?.toMap().orEmpty()

            val declaredMissing = (root["missing_fields"] as? List<*>)
                ?.mapNotNull { cleanText(it)?.lowercase(Locale.US) }
                .orEmpty()

            val declaredConflicts = (root["conflicts"] as? List<*>)
                ?.mapNotNull { cleanText(it) }
                .orEmpty()

            val partialExits = (root["partial_exits"] as? List<*>)?.mapNotNull { item ->
                @Suppress("UNCHECKED_CAST")
                val obj = item as? Map<String, Any?> ?: return@mapNotNull null
                val vol = parseStrictPositiveDouble(obj["closed_volume"])
                val pct = parseStrictPositiveDouble(obj["closed_percentage"])
                val price = parseStrictPositiveDouble(obj["exit_price"])
                val time = cleanText(obj["exit_time"])?.let { IstTimeEngine.normalizeTimeString(it) }
                val pnl = parseStrictSignedDouble(obj["profit_loss"])
                val reason = cleanText(obj["exit_reason"])
                if (vol == null && pct == null && price == null && pnl == null) null
                else ExtractedPartialExit(vol, pct, price, time, pnl, reason)
            }.orEmpty()

            // Auto-compute missing fields from actual parsed nulls + declared missing
            val computedMissing = linkedSetOf<String>()
            computedMissing.addAll(declaredMissing)
            if (symbol == null) computedMissing.add("symbol")
            if (direction == null) computedMissing.add("direction")
            if (entryPrice == null) computedMissing.add("entry_price")
            if (stopLoss == null) computedMissing.add("stop_loss")
            if (takeProfit == null) computedMissing.add("take_profit")
            if (exitPrice == null) computedMissing.add("exit_price")
            if (tradeDate == null) computedMissing.add("trade_date")
            if (entryTime == null) computedMissing.add("entry_time")
            if (exitTime == null) computedMissing.add("exit_time")
            if (positionSize == null) computedMissing.add("position_size")
            if (profitLoss == null) computedMissing.add("profit_loss")
            if (session == null) computedMissing.add("session")
            if (timeframe == null) computedMissing.add("timeframe")

            Result.success(
                StructuredScreenshotExtraction(
                    screenshotIndex = screenshotIndex,
                    symbol = symbol,
                    direction = direction,
                    entryPrice = entryPrice,
                    stopLoss = stopLoss,
                    takeProfit = takeProfit,
                    exitPrice = exitPrice,
                    tradeDate = tradeDate,
                    entryTime = entryTime,
                    exitTime = exitTime,
                    positionSize = positionSize,
                    profitLoss = profitLoss,
                    session = session,
                    timeframe = timeframe,
                    screenshotType = stage,
                    partialExits = partialExits,
                    confidence = confidenceMap,
                    missingFields = computedMissing.toList(),
                    conflicts = declaredConflicts,
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid vision JSON: ${e.message ?: "parse error"}"))
        }
    }

    /**
     * Merges 1..N structured screenshot extractions representing one trade lifecycle into a
     * single [ScreenshotReviewDraft].
     *
     * Rules:
     * - Multiple screenshots combine into ONE trade (never duplicates into N trades).
     * - If two screenshots report conflicting values for the same field (e.g., different entry prices
     *   or directions), records a [FieldConflict] and marks that field as [FieldSource.CONFLICTING].
     * - Calculated fields (planned RR, realized R, holding duration, IST session from entry time)
     *   are tagged [FieldSource.CALCULATED] and kept clearly separate from extracted fields.
     * - Checks existing trades for duplicate screenshot SHA-256 hashes or matching trade fingerprints.
     */
    fun mergeMultiScreenshotExtractions(
        screenshots: List<TradeScreenshot>,
        extractions: List<StructuredScreenshotExtraction>,
        existingTrades: List<Trade>,
        settings: UserSettings,
        targetExistingTradeId: String? = null,
    ): ScreenshotReviewDraft {
        val fieldSources = linkedMapOf<String, FieldSource>()
        val fieldConfidences = linkedMapOf<String, FieldConfidence>()
        val conflicts = mutableListOf<FieldConflict>()
        val uncertainFields = mutableListOf<String>()

        fun <T> resolveField(
            fieldKey: String,
            extractor: (StructuredScreenshotExtraction) -> T?,
            formatter: (T) -> String = { it.toString() },
            areEquivalent: (T, T) -> Boolean = { a, b -> a == b },
        ): T? {
            val candidates = extractions.mapNotNull { ext ->
                val v = extractor(ext) ?: return@mapNotNull null
                val conf = ext.confidence[fieldKey] ?: FieldConfidence.MEDIUM
                Triple(ext.screenshotIndex + 1, v, conf)
            }
            if (candidates.isEmpty()) {
                fieldSources[fieldKey] = FieldSource.UNKNOWN
                fieldConfidences[fieldKey] = FieldConfidence.UNKNOWN
                return null
            }

            // Cluster distinct values using equivalence comparator
            val distinctValues = mutableListOf<T>()
            val distinctDisplay = mutableListOf<String>()
            candidates.forEach { (shotNum, value, _) ->
                if (distinctValues.none { areEquivalent(it, value) }) {
                    distinctValues.add(value)
                    distinctDisplay.add("${formatter(value)} (Shot #$shotNum)")
                }
            }

            val bestConfidence = candidates.minByOrNull { it.third.ordinal }?.third ?: FieldConfidence.MEDIUM
            fieldConfidences[fieldKey] = bestConfidence

            if (distinctValues.size > 1) {
                fieldSources[fieldKey] = FieldSource.CONFLICTING
                val label = FIELD_LABELS[fieldKey] ?: fieldKey
                conflicts.add(
                    FieldConflict(
                        fieldName = fieldKey,
                        displayLabel = label,
                        distinctValues = distinctDisplay,
                        detail = "Conflicting $label across screenshots: ${distinctDisplay.joinToString(" vs. ")}. Please confirm the correct value.",
                    )
                )
                return distinctValues.first()
            }

            if (bestConfidence == FieldConfidence.LOW) {
                fieldSources[fieldKey] = FieldSource.UNCERTAIN
                uncertainFields.add(fieldKey)
            } else {
                fieldSources[fieldKey] = FieldSource.VISUALLY_EXTRACTED
            }
            return distinctValues.first()
        }

        val priceEq: (Double, Double) -> Boolean = { a, b -> abs(a - b) < 0.01 }

        val symbol = resolveField("symbol", { it.symbol })
        val directionStr = resolveField("direction", { it.direction })
        val direction = directionStr?.let { TradeDirection.fromString(it) }
        val entryPrice = resolveField("entry_price", { it.entryPrice }, { formatNum(it) }, priceEq)
        val stopLoss = resolveField("stop_loss", { it.stopLoss }, { formatNum(it) }, priceEq)
        val takeProfit = resolveField("take_profit", { it.takeProfit }, { formatNum(it) }, priceEq)
        val exitPrice = resolveField("exit_price", { it.exitPrice }, { formatNum(it) }, priceEq)
        val positionSize = resolveField("position_size", { it.positionSize }, { formatNum(it) }, { a, b -> abs(a - b) < 0.0001 })
        val profitLoss = resolveField("profit_loss", { it.profitLoss }, { formatNum(it) }, priceEq)
        val tradeDate = resolveField("trade_date", { it.tradeDate })
        val entryTime = resolveField("entry_time", { it.entryTime })
        val exitTime = resolveField("exit_time", { it.exitTime })
        val timeframe = resolveField("timeframe", { it.timeframe })

        // Session: visually extracted if present, else calculated from IST entry time (tagged CALCULATED)
        var sessionCode = resolveField("session", { it.session })
        if (sessionCode == null && tradeDate != null && entryTime != null) {
            val parsedEntry = IstTimeEngine.parseIstDateTime(tradeDate, entryTime)
            if (parsedEntry != null) {
                sessionCode = IstTimeEngine.detectSessionForIstMinute(parsedEntry.minuteOfDay, settings).code
                fieldSources["session"] = FieldSource.CALCULATED
            }
        }

        // Preserve any raw model-reported conflict strings
        extractions.forEach { ext ->
            ext.conflicts.forEach { msg ->
                if (conflicts.none { it.detail == msg }) {
                    conflicts.add(
                        FieldConflict(
                            fieldName = "general",
                            displayLabel = "Screenshot #${ext.screenshotIndex + 1}",
                            distinctValues = emptyList(),
                            detail = msg,
                        )
                    )
                }
            }
        }

        // Combine extracted partial exits across screenshots (deduplicating exact repeats)
        val combinedPartials = mutableListOf<ExtractedPartialExit>()
        extractions.flatMap { it.partialExits }.forEach { pe ->
            val exists = combinedPartials.any {
                it.exitPrice == pe.exitPrice &&
                    it.closedVolume == pe.closedVolume &&
                    it.exitTimeIst == pe.exitTimeIst
            }
            if (!exists) combinedPartials.add(pe)
        }

        // Derived calculated fields — explicitly separated from visually extracted data
        val calculatedPlannedRR = if (entryPrice != null && stopLoss != null && takeProfit != null && direction != null) {
            val riskDist = abs(entryPrice - stopLoss)
            val rewardDist = when (direction) {
                TradeDirection.BUY -> takeProfit - entryPrice
                TradeDirection.SELL -> entryPrice - takeProfit
            }
            if (riskDist > 0.0001 && rewardDist > 0.0) rewardDist / riskDist else null
        } else null

        val calculatedRealizedR = if (entryPrice != null && stopLoss != null && exitPrice != null && direction != null) {
            PartialExitEngine.computeIndividualExitR(direction, entryPrice, stopLoss, exitPrice)
        } else null

        val calculatedDurationSeconds = if (tradeDate != null && entryTime != null && exitTime != null) {
            val e = IstTimeEngine.parseIstDateTime(tradeDate, entryTime)
            val x = IstTimeEngine.parseIstDateTime(tradeDate, exitTime)
            if (e != null && x != null && x.epochMillis >= e.epochMillis) {
                IstTimeEngine.calculateHoldingDurationSeconds(e.epochMillis, x.epochMillis)
            } else null
        } else null

        val missingFields = ALL_TRACKED_FIELDS.filter { fieldSources[it] == FieldSource.UNKNOWN }

        val duplicates = detectPotentialDuplicates(
            screenshots = screenshots,
            symbol = symbol,
            direction = direction,
            entryPrice = entryPrice,
            tradeDateIst = tradeDate,
            entryTimeIst = entryTime,
            existingTrades = existingTrades,
        )

        return ScreenshotReviewDraft(
            screenshots = screenshots,
            targetExistingTradeId = targetExistingTradeId,
            symbol = symbol,
            direction = direction,
            timeframe = timeframe,
            entryPrice = entryPrice,
            stopLoss = stopLoss,
            takeProfit = takeProfit,
            exitPrice = exitPrice,
            positionSize = positionSize,
            profitLoss = profitLoss,
            tradeDateIst = tradeDate,
            entryTimeIst = entryTime,
            exitDateIst = tradeDate,
            exitTimeIst = exitTime,
            sessionCode = sessionCode,
            calculatedPlannedRR = calculatedPlannedRR,
            calculatedRealizedR = calculatedRealizedR,
            calculatedDurationSeconds = calculatedDurationSeconds,
            partialExits = combinedPartials,
            fieldSources = fieldSources,
            fieldConfidences = fieldConfidences,
            missingFields = missingFields,
            uncertainFields = uncertainFields,
            conflicts = conflicts,
            duplicateMatches = duplicates,
            aiEngineMode = AiEngineMode.LIVE_GEMINI_VISION,
        )
    }

    /**
     * Detects potential duplicate trades before saving:
     * 1. Exact SHA-256 hash match on any attached screenshot.
     * 2. Matching trade metadata (same IST date, direction, and entry price within 0.05 tolerance).
     */
    fun detectPotentialDuplicates(
        screenshots: List<TradeScreenshot>,
        symbol: String?,
        direction: TradeDirection?,
        entryPrice: Double?,
        tradeDateIst: String?,
        entryTimeIst: String?,
        existingTrades: List<Trade>,
    ): List<DuplicateTradeMatch> {
        if (existingTrades.isEmpty()) return emptyList()
        val matches = linkedMapOf<String, DuplicateTradeMatch>()

        val incomingHashes = screenshots.map { it.sha256Hash }.filter { it.isNotBlank() }.toSet()
        existingTrades.forEach { trade ->
            if (incomingHashes.isNotEmpty()) {
                val matchedShot = trade.screenshots.firstOrNull {
                    it.sha256Hash.isNotBlank() && it.sha256Hash in incomingHashes
                }
                if (matchedShot != null) {
                    matches[trade.id] = DuplicateTradeMatch(
                        existingTrade = trade,
                        reason = "Identical screenshot image already attached to ${trade.tradeCode} (${trade.entryDateIst})",
                        matchedByHash = true,
                    )
                    return@forEach
                }
            }

            if (tradeDateIst != null && direction != null && entryPrice != null) {
                val sameSymbol = symbol == null || trade.instrument.equals(symbol, ignoreCase = true)
                val sameDate = trade.entryDateIst == tradeDateIst
                val sameDir = trade.directionEnum() == direction
                val nearEntry = abs(trade.entryPrice - entryPrice) < 0.05
                val nearTime = entryTimeIst == null ||
                    trade.entryTimeIst.take(5) == entryTimeIst.take(5)
                if (sameSymbol && sameDate && sameDir && nearEntry && nearTime) {
                    matches[trade.id] = DuplicateTradeMatch(
                        existingTrade = trade,
                        reason = "Matches ${trade.tradeCode}: same date ($tradeDateIst), ${direction.label}, and entry price (${formatNum(entryPrice)})",
                        matchedByHash = false,
                    )
                }
            }
        }
        return matches.values.toList()
    }

    private fun cleanText(raw: Any?): String? {
        val str = (raw as? String)?.trim() ?: return null
        if (str.isEmpty()) return null
        val upper = str.uppercase(Locale.US)
        if (upper == "UNKNOWN" || upper == "NULL" || upper == "N/A" || upper == "NONE" || upper == "—") {
            return null
        }
        return str
    }

    private fun parseStrictPositiveDouble(raw: Any?): Double? {
        val value = parseStrictSignedDouble(raw) ?: return null
        return value.takeIf { it > 0.0 }
    }

    private fun parseStrictSignedDouble(raw: Any?): Double? {
        val d = when (raw) {
            is Number -> raw.toDouble()
            is String -> {
                val cleaned = cleanText(raw)
                    ?.replace("$", "")
                    ?.replace(",", "")
                    ?.replace(" ", "")
                    ?: return null
                cleaned.toDoubleOrNull()
            }
            else -> null
        } ?: return null
        return d.takeIf { it.isFinite() }
    }

    private fun parseStage(raw: String?): ScreenshotStage {
        val upper = raw?.trim()?.uppercase(Locale.US)?.replace(" ", "_") ?: return ScreenshotStage.UNKNOWN
        return when {
            upper.contains("SETUP") -> ScreenshotStage.SETUP
            upper.contains("ENTRY") -> ScreenshotStage.ENTRY
            upper.contains("PARTIAL") -> ScreenshotStage.PARTIAL_EXIT
            upper.contains("RESULT") || upper.contains("EXIT") || upper.contains("FINAL") -> ScreenshotStage.RESULT
            else -> ScreenshotStage.UNKNOWN
        }
    }

    private fun stripCodeFences(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```")) {
            val firstNewline = s.indexOf('\n')
            if (firstNewline >= 0) s = s.substring(firstNewline + 1)
            if (s.endsWith("```")) s = s.dropLast(3)
        }
        return s.trim()
    }

    private fun formatNum(v: Double): String =
        String.format(Locale.US, "%.2f", v)

    /**
     * Lightweight, pure-Kotlin RFC-8259 JSON parser (no Android org.json stub dependency,
     * works identically on JVM unit tests and Android runtime).
     */
    private class PureJsonParser(private val src: String) {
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
                else -> throw IllegalArgumentException("Unexpected character '${src[pos]}' at $pos")
            }
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseObject(): Map<String, Any?> {
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                if (pos >= src.length || src[pos] != '"') throw IllegalArgumentException("Expected key at $pos")
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                map[key] = parseValue()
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
            pos++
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
            pos++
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
                                sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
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
}
