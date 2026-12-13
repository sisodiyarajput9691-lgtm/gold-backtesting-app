package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Institutional Quantum Titanium X Equity Curve Chart supporting strictly separated
 * Dollar Equity OR R-Multiple series, smooth GPU-friendly reveal animation (respecting Reduced Motion),
 * luminous terminal glow, and Peak Equity dashed hairline overlay.
 */
@Composable
fun EquityCurveChart(
    points: List<AnalyticsEngine.EquityPoint>,
    showRMultiple: Boolean,
    showPeakLine: Boolean = true,
    currencyCode: String = "USD",
    height: Dp = 210.dp,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    val reducedMotion = LocalReducedMotion.current
    if (points.size < 2) {
        Text(
            text = "Log at least 1 trade to plot the equity curve.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 24.dp),
        )
        return
    }

    var revealed by remember(points.size, showRMultiple) { mutableStateOf(reducedMotion) }
    LaunchedEffect(points.size, showRMultiple, reducedMotion) {
        revealed = true
    }
    val revealProgress by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = if (reducedMotion) tween(0) else tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "equity_curve_reveal",
    )

    val values = remember(points, showRMultiple) {
        points.map { if (showRMultiple) it.cumulativeR else it.equityDollar }
    }
    val peaks = remember(points, showRMultiple) {
        points.map { if (showRMultiple) it.peakR else it.peakEquityDollar }
    }
    val rawMin = min(values.min(), peaks.min())
    val rawMax = max(values.max(), peaks.max())
    val span = (rawMax - rawMin).let { if (it < 1e-6) 1.0 else it }
    val padMin = rawMin - span * 0.08
    val padMax = rawMax + span * 0.08
    val padSpan = padMax - padMin

    val isPositive = values.last() >= values.first()
    val lineColor = if (isPositive) tradingColors.profit else tradingColors.loss
    val peakColor = tradingColors.gold.copy(alpha = 0.68f)
    val gridColor = tradingColors.chartGrid

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (showRMultiple) "High: ${AnalyticsEngine.formatR(rawMax)}" else "High: ${AnalyticsEngine.formatCurrency(rawMax, currencyCode)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (showRMultiple) "Current: ${AnalyticsEngine.formatR(values.last())}" else "Current: ${AnalyticsEngine.formatCurrency(values.last(), currencyCode)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = lineColor,
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val w = size.width
            val h = size.height
            val stepX = w / (points.size - 1).coerceAtLeast(1)

            // Horizontal dashed gridlines
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            for (g in 0..3) {
                val y = h * (g / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dash,
                )
            }

            fun yFor(v: Double): Float = (h - ((v - padMin) / padSpan).toFloat() * h).coerceIn(2f, h - 2f)

            clipRect(right = (w * revealProgress).coerceAtLeast(1f)) {
                // Peak equity hairline
                if (showPeakLine) {
                    val peakPath = Path()
                    peaks.forEachIndexed { idx, pVal ->
                        val x = idx * stepX
                        val y = yFor(pVal)
                        if (idx == 0) peakPath.moveTo(x, y) else peakPath.lineTo(x, y)
                    }
                    drawPath(
                        path = peakPath,
                        color = peakColor,
                        style = Stroke(
                            width = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)),
                        ),
                    )
                }

                // Main equity line + gradient fill + soft neon under-stroke
                val linePath = Path()
                val fillPath = Path()
                values.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = yFor(v)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, h)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.30f), Color.Transparent),
                    ),
                )
                drawPath(
                    path = linePath,
                    color = lineColor.copy(alpha = 0.25f),
                    style = Stroke(
                        width = 6.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(
                        width = 2.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }

            // Terminal glowing dot
            if (revealProgress > 0.92f) {
                val lastX = (values.size - 1) * stepX
                val lastY = yFor(values.last())
                drawCircle(color = lineColor.copy(alpha = 0.28f), radius = 8.dp.toPx(), center = Offset(lastX, lastY))
                drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(lastX, lastY))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = points.first().dateIst,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (showRMultiple) "Low: ${AnalyticsEngine.formatR(rawMin)}" else "Low: ${AnalyticsEngine.formatCurrency(rawMin, currencyCode)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = points.last().dateIst,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Underwater Drawdown Area Chart (strictly separated % vs $ vs R units).
 */
@Composable
fun DrawdownAreaChart(
    points: List<AnalyticsEngine.EquityPoint>,
    mode: String, // "PERCENT", "DOLLAR", "R"
    currencyCode: String = "USD",
    height: Dp = 165.dp,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    if (points.size < 2) {
        Text(
            text = "No drawdown curve available yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 16.dp),
        )
        return
    }
    val dds = points.map {
        when (mode) {
            "DOLLAR" -> it.drawdownDollar
            "R" -> it.drawdownR
            else -> it.drawdownPercent
        }
    }
    val maxDd = dds.max().coerceAtLeast(0.01)
    val lossColor = tradingColors.loss
    val gridColor = tradingColors.chartGrid

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "0.0 Peak Baseline",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val maxLabel = when (mode) {
                "DOLLAR" -> "Max DD: -${AnalyticsEngine.formatCurrency(dds.max(), currencyCode)}"
                "R" -> "Max DD: -${AnalyticsEngine.formatR(dds.max(), showSign = false)}"
                else -> "Max DD: -${AnalyticsEngine.formatPercent(dds.max(), 2)}"
            }
            Text(
                text = maxLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = lossColor,
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val w = size.width
            val h = size.height
            val stepX = w / (points.size - 1).coerceAtLeast(1)

            // Top baseline (0 drawdown)
            drawLine(
                color = gridColor,
                start = Offset(0f, 1f),
                end = Offset(w, 1f),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = gridColor,
                start = Offset(0f, h * 0.5f),
                end = Offset(w, h * 0.5f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
            )

            val linePath = Path()
            val fillPath = Path()
            dds.forEachIndexed { idx, dd ->
                val x = idx * stepX
                val y = ((dd / maxDd).toFloat() * (h - 6f)).coerceIn(2f, h - 2f)
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, 0f)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, 0f)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lossColor.copy(alpha = 0.08f), lossColor.copy(alpha = 0.38f)),
                ),
            )
            drawPath(
                path = linePath,
                color = lossColor,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

data class BarDatum(
    val label: String,
    val value: Double,
    val count: Int = 0,
)

/**
 * Signed P&L Bar Chart (emerald bars above zero, crimson bars below zero).
 */
@Composable
fun SignedBarChart(
    data: List<BarDatum>,
    currencyCode: String = "USD",
    height: Dp = 175.dp,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    if (data.isEmpty() || data.all { it.value == 0.0 }) {
        Text(
            text = "No trade P&L data for this breakdown yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 18.dp),
        )
        return
    }
    val maxAbs = data.maxOf { abs(it.value) }.coerceAtLeast(1.0)
    val profitColor = tradingColors.profit
    val lossColor = tradingColors.loss
    val gridColor = tradingColors.chartGrid

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "+${AnalyticsEngine.formatCurrency(data.maxOf { it.value }.coerceAtLeast(0.0), currencyCode)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = profitColor,
            )
            Text(
                text = AnalyticsEngine.formatCurrency(data.minOf { it.value }.coerceAtMost(0.0), currencyCode),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = lossColor,
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val w = size.width
            val h = size.height
            val zeroY = h / 2f

            drawLine(
                color = gridColor,
                start = Offset(0f, zeroY),
                end = Offset(w, zeroY),
                strokeWidth = 1.2.dp.toPx(),
            )

            val slotW = w / data.size.coerceAtLeast(1)
            val barW = (slotW * 0.68f).coerceIn(4f, 36.dp.toPx())
            data.forEachIndexed { idx, datum ->
                val centerX = slotW * idx + slotW / 2f
                val left = centerX - barW / 2f
                val ratio = (abs(datum.value) / maxAbs).toFloat()
                val barH = (ratio * (zeroY - 6f)).coerceAtLeast(if (datum.value != 0.0) 3f else 0f)
                if (datum.value > 0.0) {
                    drawRoundRect(
                        color = profitColor,
                        topLeft = Offset(left, zeroY - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                } else if (datum.value < 0.0) {
                    drawRoundRect(
                        color = lossColor,
                        topLeft = Offset(left, zeroY),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val step = (data.size / 6).coerceAtLeast(1)
            data.forEachIndexed { idx, d ->
                if (idx % step == 0 || idx == data.lastIndex) {
                    Text(
                        text = d.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Win Rate (0..100%) Bar Chart with 50% reference line.
 */
@Composable
fun WinRateBarChart(
    data: List<BarDatum>,
    height: Dp = 155.dp,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    if (data.isEmpty() || data.all { it.count == 0 }) {
        Text(
            text = "No win-rate data available yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 18.dp),
        )
        return
    }
    val goldColor = tradingColors.gold
    val profitColor = tradingColors.profit
    val lossColor = tradingColors.loss
    val gridColor = tradingColors.chartGrid

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val w = size.width
            val h = size.height
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            // 50% line
            drawLine(
                color = goldColor.copy(alpha = 0.45f),
                start = Offset(0f, h * 0.5f),
                end = Offset(w, h * 0.5f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash,
            )
            // Bottom axis
            drawLine(
                color = gridColor,
                start = Offset(0f, h - 1f),
                end = Offset(w, h - 1f),
                strokeWidth = 1.dp.toPx(),
            )

            val slotW = w / data.size.coerceAtLeast(1)
            val barW = (slotW * 0.65f).coerceIn(4f, 34.dp.toPx())
            data.forEachIndexed { idx, datum ->
                if (datum.count <= 0) return@forEachIndexed
                val pct = (datum.value / 100.0).toFloat().coerceIn(0f, 1f)
                val barH = (pct * (h - 8f)).coerceAtLeast(3f)
                val centerX = slotW * idx + slotW / 2f
                val color = when {
                    datum.value >= 55.0 -> profitColor
                    datum.value >= 45.0 -> goldColor
                    else -> lossColor
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(centerX - barW / 2f, h - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(4f, 4f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val step = (data.size / 6).coerceAtLeast(1)
            data.forEachIndexed { idx, d ->
                if (idx % step == 0 || idx == data.lastIndex) {
                    Text(
                        text = d.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Scatter Chart: Holding Duration (X-axis) vs Trade Result P&L (Y-axis).
 */
@Composable
fun HoldingDurationScatterChart(
    points: List<Pair<Long, Double>>,
    currencyCode: String = "USD",
    height: Dp = 170.dp,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    if (points.isEmpty()) {
        Text(
            text = "Log timed trades to visualize Holding Duration vs P&L.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(vertical = 18.dp),
        )
        return
    }
    val maxDur = points.maxOf { it.first }.coerceAtLeast(60L)
    val maxAbsPnl = points.maxOf { abs(it.second) }.coerceAtLeast(1.0)
    val profitColor = tradingColors.profit
    val lossColor = tradingColors.loss
    val beColor = tradingColors.breakeven
    val gridColor = tradingColors.chartGrid

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Y: P&L (±${AnalyticsEngine.formatCurrency(maxAbsPnl, currencyCode)})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "X: 0m → ${IstTimeEngine.formatDuration(maxDur)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            val w = size.width
            val h = size.height
            val zeroY = h / 2f

            drawLine(
                color = gridColor,
                start = Offset(0f, zeroY),
                end = Offset(w, zeroY),
                strokeWidth = 1.2.dp.toPx(),
            )
            drawLine(
                color = gridColor.copy(alpha = 0.6f),
                start = Offset(0f, h - 1f),
                end = Offset(w, h - 1f),
                strokeWidth = 1.dp.toPx(),
            )

            points.forEach { (durSec, pnl) ->
                val x = ((durSec.toDouble() / maxDur.toDouble()).toFloat() * (w - 16f) + 8f).coerceIn(8f, w - 8f)
                val y = (zeroY - ((pnl / maxAbsPnl).toFloat() * (zeroY - 12f))).coerceIn(8f, h - 8f)
                val dotColor = when {
                    pnl > 0.0 -> profitColor
                    pnl < 0.0 -> lossColor
                    else -> beColor
                }
                drawCircle(
                    color = dotColor.copy(alpha = 0.85f),
                    radius = 5.dp.toPx(),
                    center = Offset(x, y),
                )
            }
        }
    }
}
