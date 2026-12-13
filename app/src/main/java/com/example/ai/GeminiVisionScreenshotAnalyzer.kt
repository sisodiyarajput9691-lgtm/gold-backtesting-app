package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.ScreenshotStage
import com.example.model.Trade
import com.example.model.TradeScreenshot
import com.example.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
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
import java.util.Locale

private const val TAG = "GeminiVisionAnalyzer"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 28_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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
 * Multi-Stage Gemini Vision screenshot analyzer powered by Firebase AI Logic (`Firebase.ai`)
 * and protected by Firebase App Check.
 *
 * Stage 1: Full high-resolution chart inspection (up to 2400px, < 20 MB) reading TradingView /
 *          MT4 / MT5 toolbar, right price scale tags, bottom time axis, and Long/Short Position tool.
 * Stage 2: Automatic targeted Crop-and-Zoom retry on Top Toolbar, Right Price Scale, Bottom Time Axis,
 *          and Center Position Tool whenever critical fields remain missing or LOW confidence.
 * Stage 3: Cross-validation of Pass 1 vs Pass 2 + deterministic BUY/SELL geometry verification +
 *          setup-screenshot non-fabrication guard + ExtractionRecord audit payload preservation.
 */
class GeminiVisionScreenshotAnalyzer : ScreenshotAnalyzerService {

    override val engineMode: AiEngineMode = AiEngineMode.LIVE_GEMINI_VISION

    private val systemPrompt = content("system") {
        text(
            """
            You are GOLD EDGE, an institutional XAUUSD (Gold) backtesting chart and trading-terminal vision extractor specializing in TradingView, Trader Casa, and MT4/MT5 screenshots.

            HOW TO READ TRADINGVIEW & BROKER CHARTS THOROUGHLY:
            1. TOP TOOLBAR (top-left): Extract exact ticker symbol (e.g., XAUUSD, GOLD, XAUUSD.P) and chart timeframe (e.g., 1m/M1, 5m/M5, 15m/M15, 30m/M30, 1H/H1, 4H/H4, 1D/D1).
            2. TRADINGVIEW LONG / SHORT POSITION TOOL (center chart):
               - LONG POSITION TOOL (BUY): GREEN rectangle ABOVE entry line = Take Profit (TP); horizontal boundary between green & red = Entry Price; RED rectangle BELOW entry line = Stop Loss (SL).
               - SHORT POSITION TOOL (SELL): RED rectangle ABOVE entry line = Stop Loss (SL); horizontal boundary between red & green = Entry Price; GREEN rectangle BELOW entry line = Take Profit (TP).
               - Read any text boxes/tooltips inside the Position Tool: "Risk/Reward Ratio: X.XX", "Target: ...", "Stop: ...", "Qty: ...", "Amount: ...", "Open P&L: ...".
            3. RIGHT PRICE SCALE (rightmost edge): Read EVERY colored price tag aligned with the green TP edge, middle Entry line, red SL edge, and current/exit price line!
            4. BOTTOM TIME AXIS (bottom edge): Read visible date(s) (convert cleanly to YYYY-MM-DD when year is clear), entry candle time, exit candle time, cursor tooltip timestamp, and bottom-right chart timezone (e.g., UTC+5:30, IST, UTC, UTC-4).
            5. MT4 / MT5 / BROKER PANELS: Read Order/Deal rows for Lot Size, Entry Price, SL, TP, Close/Exit Price, Commission, Swap, Gross/Net P&L, and Partial Exit legs.

            STRICT ANTI-HALLUCINATION RULES (MANDATORY):
            1. Extract ONLY values that are explicitly, legibly visible in the pixels.
            2. NEVER guess, estimate, or invent prices, dates, times, lot sizes, or P&L.
            3. SETUP SCREENSHOT GUARD: If the screenshot only shows a trade setup / planned Long or Short Position tool BEFORE exit, do NOT invent exit_price, exit_time, profit_loss, or realized_r — leave them null!
            4. Whenever a field is genuinely not visible or blurry, return null and list its key in missing_fields.
            5. Set confidence = HIGH when exact digits/labels are crystal clear, MEDIUM when legible with minor small text, LOW when partially obscured/ambiguous.
            6. In field_evidence, briefly cite the exact visual source (e.g., "Right scale green tag 2665.40", "Top-left toolbar XAUUSD 15m", "Long position tool R:R 2.50").
            7. In ocr_visible_texts, list key visible numeric/text callouts read from the toolbar, position tool tooltip, right price tags, and bottom time axis.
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
            "direction" to Schema.string(description = "BUY or SELL if visibly indicated by Long/Short Position tool, arrow, or order label; null if unclear", nullable = true),
            "entry_price" to Schema.double(description = "Exact visible entry price number", nullable = true),
            "stop_loss" to Schema.double(description = "Exact visible stop loss price number", nullable = true),
            "take_profit" to Schema.double(description = "Exact visible take profit price number", nullable = true),
            "exit_price" to Schema.double(description = "Exact visible exit/close price number (null for setup-only screenshots)", nullable = true),
            "trade_date" to Schema.string(description = "Visible trade entry date in YYYY-MM-DD format if clearly shown", nullable = true),
            "exit_date" to Schema.string(description = "Visible trade exit date in YYYY-MM-DD format if different or shown", nullable = true),
            "entry_time" to Schema.string(description = "Visible entry time (HH:MM:SS, HH:MM, or HH:MM AM/PM) if clearly shown", nullable = true),
            "exit_time" to Schema.string(description = "Visible exit time if clearly shown (null for setup-only screenshots)", nullable = true),
            "position_size" to Schema.double(description = "Visible initial lot size or contract volume", nullable = true),
            "exit_lot_size" to Schema.double(description = "Visible closed/exit lot size if partial or final exit is shown", nullable = true),
            "remaining_position_size" to Schema.double(description = "Visible remaining open lot size if trade is partially closed", nullable = true),
            "initial_risk_distance" to Schema.double(description = "Visible stop-loss distance in price points/pips if shown on tooltip", nullable = true),
            "risk_amount" to Schema.double(description = "Visible monetary risk amount if shown", nullable = true),
            "risk_percent" to Schema.double(description = "Visible account risk percentage (0 to 100)", nullable = true),
            "risk_reward_ratio" to Schema.double(description = "Visible planned R:R ratio number (e.g., 2.5 for 1:2.5)", nullable = true),
            "target_r_multiple" to Schema.double(description = "Visible target R multiple if shown", nullable = true),
            "profit_loss" to Schema.double(description = "Visible signed realized profit or loss monetary value", nullable = true),
            "gross_pnl" to Schema.double(description = "Visible gross realized P&L before costs if shown", nullable = true),
            "commission" to Schema.double(description = "Visible broker commission cost (positive number)", nullable = true),
            "swap" to Schema.double(description = "Visible swap/overnight financing fee", nullable = true),
            "other_costs" to Schema.double(description = "Visible slippage/spread/other trading fees", nullable = true),
            "net_pnl" to Schema.double(description = "Visible net realized P&L after costs", nullable = true),
            "realized_r" to Schema.double(description = "Visible signed realized R multiple", nullable = true),
            "session" to Schema.string(description = "Trading session label if visibly noted (ASIA, LONDON, NEW_YORK, CUSTOM)", nullable = true),
            "timeframe" to Schema.string(description = "Visible chart timeframe such as M1, M5, M15, M30, H1, H4, D1", nullable = true),
            "chart_timezone" to Schema.string(description = "Visible chart clock/timezone indicator on bottom-right (e.g. UTC+5:30, IST, UTC, UTC-4)", nullable = true),
            "position_tool_detected" to Schema.boolean(description = "True if a TradingView Long Position or Short Position drawing tool is visible", nullable = true),
            "stop_loss_moved_to_be" to Schema.boolean(description = "True if Stop Loss is visibly moved to Break Even / Entry price", nullable = true),
            "break_even_sl_price" to Schema.double(description = "Visible Break Even Stop Loss price if moved to BE", nullable = true),
            "trailing_stop_loss" to Schema.double(description = "Visible Trailing Stop Loss price if shown", nullable = true),
            "screenshot_type" to Schema.enumeration(
                values = listOf("SETUP", "ENTRY", "MANAGEMENT", "PARTIAL_EXIT", "FINAL_EXIT", "RESULT", "UNKNOWN"),
                description = "Stage of the trade lifecycle represented by this screenshot",
            ),
            "visible_price_levels" to Schema.array(
                items = Schema.string(),
                description = "Notable labeled price levels visibly marked on the chart or right price axis",
                nullable = true,
            ),
            "chart_markers" to Schema.array(
                items = Schema.string(),
                description = "Visible entry/exit/SL/TP chart markers, arrows, or position tool boxes",
                nullable = true,
            ),
            "ocr_visible_texts" to Schema.array(
                items = Schema.string(),
                description = "Raw readable text callouts from toolbar, position tool overlay, price tags, and time axis",
                nullable = true,
            ),
            "setup_quality" to Schema.string(description = "Setup quality grade only if visibly annotated (e.g. A+, A, B, C)", nullable = true),
            "strategy_name" to Schema.string(description = "Strategy name only if visibly written on chart or label (e.g. Trader Casa)", nullable = true),
            "entry_reason" to Schema.string(description = "Entry reason or setup label if visibly written on chart", nullable = true),
            "exit_reason" to Schema.string(description = "Exit reason if visibly shown (e.g., TP Hit, SL Hit, BE SL Hit, Partial Close)", nullable = true),
            "market_conditions" to Schema.string(description = "Market condition annotation if visibly written (e.g. Uptrend, Range, Sweep)", nullable = true),
            "trade_mistakes" to Schema.string(description = "Mistake note only if visibly written on screenshot", nullable = true),
            "emotional_state" to Schema.string(description = "Emotional state only if visibly written on screenshot", nullable = true),
            "trade_notes" to Schema.string(description = "Short factual summary of visible chart state and annotations (no invented numbers)", nullable = true),
            "partial_exits" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "closed_volume" to Schema.double(nullable = true),
                        "closed_percentage" to Schema.double(nullable = true),
                        "exit_price" to Schema.double(nullable = true),
                        "exit_time" to Schema.string(nullable = true),
                        "profit_loss" to Schema.double(nullable = true),
                        "exit_reason" to Schema.string(nullable = true),
                        "is_break_even_exit" to Schema.boolean(nullable = true),
                    ),
                    optionalProperties = listOf(
                        "closed_volume",
                        "closed_percentage",
                        "exit_price",
                        "exit_time",
                        "profit_loss",
                        "exit_reason",
                        "is_break_even_exit",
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
                    "risk_reward_ratio" to confidenceEnum,
                    "profit_loss" to confidenceEnum,
                    "realized_r" to confidenceEnum,
                    "timeframe" to confidenceEnum,
                ),
                optionalProperties = listOf(
                    "symbol", "direction", "entry_price", "stop_loss", "take_profit",
                    "exit_price", "trade_date", "entry_time", "exit_time", "position_size",
                    "risk_percent", "risk_reward_ratio", "profit_loss", "realized_r", "timeframe",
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
                    "risk_reward_ratio" to Schema.string(nullable = true),
                    "profit_loss" to Schema.string(nullable = true),
                    "realized_r" to Schema.string(nullable = true),
                    "timeframe" to Schema.string(nullable = true),
                    "chart_timezone" to Schema.string(nullable = true),
                ),
                optionalProperties = listOf(
                    "symbol", "direction", "entry_price", "stop_loss", "take_profit",
                    "exit_price", "trade_date", "entry_time", "exit_time", "position_size",
                    "risk_percent", "risk_reward_ratio", "profit_loss", "realized_r",
                    "timeframe", "chart_timezone",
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
            "symbol", "direction", "entry_price", "stop_loss", "take_profit", "exit_price",
            "trade_date", "exit_date", "entry_time", "exit_time", "position_size",
            "exit_lot_size", "remaining_position_size", "initial_risk_distance", "risk_amount",
            "risk_percent", "risk_reward_ratio", "target_r_multiple", "profit_loss",
            "gross_pnl", "commission", "swap", "other_costs", "net_pnl", "realized_r",
            "session", "timeframe", "chart_timezone", "position_tool_detected",
            "stop_loss_moved_to_be", "break_even_sl_price", "trailing_stop_loss",
            "visible_price_levels", "chart_markers", "ocr_visible_texts",
            "setup_quality", "strategy_name", "entry_reason", "exit_reason",
            "market_conditions", "trade_mistakes", "emotional_state", "trade_notes",
            "partial_exits", "confidence", "field_evidence",
        ),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = extractionSchema
        maxOutputTokens = 4096
        temperature = 0.0f
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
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
                    message = "Select at least one trading screenshot before running Gemini Vision.",
                    technicalDetail = "screenshots list was empty",
                    canRetry = false,
                )
            )
        }

        val extractions = mutableListOf<StructuredScreenshotExtraction>()
        val modelsUsed = linkedSetOf<String>()
        var totalPassesExecuted = 0

        for ((index, shot) in screenshots.withIndex()) {
            currentCoroutineContext().ensureActive()

            // Stage 0: Load high-resolution bitmap (up to 2400px, preserving crisp TradingView price labels)
            onProgress(AiAnalysisPhase.PreparingScreenshots(current = index + 1, total = screenshots.size))
            val bitmap = try {
                withContext(Dispatchers.IO) {
                    validateMimeType(shot.mimeType)
                    ChartRegionCropper.loadHighResolutionBitmap(shot.localPath)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Screenshot #${index + 1} validation failed", e)
                return ScreenshotAnalysisResult.Failure(ScreenshotExtractionEngine.classifyThrowable(e))
            }

            try {
                // Stage 1: Full high-resolution analysis
                val pass1Prompt = buildPass1Prompt(
                    screenshotNumber = index + 1,
                    totalScreenshots = screenshots.size,
                    stageHint = shot.stageEnum(),
                    defaultInstrument = settings.defaultInstrument,
                    strictNoGuessing = strictNoGuessing,
                )
                val pass1Content = content {
                    image(bitmap)
                    text(pass1Prompt)
                }

                val (rawJson1, modelUsed1) = runModelWithFailover(
                    inputContent = pass1Content,
                    index = index,
                    total = screenshots.size,
                    stageLabel = "${shot.stageEnum().label} · Pass 1 Full-Res",
                    onProgress = onProgress,
                )
                modelsUsed.add(modelUsed1)
                totalPassesExecuted++

                val pass1Parsed = ScreenshotExtractionEngine.parseStructuredJson(
                    rawJson = rawJson1,
                    screenshotIndex = index,
                    modelUsed = modelUsed1,
                ).getOrElse { parseErr ->
                    Log.w(TAG, "Pass 1 JSON parse failed on screenshot #${index + 1}", parseErr)
                    return ScreenshotAnalysisResult.Failure(ScreenshotExtractionEngine.classifyThrowable(parseErr))
                }

                var finalExtraction = pass1Parsed

                // Stage 2: Conditional Crop & Zoom Retry when critical TradingView fields are missing or LOW confidence
                if (ScreenshotExtractionEngine.needsCropZoomRetry(pass1Parsed, shot.stageEnum())) {
                    val targetRegions = ScreenshotExtractionEngine.targetRegionsForRetry(pass1Parsed, shot.stageEnum())
                    val crops = withContext(Dispatchers.IO) {
                        ChartRegionCropper.createRegionCrops(bitmap, targetRegions)
                    }
                    try {
                        if (crops.isNotEmpty()) {
                            val pass2Prompt = buildPass2ZoomPrompt(
                                pass1 = pass1Parsed,
                                stageHint = shot.stageEnum(),
                                includedRegions = crops.map { it.type },
                            )
                            val pass2Content = content {
                                crops.forEach { crop ->
                                    text("ZOOMED REGION: ${crop.type.label}")
                                    image(crop.bitmap)
                                }
                                text(pass2Prompt)
                            }
                            try {
                                val (rawJson2, modelUsed2) = runModelWithFailover(
                                    inputContent = pass2Content,
                                    index = index,
                                    total = screenshots.size,
                                    stageLabel = "${shot.stageEnum().label} · Pass 2 Zoom Crop",
                                    onProgress = onProgress,
                                )
                                modelsUsed.add(modelUsed2)
                                totalPassesExecuted++

                                val pass2Parsed = ScreenshotExtractionEngine.parseStructuredJson(
                                    rawJson = rawJson2,
                                    screenshotIndex = index,
                                    modelUsed = modelUsed2,
                                ).getOrNull()

                                if (pass2Parsed != null) {
                                    // Stage 3: Cross-validate Pass 1 vs Pass 2 without silently overwriting conflicts
                                    finalExtraction = ScreenshotExtractionEngine.crossValidatePasses(
                                        pass1 = pass1Parsed,
                                        pass2 = pass2Parsed,
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (pass2Err: Exception) {
                                // Pass 2 is an accuracy enhancer — if it times out transiently, keep valid Pass 1 safely
                                Log.w(TAG, "Pass 2 zoom retry skipped on shot #${index + 1}: ${pass2Err.message}")
                            }
                        }
                    } finally {
                        crops.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
                    }
                }

                extractions.add(finalExtraction)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini Vision failed on screenshot #${index + 1}", e)
                return ScreenshotAnalysisResult.Failure(ScreenshotExtractionEngine.classifyThrowable(e))
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }

        // Merge 1..8 screenshots into ONE unified trade draft with geometry validation & audit records
        val merged = ScreenshotExtractionEngine.mergeMultiScreenshotExtractions(
            screenshots = screenshots,
            extractions = extractions,
            existingTrades = if (autoDuplicateCheck) existingTrades else emptyList(),
            settings = settings,
            targetExistingTradeId = targetExistingTradeId,
        )

        val modelLabel = modelsUsed.joinToString(" → ")
        val extractedCount = merged.fieldSources.values.count { it == FieldSource.VISUALLY_EXTRACTED }
        val calculatedCount = merged.fieldSources.values.count { it == FieldSource.CALCULATED }
        val missingCount = merged.missingFields.size
        val conflictCount = merged.conflicts.size

        val statusTitle = when {
            conflictCount > 0 -> "Gemini Multi-Stage Complete ($conflictCount Conflict${if (conflictCount > 1) "s" else ""})"
            missingCount > 0 -> "Gemini Multi-Stage Complete (Partial Extraction)"
            else -> "Gemini Multi-Stage Extraction Complete"
        }
        val statusDetail = buildString {
            append("Model: $modelLabel ($totalPassesExecuted pass${if (totalPassesExecuted > 1) "es" else ""}). ")
            append("Extracted $extractedCount field(s), calculated $calculatedCount, $missingCount missing")
            if (conflictCount > 0) append(", $conflictCount conflict(s) flagged")
            append(". Review and confirm every field before saving.")
        }

        val finalDraft = merged.copy(
            aiEngineMode = AiEngineMode.LIVE_GEMINI_VISION,
            modelUsed = modelLabel,
            extractionPassCount = totalPassesExecuted,
            aiStatusTitle = statusTitle,
            aiStatusDetail = statusDetail,
            strictNoGuessingApplied = strictNoGuessing,
        )
        return ScreenshotAnalysisResult.Success(finalDraft)
    }

    private suspend fun runModelWithFailover(
        inputContent: Content,
        index: Int,
        total: Int,
        stageLabel: String,
        onProgress: (AiAnalysisPhase) -> Unit,
    ): Pair<String, String> {
        onProgress(
            AiAnalysisPhase.AnalyzingWithGemini(
                current = index + 1,
                total = total,
                modelName = PRIMARY_MODEL_NAME,
                stageLabel = stageLabel,
            )
        )
        return try {
            val text = streamResponseWithTimeout(primaryModel, inputContent, PRIMARY_TIMEOUT_MS)
            text to PRIMARY_MODEL_NAME
        } catch (e: CancellationException) {
            throw e
        } catch (primaryErr: Exception) {
            if (!isTransientFailure(primaryErr)) {
                throw primaryErr
            }
            Log.w(TAG, "Primary model $PRIMARY_MODEL_NAME failed transiently (${primaryErr.message}); failing over to $FALLBACK_MODEL_NAME")
            onProgress(
                AiAnalysisPhase.AnalyzingWithGemini(
                    current = index + 1,
                    total = total,
                    modelName = "$FALLBACK_MODEL_NAME (failover)",
                    stageLabel = stageLabel,
                )
            )
            val fallbackText = streamResponseWithTimeout(fallbackModel, inputContent, FALLBACK_TIMEOUT_MS)
            fallbackText to "$FALLBACK_MODEL_NAME (failover)"
        }
    }

    private suspend fun streamResponseWithTimeout(
        model: GenerativeModel,
        input: Content,
        timeoutMs: Long,
    ): String {
        val sb = StringBuilder()
        withTimeout(timeoutMs) {
            model.generateContentStream(input).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
        }
        val result = sb.toString().trim()
        if (result.isEmpty()) {
            throw IllegalStateException("Gemini Vision returned an empty response.")
        }
        return result
    }

    private fun buildPass1Prompt(
        screenshotNumber: Int,
        totalScreenshots: Int,
        stageHint: ScreenshotStage,
        defaultInstrument: String,
        strictNoGuessing: Boolean,
    ): String = buildString {
        appendLine("PASS 1 — FULL HIGH-RESOLUTION TRADING SCREENSHOT ANALYSIS")
        appendLine("Screenshot #$screenshotNumber of $totalScreenshots · User Stage Tag: ${stageHint.label} · Expected Market: $defaultInstrument")
        appendLine()
        appendLine("Inspect EVERY region of this chart carefully before returning JSON:")
        appendLine("1. TOP-LEFT TOOLBAR: Read ticker symbol (e.g. XAUUSD, GOLD) and timeframe (M1/M5/M15/M30/H1/H4/D1).")
        appendLine("2. RIGHT PRICE SCALE: Read ALL colored price tags corresponding to Entry Price, Stop Loss (red tag), Take Profit (green tag), and Exit/Close price.")
        appendLine("3. CENTER TRADINGVIEW POSITION TOOL / CHART OVERLAY: Detect Long (green above, red below = BUY) or Short (red above, green below = SELL) Position tool. Read exact R:R ratio, Target/Stop distance, Qty/Lot Size, Risk %, Open/Closed P&L, and any Break Even SL or Trailing SL labels.")
        appendLine("4. BOTTOM TIME AXIS & FOOTER: Read entry date (YYYY-MM-DD), entry time, exit time (if closed), cursor date/time tooltip, and chart timezone label (e.g., UTC+5:30, IST, UTC).")
        appendLine("5. ORDER / TERMINAL PANEL (if visible): Read lot sizes, partial exits, commission, swap, gross/net P&L.")
        if (stageHint == ScreenshotStage.SETUP) {
            appendLine()
            appendLine("SETUP-ONLY GUARD: This screenshot is tagged SETUP. Do NOT guess or copy take_profit into exit_price, and do NOT invent exit_time, profit_loss, or realized_r unless an actual closed trade result is visibly shown.")
        }
        if (strictNoGuessing) {
            appendLine("STRICT MODE: Return null for any value that is NOT visibly readable in pixels.")
        }
    }

    private fun buildPass2ZoomPrompt(
        pass1: StructuredScreenshotExtraction,
        stageHint: ScreenshotStage,
        includedRegions: List<ChartRegionCropper.ChartRegionType>,
    ): String = buildString {
        appendLine("PASS 2 — TARGETED ZOOM CROP RECOVERY")
        appendLine("You are viewing high-resolution zoomed crops of specific chart regions: ${includedRegions.joinToString(", ") { it.label }}.")
        appendLine("Pass 1 could not clearly read these missing/low-confidence fields: ${pass1.missingFields.joinToString(", ")}.")
        appendLine("Read ONLY the clearly visible text/digits in these zoomed crops:")
        appendLine("- From TOP TOOLBAR crop: exact symbol and timeframe.")
        appendLine("- From RIGHT PRICE SCALE crop: exact colored price labels for entry_price, stop_loss, take_profit, exit_price.")
        appendLine("- From BOTTOM TIME AXIS crop: exact trade_date (YYYY-MM-DD), entry_time, exit_time, and chart_timezone (e.g. UTC+5:30 / IST / UTC).")
        appendLine("- From CENTER POSITION TOOL crop: exact direction (BUY/SELL from green vs red box), risk_reward_ratio, position_size, entry/SL/TP tooltips, and any partial exit or BE SL markers.")
        if (stageHint == ScreenshotStage.SETUP) {
            appendLine("SETUP-ONLY GUARD: Do NOT invent exit_price, exit_time, or profit_loss if no completed exit is visibly shown.")
        }
        appendLine("If a field is still genuinely not present in any zoomed crop, return null — NEVER guess.")
    }

    private fun validateMimeType(mimeType: String) {
        val cleanMime = mimeType.lowercase(Locale.US).trim()
        if (cleanMime.isNotEmpty() && cleanMime !in SUPPORTED_MIME_TYPES && !cleanMime.startsWith("image/")) {
            throw IllegalArgumentException("Unsupported image format: $mimeType. Use PNG, JPG, or WebP.")
        }
    }

    private fun isTransientFailure(throwable: Throwable): Boolean {
        if (throwable is TimeoutCancellationException ||
            throwable is RequestTimeoutException ||
            throwable is QuotaExceededException
        ) {
            return true
        }
        val msg = (throwable.message ?: throwable.cause?.message).orEmpty().lowercase(Locale.US)
        if ("app check" in msg || "appcheck" in msg || "token is invalid" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
            return false
        }
        if (TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
            return true
        }
        if (throwable is ServerException && TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }) {
            return true
        }
        return TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
    }
}
