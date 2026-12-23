package com.example.autobacktest

import android.graphics.Bitmap
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Pure deterministic visual change detector that filters out static frames,
 * minor blinking cursors, and duplicate captures before calling Gemini AI.
 */
class FrameChangeDetector(
    private val diffThresholdPercent: Double = 2.8,
    private val minCooldownMillis: Long = 3_500L,
    private val gridSize: Int = 16,
) {
    private var previousSignature: IntArray? = null
    private var lastAcceptedTimestampMillis: Long = 0L
    private val recentHashes = LinkedHashSet<String>()
    private val maxRecentHashes = 48

    data class DetectionDecision(
        val shouldAnalyze: Boolean,
        val diffPercent: Double,
        val reason: String,
        val signatureHash: String,
    )

    fun evaluateFrame(
        sampleLuminance: IntArray,
        timestampMillis: Long,
        forceCheck: Boolean = false,
    ): DetectionDecision {
        val hash = computeSignatureHash(sampleLuminance)

        if (!forceCheck && hash in recentHashes) {
            return DetectionDecision(
                shouldAnalyze = false,
                diffPercent = 0.0,
                reason = "Duplicate frame signature skipped",
                signatureHash = hash,
            )
        }

        val prev = previousSignature
        if (prev == null || prev.size != sampleLuminance.size) {
            recordAccepted(sampleLuminance, hash, timestampMillis)
            return DetectionDecision(
                shouldAnalyze = true,
                diffPercent = 100.0,
                reason = "Initial frame captured",
                signatureHash = hash,
            )
        }

        val diffPercent = computeMeanAbsoluteDiffPercent(prev, sampleLuminance)
        val elapsed = (timestampMillis - lastAcceptedTimestampMillis).coerceAtLeast(0L)

        if (!forceCheck && elapsed < minCooldownMillis) {
            return DetectionDecision(
                shouldAnalyze = false,
                diffPercent = diffPercent,
                reason = "Cooldown active (${elapsed}ms < ${minCooldownMillis}ms)",
                signatureHash = hash,
            )
        }

        if (!forceCheck && diffPercent < diffThresholdPercent) {
            return DetectionDecision(
                shouldAnalyze = false,
                diffPercent = diffPercent,
                reason = "Static frame (${String.format("%.1f", diffPercent)}% < ${String.format("%.1f", diffThresholdPercent)}%)",
                signatureHash = hash,
            )
        }

        recordAccepted(sampleLuminance, hash, timestampMillis)
        return DetectionDecision(
            shouldAnalyze = true,
            diffPercent = diffPercent,
            reason = "Visual change detected (${String.format("%.1f", diffPercent)}%)",
            signatureHash = hash,
        )
    }

    fun extractLuminanceGrid(bitmap: Bitmap): IntArray {
        val scaled = Bitmap.createScaledBitmap(bitmap, gridSize, gridSize, true)
        val pixels = IntArray(gridSize * gridSize)
        scaled.getPixels(pixels, 0, gridSize, 0, 0, gridSize, gridSize)
        if (scaled !== bitmap) scaled.recycle()
        return IntArray(pixels.size) { idx ->
            val p = pixels[idx]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            (r * 299 + g * 587 + b * 114) / 1000
        }
    }

    fun reset() {
        previousSignature = null
        lastAcceptedTimestampMillis = 0L
        recentHashes.clear()
    }

    private fun recordAccepted(signature: IntArray, hash: String, timestampMillis: Long) {
        previousSignature = signature.copyOf()
        lastAcceptedTimestampMillis = timestampMillis
        if (recentHashes.size >= maxRecentHashes) {
            val first = recentHashes.firstOrNull()
            if (first != null) recentHashes.remove(first)
        }
        recentHashes.add(hash)
    }

    companion object {
        fun computeMeanAbsoluteDiffPercent(a: IntArray, b: IntArray): Double {
            if (a.isEmpty() || a.size != b.size) return 100.0
            var totalDiff = 0L
            for (i in a.indices) {
                totalDiff += abs(a[i] - b[i])
            }
            return (totalDiff.toDouble() / (a.size * 255.0)) * 100.0
        }

        fun computeSignatureHash(grid: IntArray): String {
            // Quantize into 16 levels so tiny compression noise produces same signature
            val bytes = ByteArray(grid.size) { idx -> ((grid[idx].coerceIn(0, 255)) / 16).toByte() }
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
