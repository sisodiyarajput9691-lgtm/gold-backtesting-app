package com.example.autobacktest

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AssetType
import com.example.model.FieldProvenance
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class GeminiLiveAnalysisException(
    message: String,
    val isTransientNetworkOrRateLimit: Boolean = false,
    val isAuthOrAppCheckError: Boolean = false,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Direct Firebase AI Logic (`Firebase.ai`) live screen frame analyzer for GOLD EDGE Auto Backtesting.
 *
 * - Primary model: `gemini-4-hydrogen` with `ThinkingLevel.LOW`
 * - Fallback model: `gemini-3.5-flash-lite` with `ThinkingLevel.MINIMAL`
 * - Strict anti-hallucination structured JSON schema
 * - Zero API keys / zero mock responses
 */
class GeminiLiveFrameAnalyzer {

    companion object {
        private const val TAG = "GeminiLiveFrame"
        const val PRIMARY_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 20_000L
        private const val FALLBACK_TIMEOUT_MS = 25_000L
    }

    private val schema = Schema.obj(
        properties = mapOf(
            "screen_event_type" to Schema.enumeration(
                values = listOf("NO_CHANGE", "CHART_VIEW", "POSSIBLE_ENTRY", "OPEN_POSITION", "CLOSED_RESULT", "OTHER"),
                description = "Classification of what the screen currently displays",
            ),
            "is_relevant_trading_screen" to Schema.boolean(description = "True only if a trading chart, broker terminal, TradingView replay, or order history is clearly visible"),
            "asset_type" to Schema.enumeration(
                values = listOf("GOLD", "BTC", "UNKNOWN"),
                description = "GOLD for XAUUSD/GOLD, BTC for BTCUSDT/BTCUSD/Bitcoin, UNKNOWN otherwise",
            ),
            "symbol" to Schema.string(description = "Exact visible ticker symbol (e.g. XAUUSD, BTCUSDT, BTCUSD)", nullable = true),
            "direction" to Schema.string(description = "BUY or SELL if visibly indicated by position tool or order label", nullable = true),
            "result_status" to Schema.enumeration(
                values = listOf("WIN", "LOSS", "BREAKEVEN", "OPEN", "UNKNOWN"),
                description = "Explicit trade outcome if clearly confirmed closed; OPEN if still running; UNKNOWN otherwise",
            ),
            "entry_price" to Schema.double(description = "Exact visible entry price number", nullable = true),
            "exit_price" to Schema.double(description = "Exact visible exit/close price number (null if not closed or not visible)", nullable = true),
            "target_price" to Schema.double(description = "Exact visible TP / target price number", nullable = true),
            "stop_loss" to Schema.double(description = "Exact visible SL / stop loss price number", nullable = true),
            "entry_date" to Schema.string(description = "Visible entry date in YYYY-MM-DD format (null if not visible)", nullable = true),
            "entry_time" to Schema.string(description = "Visible entry time (e.g. 09:30 AM or 14:15)", nullable = true),
            "exit_date" to Schema.string(description = "Visible exit date in YYYY-MM-DD format (null if not visible)", nullable = true),
            "exit_time" to Schema.string(description = "Visible exit time (e.g. 10:15 AM or 15:02)", nullable = true),
            "risk_reward_text" to Schema.string(description = "Visible Risk/Reward ratio text (e.g. 1:2, 1:2.64). For BTC strategy never emit 1:2:2.", nullable = true),
            "actual_pnl" to Schema.double(description = "Exact visible realized closed P&L numeric amount (null if not visible)", nullable = true),
            "position_size" to Schema.double(description = "Exact visible lot size / quantity (null if not visible)", nullable = true),
            "is_closed_evidence_confirmed" to Schema.boolean(description = "True ONLY when explicit closed order/history/P&L/TP/SL hit marker proves the trade is closed — NEVER true from candle movement alone"),
            "closed_evidence_reason" to Schema.string(description = "Brief visual citation proving why the trade is closed or still open"),
            "partial_exit_detected" to Schema.boolean(description = "True if partial close leg or partial profit is visibly indicated"),
            "break_even_detected" to Schema.boolean(description = "True if stop loss moved to entry / break even is visibly indicated"),
            "confidence" to Schema.double(description = "Overall extraction confidence between 0.0 and 1.0"),
            "uncertain_fields" to Schema.array(Schema.string(description = "Field key with blurry/uncertain text")),
            "conflict_notes" to Schema.array(Schema.string(description = "Any conflicting values seen on screen")),
            "notes" to Schema.string(description = "Short factual summary of visible trade evidence"),
        ),
        optionalProperties = listOf(
            "symbol", "direction", "entry_price", "exit_price", "target_price", "stop_loss",
            "entry_date", "entry_time", "exit_date", "exit_time", "risk_reward_text",
            "actual_pnl", "position_size", "uncertain_fields", "conflict_notes", "notes",
        ),
    )

    private val systemInstruction = content("system") {
        text(
            """
            You are GOLD EDGE AI Auto Backtesting live screen understanding engine.
            Analyze the live Android screen frame (TradingView, MT4/MT5, replay mode, or broker screen).

            CRITICAL RULES:
            1. NEVER invent, guess, or fabricate prices, dates, times, symbols, P&L, or outcomes.
            2. NEVER assume a trade is WIN or LOSS from candle movement alone! Set is_closed_evidence_confirmed=true ONLY when explicit closed-position proof is visible (closed P&L, trade history row, TP/SL hit badge, or completed replay position summary).
            3. If a position is still active/running, set screen_event_type="OPEN_POSITION" and result_status="OPEN".
            4. If the screen is not a trading chart or terminal, set is_relevant_trading_screen=false and screen_event_type="OTHER".
            5. For BTC / Bitcoin strategies, risk_reward_text must use fixed format "1:2" (never "1:2:2").
            6. Read Trader Casa / XAUUSD fields thoroughly when present: symbol, BUY/SELL, entry, SL, TP, exit, times, partial exits, break-even stop moves, P&L.
            7. Convert clearly visible dates to YYYY-MM-DD and keep visible times exact (note AM/PM if visible).
            8. If any field is blurry, cut off, or questionable, return null and list its key in uncertain_fields.
            9. Track continuity using the provided session context summary so consecutive frames of the same trade do not invent duplicate entries.
            """.trimIndent()
        )
    }

    private fun buildModel(modelName: String, thinkingLevel: ThinkingLevel): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.0f
                responseMimeType = "application/json"
                responseSchema = schema
                thinkingConfig = thinkingConfig {
                    this.thinkingLevel = thinkingLevel
                }
            },
            systemInstruction = systemInstruction,
        )
    }

    suspend fun analyzeFrame(
        bitmap: Bitmap,
        selectedAsset: AssetType,
        strategyName: String,
        sessionContextSummary: String,
    ): LiveScreenAnalysisResult = withContext(Dispatchers.IO) {
        val scaledBitmap = scaleBitmapForLiveVision(bitmap, maxDim = 1280)
        val promptText = buildString {
            appendLine("Selected backtesting asset mode: ${selectedAsset.label}")
            if (strategyName.isNotBlank()) appendLine("Active strategy: $strategyName")
            if (selectedAsset == AssetType.BTC) {
                appendLine("BTC format reminder: fixed strategy ratio is 1:2 (never 1:2:2). Extract Date, Symbol, BUY/SELL, Entry Price, Target Price, Entry Time, Exit Time, Result.")
            }
            if (sessionContextSummary.isNotBlank()) {
                appendLine("Current session trade context: $sessionContextSummary")
            }
            appendLine("Extract ONLY clearly visible facts in strict JSON matching the schema.")
        }

        val inputContent = content {
            image(scaledBitmap)
            text(promptText)
        }

        try {
            try {
                runStreamWithTimeout(
                    model = buildModel(PRIMARY_MODEL, ThinkingLevel.LOW),
                    modelName = PRIMARY_MODEL,
                    inputContent = inputContent,
                    timeoutMs = PRIMARY_TIMEOUT_MS,
                )
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    Log.w(TAG, "Primary model timed out, trying fallback $FALLBACK_MODEL")
                    runStreamWithTimeout(
                        model = buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL),
                        modelName = FALLBACK_MODEL,
                        inputContent = inputContent,
                        timeoutMs = FALLBACK_TIMEOUT_MS,
                    )
                } else {
                    throw e
                }
            } catch (primaryErr: Exception) {
                val classified = classifyException(primaryErr)
                if (classified.isAuthOrAppCheckError) {
                    throw classified
                }
                Log.w(TAG, "Primary model failed (${primaryErr.message}), attempting fallback $FALLBACK_MODEL")
                runStreamWithTimeout(
                    model = buildModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL),
                    modelName = FALLBACK_MODEL,
                    inputContent = inputContent,
                    timeoutMs = FALLBACK_TIMEOUT_MS,
                )
            }
        } catch (finalErr: CancellationException) {
            throw finalErr
        } catch (finalErr: GeminiLiveAnalysisException) {
            throw finalErr
        } catch (finalErr: Exception) {
            throw classifyException(finalErr)
        } finally {
            if (scaledBitmap !== bitmap && !scaledBitmap.isRecycled) {
                scaledBitmap.recycle()
            }
        }
    }

    private suspend fun runStreamWithTimeout(
        model: GenerativeModel,
        modelName: String,
        inputContent: com.google.firebase.ai.type.Content,
        timeoutMs: Long,
    ): LiveScreenAnalysisResult {
        val sb = StringBuilder()
        withTimeout(timeoutMs) {
            model.generateContentStream(inputContent).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
        }
        val raw = sb.toString().trim()
        if (raw.isEmpty()) {
            throw GeminiLiveAnalysisException("Empty response from $modelName", isTransientNetworkOrRateLimit = true)
        }
        return parseResultJson(raw, modelName)
    }

    private fun parseResultJson(rawJson: String, modelName: String): LiveScreenAnalysisResult {
        val obj = JSONObject(rawJson)
        fun optStr(key: String): String? =
            if (obj.has(key) && !obj.isNull(key)) obj.optString(key).trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            else null

        fun optDbl(key: String): Double? =
            if (obj.has(key) && !obj.isNull(key)) obj.optDouble(key).takeIf { it.isFinite() } else null

        fun optStringList(key: String): List<String> {
            val arr = obj.optJSONArray(key) ?: JSONArray()
            return buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
        }

        val eventType = when (optStr("screen_event_type")?.uppercase()) {
            "NO_CHANGE" -> ScreenEventType.NO_CHANGE
            "CHART_VIEW" -> ScreenEventType.CHART_VIEW
            "POSSIBLE_ENTRY" -> ScreenEventType.POSSIBLE_ENTRY
            "OPEN_POSITION" -> ScreenEventType.OPEN_POSITION
            "CLOSED_RESULT" -> ScreenEventType.CLOSED_RESULT
            else -> ScreenEventType.OTHER
        }

        val assetDetected = when (optStr("asset_type")?.uppercase()) {
            "GOLD" -> AssetType.GOLD
            "BTC" -> AssetType.BTC
            else -> null
        }

        val uncertainSet = optStringList("uncertain_fields").map { it.lowercase() }.toSet()
        val provenance = linkedMapOf<String, FieldProvenance>()
        fun mark(key: String, present: Boolean) {
            provenance[key] = when {
                key.lowercase() in uncertainSet -> FieldProvenance.UNCERTAIN
                present -> FieldProvenance.EXTRACTED
                else -> FieldProvenance.MISSING
            }
        }

        val symbol = optStr("symbol")
        val direction = optStr("direction")
        val resultStatus = optStr("result_status")
        val entryPrice = optDbl("entry_price")
        val exitPrice = optDbl("exit_price")
        val targetPrice = optDbl("target_price")
        val stopLoss = optDbl("stop_loss")
        val entryDate = optStr("entry_date")
        val entryTime = optStr("entry_time")
        val exitDate = optStr("exit_date")
        val exitTime = optStr("exit_time")
        val rrText = optStr("risk_reward_text")
        val pnl = optDbl("actual_pnl")
        val posSize = optDbl("position_size")

        mark("symbol", symbol != null)
        mark("direction", direction != null)
        mark("resultStatus", resultStatus != null && resultStatus != "UNKNOWN")
        mark("entryPrice", entryPrice != null)
        mark("exitPrice", exitPrice != null)
        mark("targetPrice", targetPrice != null)
        mark("stopLoss", stopLoss != null)
        mark("entryDate", entryDate != null)
        mark("entryTime", entryTime != null)
        mark("exitDate", exitDate != null)
        mark("exitTime", exitTime != null)
        mark("riskReward", rrText != null)
        mark("actualPnl", pnl != null)

        val conflicts = optStringList("conflict_notes")
        if (conflicts.isNotEmpty()) {
            provenance["validation"] = FieldProvenance.CONFLICT
        }

        return LiveScreenAnalysisResult(
            screenEventType = eventType,
            isRelevantTradingScreen = obj.optBoolean("is_relevant_trading_screen", false),
            assetTypeDetected = assetDetected,
            symbol = symbol,
            direction = direction,
            resultStatus = resultStatus,
            entryPrice = entryPrice,
            exitPrice = exitPrice,
            targetPrice = targetPrice,
            stopLoss = stopLoss,
            entryDateText = entryDate,
            entryTimeText = entryTime,
            exitDateText = exitDate,
            exitTimeText = exitTime,
            riskRewardText = rrText,
            actualPnl = pnl,
            positionSize = posSize,
            isClosedEvidenceConfirmed = obj.optBoolean("is_closed_evidence_confirmed", false),
            closedEvidenceReason = optStr("closed_evidence_reason").orEmpty(),
            partialExitDetected = obj.optBoolean("partial_exit_detected", false),
            breakEvenDetected = obj.optBoolean("break_even_detected", false),
            confidence = obj.optDouble("confidence", 0.0).coerceIn(0.0, 1.0),
            notes = optStr("notes").orEmpty(),
            fieldProvenance = provenance,
            conflictNotes = conflicts,
            modelUsed = modelName,
            rawJsonPayload = rawJson.take(16_000),
        )
    }

    private fun classifyException(e: Exception): GeminiLiveAnalysisException {
        val msg = e.message.orEmpty()
        val lower = msg.lowercase()
        val isAuthOrAppCheck = lower.contains("403") || lower.contains("app check") ||
            lower.contains("appcheck") || lower.contains("401") || lower.contains("unauthorized")
        val isTransient = e is IOException || e is TimeoutCancellationException ||
            lower.contains("429") || lower.contains("503") || lower.contains("504") ||
            lower.contains("network") || lower.contains("timeout") ||
            lower.contains("unable to resolve host") || lower.contains("unavailable") ||
            lower.contains("quota") || lower.contains("connection")

        return GeminiLiveAnalysisException(
            message = when {
                isAuthOrAppCheck -> "Gemini authorization failed (App Check / HTTP 403). Verify token in Settings."
                isTransient -> "Network or Gemini rate limit issue: ${msg.take(120)}"
                else -> "Gemini analysis error: ${msg.take(120).ifBlank { "Unknown error" }}"
            },
            isTransientNetworkOrRateLimit = isTransient,
            isAuthOrAppCheckError = isAuthOrAppCheck,
            cause = e,
        )
    }

    private fun scaleBitmapForLiveVision(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxDim && h <= maxDim) return source
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, nw, nh, true)
    }
}
