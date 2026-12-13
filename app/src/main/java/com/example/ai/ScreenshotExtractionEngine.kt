package com.example.ai

import com.example.analytics.IstTimeEngine
import com.example.analytics.PartialExitEngine
import com.example.model.ScreenshotStage
import com.example.model.SessionKey
import com.example.model.Trade
import com.example.model.TradeDirection
import com.example.model.TradeScreenshot
import com.example.model.UserSettings
import java.util.Locale
import kotlin.math.abs

/**
 * Provenance classification for every field shown in the Screenshot Review screen.
 * Strictly separates visually extracted values from calculated values, user inputs,
 * uncertain values, cross-screenshot conflicts, and missing/unreadable fields.
 */
enum class FieldSource(val label: String) {
    VISUALLY_EXTRACTED("EXTRACTED"),
    CALCULATED("CALCULATED"),
    USER_ENTERED("USER"),
    UNCERTAIN("UNCERTAIN"),
    CONFLICTING("CONFLICT"),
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
)

/**
 * Canonical structured extraction payload returned by Gemini Vision for one screenshot.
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
    val riskPercent: Double? = null,
    val riskRewardRatio: Double? = null,
    val profitLoss: Double? = null,
    val realizedR: Double? = null,
    val session: String? = null,
    val timeframe: String? = null,
    val screenshotType: ScreenshotStage = ScreenshotStage.UNKNOWN,
    val visiblePriceLevels: List<String> = emptyList(),
    val chartMarkers: List<String> = emptyList(),
    val setupQuality: String? = null,
    val strategyName: String? = null,
    val tradeMistakes: String? = null,
    val emotionalState: String? = null,
    val tradeNotes: String? = null,
    val partialExits: List<ExtractedPartialExit> = emptyList(),
    val confidence: Map<String, FieldConfidence> = emptyMap(),
    val fieldEvidence: Map<String, String> = emptyMap(),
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
    val riskPercent: Double? = null,
    val extractedRiskReward: Double? = null,
    val profitLoss: Double? = null,
    val extractedRealizedR: Double? = null,
    val tradeDateIst: String? = null,
    val entryTimeIst: String? = null,
    val exitDateIst: String? = null,
    val exitTimeIst: String? = null,
    val sessionCode: String? = null,
    val setupQuality: String? = null,
    val strategyName: String? = null,
    val mistakes: String? = null,
    val emotionalState: String? = null,
    val notes: String? = null,
    val visiblePriceLevels: List<String> = emptyList(),
    val chartMarkers: List<String> = emptyList(),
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
    val aiEngineMode: AiEngineMode = AiEngineMode.LIVE_GEMINI_VISION,
    val modelUsed: String = "",
    val aiStatusTitle: String = "",
    val aiStatusDetail: String = "",
    val strictNoGuessingApplied: Boolean = true,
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
 * 1. Parsing and validating structured Gemini Vision JSON responses (runs on JVM & Android).
 * 2. Merging multiple screenshots of the same trade into ONE unified trade draft with per-field evidence.
 * 3. Detecting cross-screenshot conflicts instead of silently guessing.
 * 4. Separating EXTRACTED vs. CALCULATED vs. UNCERTAIN vs. CONFLICT vs. MISSING fields.
 * 5. Detecting duplicate screenshots (SHA-256) and duplicate trades (entry fingerprint).
 * 6. Classifying App Check, network, quota, timeout, and API errors cleanly for retry UX.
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
        "entry_time" to "Entry Time (IST)",
        "exit_time" to "Exit Time (IST)",
        "position_size" to "Position Size",
        "risk_percent" to "Risk %",
        "risk_reward_ratio" to "Risk-to-Reward",
        "profit_loss" to "Profit / Loss",
        "realized_r" to "Realized R",
        "session" to "Session",
        "timeframe" to "Timeframe",
        "setup_quality" to "Setup Quality",
        "strategy_name" to "Strategy",
        "trade_mistakes" to "Mistakes",
        "emotional_state" to "Emotional State",
        "trade_notes" to "Trade Notes",
    )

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

    private fun sanitizeDiagnosticDetail(raw: String): String {
        // Strip any accidental bearer/API tokens or overly long stack noise
        return raw
            .replace(Regex("AIza[0-9A-Za-z_-]{15,}"), "[REDACTED_KEY]")
            .replace(Regex("Bearer\\s+[A-Za-z0-9._-]+", RegexOption.IGNORE_CASE), "Bearer [REDACTED]")
            .replace(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"), "[REDACTED_TOKEN]")
            .trim()
            .take(260)
    }

    /**
     * Parses a structured vision JSON string into [StructuredScreenshotExtraction].
     * Rejects invalid/non-numeric strings safely (treats "UNKNOWN", "", "N/A", "null" as null).
     * Handles raw JSON (from responseSchema) and cleanly strips fences if ever present in tests.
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
            val riskPercent = parseStrictPositiveDouble(root["risk_percent"])?.takeIf { it <= 100.0 }
            val riskRewardRatio = parseStrictPositiveDouble(root["risk_reward_ratio"])
            val profitLoss = parseStrictSignedDouble(root["profit_loss"])
            val realizedR = parseStrictSignedDouble(root["realized_r"])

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

            val visiblePriceLevels = (root["visible_price_levels"] as? List<*>)
                ?.mapNotNull { cleanText(it) }
                .orEmpty()

            val chartMarkers = (root["chart_markers"] as? List<*>)
                ?.mapNotNull { cleanText(it) }
                .orEmpty()

            val setupQuality = cleanText(root["setup_quality"])
            val strategyName = cleanText(root["strategy_name"])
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
            if (riskPercent == null) computedMissing.add("risk_percent")
            if (profitLoss == null) computedMissing.add("profit_loss")
            if (realizedR == null) computedMissing.add("realized_r")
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
                    riskPercent = riskPercent,
                    riskRewardRatio = riskRewardRatio,
                    profitLoss = profitLoss,
                    realizedR = realizedR,
                    session = session,
                    timeframe = timeframe,
                    screenshotType = stage,
                    visiblePriceLevels = visiblePriceLevels,
                    chartMarkers = chartMarkers,
                    setupQuality = setupQuality,
                    strategyName = strategyName,
                    tradeMistakes = tradeMistakes,
                    emotionalState = emotionalState,
                    tradeNotes = tradeNotes,
                    partialExits = partialExits,
                    confidence = confidenceMap,
                    fieldEvidence = evidenceMap,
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
     * - Tracks which screenshot(s) support every extracted value in [ScreenshotReviewDraft.fieldEvidence].
     * - If two screenshots report conflicting values for the same field, records a [FieldConflict]
     *   and marks that field as [FieldSource.CONFLICTING].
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
        val fieldEvidence = linkedMapOf<String, List<String>>()
        val conflicts = mutableListOf<FieldConflict>()
        val uncertainFields = mutableListOf<String>()

        fun stageForShot(shotIdx: Int): String {
            val fromShot = screenshots.getOrNull(shotIdx)?.stageEnum()
            val fromExt = extractions.firstOrNull { it.screenshotIndex == shotIdx }?.screenshotType
            val resolved = when {
                fromShot != null && fromShot != ScreenshotStage.UNKNOWN -> fromShot
                fromExt != null && fromExt != ScreenshotStage.UNKNOWN -> fromExt
                else -> ScreenshotStage.UNKNOWN
            }
            return resolved.label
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

            val candidates = extractions.mapNotNull { ext ->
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

            // Record supporting screenshot attribution for every candidate
            fieldEvidence[fieldKey] = candidates.map { c ->
                val shotLabel = "Shot #${c.shotIndex + 1} (${stageForShot(c.shotIndex)})"
                val detail = c.evidenceNote?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                "$shotLabel: ${formatter(c.value)}$detail"
            }

            // Cluster distinct values using equivalence comparator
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
        val direction = directionStr?.let { TradeDirection.fromString(it) }
        val entryPrice = resolveField("entry_price", { it.entryPrice }, { formatNum(it) }, priceEq)
        val stopLoss = resolveField("stop_loss", { it.stopLoss }, { formatNum(it) }, priceEq)
        val takeProfit = resolveField("take_profit", { it.takeProfit }, { formatNum(it) }, priceEq)
        val exitPrice = resolveField("exit_price", { it.exitPrice }, { formatNum(it) }, priceEq)
        val positionSize = resolveField("position_size", { it.positionSize }, { formatNum(it) }, { a, b -> abs(a - b) < 0.0001 })
        val riskPercent = resolveField("risk_percent", { it.riskPercent }, { "${formatNum(it)}%" }, priceEq)
        val extractedRR = resolveField("risk_reward_ratio", { it.riskRewardRatio }, { "1:${formatNum(it)}" }, priceEq)
        val profitLoss = resolveField("profit_loss", { it.profitLoss }, { formatNum(it) }, priceEq)
        val extractedRealizedR = resolveField("realized_r", { it.realizedR }, { "${formatNum(it)}R" }, priceEq)
        val tradeDate = resolveField("trade_date", { it.tradeDate })
        val entryTime = resolveField("entry_time", { it.entryTime })
        val exitTime = resolveField("exit_time", { it.exitTime })
        val timeframe = resolveField("timeframe", { it.timeframe })

        val setupQuality = resolveField("setup_quality", { it.setupQuality })
        val strategyName = resolveField("strategy_name", { it.strategyName })
        val emotionalState = resolveField("emotional_state", { it.emotionalState })
        val mistakes = extractions.mapNotNull { it.tradeMistakes?.takeIf { s -> s.isNotBlank() } }
            .distinct()
            .joinToString("; ")
            .takeIf { it.isNotBlank() }
        val notes = extractions.mapNotNull { it.tradeNotes?.takeIf { s -> s.isNotBlank() } }
            .distinct()
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
        val visibleLevels = extractions.flatMap { it.visiblePriceLevels }.distinct()
        val chartMarkers = extractions.flatMap { it.chartMarkers }.distinct()

        // Session: visually extracted if present, else calculated from IST entry time (tagged CALCULATED)
        var sessionCode = resolveField("session", { it.session })
        if (sessionCode == null && tradeDate != null && entryTime != null) {
            val parsedEntry = IstTimeEngine.parseIstDateTime(tradeDate, entryTime)
            if (parsedEntry != null) {
                sessionCode = IstTimeEngine.detectSessionForIstMinute(parsedEntry.minuteOfDay, settings).code
                fieldSources["session"] = FieldSource.CALCULATED
                fieldEvidence["session"] = listOf("Calculated from IST entry time (${IstTimeEngine.formatStoredTime12Hour(entryTime)})")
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

        if (extractedRealizedR == null && calculatedRealizedR != null) {
            fieldSources["realized_r"] = FieldSource.CALCULATED
            fieldEvidence["realized_r"] = listOf("Calculated from Entry, Stop Loss, and Exit price")
        }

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
            riskPercent = riskPercent,
            extractedRiskReward = extractedRR,
            profitLoss = profitLoss,
            extractedRealizedR = extractedRealizedR,
            tradeDateIst = tradeDate,
            entryTimeIst = entryTime,
            exitDateIst = tradeDate,
            exitTimeIst = exitTime,
            sessionCode = sessionCode,
            setupQuality = setupQuality,
            strategyName = strategyName,
            mistakes = mistakes,
            emotionalState = emotionalState,
            notes = notes,
            visiblePriceLevels = visibleLevels,
            chartMarkers = chartMarkers,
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
