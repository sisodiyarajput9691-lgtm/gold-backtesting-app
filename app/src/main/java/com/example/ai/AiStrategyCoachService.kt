package com.example.ai

import com.example.analytics.AiCoachSnapshot
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val COACH_PRIMARY_MODEL = "gemini-4-hydrogen"
private const val COACH_FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val COACH_TIMEOUT_MS = 22_000L

data class AiCoachBriefing(
    val englishSummary: String,
    val hindiSummary: String,
    val topStrengths: List<String>,
    val priorityFixes: List<String>,
    val actionChecklist: List<String>,
    val modelUsed: String,
    val generatedAtMillis: Long,
    val groundedSampleSize: Int,
)

/**
 * Gemini-powered deep bilingual (English + Hindi) XAUUSD Strategy Coach via Firebase AI Logic.
 * Strictly grounded on verified JSON statistics from [AiCoachSnapshot] — never fabricates metrics.
 */
class AiStrategyCoachService {

    private val systemPrompt = content("system") {
        text(
            """
            You are GOLD EDGE AI Strategy Coach — an institutional XAUUSD quantitative trading mentor.
            STRICT RULES:
            1. Use ONLY the verified numbers provided inside the JSON input. NEVER invent, estimate, or hallucinate any statistic, win rate, R-multiple, or trade count.
            2. If resolvedTrades < 5, explicitly state in BOTH English and Hindi that the sample size is small and insights are preliminary.
            3. Provide concise, actionable, non-generic coaching tailored specifically to the trader's actual sessions, weekdays, BUY/SELL edge, partial-profit Break Even rule, drawdown, and mistakes.
            4. Write natural, clear Hindi (हिन्दी in Devanagari script) for hindi_summary — not robotic word-by-word translation.
            """.trimIndent()
        )
    }

    private val coachSchema = Schema.obj(
        properties = mapOf(
            "english_summary" to Schema.string(description = "3-4 sentence quantitative coaching summary in English grounded strictly in the JSON"),
            "hindi_summary" to Schema.string(description = "3-4 sentence quantitative coaching summary in clear Hindi (Devanagari) grounded strictly in the JSON"),
            "top_strengths" to Schema.array(
                items = Schema.string(),
                description = "2 to 4 concrete verified edges from the trader's data",
            ),
            "priority_fixes" to Schema.array(
                items = Schema.string(),
                description = "2 to 4 concrete leaks or risk issues from the trader's data",
            ),
            "action_checklist" to Schema.array(
                items = Schema.string(),
                description = "3 concrete rules for the next backtesting session",
            ),
        ),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = coachSchema
        maxOutputTokens = 2048
        temperature = 0.2f
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = COACH_PRIMARY_MODEL,
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = COACH_FALLBACK_MODEL,
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    suspend fun generateBriefing(snapshot: AiCoachSnapshot): Result<AiCoachBriefing> {
        if (snapshot.sampleSize == 0) {
            return Result.failure(
                IllegalStateException("Log at least one trade before generating an AI Strategy Coach briefing.")
            )
        }
        val promptContent = content {
            text(
                """
                Analyze this verified XAUUSD backtesting journal snapshot and produce a bilingual English + Hindi coaching briefing.
                Remember: cite ONLY real figures from this JSON.

                VERIFIED_JOURNAL_JSON:
                ${snapshot.groundingJson}
                """.trimIndent()
            )
        }
        return try {
            val (raw, model) = runWithFailover(promptContent)
            Result.success(parseBriefingJson(raw, model, snapshot.sampleSize))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun runWithFailover(input: Content): Pair<String, String> {
        return try {
            streamWithTimeout(primaryModel, input) to COACH_PRIMARY_MODEL
        } catch (e: CancellationException) {
            throw e
        } catch (primaryErr: Exception) {
            val classified = ScreenshotExtractionEngine.classifyThrowable(primaryErr)
            if (classified.category == AiErrorCategory.APP_CHECK_FAILED) {
                throw primaryErr
            }
            streamWithTimeout(fallbackModel, input) to "$COACH_FALLBACK_MODEL (failover)"
        }
    }

    private suspend fun streamWithTimeout(model: GenerativeModel, input: Content): String {
        val sb = StringBuilder()
        withTimeout(COACH_TIMEOUT_MS) {
            model.generateContentStream(input).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
        }
        val raw = sb.toString().trim()
        if (raw.isEmpty()) throw IllegalStateException("AI Coach returned an empty response.")
        return raw
    }

    private fun parseBriefingJson(raw: String, modelUsed: String, sampleSize: Int): AiCoachBriefing {
        val cleaned = raw.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val obj = JSONObject(cleaned)
        fun readList(key: String): List<String> {
            val arr: JSONArray = obj.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                arr.optString(i).trim().takeIf { it.isNotBlank() }
            }
        }
        return AiCoachBriefing(
            englishSummary = obj.optString("english_summary").trim(),
            hindiSummary = obj.optString("hindi_summary").trim(),
            topStrengths = readList("top_strengths"),
            priorityFixes = readList("priority_fixes"),
            actionChecklist = readList("action_checklist"),
            modelUsed = modelUsed,
            generatedAtMillis = System.currentTimeMillis(),
            groundedSampleSize = sampleSize,
        )
    }
}
