package com.example.ai

import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.model.ExtractionRecord
import com.example.model.ScreenshotStage
import com.example.model.SessionKey
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeScreenshot
import com.example.model.UserSettings
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * Provenance classification for every field shown in the Screenshot Review screen (Part 3).
 * Strictly separates visually extracted values from calculated values, user-confirmed values,
 * uncertain values, cross-pass / cross-screenshot conflicts, and missing/unreadable fields.
 */
enum class FieldSource(val label: String) {
    VISUALLY_EXTRACTED("EXTRACTED"),
    CALCULATED("CALCULATED"),
    USER_ENTERED("USER_CONFIRMED"),
    UNCERTAIN("UNCERTAIN"),
    CONFLICTING("CONFLICTING"),
    UNKNOWN("MISSING"),
}

enum class FieldConfidence(val label: String) {
    HIGH("HIGH"),
    MEDIUM("MEDIUM"),
    LOW("LOW"),
    UNKNOWN("UNKNOWN");

    companion object {
        fun fromString(raw: String?): FieldConfidence =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: UNKNOWN
    }
}

enum class AiErrorCategory(val badge: String) {
    APP_CHECK_FAILED("APP CHECK FAILED"),
    NETWORK_ERROR("NETWORK ERROR"),
    RATE_LIMITED("RATE LIMITED"),
    TIMEOUT("TIMED OUT"),
    API_UNAVAILABLE("API UNAVAILABLE"),
    INVALID_IMAGE("IMAGE ERROR"),
    PARSE_ERROR("RESPONSE ERROR"),
}

data class AiErrorInfo(
    val category: AiErrorCategory,
    val title: String,
    val message: String,
    val technicalDetail: String,
    val canRetry: Boolean = true,
)

/**
 * Real-time workflow state for ScreenshotAnalyzerScreen — never fakes progress.
 */
sealed interface AiAnalysisPhase {
    data object Ready : AiAnalysisPhase

    data class PreparingScreenshots(
        val current: Int,
        val total: Int,
    ) : AiAnalysisPhase

    data class AnalyzingWithGemini(
        val current: Int,
        val total: Int,
        val modelName: String,
        val stageLabel: String = "",
    ) : AiAnalysisPhase

    data class Completed(
        val draft: ScreenshotReviewDraft,
        val isPartialExtraction: Boolean,
        val hasConflicts: Boolean,
    ) : AiAnalysisPhase

    data class Error(
        val category: AiErrorCategory,
        val title: String,
        val message: String,
        val technicalDetail: String,
        val canRetry: Boolean = true,
        val canContinueManually: Boolean = true,
    ) : AiAnalysisPhase
}

data class ExtractedPartialExit(
    val closedVolume: Double? = null,
    val closedPercentage: Double? = null,
    val exitPrice: Double? = null,
    val exitTimeIst: String? = null,
    val realizedPnl: Double? = null,
    val exitReason: String? = null,
    val isBreakEvenExit: Boolean = false,
)

/**
 * Canonical structured extraction payload returned by Gemini Vision for one screenshot (Part 2).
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
    val exitDate: String? = null,
    val entryTime: String? = null,
    val exitTime: String? = null,
    val positionSize: Double? = null,
    val exitLotSize: Double? = null,
    val remainingPositionSize: Double? = null,
    val initialRiskDistance: Double? = null,
    val riskAmount: Double? = null,
    val riskPercent: Double? = null,
    val riskRewardRatio: Double? = null,
    val targetRMultiple: Double? = null,
    val profitLoss: Double? = null,
    val grossPnl: Double? = null,
    val commission: Double? = null,
    val swap: Double? = null,
    val otherCosts: Double? = null,
    val netPnl: Double? = null,
    val realizedR: Double? = null,
    val session: String? = null,
    val timeframe: String? = null,
    val chartTimezone: String? = null,
    val positionToolDetected: Boolean = false,
    val stopLossMovedToBe: Boolean? = null,
    val breakEvenSlPrice: Double? = null,
    val trailingStopLoss: Double? = null,
    val screenshotType: ScreenshotStage = ScreenshotStage.UNKNOWN,
    val visiblePriceLevels: List<String> = emptyList(),
    val chartMarkers: List<String> = emptyList(),
    val ocrVisibleTexts: List<String> = emptyList(),
    val setupQuality: String? = null,
    val strategyName: String? = null,
    val entryReason: String? = null,
    val exitReason: String? = null,
    val marketConditions: String? = null,
    val tradeMistakes: String? = null,
    val emotionalState: String? = null,
    val tradeNotes: String? = null,
    val partialExits: List<ExtractedPartialExit> = emptyList(),
    val confidence: Map<String, FieldConfidence> = emptyMap(),
    val fieldEvidence: Map<String, String> = emptyMap(),
    val missingFields: List<String> = emptyList(),
    val conflicts: List<String> = emptyList(),
    val rawJsonPayload: String = "",
    val passCount: Int = 1,
    val modelUsed: String = "",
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
 * Real per-stage latency & caching telemetry measured during screenshot analysis (never fabricated).
 */
data class AnalysisPerformanceMetrics(
    val decodeAndPrepMs: Long = 0L,
    val pass1InferenceMs: Long = 0L,
    val pass2CropAndInferenceMs: Long = 0L,
    val parseAndMergeMs: Long = 0L,
    val totalMs: Long = 0L,
    val cacheHits: Int = 0,
    val cacheMisses: Int = 0,
    val passCount: Int = 0,
    val maxInputDimensionPx: Int = ChartRegionCropper.OPTIMAL_PASS1_DIMENSION_PX,
    val modelUsed: String = "",
)

/**
 * Verified extraction cache payload keyed by SHA-256 hash + screenshot stage.
 */
data class CachedExtractionEntry(
    val cacheKey: String,
    val sha256Hash: String,
    val stage: String,
    val modelUsed: String,
    val passCount: Int,
    val rawJsonPayload: String,
    val extractedFieldCount: Int,
    val cachedAtMillis: Long,
)

/**
 * Storage contract for persistent SHA-256 verified Gemini screenshot extraction cache.
 */
interface ScreenshotExtractionCacheStore {
    suspend fun get(cacheKey: String): CachedExtractionEntry?
    suspend fun put(entry: CachedExtractionEntry)
    suspend fun clear()
}

/**
 * Unified trade draft prepared from 1..8 screenshots for mandatory user confirmation (Parts 2, 3, 11).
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
    val exitLotSize: Double? = null,
    val remainingPositionSize: Double? = null,
    val riskAmount: Double? = null,
    val riskPercent: Double? = null,
    val extractedRiskReward: Double? = null,
    val targetRMultiple: Double? = null,
    val profitLoss: Double? = null,
    val grossPnl: Double? = null,
    val commission: Double? = null,
    val swap: Double? = null,
    val otherCosts: Double? = null,
    val netPnl: Double? = null,
    val extractedRealizedR: Double? = null,
    val tradeDateIst: String? = null,
    val entryTimeIst: String? = null,
    val exitDateIst: String? = null,
    val exitTimeIst: String? = null,
    val sessionCode: String? = null,
    val chartTimezoneDetected: String? = null,
    val needsTimezoneConfirmation: Boolean = false,
    val isSetupOnlyScreenshot: Boolean = false,
    val stopLossMovedToBe: Boolean = false,
    val breakEvenSlPrice: Double? = null,
    val trailingStopLoss: Double? = null,
    val setupQuality: String? = null,
    val strategyName: String? = null,
    val entryReason: String? = null,
    val exitReason: String? = null,
    val marketConditions: String? = null,
    val mistakes: String? = null,
    val emotionalState: String? = null,
    val notes: String? = null,
    val visiblePriceLevels: List<String> = emptyList(),
    val chartMarkers: List<String> = emptyList(),
    val calculatedInitialRiskDistance: Double? = null,
    val calculatedPlannedRR: Double? = null,
    val calculatedRealizedR: Double? = null,
    val calculatedDurationSeconds: Long? = null,
    val partialExits: List<ExtractedPartialExit> = emptyList(),
    val fieldSources: Map<String, FieldSource> = emptyMap(),
    val fieldConfidences: Map<String, FieldConfidence> = emptyMap(),
    val fieldEvidence: Map<String, List<String>> = emptyMap(),
    val missingFields: List<String> = emptyList(),
    val uncertainFields: List<String> = emptyList(),
    val conflicts: List<FieldConflict> = emptyList(),
    val duplicateMatches: List<DuplicateTradeMatch> = emptyList(),
    val rawExtractionRecords: List<ExtractionRecord> = emptyList(),
    val extractionPassCount: Int = 1,
    val aiEngineMode: AiEngineMode = AiEngineMode.LIVE_GEMINI_VISION,
    val modelUsed: String = "",
    val aiStatusTitle: String = "",
    val aiStatusDetail: String = "",
    val strictNoGuessingApplied: Boolean = true,
    val performanceMetrics: AnalysisPerformanceMetrics? = null,
)

enum class AiEngineMode(val label: String) {
    LIVE_GEMINI_VISION("Gemini Vision (Firebase AI Logic)"),
    MANUAL_FALLBACK("Manual Entry (Offline Fallback)"),
}

/**
 * Result of executing [ScreenshotAnalyzerService.analyzeScreenshots].
 */
sealed interface ScreenshotAnalysisResult {
    data class Success(val draft: ScreenshotReviewDraft) : ScreenshotAnalysisResult
    data class Failure(val error: AiErrorInfo) : ScreenshotAnalysisResult
}

/**
 * Abstraction for analyzing 1..8 trade screenshots into a unified [ScreenshotReviewDraft].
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
        forceRescan: Boolean = false,
        onProgress: (AiAnalysisPhase) -> Unit = {},
    ): ScreenshotAnalysisResult
}

/**
 * Honest offline manual-entry builder used ONLY when the user explicitly chooses
 * "Continue Manually with Screenshots" (e.g., while offline or if Gemini is temporarily unavailable)
 * or in isolated unit tests. Never invents or guesses any trading field.
 */
class LocalAssistedScreenshotAnalyzer : ScreenshotAnalyzerService {

    override val engineMode: AiEngineMode = AiEngineMode.MANUAL_FALLBACK

    override suspend fun analyzeScreenshots(
        screenshots: List<TradeScreenshot>,
        existingTrades: List<Trade>,
        settings: UserSettings,
        targetExistingTradeId: String?,
        strictNoGuessing: Boolean,
        autoDuplicateCheck: Boolean,
        forceRescan: Boolean,
        onProgress: (AiAnalysisPhase) -> Unit,
    ): ScreenshotAnalysisResult {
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
        val draft = merged.copy(
            aiEngineMode = AiEngineMode.MANUAL_FALLBACK,
            modelUsed = "Manual (Offline)",
            aiStatusTitle = "Manual Review Mode (Offline Fallback)",
            aiStatusDetail = "No AI values were fabricated. Your ${screenshots.size} screenshot(s) are safely saved in private storage with SHA-256 duplicate protection so you can complete and save this trade offline.",
            strictNoGuessingApplied = strictNoGuessing,
        )
        return ScreenshotAnalysisResult.Success(draft)
    }
}

/**
 * Deterministic, pure-Kotlin engine for:
 * 1. Parsing and validating structured Gemini Vision JSON responses (all Part 2 fields).
 * 2. Deciding when Pass 2 crop-and-zoom retry is needed to solve missing TradingView fields.
 * 3. Cross-validating Pass 1 (full-res) vs Pass 2 (zoomed crops) without silently overwriting conflicts.
 * 4. Verifying TradingView BUY/SELL geometry (SL < Entry < TP for BUY; TP < Entry < SL for SELL).
 * 5. Enforcing Setup-Screenshot non-fabrication guard (never invent exit/result from setup screenshot).
 * 6. Merging 1..8 screenshots of the same trade into ONE unified trade draft with ExtractionRecord audit trail.
 * 7. Detecting duplicate screenshots (SHA-256) and duplicate trades (entry fingerprint).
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
        "risk_percent",
        "profit_loss",
        "realized_r",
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
        "exit_date" to "Exit Date (IST)",
        "entry_time" to "Entry Time (IST)",
        "exit_time" to "Exit Time (IST)",
        "position_size" to "Initial Lot Size",
        "exit_lot_size" to "Exit Lot Size",
        "remaining_position_size" to "Remaining Size",
        "initial_risk_distance" to "Initial Risk Distance",
        "risk_amount" to "Risk Amount",
        "risk_percent" to "Risk %",
        "risk_reward_ratio" to "Planned R:R",
        "target_r_multiple" to "Target R-Multiple",
        "profit_loss" to "Profit / Loss",
        "gross_pnl" to "Gross P&L",
        "commission" to "Commission",
        "swap" to "Swap",
        "other_costs" to "Other Costs",
        "net_pnl" to "Net P&L",
        "realized_r" to "Realized R",
        "session" to "Session",
        "timeframe" to "Timeframe",
        "chart_timezone" to "Chart Timezone",
        "setup_quality" to "Setup Quality",
        "strategy_name" to "Strategy",
        "entry_reason" to "Entry Reason",
        "exit_reason" to "Exit Reason",
        "market_conditions" to "Market Conditions",
        "trade_mistakes" to "Mistakes",
        "emotional_state" to "Emotional State",
        "trade_notes" to "Trade Notes",
    )

    /**
     * Determines whether Stage 2 crop-and-zoom retry should run for a screenshot.
     * Optimized to avoid wasteful second-pass round-trips when all critical trade fields
     * are already clearly extracted, while still triggering whenever entry/SL/direction are missing,
     * multiple key metadata fields are missing, an exit screenshot lacks exit price, or any core
     * field has LOW legibility confidence.
     */
    fun needsCropZoomRetry(
        pass1: StructuredScreenshotExtraction,
        stageHint: ScreenshotStage,
    ): Boolean {
        val effectiveStage = if (stageHint != ScreenshotStage.UNKNOWN) stageHint else pass1.screenshotType
        val essentialMissing = pass1.direction == null ||
            pass1.entryPrice == null ||
            pass1.stopLoss == null

        val secondaryMissingCount = listOf(
            pass1.symbol == null,
            pass1.timeframe == null,
            pass1.takeProfit == null,
            pass1.tradeDate == null,
            pass1.entryTime == null,
        ).count { it }

        val exitExpected = effectiveStage in setOf(
            ScreenshotStage.PARTIAL_EXIT,
            ScreenshotStage.FINAL_EXIT,
            ScreenshotStage.RESULT,
        )
        val exitMissing = exitExpected && pass1.exitPrice == null

        val coreLowConfidence = listOf(
            "symbol", "timeframe", "direction", "entry_price", "stop_loss", "take_profit", "trade_date", "entry_time"
        ).any { pass1.confidence[it] == FieldConfidence.LOW }

        return essentialMissing || secondaryMissingCount >= 2 || exitMissing || coreLowConfidence
    }

    /**
     * Identifies which specific TradingView regions should be cropped for Pass 2 retry.
     */
    fun targetRegionsForRetry(
        pass1: StructuredScreenshotExtraction,
        stageHint: ScreenshotStage,
    ): List<ChartRegionCropper.ChartRegionType> {
        val regions = linkedSetOf<ChartRegionCropper.ChartRegionType>()
        val exitExpected = stageHint in setOf(ScreenshotStage.PARTIAL_EXIT, ScreenshotStage.FINAL_EXIT, ScreenshotStage.RESULT)
        if (pass1.entryPrice == null || pass1.stopLoss == null || pass1.takeProfit == null ||
            (exitExpected && pass1.exitPrice == null) ||
            pass1.confidence["entry_price"] == FieldConfidence.LOW ||
            pass1.confidence["stop_loss"] == FieldConfidence.LOW ||
            pass1.confidence["take_profit"] == FieldConfidence.LOW
        ) {
            regions.add(ChartRegionCropper.ChartRegionType.RIGHT_PRICE_SCALE)
            regions.add(ChartRegionCropper.ChartRegionType.CENTER_POSITION_TOOL)
        }
        if (pass1.tradeDate == null || pass1.entryTime == null || pass1.chartTimezone == null ||
            (exitExpected && pass1.exitTime == null) ||
            pass1.confidence["trade_date"] == FieldConfidence.LOW ||
            pass1.confidence["entry_time"] == FieldConfidence.LOW
        ) {
            regions.add(ChartRegionCropper.ChartRegionType.BOTTOM_TIME_AXIS)
        }
        if (pass1.symbol == null || pass1.timeframe == null ||
            pass1.confidence["symbol"] == FieldConfidence.LOW ||
            pass1.confidence["timeframe"] == FieldConfidence.LOW
        ) {
            regions.add(ChartRegionCropper.ChartRegionType.TOP_TOOLBAR)
        }
        if (pass1.direction == null || pass1.riskRewardRatio == null || pass1.positionSize == null) {
            regions.add(ChartRegionCropper.ChartRegionType.CENTER_POSITION_TOOL)
        }
        return if (regions.isEmpty()) ChartRegionCropper.ChartRegionType.entries else regions.toList()
    }

    /**
     * Caps Pass 2 crop payloads to the [maxRegions] highest-value regions so mid-range mobile
     * connections stay fast without uploading redundant pixels.
     */
    fun prioritizeTargetRegions(
        pass1: StructuredScreenshotExtraction,
        stageHint: ScreenshotStage,
        maxRegions: Int = 2,
    ): List<ChartRegionCropper.ChartRegionType> {
        val raw = targetRegionsForRetry(pass1, stageHint)
        if (raw.size <= maxRegions) return raw
        val prioritized = linkedSetOf<ChartRegionCropper.ChartRegionType>()
        if (pass1.entryPrice == null || pass1.stopLoss == null || pass1.takeProfit == null || pass1.exitPrice == null) {
            if (ChartRegionCropper.ChartRegionType.RIGHT_PRICE_SCALE in raw) {
                prioritized.add(ChartRegionCropper.ChartRegionType.RIGHT_PRICE_SCALE)
            }
        }
        if (pass1.direction == null || pass1.riskRewardRatio == null || pass1.positionSize == null) {
            if (ChartRegionCropper.ChartRegionType.CENTER_POSITION_TOOL in raw) {
                prioritized.add(ChartRegionCropper.ChartRegionType.CENTER_POSITION_TOOL)
            }
        }
        if (pass1.tradeDate == null || pass1.entryTime == null || pass1.exitTime == null) {
            if (ChartRegionCropper.ChartRegionType.BOTTOM_TIME_AXIS in raw) {
                prioritized.add(ChartRegionCropper.ChartRegionType.BOTTOM_TIME_AXIS)
            }
        }
        raw.forEach { if (prioritized.size < maxRegions) prioritized.add(it) }
        return prioritized.take(maxRegions)
    }

    fun countNonNullExtractedFields(ext: StructuredScreenshotExtraction): Int = listOf(
        ext.symbol,
        ext.direction,
        ext.entryPrice,
        ext.stopLoss,
        ext.takeProfit,
        ext.exitPrice,
        ext.tradeDate,
        ext.entryTime,
        ext.exitTime,
        ext.positionSize,
        ext.riskPercent,
        ext.profitLoss,
        ext.realizedR,
        ext.session,
        ext.timeframe,
    ).count { it != null }

    /**
     * Cross-validates Pass 1 (full-resolution image) and Pass 2 (cropped/zoomed regions).
     * - Fills Pass 1 missing fields from Pass 2.
     * - Upgrades LOW-confidence Pass 1 readings when Pass 2 provides HIGH/MEDIUM clarity.
     * - Preserves disagreements between confident readings as explicit conflicts instead of silently overwriting.
     */
    fun crossValidatePasses(
        pass1: StructuredScreenshotExtraction,
        pass2: StructuredScreenshotExtraction,
    ): StructuredScreenshotExtraction {
        val mergedConfidence = pass1.confidence.toMutableMap()
        val mergedEvidence = pass1.fieldEvidence.toMutableMap()
        val mergedConflicts = pass1.conflicts.toMutableList()
        pass2.conflicts.forEach { if (it !in mergedConflicts) mergedConflicts.add(it) }

        fun <T> mergeField(
            key: String,
            v1: T?,
            v2: T?,
            eq: (T, T) -> Boolean = { a, b -> a == b },
            fmt: (T) -> String = { it.toString() },
        ): T? {
            val c1 = pass1.confidence[key] ?: FieldConfidence.MEDIUM
            val c2 = pass2.confidence[key] ?: FieldConfidence.MEDIUM
            val e1 = pass1.fieldEvidence[key]
            val e2 = pass2.fieldEvidence[key]
            return when {
                v1 == null && v2 == null -> null
                v1 == null && v2 != null -> {
                    mergedConfidence[key] = c2
                    mergedEvidence[key] = "Pass 2 Zoom: ${e2 ?: fmt(v2)}"
                    v2
                }
                v1 != null && v2 == null -> {
                    v1
                }
                v1 != null && v2 != null && eq(v1, v2) -> {
                    // Both passes independently agree -> boost confidence to HIGH
                    mergedConfidence[key] = FieldConfidence.HIGH
                    mergedEvidence[key] = "${e1 ?: fmt(v1)} (verified by Pass 2 zoom)"
                    v1
                }
                else -> {
                    // Disagreement between Pass 1 and Pass 2
                    if (c1 == FieldConfidence.LOW && c2 != FieldConfidence.LOW) {
                        mergedConfidence[key] = c2
                        mergedEvidence[key] = "Pass 2 Zoom clarified low-confidence Pass 1 (${fmt(v1!!)} -> ${fmt(v2!!)}): ${e2.orEmpty()}"
                        v2
                    } else if (c2 == FieldConfidence.LOW && c1 != FieldConfidence.LOW) {
                        v1
                    } else {
                        // Preserve conflict honestly for manual review!
                        val label = FIELD_LABELS[key] ?: key
                        mergedConflicts.add("Pass 1 vs Pass 2 Zoom mismatch for $label: ${fmt(v1!!)} vs ${fmt(v2!!)} — manual verification required.")
                        mergedConfidence[key] = FieldConfidence.LOW
                        mergedEvidence[key] = "Conflict: Pass 1=${fmt(v1)} vs Zoom=${fmt(v2)}"
                        v1
                    }
                }
            }
        }

        val priceEq: (Double, Double) -> Boolean = { a, b -> abs(a - b) < 0.05 }
        val numEq: (Double, Double) -> Boolean = { a, b -> abs(a - b) < 0.01 }

        val symbol = mergeField("symbol", pass1.symbol, pass2.symbol)
        val direction = mergeField("direction", pass1.direction, pass2.direction)
        val entryPrice = mergeField("entry_price", pass1.entryPrice, pass2.entryPrice, priceEq) { formatNum(it) }
        val stopLoss = mergeField("stop_loss", pass1.stopLoss, pass2.stopLoss, priceEq) { formatNum(it) }
        val takeProfit = mergeField("take_profit", pass1.takeProfit, pass2.takeProfit, priceEq) { formatNum(it) }
        val exitPrice = mergeField("exit_price", pass1.exitPrice, pass2.exitPrice, priceEq) { formatNum(it) }
        val tradeDate = mergeField("trade_date", pass1.tradeDate, pass2.tradeDate)
        val exitDate = mergeField("exit_date", pass1.exitDate, pass2.exitDate)
        val entryTime = mergeField("entry_time", pass1.entryTime, pass2.entryTime)
        val exitTime = mergeField("exit_time", pass1.exitTime, pass2.exitTime)
        val positionSize = mergeField("position_size", pass1.positionSize, pass2.positionSize, { a, b -> abs(a - b) < 0.001 }) { formatNum(it) }
        val exitLotSize = mergeField("exit_lot_size", pass1.exitLotSize, pass2.exitLotSize, { a, b -> abs(a - b) < 0.001 }) { formatNum(it) }
        val remainingSize = mergeField("remaining_position_size", pass1.remainingPositionSize, pass2.remainingPositionSize, { a, b -> abs(a - b) < 0.001 }) { formatNum(it) }
        val riskAmount = mergeField("risk_amount", pass1.riskAmount, pass2.riskAmount, numEq) { formatNum(it) }
        val riskPercent = mergeField("risk_percent", pass1.riskPercent, pass2.riskPercent, numEq) { formatNum(it) }
        val rr = mergeField("risk_reward_ratio", pass1.riskRewardRatio, pass2.riskRewardRatio, numEq) { formatNum(it) }
        val targetR = mergeField("target_r_multiple", pass1.targetRMultiple, pass2.targetRMultiple, numEq) { formatNum(it) }
        val profitLoss = mergeField("profit_loss", pass1.profitLoss, pass2.profitLoss, numEq) { formatNum(it) }
        val grossPnl = mergeField("gross_pnl", pass1.grossPnl, pass2.grossPnl, numEq) { formatNum(it) }
        val commission = mergeField("commission", pass1.commission, pass2.commission, numEq) { formatNum(it) }
        val swap = mergeField("swap", pass1.swap, pass2.swap, numEq) { formatNum(it) }
        val otherCosts = mergeField("other_costs", pass1.otherCosts, pass2.otherCosts, numEq) { formatNum(it) }
        val netPnl = mergeField("net_pnl", pass1.netPnl, pass2.netPnl, numEq) { formatNum(it) }
        val realizedR = mergeField("realized_r", pass1.realizedR, pass2.realizedR, numEq) { formatNum(it) }
        val session = mergeField("session", pass1.session, pass2.session)
        val timeframe = mergeField("timeframe", pass1.timeframe, pass2.timeframe)
        val chartTz = mergeField("chart_timezone", pass1.chartTimezone, pass2.chartTimezone)

        val mergedMissing = computeMissingFieldList(
            symbol, direction, entryPrice, stopLoss, takeProfit, exitPrice,
            tradeDate, entryTime, exitTime, positionSize, riskPercent, profitLoss, realizedR, session, timeframe
        )

        return pass1.copy(
            symbol = symbol,
            direction = direction,
            entryPrice = entryPrice,
            stopLoss = stopLoss,
            takeProfit = takeProfit,
            exitPrice = exitPrice,
            tradeDate = tradeDate,
            exitDate = exitDate,
            entryTime = entryTime,
            exitTime = exitTime,
            positionSize = positionSize,
            exitLotSize = exitLotSize,
            remainingPositionSize = remainingSize,
            riskAmount = riskAmount,
            riskPercent = riskPercent,
            riskRewardRatio = rr,
            targetRMultiple = targetR,
            profitLoss = profitLoss,
            grossPnl = grossPnl,
            commission = commission,
            swap = swap,
            otherCosts = otherCosts,
            netPnl = netPnl,
            realizedR = realizedR,
            session = session,
            timeframe = timeframe,
            chartTimezone = chartTz,
            positionToolDetected = pass1.positionToolDetected || pass2.positionToolDetected,
            stopLossMovedToBe = pass1.stopLossMovedToBe ?: pass2.stopLossMovedToBe,
            breakEvenSlPrice = pass1.breakEvenSlPrice ?: pass2.breakEvenSlPrice,
            trailingStopLoss = pass1.trailingStopLoss ?: pass2.trailingStopLoss,
            visiblePriceLevels = (pass1.visiblePriceLevels + pass2.visiblePriceLevels).distinct(),
            chartMarkers = (pass1.chartMarkers + pass2.chartMarkers).distinct(),
            ocrVisibleTexts = (pass1.ocrVisibleTexts + pass2.ocrVisibleTexts).distinct(),
            setupQuality = pass1.setupQuality ?: pass2.setupQuality,
            strategyName = pass1.strategyName ?: pass2.strategyName,
            entryReason = pass1.entryReason ?: pass2.entryReason,
            exitReason = pass1.exitReason ?: pass2.exitReason,
            marketConditions = pass1.marketConditions ?: pass2.marketConditions,
            tradeMistakes = pass1.tradeMistakes ?: pass2.tradeMistakes,
            emotionalState = pass1.emotionalState ?: pass2.emotionalState,
            tradeNotes = pass1.tradeNotes ?: pass2.tradeNotes,
            partialExits = (pass1.partialExits + pass2.partialExits).distinctBy {
                Triple(it.exitPrice, it.closedVolume, it.exitTimeIst)
            },
            confidence = mergedConfidence,
            fieldEvidence = mergedEvidence,
            missingFields = mergedMissing,
            conflicts = mergedConflicts,
            rawJsonPayload = buildString {
                if (pass1.rawJsonPayload.isNotBlank()) append("PASS1:\n").append(pass1.rawJsonPayload)
                if (pass2.rawJsonPayload.isNotBlank()) {
                    if (isNotEmpty()) append("\n---\n")
                    append("PASS2_ZOOM:\n").append(pass2.rawJsonPayload)
                }
            },
            passCount = pass1.passCount + 1,
        )
    }

    /**
     * Classifies an exception from Firebase AI Logic / App Check / network into an actionable
     * [AiErrorInfo] without exposing sensitive credentials or tokens.
     */
    fun classifyThrowable(throwable: Throwable): AiErrorInfo =
        classifyAiError(
            errorClassName = throwable::class.java.simpleName,
            rawMessage = throwable.message ?: throwable.cause?.message,
        )

    fun classifyAiError(errorClassName: String, rawMessage: String?): AiErrorInfo {
        val cls = errorClassName.lowercase(Locale.US)
        val msg = rawMessage.orEmpty()
        val lower = msg.lowercase(Locale.US)
        val sanitizedDetail = sanitizeDiagnosticDetail(msg).ifBlank { errorClassName }

        return when {
            "app check" in lower ||
                "appcheck" in lower ||
                "attestation" in lower ||
                "token is invalid" in lower ||
                Regex("\\b403\\b").containsMatchIn(lower) ||
                "permission_denied" in lower ||
                "firebase_appcheck" in lower -> AiErrorInfo(
                category = AiErrorCategory.APP_CHECK_FAILED,
                title = "App Check Authorization Required",
                message = "Firebase App Check rejected the request (HTTP 403). Open Settings → Debug App Check Diagnostics to copy this installation's genuine SDK debug token, register it in Firebase Console → App Check → Apps → com.aistudio.goldedge.vxkrmn → Manage debug tokens, then tap Verify App Check or Retry Gemini.",
                technicalDetail = sanitizedDetail,
                canRetry = true,
            )

            "quota" in cls ||
                "quota" in lower ||
                "rate limit" in lower ||
                "resource_exhausted" in lower ||
                "resource exhausted" in lower ||
                "too many requests" in lower ||
                Regex("\\b429\\b").containsMatchIn(lower) -> AiErrorInfo(
                category = AiErrorCategory.RATE_LIMITED,
                title = "Gemini API Rate Limit Reached",
                message = "Too many Gemini Vision requests were sent in a short window (HTTP 429). Wait a few seconds and tap Retry, or continue manually offline.",
                technicalDetail = sanitizedDetail,
                canRetry = true,
            )

            "timeout" in cls ||
                "timed out" in lower ||
                "timeout" in lower ||
                "deadline exceeded" in lower ||
                Regex("\\b504\\b").containsMatchIn(lower) -> AiErrorInfo(
                category = AiErrorCategory.TIMEOUT,
                title = "Gemini Analysis Timed Out",
                message = "Both primary and fallback Gemini Vision models timed out while analyzing your screenshots. Check your internet speed or try fewer screenshots at once.",
                technicalDetail = sanitizedDetail,
                canRetry = true,
            )

            "unknownhost" in cls ||
                "connectexception" in cls ||
                "socket" in cls ||
                "ioexception" in cls ||
                "unable to resolve host" in lower ||
                "no address associated" in lower ||
                "network" in lower ||
                "offline" in lower ||
                "failed to connect" in lower -> AiErrorInfo(
                category = AiErrorCategory.NETWORK_ERROR,
                title = "Network Connection Error",
                message = "Could not reach Firebase AI Logic. Verify your internet connection and tap Retry, or continue manually — your offline journal works without internet.",
                technicalDetail = sanitizedDetail,
                canRetry = true,
            )

            "unavailable" in lower ||
                "overloaded" in lower ||
                "high demand" in lower ||
                Regex("\\b503\\b").containsMatchIn(lower) ||
                Regex("\\b500\\b").containsMatchIn(lower) -> AiErrorInfo(
                category = AiErrorCategory.API_UNAVAILABLE,
                title = "Gemini Service Temporarily Unavailable",
                message = "Gemini Vision is experiencing high demand or temporary unavailability. Tap Retry shortly or continue manually.",
                technicalDetail = sanitizedDetail,
                canRetry = true,
            )

            "decode" in lower ||
                "unsupported image" in lower ||
                "image file" in lower ||
                "too large" in lower ||
                Regex("\\b413\\b").containsMatchIn(lower) -> AiErrorInfo(
                category = AiErrorCategory.INVALID_IMAGE,
                title = "Screenshot Validation Failed",
                message = "One or more selected screenshots could not be decoded or exceeded the size limit. Please select valid PNG, JPG, or WebP images under 15 MB.",
                technicalDetail = sanitizedDetail,
                canRetry = false,
            )

            "json" in lower || "parse" in lower || "empty response" in lower -> AiErrorInfo(
                category = AiErrorCategory.PARSE_ERROR,
                title = "Structured Response Parse Error",
                message = "Gemini Vision returned an incomplete or malformed structured response. Tap Retry or complete fields manually.",
                technicalDetail = sanitizedDetail,
                canRetry = true,
            )

            else -> AiErrorInfo(
                category = AiErrorCategory.API_UNAVAILABLE,
                title = "Gemini Vision Request Failed",
                message = "Gemini Vision could not complete analysis. Review the diagnostic details below and tap Retry or continue manually.",
                technicalDetail = sanitizedDetail,
                canRetry = true,
            )
        }
    }

    private fun sanitizeDiagnosticDetail(raw: String): String = raw
        .replace(Regex("AIza[0-9A-Za-z_-]{15,}"), "[REDACTED_KEY]")
        .replace(Regex("Bearer\\s+[A-Za-z0-9._-]+", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
        .replace(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"), "[REDACTED_TOKEN]")
        .trim()
        .take(260)

    /**
     * Parses a structured vision JSON string into [StructuredScreenshotExtraction].
     * Rejects invalid/non-numeric strings safely (treats "UNKNOWN", "", "N/A", "null" as null).
     */
    fun parseStructuredJson(
        rawJson: String,
        screenshotIndex: Int = 0,
        modelUsed: String = "",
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
            val exitLotSize = parseStrictPositiveDouble(root["exit_lot_size"])
            val remainingSize = parseStrictNonNegativeDouble(root["remaining_position_size"])
            val initialRiskDist = parseStrictPositiveDouble(root["initial_risk_distance"])
            val riskAmount = parseStrictPositiveDouble(root["risk_amount"])
            val riskPercent = parseStrictPositiveDouble(root["risk_percent"])?.takeIf { it <= 100.0 }
            val riskRewardRatio = parseStrictPositiveDouble(root["risk_reward_ratio"])
            val targetRMultiple = parseStrictPositiveDouble(root["target_r_multiple"]) ?: riskRewardRatio
            val profitLoss = parseStrictSignedDouble(root["profit_loss"])
            val grossPnl = parseStrictSignedDouble(root["gross_pnl"])
            val commission = parseStrictNonNegativeDouble(root["commission"])
            val swap = parseStrictSignedDouble(root["swap"])
            val otherCosts = parseStrictNonNegativeDouble(root["other_costs"])
            val netPnl = parseStrictSignedDouble(root["net_pnl"])
            val realizedR = parseStrictSignedDouble(root["realized_r"])

            val rawDate = cleanText(root["trade_date"])
            val tradeDate = rawDate?.let { IstTimeEngine.normalizeDateString(it) }

            val rawExitDate = cleanText(root["exit_date"])
            val exitDate = rawExitDate?.let { IstTimeEngine.normalizeDateString(it) }

            val rawEntryTime = cleanText(root["entry_time"])
            val entryTime = rawEntryTime?.let { IstTimeEngine.normalizeTimeString(it) }

            val rawExitTime = cleanText(root["exit_time"])
            val exitTime = rawExitTime?.let { IstTimeEngine.normalizeTimeString(it) }

            val rawSession = cleanText(root["session"])
            val session = rawSession?.let { SessionKey.fromString(it).code }

            val timeframe = cleanText(root["timeframe"])?.uppercase(Locale.US)
            val chartTimezone = cleanText(root["chart_timezone"])
            val positionToolDetected = (root["position_tool_detected"] as? Boolean) == true
            val stopLossMovedToBe = root["stop_loss_moved_to_be"] as? Boolean
            val breakEvenSlPrice = parseStrictPositiveDouble(root["break_even_sl_price"])
            val trailingStopLoss = parseStrictPositiveDouble(root["trailing_stop_loss"])
            val stage = parseStage(cleanText(root["screenshot_type"]))

            val visiblePriceLevels = (root["visible_price_levels"] as? List<*>)
                ?.mapNotNull { cleanText(it) }
                .orEmpty()

            val chartMarkers = (root["chart_markers"] as? List<*>)
                ?.mapNotNull { cleanText(it) }
                .orEmpty()

            val ocrVisibleTexts = (root["ocr_visible_texts"] as? List<*>)
                ?.mapNotNull { cleanText(it) }
                .orEmpty()

            val setupQuality = cleanText(root["setup_quality"])
            val strategyName = cleanText(root["strategy_name"])
            val entryReason = cleanText(root["entry_reason"])
            val exitReason = cleanText(root["exit_reason"])
            val marketConditions = cleanText(root["market_conditions"])
            val tradeMistakes = cleanText(root["trade_mistakes"])
            val emotionalState = cleanText(root["emotional_state"])
            val tradeNotes = cleanText(root["trade_notes"])

            @Suppress("UNCHECKED_CAST")
            val confidenceMap = (root["confidence"] as? Map<String, Any?>)?.mapNotNull { (k, v) ->
                val conf = FieldConfidence.fromString(v?.toString())
                k.lowercase(Locale.US) to conf
            }?.toMap().orEmpty()

            @Suppress("UNCHECKED_CAST")
            val evidenceMap = (root["field_evidence"] as? Map<String, Any?>)?.mapNotNull { (k, v) ->
                val ev = cleanText(v) ?: return@mapNotNull null
                k.lowercase(Locale.US) to ev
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
                val isBe = (obj["is_break_even_exit"] as? Boolean) == true ||
                    reason?.uppercase(Locale.US)?.let { "BE" in it || "BREAK EVEN" in it } == true
                if (vol == null && pct == null && price == null && pnl == null) null
                else ExtractedPartialExit(vol, pct, price, time, pnl, reason, isBe)
            }.orEmpty()

            val computedMissing = linkedSetOf<String>()
            computedMissing.addAll(declaredMissing)
            computedMissing.addAll(
                computeMissingFieldList(
                    symbol, direction, entryPrice, stopLoss, takeProfit, exitPrice,
                    tradeDate, entryTime, exitTime, positionSize, riskPercent, profitLoss, realizedR, session, timeframe
                )
            )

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
                    exitDate = exitDate,
                    entryTime = entryTime,
                    exitTime = exitTime,
                    positionSize = positionSize,
                    exitLotSize = exitLotSize,
                    remainingPositionSize = remainingSize,
                    initialRiskDistance = initialRiskDist,
                    riskAmount = riskAmount,
                    riskPercent = riskPercent,
                    riskRewardRatio = riskRewardRatio,
                    targetRMultiple = targetRMultiple,
                    profitLoss = profitLoss,
                    grossPnl = grossPnl,
                    commission = commission,
                    swap = swap,
                    otherCosts = otherCosts,
                    netPnl = netPnl,
                    realizedR = realizedR,
                    session = session,
                    timeframe = timeframe,
                    chartTimezone = chartTimezone,
                    positionToolDetected = positionToolDetected,
                    stopLossMovedToBe = stopLossMovedToBe,
                    breakEvenSlPrice = breakEvenSlPrice,
                    trailingStopLoss = trailingStopLoss,
                    screenshotType = stage,
                    visiblePriceLevels = visiblePriceLevels,
                    chartMarkers = chartMarkers,
                    ocrVisibleTexts = ocrVisibleTexts,
                    setupQuality = setupQuality,
                    strategyName = strategyName,
                    entryReason = entryReason,
                    exitReason = exitReason,
                    marketConditions = marketConditions,
                    tradeMistakes = tradeMistakes,
                    emotionalState = emotionalState,
                    tradeNotes = tradeNotes,
                    partialExits = partialExits,
                    confidence = confidenceMap,
                    fieldEvidence = evidenceMap,
                    missingFields = computedMissing.toList(),
                    conflicts = declaredConflicts,
                    rawJsonPayload = cleaned,
                    passCount = 1,
                    modelUsed = modelUsed,
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid vision JSON: ${e.message ?: "parse error"}"))
        }
    }

    /**
     * Merges 1..8 structured screenshot extractions representing one trade lifecycle into a
     * single [ScreenshotReviewDraft], verifying geometry, guarding setup-only screenshots against
     * fabricated exits, flagging unknown chart timezones, and building ExtractionRecord audit entries.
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
        val fieldEvidence = linkedMapOf<String, List<String>>()
        val conflicts = mutableListOf<FieldConflict>()
        val uncertainFields = mutableListOf<String>()

        fun stageForShot(shotIdx: Int): ScreenshotStage {
            val fromShot = screenshots.getOrNull(shotIdx)?.stageEnum()
            val fromExt = extractions.firstOrNull { it.screenshotIndex == shotIdx }?.screenshotType
            return when {
                fromShot != null && fromShot != ScreenshotStage.UNKNOWN -> fromShot
                fromExt != null && fromExt != ScreenshotStage.UNKNOWN -> fromExt
                else -> ScreenshotStage.UNKNOWN
            }
        }

        // Detect setup-only screenshot set (no PARTIAL_EXIT, FINAL_EXIT, RESULT, or MANAGEMENT exit screenshot)
        val hasExitStageShot = screenshots.indices.any { idx ->
            stageForShot(idx) in setOf(
                ScreenshotStage.PARTIAL_EXIT,
                ScreenshotStage.FINAL_EXIT,
                ScreenshotStage.RESULT,
            )
        }
        val allSetupOnly = screenshots.isNotEmpty() && !hasExitStageShot &&
            screenshots.indices.all { idx -> stageForShot(idx) == ScreenshotStage.SETUP }

        // Enforce strict non-fabrication on Setup-only screenshots:
        // Never allow an inferred exitPrice == takeProfit or fabricated P&L when only a SETUP screenshot is given
        // and no explicit closed P&L / partial exit marker exists.
        val sanitizedExtractions = if (allSetupOnly) {
            extractions.map { ext ->
                val exitLooksLikeCopiedTp = ext.exitPrice != null && ext.takeProfit != null &&
                    abs(ext.exitPrice - ext.takeProfit) < 0.01 &&
                    ext.exitTime == null && ext.profitLoss == null && ext.partialExits.isEmpty()
                if (exitLooksLikeCopiedTp) {
                    ext.copy(
                        exitPrice = null,
                        realizedR = null,
                    )
                } else {
                    ext
                }
            }
        } else {
            extractions
        }

        fun <T> resolveField(
            fieldKey: String,
            extractor: (StructuredScreenshotExtraction) -> T?,
            formatter: (T) -> String = { it.toString() },
            areEquivalent: (T, T) -> Boolean = { a, b -> a == b },
        ): T? {
            data class Candidate<T>(
                val shotIndex: Int,
                val value: T,
                val confidence: FieldConfidence,
                val evidenceNote: String?,
            )

            val candidates = sanitizedExtractions.mapNotNull { ext ->
                val v = extractor(ext) ?: return@mapNotNull null
                val conf = ext.confidence[fieldKey] ?: FieldConfidence.MEDIUM
                val ev = ext.fieldEvidence[fieldKey]
                Candidate(ext.screenshotIndex, v, conf, ev)
            }
            if (candidates.isEmpty()) {
                fieldSources[fieldKey] = FieldSource.UNKNOWN
                fieldConfidences[fieldKey] = FieldConfidence.UNKNOWN
                return null
            }

            fieldEvidence[fieldKey] = candidates.map { c ->
                val shotLabel = "Shot #${c.shotIndex + 1} (${stageForShot(c.shotIndex).label})"
                val detail = c.evidenceNote?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                "$shotLabel: ${formatter(c.value)}$detail"
            }

            val distinctValues = mutableListOf<T>()
            val distinctDisplay = mutableListOf<String>()
            candidates.forEach { c ->
                if (distinctValues.none { areEquivalent(it, c.value) }) {
                    distinctValues.add(c.value)
                    distinctDisplay.add("${formatter(c.value)} (Shot #${c.shotIndex + 1})")
                }
            }

            val bestConfidence = candidates.minByOrNull { it.confidence.ordinal }?.confidence ?: FieldConfidence.MEDIUM
            fieldConfidences[fieldKey] = bestConfidence

            if (distinctValues.size > 1) {
                fieldSources[fieldKey] = FieldSource.CONFLICTING
                val label = FIELD_LABELS[fieldKey] ?: fieldKey
                conflicts.add(
                    FieldConflict(
                        fieldName = fieldKey,
                        displayLabel = label,
                        distinctValues = distinctDisplay,
                        detail = "Conflicting $label across screenshots: ${distinctDisplay.joinToString(" vs. ")}. Manual confirmation required.",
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
        var direction = directionStr?.let { TradeDirection.fromString(it) }
        val entryPrice = resolveField("entry_price", { it.entryPrice }, { formatNum(it) }, priceEq)
        val stopLoss = resolveField("stop_loss", { it.stopLoss }, { formatNum(it) }, priceEq)
        val takeProfit = resolveField("take_profit", { it.takeProfit }, { formatNum(it) }, priceEq)
        val exitPrice = resolveField("exit_price", { it.exitPrice }, { formatNum(it) }, priceEq)
        val positionSize = resolveField("position_size", { it.positionSize }, { formatNum(it) }, { a, b -> abs(a - b) < 0.0001 })
        val exitLotSize = resolveField("exit_lot_size", { it.exitLotSize }, { formatNum(it) }, { a, b -> abs(a - b) < 0.0001 })
        val remainingSize = resolveField("remaining_position_size", { it.remainingPositionSize }, { formatNum(it) }, { a, b -> abs(a - b) < 0.0001 })
        val riskAmount = resolveField("risk_amount", { it.riskAmount }, { formatNum(it) }, priceEq)
        val riskPercent = resolveField("risk_percent", { it.riskPercent }, { "${formatNum(it)}%" }, priceEq)
        val extractedRR = resolveField("risk_reward_ratio", { it.riskRewardRatio }, { "1:${formatNum(it)}" }, priceEq)
        val targetRMultiple = resolveField("target_r_multiple", { it.targetRMultiple }, { "${formatNum(it)}R" }, priceEq)
        val profitLoss = resolveField("profit_loss", { it.profitLoss }, { formatNum(it) }, priceEq)
        val grossPnl = resolveField("gross_pnl", { it.grossPnl }, { formatNum(it) }, priceEq)
        val commission = resolveField("commission", { it.commission }, { formatNum(it) }, priceEq)
        val swap = resolveField("swap", { it.swap }, { formatNum(it) }, priceEq)
        val otherCosts = resolveField("other_costs", { it.otherCosts }, { formatNum(it) }, priceEq)
        val netPnl = resolveField("net_pnl", { it.netPnl }, { formatNum(it) }, priceEq)
        val extractedRealizedR = resolveField("realized_r", { it.realizedR }, { "${formatNum(it)}R" }, priceEq)
        val tradeDate = resolveField("trade_date", { it.tradeDate })
        val exitDate = resolveField("exit_date", { it.exitDate }) ?: tradeDate
        val entryTime = resolveField("entry_time", { it.entryTime })
        val exitTime = resolveField("exit_time", { it.exitTime })
        val timeframe = resolveField("timeframe", { it.timeframe })
        val chartTimezone = resolveField("chart_timezone", { it.chartTimezone })

        // Deterministic TradingView Geometry Cross-Validation
        if (entryPrice != null && stopLoss != null && takeProfit != null) {
            val impliesBuy = stopLoss < entryPrice && takeProfit > entryPrice
            val impliesSell = takeProfit < entryPrice && stopLoss > entryPrice
            if (direction == null && (impliesBuy || impliesSell)) {
                direction = if (impliesBuy) TradeDirection.BUY else TradeDirection.SELL
                fieldSources["direction"] = FieldSource.CALCULATED
                fieldEvidence["direction"] = listOf("Derived from price geometry (Entry ${formatNum(entryPrice)}, SL ${formatNum(stopLoss)}, TP ${formatNum(takeProfit)})")
            } else if (direction == TradeDirection.BUY && impliesSell) {
                fieldSources["direction"] = FieldSource.CONFLICTING
                conflicts.add(
                    FieldConflict(
                        fieldName = "direction",
                        displayLabel = "Direction vs Price Geometry",
                        distinctValues = listOf("BUY", "SELL (TP < Entry < SL)"),
                        detail = "Extracted direction BUY contradicts price levels (TP ${formatNum(takeProfit)} < Entry ${formatNum(entryPrice)} < SL ${formatNum(stopLoss)}). Please verify.",
                    )
                )
            } else if (direction == TradeDirection.SELL && impliesBuy) {
                fieldSources["direction"] = FieldSource.CONFLICTING
                conflicts.add(
                    FieldConflict(
                        fieldName = "direction",
                        displayLabel = "Direction vs Price Geometry",
                        distinctValues = listOf("SELL", "BUY (SL < Entry < TP)"),
                        detail = "Extracted direction SELL contradicts price levels (SL ${formatNum(stopLoss)} < Entry ${formatNum(entryPrice)} < TP ${formatNum(takeProfit)}). Please verify.",
                    )
                )
            }
        }

        val setupQuality = resolveField("setup_quality", { it.setupQuality })
        val strategyName = resolveField("strategy_name", { it.strategyName })
        val entryReason = resolveField("entry_reason", { it.entryReason })
        val exitReason = resolveField("exit_reason", { it.exitReason })
        val marketConditions = resolveField("market_conditions", { it.marketConditions })
        val emotionalState = resolveField("emotional_state", { it.emotionalState })
        val stopLossMovedToBe = sanitizedExtractions.any { it.stopLossMovedToBe == true }
        val breakEvenSlPrice = sanitizedExtractions.firstNotNullOfOrNull { it.breakEvenSlPrice }
        val trailingStopLoss = sanitizedExtractions.firstNotNullOfOrNull { it.trailingStopLoss }

        val mistakes = sanitizedExtractions.mapNotNull { it.tradeMistakes?.takeIf { s -> s.isNotBlank() } }
            .distinct()
            .joinToString("; ")
            .takeIf { it.isNotBlank() }
        val notes = sanitizedExtractions.mapNotNull { it.tradeNotes?.takeIf { s -> s.isNotBlank() } }
            .distinct()
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
        val visibleLevels = sanitizedExtractions.flatMap { it.visiblePriceLevels }.distinct()
        val chartMarkers = sanitizedExtractions.flatMap { it.chartMarkers }.distinct()

        // Timezone verification (Part 9): check if detected timezone is IST (UTC+5:30 / Asia/Kolkata / IST)
        val tzUpper = chartTimezone?.uppercase(Locale.US).orEmpty()
        val isExplicitIst = tzUpper.contains("IST") || tzUpper.contains("KOLKATA") || tzUpper.contains("+5:30") || tzUpper.contains("+05:30")
        val needsTzConfirm = (entryTime != null || exitTime != null) && !isExplicitIst && chartTimezone != null

        // Session: visually extracted if present, else calculated from IST entry time (tagged CALCULATED)
        var sessionCode = resolveField("session", { it.session })
        if (sessionCode == null && tradeDate != null && entryTime != null) {
            val parsedEntry = IstTimeEngine.parseIstDateTime(tradeDate, entryTime)
            if (parsedEntry != null) {
                sessionCode = IstTimeEngine.detectSessionForIstMinute(parsedEntry.minuteOfDay, settings).code
                fieldSources["session"] = FieldSource.CALCULATED
                fieldEvidence["session"] = listOf("Calculated from IST entry time (${IstTimeEngine.formatTime24Hour(entryTime)} IST)")
            }
        }

        // Preserve any raw model-reported or Pass 1/Pass 2 conflict strings
        sanitizedExtractions.forEach { ext ->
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
        sanitizedExtractions.flatMap { it.partialExits }.forEach { pe ->
            val exists = combinedPartials.any {
                it.exitPrice == pe.exitPrice &&
                    it.closedVolume == pe.closedVolume &&
                    it.exitTimeIst == pe.exitTimeIst
            }
            if (!exists) combinedPartials.add(pe)
        }

        // Derived calculated fields — explicitly separated from visually extracted data
        val calculatedInitialRiskDistance = if (entryPrice != null && stopLoss != null) {
            abs(entryPrice - stopLoss).takeIf { it > 0.0001 }
        } else null
        if (calculatedInitialRiskDistance != null) {
            fieldSources["initial_risk_distance"] = FieldSource.CALCULATED
            fieldEvidence["initial_risk_distance"] = listOf("|Entry ${formatNum(entryPrice!!)} - SL ${formatNum(stopLoss!!)}| = ${formatNum(calculatedInitialRiskDistance)}")
        }

        val calculatedPlannedRR = if (entryPrice != null && stopLoss != null && takeProfit != null && direction != null) {
            val riskDist = abs(entryPrice - stopLoss)
            val rewardDist = when (direction) {
                TradeDirection.BUY -> takeProfit - entryPrice
                TradeDirection.SELL -> entryPrice - takeProfit
            }
            if (riskDist > 0.0001 && rewardDist > 0.0) rewardDist / riskDist else null
        } else null
        if (extractedRR == null && calculatedPlannedRR != null) {
            fieldSources["risk_reward_ratio"] = FieldSource.CALCULATED
            fieldEvidence["risk_reward_ratio"] = listOf("Calculated from Entry, Stop Loss, and Take Profit")
        }

        val calculatedRealizedR = if (entryPrice != null && stopLoss != null && exitPrice != null && direction != null) {
            PartialExitEngine.computeIndividualExitR(direction, entryPrice, stopLoss, exitPrice)
        } else null

        if (extractedRealizedR == null && calculatedRealizedR != null) {
            fieldSources["realized_r"] = FieldSource.CALCULATED
            fieldEvidence["realized_r"] = listOf("Calculated from Entry, Stop Loss, and Exit price")
        }

        val calculatedDurationSeconds = if (tradeDate != null && entryTime != null && exitTime != null) {
            val e = IstTimeEngine.parseIstDateTime(tradeDate, entryTime)
            val x = IstTimeEngine.parseIstDateTime(exitDate ?: tradeDate, exitTime)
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

        // Build immutable ExtractionRecord audit items for Room storage
        val extractedCnt = fieldSources.values.count { it == FieldSource.VISUALLY_EXTRACTED }
        val calcCnt = fieldSources.values.count { it == FieldSource.CALCULATED }
        val auditRecords = sanitizedExtractions
            .filter { it.rawJsonPayload.isNotBlank() }
            .map { ext ->
                ExtractionRecord(
                    id = UUID.randomUUID().toString(),
                    screenshotId = screenshots.getOrNull(ext.screenshotIndex)?.id.orEmpty(),
                    modelUsed = ext.modelUsed,
                    passCount = ext.passCount,
                    rawJsonPayload = ext.rawJsonPayload,
                    extractedFieldsCount = extractedCnt,
                    calculatedFieldsCount = calcCnt,
                    missingFieldsCount = missingFields.size,
                    conflictCount = conflicts.size,
                    createdAtMillis = System.currentTimeMillis(),
                )
            }

        val maxPasses = sanitizedExtractions.maxOfOrNull { it.passCount } ?: 1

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
            exitLotSize = exitLotSize,
            remainingPositionSize = remainingSize,
            riskAmount = riskAmount,
            riskPercent = riskPercent,
            extractedRiskReward = extractedRR,
            targetRMultiple = targetRMultiple ?: calculatedPlannedRR,
            profitLoss = profitLoss ?: netPnl ?: grossPnl,
            grossPnl = grossPnl ?: profitLoss,
            commission = commission,
            swap = swap,
            otherCosts = otherCosts,
            netPnl = netPnl,
            extractedRealizedR = extractedRealizedR,
            tradeDateIst = tradeDate,
            entryTimeIst = entryTime,
            exitDateIst = exitDate,
            exitTimeIst = exitTime,
            sessionCode = sessionCode,
            chartTimezoneDetected = chartTimezone,
            needsTimezoneConfirmation = needsTzConfirm,
            isSetupOnlyScreenshot = allSetupOnly,
            stopLossMovedToBe = stopLossMovedToBe,
            breakEvenSlPrice = breakEvenSlPrice,
            trailingStopLoss = trailingStopLoss,
            setupQuality = setupQuality,
            strategyName = strategyName,
            entryReason = entryReason,
            exitReason = exitReason,
            marketConditions = marketConditions,
            mistakes = mistakes,
            emotionalState = emotionalState,
            notes = notes,
            visiblePriceLevels = visibleLevels,
            chartMarkers = chartMarkers,
            calculatedInitialRiskDistance = calculatedInitialRiskDistance,
            calculatedPlannedRR = calculatedPlannedRR,
            calculatedRealizedR = calculatedRealizedR,
            calculatedDurationSeconds = calculatedDurationSeconds,
            partialExits = combinedPartials,
            fieldSources = fieldSources,
            fieldConfidences = fieldConfidences,
            fieldEvidence = fieldEvidence,
            missingFields = missingFields,
            uncertainFields = uncertainFields,
            conflicts = conflicts,
            duplicateMatches = duplicates,
            rawExtractionRecords = auditRecords,
            extractionPassCount = maxPasses,
            aiEngineMode = AiEngineMode.LIVE_GEMINI_VISION,
        )
    }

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
                        reason = "Identical screenshot image already attached to ${trade.tradeCode} (${IstTimeEngine.formatDateDdMmYyyy(trade.entryDateIst)})",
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
                        reason = "Matches ${trade.tradeCode}: same date (${IstTimeEngine.formatDateDdMmYyyy(tradeDateIst)}), ${direction.label}, and entry price (${formatNum(entryPrice)})",
                        matchedByHash = false,
                    )
                }
            }
        }
        return matches.values.toList()
    }

    private fun computeMissingFieldList(
        symbol: String?,
        direction: String?,
        entryPrice: Double?,
        stopLoss: Double?,
        takeProfit: Double?,
        exitPrice: Double?,
        tradeDate: String?,
        entryTime: String?,
        exitTime: String?,
        positionSize: Double?,
        riskPercent: Double?,
        profitLoss: Double?,
        realizedR: Double?,
        session: String?,
        timeframe: String?,
    ): List<String> = buildList {
        if (symbol == null) add("symbol")
        if (direction == null) add("direction")
        if (entryPrice == null) add("entry_price")
        if (stopLoss == null) add("stop_loss")
        if (takeProfit == null) add("take_profit")
        if (exitPrice == null) add("exit_price")
        if (tradeDate == null) add("trade_date")
        if (entryTime == null) add("entry_time")
        if (exitTime == null) add("exit_time")
        if (positionSize == null) add("position_size")
        if (riskPercent == null) add("risk_percent")
        if (profitLoss == null) add("profit_loss")
        if (realizedR == null) add("realized_r")
        if (session == null) add("session")
        if (timeframe == null) add("timeframe")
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

    private fun parseStrictNonNegativeDouble(raw: Any?): Double? {
        val value = parseStrictSignedDouble(raw) ?: return null
        return value.takeIf { it >= 0.0 }
    }

    private fun parseStrictSignedDouble(raw: Any?): Double? {
        val d = when (raw) {
            is Number -> raw.toDouble()
            is String -> {
                val cleaned = cleanText(raw)
                    ?.replace("$", "")
                    ?.replace("%", "")
                    ?.replace("R", "", ignoreCase = true)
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
            upper.contains("SETUP") || upper.contains("BEFORE") -> ScreenshotStage.SETUP
            upper.contains("ENTRY") -> ScreenshotStage.ENTRY
            upper.contains("MANAGE") -> ScreenshotStage.MANAGEMENT
            upper.contains("PARTIAL") -> ScreenshotStage.PARTIAL_EXIT
            upper.contains("FINAL_EXIT") -> ScreenshotStage.FINAL_EXIT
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
     * Lightweight, pure-Kotlin RFC-8259 JSON parser (works identically on JVM unit tests and Android runtime).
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
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("Expected '$expected' at $pos")
            }
            pos += expected.length
            return result
        }

        private fun parseNumber(): Double {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            if (pos < src.length && src[pos] == '.') {
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val numStr = src.substring(start, pos)
            return numStr.toDoubleOrNull()
                ?: throw IllegalArgumentException("Invalid number '$numStr'")
        }
    }
}
