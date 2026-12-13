package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.model.Trade
import com.example.model.TradeScreenshot
import com.example.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale

private const val TAG = "GeminiVisionAnalyzer"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_IMAGE_FILE_BYTES = 15L * 1024L * 1024L // Keep inline payload safely below 20 MB
private const val MAX_IMAGE_DIMENSION_PX = 1600

private val SUPPORTED_MIME_TYPES = setOf("image/png", "image/jpeg", "image/jpg", "image/webp")
private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

/**
 * Production Gemini Vision screenshot analyzer powered by Firebase AI Logic (`Firebase.ai`)
 * and protected by Firebase App Check.
 *
 * - Primary model: `gemini-4-hydrogen` (`ThinkingLevel.LOW`)
 * - Automatic transient failover: `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`)
 * - Structured JSON output via `responseSchema` (`Schema.obj(...)`) + `generateContentStream()`
 * - Strict anti-hallucination prompt: never fabricates prices, dates, directions, or P&L.
 * - Never embeds API keys and never swallows errors or substitutes fake results.
 */
class GeminiVisionScreenshotAnalyzer : ScreenshotAnalyzerService {

    override val engineMode: AiEngineMode = AiEngineMode.LIVE_GEMINI_VISION

    private val systemPrompt = content("system") {
        text(
            """
            You are GOLD EDGE, an institutional XAUUSD (Gold) backtesting chart and trading-terminal vision extractor specializing in Trader Casa, TradingView, and MT4/MT5 screenshots.

            STRICT ANTI-HALLUCINATION RULES (MANDATORY):
            1. Extract ONLY values that are explicitly, legibly visible in the screenshot pixels.
            2. NEVER guess, estimate, interpolate, or invent entry_price, exit_price, stop_loss, take_profit, direction, trade_date, entry_time, exit_time, position_size, risk_percent, profit_loss, or realized_r.
            3. Whenever a field is NOT clearly visible or is cropped/blurry, omit it or return null and list its key in missing_fields.
            4. Set confidence to HIGH only when exact digits/labels are crystal clear, MEDIUM when mostly legible, LOW when partially obscured/ambiguous.
            5. In field_evidence, briefly cite what visual element in this screenshot supports each extracted value (e.g., "TradingView long position tool entry line 2652.40", "MT5 terminal P&L +240.00").
            6. Convert visible time formats cleanly (keep HH:MM:SS or 12-hour AM/PM as shown; do NOT invent timezone offsets if no clock is shown).
            7. Only fill journal fields (setup_quality, strategy_name, trade_mistakes, emotional_state, trade_notes) if text annotations or recognizable chart notes are actually visible on the screenshot.
            """.trimIndent()
        )
    }

    private val confidenceEnum = Schema.enumeration(
        values = listOf("HIGH", "MEDIUM", "LOW", "UNKNOWN"),
        description = "Visual legibility confidence for this field",
    )

    private val extractionSchema = Schema.obj(
        properties = mapOf(
            "symbol" to Schema.string(description = "Trading instrument symbol visible on chart, e.g. XAUUSD or GOLD", nullable = true),
            "direction" to Schema.string(description = "BUY or SELL if visibly indicated by position tool, arrow, or order label; null if unclear", nullable = true),
            "entry_price" to Schema.double(description = "Exact visible entry price number", nullable = true),
            "stop_loss" to Schema.double(description = "Exact visible stop loss price number", nullable = true),
            "take_profit" to Schema.double(description = "Exact visible take profit price number", nullable = true),
            "exit_price" to Schema.double(description = "Exact visible exit/close price number", nullable = true),
            "trade_date" to Schema.string(description = "Visible trade date in YYYY-MM-DD format if clearly shown", nullable = true),
            "entry_time" to Schema.string(description = "Visible entry time (HH:MM or HH:MM AM/PM) if clearly shown", nullable = true),
            "exit_time" to Schema.string(description = "Visible exit time (HH:MM or HH:MM AM/PM) if clearly shown", nullable = true),
            "position_size" to Schema.double(description = "Visible lot size or contract volume", nullable = true),
            "risk_percent" to Schema.double(description = "Visible account risk percentage (0 to 100)", nullable = true),
            "risk_reward_ratio" to Schema.double(description = "Visible planned R:R ratio number (e.g., 2.5 for 1:2.5)", nullable = true),
            "profit_loss" to Schema.double(description = "Visible signed realized profit or loss monetary value", nullable = true),
            "realized_r" to Schema.double(description = "Visible signed realized R multiple", nullable = true),
            "session" to Schema.string(description = "Trading session label if visibly noted (ASIA, LONDON, NEW_YORK, CUSTOM)", nullable = true),
            "timeframe" to Schema.string(description = "Visible chart timeframe such as M1, M5, M15, M30, H1, H4, D1", nullable = true),
            "screenshot_type" to Schema.enumeration(
                values = listOf("SETUP", "ENTRY", "PARTIAL_EXIT", "RESULT", "UNKNOWN"),
                description = "Stage of the trade lifecycle represented by this screenshot",
            ),
            "visible_price_levels" to Schema.array(
                items = Schema.string(),
                description = "Notable labeled price levels visibly marked on the chart (e.g. Asia High 2665.20)",
                nullable = true,
            ),
            "chart_markers" to Schema.array(
                items = Schema.string(),
                description = "Visible entry/exit/SL/TP chart markers or annotations",
                nullable = true,
            ),
            "setup_quality" to Schema.string(description = "Setup quality grade only if visibly annotated (e.g. A+, A, B, C)", nullable = true),
            "strategy_name" to Schema.string(description = "Strategy name only if visibly written on chart or label (e.g. Trader Casa)", nullable = true),
            "trade_mistakes" to Schema.string(description = "Mistake note only if visibly written on screenshot", nullable = true),
            "emotional_state" to Schema.string(description = "Emotional state only if visibly written on screenshot", nullable = true),
            "trade_notes" to Schema.string(description = "Short factual summary of visible chart annotations or execution state (no invented numbers)", nullable = true),
            "partial_exits" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "closed_volume" to Schema.double(nullable = true),
                        "closed_percentage" to Schema.double(nullable = true),
                        "exit_price" to Schema.double(nullable = true),
                        "exit_time" to Schema.string(nullable = true),
                        "profit_loss" to Schema.double(nullable = true),
                        "exit_reason" to Schema.string(nullable = true),
                    ),
                    optionalProperties = listOf(
                        "closed_volume",
                        "closed_percentage",
                        "exit_price",
                        "exit_time",
                        "profit_loss",
                        "exit_reason",
                    ),
                ),
                description = "Partial exit legs only if explicitly visible in order history or chart annotations",
                nullable = true,
            ),
            "confidence" to Schema.obj(
                properties = mapOf(
                    "symbol" to confidenceEnum,
                    "direction" to confidenceEnum,
                    "entry_price" to confidenceEnum,
                    "stop_loss" to confidenceEnum,
                    "take_profit" to confidenceEnum,
                    "exit_price" to confidenceEnum,
                    "trade_date" to confidenceEnum,
                    "entry_time" to confidenceEnum,
                    "exit_time" to confidenceEnum,
                    "position_size" to confidenceEnum,
                    "risk_percent" to confidenceEnum,
                    "profit_loss" to confidenceEnum,
                    "realized_r" to confidenceEnum,
                    "timeframe" to confidenceEnum,
                ),
                optionalProperties = listOf(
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
                    "timeframe",
                ),
            ),
            "field_evidence" to Schema.obj(
                properties = mapOf(
                    "symbol" to Schema.string(nullable = true),
                    "direction" to Schema.string(nullable = true),
                    "entry_price" to Schema.string(nullable = true),
                    "stop_loss" to Schema.string(nullable = true),
                    "take_profit" to Schema.string(nullable = true),
                    "exit_price" to Schema.string(nullable = true),
                    "trade_date" to Schema.string(nullable = true),
                    "entry_time" to Schema.string(nullable = true),
                    "exit_time" to Schema.string(nullable = true),
                    "position_size" to Schema.string(nullable = true),
                    "risk_percent" to Schema.string(nullable = true),
                    "profit_loss" to Schema.string(nullable = true),
                    "realized_r" to Schema.string(nullable = true),
                    "timeframe" to Schema.string(nullable = true),
                ),
                optionalProperties = listOf(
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
                    "timeframe",
                ),
            ),
            "missing_fields" to Schema.array(
                items = Schema.string(),
                description = "Keys of fields not visibly readable in this screenshot",
            ),
            "conflicts" to Schema.array(
                items = Schema.string(),
                description = "Any internal contradictions visible inside this screenshot",
            ),
        ),
        optionalProperties = listOf(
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
            "risk_reward_ratio",
            "profit_loss",
            "realized_r",
            "session",
            "timeframe",
            "visible_price_levels",
            "chart_markers",
            "setup_quality",
            "strategy_name",
            "trade_mistakes",
            "emotional_state",
            "trade_notes",
            "partial_exits",
            "confidence",
            "field_evidence",
        ),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = extractionSchema
        // Shared with thinking tokens; 4096 avoids ResponseStoppedException while preserving full schema output.
        maxOutputTokens = 4096
        temperature = 0.0f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildConfig(level),
            systemInstruction = systemPrompt,
        )

    // Lazy initialization ensures Firebase.ai is only accessed after MainActivity.onCreate() App Check wiring.
    private val primaryModel: GenerativeModel by lazy {
        // gemini-4-hydrogen requires ThinkingLevel.LOW (never MINIMAL, which throws HTTP 400).
        createModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL)
    }

    override suspend fun analyzeScreenshots(
        screenshots: List<TradeScreenshot>,
        existingTrades: List<Trade>,
        settings: UserSettings,
        targetExistingTradeId: String?,
        strictNoGuessing: Boolean,
        autoDuplicateCheck: Boolean,
        onProgress: (AiAnalysisPhase) -> Unit,
    ): ScreenshotAnalysisResult {
        if (screenshots.isEmpty()) {
            return ScreenshotAnalysisResult.Failure(
                AiErrorInfo(
                    category = AiErrorCategory.INVALID_IMAGE,
                    title = "No Screenshots Selected",
                    message = "Please select at least one XAUUSD screenshot before running Gemini Vision.",
                    technicalDetail = "screenshots list was empty",
                    canRetry = false,
                )
            )
        }

        val total = screenshots.size
        val extractions = mutableListOf<StructuredScreenshotExtraction>()
        val modelsUsed = linkedSetOf<String>()

        try {
            screenshots.forEachIndexed { idx, shot ->
                currentCoroutineContext().ensureActive()
                onProgress(AiAnalysisPhase.PreparingScreenshots(current = idx + 1, total = total))

                val bitmap = loadAndValidateBitmap(shot)
                try {
                    val stageLabel = shot.stageEnum().label
                    onProgress(
                        AiAnalysisPhase.AnalyzingWithGemini(
                            current = idx + 1,
                            total = total,
                            modelName = PRIMARY_MODEL_NAME,
                            stageLabel = stageLabel,
                        )
                    )

                    val promptText = buildString {
                        append("Analyze XAUUSD backtesting screenshot #${idx + 1} of $total ")
                        append("(user-tagged stage: $stageLabel). ")
                        if (strictNoGuessing) {
                            append("Strict No-Guessing mode is ON: return null for every field that is not explicitly readable. ")
                        }
                        append("Extract all visible trade, time, chart, partial-exit, and journal information into the required JSON schema.")
                    }

                    val multimodalPrompt = content {
                        image(bitmap)
                        text(promptText)
                    }

                    val (rawJson, modelUsed) = runWithFallback(
                        onFallback = {
                            onProgress(
                                AiAnalysisPhase.AnalyzingWithGemini(
                                    current = idx + 1,
                                    total = total,
                                    modelName = FALLBACK_MODEL_NAME,
                                    stageLabel = "$stageLabel · Failover",
                                )
                            )
                        },
                    ) { model ->
                        val buffer = StringBuilder()
                        model.generateContentStream(multimodalPrompt).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                buffer.append(delta)
                            }
                        }
                        buffer.toString()
                    }

                    modelsUsed.add(modelUsed)
                    if (rawJson.isBlank()) {
                        throw IllegalStateException("Gemini Vision returned an empty response for screenshot #${idx + 1}.")
                    }

                    val parsed = ScreenshotExtractionEngine.parseStructuredJson(
                        rawJson = rawJson,
                        screenshotIndex = idx,
                    ).getOrElse { parseErr ->
                        throw IllegalStateException(
                            "Failed to parse structured JSON for screenshot #${idx + 1}: ${parseErr.message}",
                            parseErr,
                        )
                    }
                    extractions.add(parsed)
                } finally {
                    if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                }
            }

            val merged = ScreenshotExtractionEngine.mergeMultiScreenshotExtractions(
                screenshots = screenshots,
                extractions = extractions,
                existingTrades = if (autoDuplicateCheck) existingTrades else emptyList(),
                settings = settings,
                targetExistingTradeId = targetExistingTradeId,
            )

            val extractedFieldCount = merged.fieldSources.values.count { it == FieldSource.VISUALLY_EXTRACTED }
            val modelSummary = modelsUsed.joinToString(" + ").ifBlank { PRIMARY_MODEL_NAME }
            val statusTitle = when {
                merged.conflicts.isNotEmpty() -> "Gemini Vision Complete · Conflicts Require Confirmation"
                extractedFieldCount == 0 -> "Gemini Vision Complete · No Legible Trade Numbers Found"
                merged.missingFields.isNotEmpty() -> "Gemini Vision Partial Extraction ($extractedFieldCount Extracted)"
                else -> "Gemini Vision Extraction Complete"
            }
            val statusDetail = buildString {
                append("Analyzed $total screenshot(s) using $modelSummary via Firebase AI Logic + App Check. ")
                append("$extractedFieldCount field(s) visually extracted, ${merged.missingFields.size} marked MISSING")
                if (merged.conflicts.isNotEmpty()) {
                    append(", ${merged.conflicts.size} CONFLICT(s) flagged")
                }
                append(". Review and confirm every field before saving.")
            }

            val finalDraft = merged.copy(
                aiEngineMode = AiEngineMode.LIVE_GEMINI_VISION,
                modelUsed = modelSummary,
                aiStatusTitle = statusTitle,
                aiStatusDetail = statusDetail,
                strictNoGuessingApplied = strictNoGuessing,
            )

            return ScreenshotAnalysisResult.Success(finalDraft)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini Vision screenshot analysis failed", e)
            return ScreenshotAnalysisResult.Failure(ScreenshotExtractionEngine.classifyThrowable(e))
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        onFallback: () -> Unit = {},
        block: suspend (GenerativeModel) -> T,
    ): Pair<T, String> {
        try {
            val res = withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
            return res to PRIMARY_MODEL_NAME
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($PRIMARY_MODEL_NAME) timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL_NAME")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($PRIMARY_MODEL_NAME) hit transient error; failing over to $FALLBACK_MODEL_NAME", e)
        }
        onFallback()
        val fallbackRes = withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
        return fallbackRes to FALLBACK_MODEL_NAME
    }

    /**
     * Validates local screenshot file format & size, then decodes and safely downscales
     * to <= 1600px longest side so multimodal requests remain crisp and well under 20 MB.
     */
    private suspend fun loadAndValidateBitmap(shot: TradeScreenshot): Bitmap = withContext(Dispatchers.IO) {
        val file = File(shot.localPath)
        if (!file.exists() || !file.isFile) {
            throw IllegalArgumentException("Screenshot image file does not exist on disk.")
        }
        val sizeBytes = file.length()
        if (sizeBytes <= 0L) {
            throw IllegalArgumentException("Screenshot image file is empty.")
        }
        if (sizeBytes > MAX_IMAGE_FILE_BYTES) {
            throw IllegalArgumentException("Screenshot image file is too large (${sizeBytes / (1024 * 1024)} MB). Max allowed is 15 MB.")
        }
        val mime = shot.mimeType.lowercase(Locale.US)
        if (mime.isNotBlank() && mime !in SUPPORTED_MIME_TYPES) {
            throw IllegalArgumentException("Unsupported image format '$mime'. Please use PNG, JPG, or WebP.")
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Could not decode image file — unsupported or corrupted image.")
        }

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > MAX_IMAGE_DIMENSION_PX * 2 ||
            bounds.outHeight / sampleSize > MAX_IMAGE_DIMENSION_PX * 2
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: throw IllegalArgumentException("Failed to decode screenshot bitmap.")

        val maxSide = maxOf(decoded.width, decoded.height)
        if (maxSide <= MAX_IMAGE_DIMENSION_PX) {
            return@withContext decoded
        }
        val scale = MAX_IMAGE_DIMENSION_PX.toFloat() / maxSide.toFloat()
        val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
        val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
        if (scaled !== decoded) {
            decoded.recycle()
        }
        scaled
    }
}
