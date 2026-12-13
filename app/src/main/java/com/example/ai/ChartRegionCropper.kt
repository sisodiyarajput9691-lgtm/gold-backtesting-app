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
 * Preserves high original resolution (up to 2400px on the longest edge — safely under the 20 MB
 * inline limit) and generates targeted TradingView / MT5 region crops for Pass 2 zoom retry:
 * - TOP_TOOLBAR: Symbol, feed, timeframe (M1/M5/M15/H1), OHLC status bar
 * - RIGHT_PRICE_SCALE: Colored Entry / SL / TP / Exit price tags on the right axis
 * - BOTTOM_TIME_AXIS: Date/time axis labels, cursor timestamp, chart timezone label (UTC/IST)
 * - CENTER_POSITION_TOOL: TradingView Long/Short Position tool green/red zones, R:R & Qty overlay
 */
object ChartRegionCropper {

    const val MAX_HIGH_RES_DIMENSION_PX = 2400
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
     * Loads a validated high-resolution bitmap without aggressively crushing TradingView price text.
     */
    fun loadHighResolutionBitmap(localPath: String, maxDimensionPx: Int = MAX_HIGH_RES_DIMENSION_PX): Bitmap {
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

        val maxSide = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxSide / (sampleSize * 2) >= maxDimensionPx) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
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
     * Produces cropped high-res region bitmaps for Pass 2 targeted zoom inspection.
     * Caller MUST recycle returned bitmaps when finished.
     */
    fun createRegionCrops(fullBitmap: Bitmap, regions: List<ChartRegionType> = ChartRegionType.entries): List<RegionCrop> {
        val boxes = computeTradingViewRegions(fullBitmap.width, fullBitmap.height)
            .filter { it.type in regions }
        val crops = mutableListOf<RegionCrop>()
        boxes.forEach { box ->
            val safeW = min(box.width, fullBitmap.width - box.left)
            val safeH = min(box.height, fullBitmap.height - box.top)
            if (safeW > 16 && safeH > 16) {
                val cropped = Bitmap.createBitmap(fullBitmap, box.left, box.top, safeW, safeH)
                crops.add(RegionCrop(box.type, cropped))
            }
        }
        return crops
    }
}
