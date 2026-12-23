package com.example.ai

import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

object GeminiConnectionContract {
    const val PRIMARY_MODEL = "gemini-4-hydrogen"
    const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    const val PING_TIMEOUT_MS = 15_000L
    const val PING_PROMPT = "Reply with exactly: OK"
    const val DEFAULT_PROJECT_LABEL = "Existing Firebase Project"

    fun resolveStatus(
        isVerifying: Boolean,
        connectionEnabled: Boolean,
        isConnected: Boolean,
        lastError: String,
    ): GeminiConnectionStatus = when {
        isVerifying -> GeminiConnectionStatus.CONNECTING
        !connectionEnabled -> GeminiConnectionStatus.DISCONNECTED
        isConnected -> GeminiConnectionStatus.CONNECTED
        lastError.isNotBlank() -> GeminiConnectionStatus.ERROR
        else -> GeminiConnectionStatus.DISCONNECTED
    }
}

enum class GeminiConnectionStatus(val badge: String) {
    CONNECTED("CONNECTED"),
    DISCONNECTED("DISCONNECTED"),
    CONNECTING("VERIFYING…"),
    ERROR("CONNECTION FAILED"),
}

sealed interface GeminiConnectionResult {
    data class Connected(
        val modelUsed: String,
        val projectId: String,
        val latencyMs: Long,
        val verifiedAtMs: Long,
        val replyPreview: String,
    ) : GeminiConnectionResult

    data class Failed(
        val message: String,
        val technicalDetail: String,
        val modelAttempted: String,
        val projectId: String,
        val isAppCheckError: Boolean,
    ) : GeminiConnectionResult
}

/**
 * Contract for verifying a live Gemini connection via Firebase AI Logic.
 * Kept behind an interface so ViewModel / state-transition unit tests stay fast and pure-JVM.
 */
interface GeminiConnectionProbe {
    val activeProjectId: String
    suspend fun verifyLiveConnection(): GeminiConnectionResult
}

/**
 * Reuses the app's existing Firebase project (`Firebase.ai`) and App Check setup to run a
 * genuine, lightweight Gemini request. Never creates a second Firebase project, never uses
 * hardcoded API keys, and never returns a mock "Connected" result.
 */
class FirebaseGeminiConnectionService : GeminiConnectionProbe {

    override val activeProjectId: String
        get() = runCatching {
            FirebaseApp.getInstance().options.projectId?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: GeminiConnectionContract.DEFAULT_PROJECT_LABEL

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiConnectionContract.PRIMARY_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 64
                temperature = 0f
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            },
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiConnectionContract.FALLBACK_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 64
                temperature = 0f
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            },
        )
    }

    override suspend fun verifyLiveConnection(): GeminiConnectionResult = withContext(Dispatchers.IO) {
        val projectId = activeProjectId
        val prompt = content { text(GeminiConnectionContract.PING_PROMPT) }

        val primaryAttempt = runSinglePing(
            model = primaryModel,
            modelName = GeminiConnectionContract.PRIMARY_MODEL,
            projectId = projectId,
            prompt = prompt,
        )
        if (primaryAttempt is GeminiConnectionResult.Connected) {
            return@withContext primaryAttempt
        }

        val primaryFailure = primaryAttempt as GeminiConnectionResult.Failed
        // Never silently retry authorization / App Check failures against fallback.
        if (primaryFailure.isAppCheckError) {
            return@withContext primaryFailure
        }

        val fallbackAttempt = runSinglePing(
            model = fallbackModel,
            modelName = GeminiConnectionContract.FALLBACK_MODEL,
            projectId = projectId,
            prompt = prompt,
        )
        if (fallbackAttempt is GeminiConnectionResult.Connected) {
            return@withContext fallbackAttempt
        }

        fallbackAttempt
    }

    private suspend fun runSinglePing(
        model: GenerativeModel,
        modelName: String,
        projectId: String,
        prompt: com.google.firebase.ai.type.Content,
    ): GeminiConnectionResult {
        val startMs = System.currentTimeMillis()
        return try {
            val response = withTimeout(GeminiConnectionContract.PING_TIMEOUT_MS) {
                model.generateContent(prompt)
            }
            val reply = response.text?.trim().orEmpty()
            if (reply.isBlank()) {
                GeminiConnectionResult.Failed(
                    message = "Gemini ($modelName) returned an empty response. Connection was not marked Connected.",
                    technicalDetail = "Empty text payload from $modelName",
                    modelAttempted = modelName,
                    projectId = projectId,
                    isAppCheckError = false,
                )
            } else {
                val now = System.currentTimeMillis()
                GeminiConnectionResult.Connected(
                    modelUsed = modelName,
                    projectId = projectId,
                    latencyMs = (now - startMs).coerceAtLeast(1L),
                    verifiedAtMs = now,
                    replyPreview = reply.take(24),
                )
            }
        } catch (e: TimeoutCancellationException) {
            GeminiConnectionResult.Failed(
                message = "Connection timed out while waiting for $modelName. Check your internet and try again.",
                technicalDetail = "Timeout after ${GeminiConnectionContract.PING_TIMEOUT_MS}ms on $modelName",
                modelAttempted = modelName,
                projectId = projectId,
                isAppCheckError = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val classified = ScreenshotExtractionEngine.classifyThrowable(e)
            val isAppCheck = classified.category == AiErrorCategory.APP_CHECK_FAILED ||
                AppCheckContract.isAuthorizationFailureMessage(e.message ?: e.cause?.message)
            GeminiConnectionResult.Failed(
                message = if (isAppCheck) {
                    "Firebase App Check rejected the request (HTTP 403). Register this install's debug token in Firebase Console, then tap Reconnect."
                } else {
                    classified.message
                },
                technicalDetail = classified.technicalDetail,
                modelAttempted = modelName,
                projectId = projectId,
                isAppCheckError = isAppCheck,
            )
        }
    }
}
