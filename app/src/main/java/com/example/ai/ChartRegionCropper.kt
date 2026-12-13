package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin & Android chart-region preprocessor for Multi-Stage Gemini Vision Analysis.
 *
 * Performance-optimized for Android 15 & mid-range devices (Vivo T2x 5G):
 * - Original screenshot files on disk are NEVER modified or compressed (100% preserved for viewer).
 * - For Gemini Pass 1 upload, decodes with power-of-2 `inSampleSize` + `RGB_565` (50% lower RAM)
 *   targeting [OPTIMAL_PASS1_DIMENSION_PX] (1600px) — ~55% fewer pixels than 2400px while keeping
 *   TradingView price tags & timestamps razor sharp.
 * - For Pass 2 targeted zoom retry, caps each crop to [MAX_CROP_DIMENSION_PX] (1280px) and
 *   generates only the specific missing/uncertain chart regions (max 2 crops per screenshot).
 */
object ChartRegionCropper {

    const val MAX_HIGH_RES_DIMENSION_PX = 2400
    const val OPTIMAL_PASS1_DIMENSION_PX = 1600
    const val MAX_CROP_DIMENSION_PX = 1280
    const val MAX_IMAGE_FILE_BYTES = 15L * 1024L * 1024L

    enum class ChartRegionType(val label: String) {
        TOP_TOOLBAR("Top Toolbar (Symbol & Timeframe)"),
        RIGHT_PRICE_SCALE("Right Price Scale (Entry/SL/TP/Exit Prices)"),
        BOTTOM_TIME_AXIS("Bottom Time Axis (Date, Time & Timezone)"),
        CENTER_POSITION_TOOL("Center Chart & Position Tool (Direction, Zones & R:R)"),
    }

    data class RegionBox(
        val type: ChartRegionType,
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
    )

    data class RegionCrop(
        val type: ChartRegionType,
        val bitmap: Bitmap,
    )

    /**
     * Pure-Kotlin deterministic region calculator (testable on JVM without Android Bitmap).
     */
    fun computeTradingViewRegions(imageWidth: Int, imageHeight: Int): List<RegionBox> {
        if (imageWidth < 32 || imageHeight < 32) return emptyList()

        fun clampBox(type: ChartRegionType, lFrac: Float, tFrac: Float, rFrac: Float, bFrac: Float): RegionBox {
            val l = (imageWidth * lFrac).roundToInt().coerceIn(0, imageWidth - 1)
            val t = (imageHeight * tFrac).roundToInt().coerceIn(0, imageHeight - 1)
            val r = (imageWidth * rFrac).roundToInt().coerceIn(l + 1, imageWidth)
            val b = (imageHeight * bFrac).roundToInt().coerceIn(t + 1, imageHeight)
            return RegionBox(type = type, left = l, top = t, width = r - l, height = b - t)
        }

        return listOf(
            // Top 18% captures symbol, broker, timeframe, and top indicator bar
            clampBox(ChartRegionType.TOP_TOOLBAR, 0.0f, 0.0f, 1.0f, 0.18f),
            // Rightmost 26% captures right price axis + colored Entry/SL/TP/Exit tags
            clampBox(ChartRegionType.RIGHT_PRICE_SCALE, 0.74f, 0.05f, 1.0f, 0.94f),
            // Bottom 18% captures date/time axis, cursor date-time tooltip, and timezone indicator
            clampBox(ChartRegionType.BOTTOM_TIME_AXIS, 0.0f, 0.82f, 1.0f, 1.0f),
            // Central chart area captures Long/Short Position tool green/red boxes, R:R overlay & markers
            clampBox(ChartRegionType.CENTER_POSITION_TOOL, 0.05f, 0.12f, 0.84f, 0.88f),
        )
    }

    /**
     * Pure-Kotlin calculation of optimal power-of-2 sample size and scaled target dimensions
     * so we never allocate unnecessary oversized bitmaps on mid-range RAM.
     */
    fun computeDecodePlan(
        srcWidth: Int,
        srcHeight: Int,
        maxDimensionPx: Int = OPTIMAL_PASS1_DIMENSION_PX,
    ): DecodePlan {
        if (srcWidth <= 0 || srcHeight <= 0) {
            return DecodePlan(sampleSize = 1, targetWidth = 0, targetHeight = 0)
        }
        val maxSide = max(srcWidth, srcHeight)
        var sampleSize = 1
        while (maxSide / (sampleSize * 2) >= maxDimensionPx) {
            sampleSize *= 2
        }
        val sampledW = max(1, srcWidth / sampleSize)
        val sampledH = max(1, srcHeight / sampleSize)
        val sampledMax = max(sampledW, sampledH)
        return if (sampledMax <= maxDimensionPx) {
            DecodePlan(sampleSize = sampleSize, targetWidth = sampledW, targetHeight = sampledH)
        } else {
            val scale = maxDimensionPx.toFloat() / sampledMax.toFloat()
            DecodePlan(
                sampleSize = sampleSize,
                targetWidth = max(1, (sampledW * scale).roundToInt()),
                targetHeight = max(1, (sampledH * scale).roundToInt()),
            )
        }
    }

    data class DecodePlan(
        val sampleSize: Int,
        val targetWidth: Int,
        val targetHeight: Int,
    )

    /**
     * Loads a validated, memory-efficient bitmap using RGB_565 (50% less RAM on mid-range phones)
     * sized cleanly for Gemini Vision without crushing TradingView price text.
     */
    fun loadHighResolutionBitmap(
        localPath: String,
        maxDimensionPx: Int = OPTIMAL_PASS1_DIMENSION_PX,
    ): Bitmap {
        val file = File(localPath)
        if (!file.exists() || !file.isFile) {
            throw IllegalArgumentException("Screenshot image file is missing or unreadable.")
        }
        val sizeBytes = file.length()
        if (sizeBytes <= 0L) {
            throw IllegalArgumentException("Screenshot image file is empty.")
        }
        if (sizeBytes > MAX_IMAGE_FILE_BYTES) {
            val mb = sizeBytes / (1024L * 1024L)
            throw IllegalArgumentException("Screenshot image file is too large ($mb MB). Max supported size is 15 MB.")
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Unsupported image format — could not decode screenshot dimensions.")
        }

        val plan = computeDecodePlan(bounds.outWidth, bounds.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = plan.sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: throw IllegalArgumentException("Failed to decode screenshot bitmap.")

        val decodedMax = max(decoded.width, decoded.height)
        if (decodedMax <= maxDimensionPx) {
            return decoded
        }

        val scale = maxDimensionPx.toFloat() / decodedMax.toFloat()
        val targetW = max(1, (decoded.width * scale).roundToInt())
        val targetH = max(1, (decoded.height * scale).roundToInt())
        val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
        if (scaled !== decoded) {
            decoded.recycle()
        }
        return scaled
    }

    /**
     * Produces bounded targeted region bitmaps for Pass 2 zoom inspection.
     * Caller MUST recycle returned bitmaps in a `finally` block.
     */
    fun createRegionCrops(
        fullBitmap: Bitmap,
        regions: List<ChartRegionType> = ChartRegionType.entries,
        maxCropDimensionPx: Int = MAX_CROP_DIMENSION_PX,
    ): List<RegionCrop> {
        val boxes = computeTradingViewRegions(fullBitmap.width, fullBitmap.height)
            .filter { it.type in regions }
        val crops = mutableListOf<RegionCrop>()
        boxes.forEach { box ->
            val safeW = min(box.width, fullBitmap.width - box.left)
            val safeH = min(box.height, fullBitmap.height - box.top)
            if (safeW > 16 && safeH > 16) {
                val cropped = Bitmap.createBitmap(fullBitmap, box.left, box.top, safeW, safeH)
                val cropMax = max(cropped.width, cropped.height)
                val bounded = if (cropMax > maxCropDimensionPx) {
                    val scale = maxCropDimensionPx.toFloat() / cropMax.toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        cropped,
                        max(1, (cropped.width * scale).roundToInt()),
                        max(1, (cropped.height * scale).roundToInt()),
                        true,
                    )
                    if (scaled !== cropped) cropped.recycle()
                    scaled
                } else {
                    cropped
                }
                crops.add(RegionCrop(box.type, bounded))
            }
        }
        return crops
    }
}
