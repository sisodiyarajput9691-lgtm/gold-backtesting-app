package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.model.TradeScreenshot
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianBlack
import java.io.File
import java.util.Locale

enum class ChartFocusPreset(val label: String) {
    FULL("Full"),
    TOP_TOOLBAR("Top Bar"),
    RIGHT_PRICE_SCALE("Price Scale"),
    BOTTOM_TIME_AXIS("Time Axis"),
    CENTER_POSITION_TOOL("Position Tool"),
}

data class ViewerTransformState(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

/**
 * Pure-Kotlin deterministic transform math for the full-screen interactive screenshot viewer.
 * Clamps zoom strictly to [MIN_SCALE]..[MAX_SCALE] and keeps pan bounded within the image viewport.
 */
object ViewerTransformMath {
    const val MIN_SCALE = 1f
    const val MAX_SCALE = 5f
    const val DOUBLE_TAP_ZOOM_SCALE = 2.75f

    fun clampScale(rawScale: Float): Float = rawScale.coerceIn(MIN_SCALE, MAX_SCALE)

    fun clampOffset(
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Pair<Float, Float> {
        val safeScale = clampScale(scale)
        if (safeScale <= 1.001f || viewportWidth <= 0f || viewportHeight <= 0f) {
            return 0f to 0f
        }
        val maxX = ((viewportWidth * (safeScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((viewportHeight * (safeScale - 1f)) / 2f).coerceAtLeast(0f)
        return offsetX.coerceIn(-maxX, maxX) to offsetY.coerceIn(-maxY, maxY)
    }

    fun toggleDoubleTap(currentScale: Float): ViewerTransformState {
        return if (currentScale > 1.35f) {
            ViewerTransformState(scale = 1f, offsetX = 0f, offsetY = 0f)
        } else {
            ViewerTransformState(scale = DOUBLE_TAP_ZOOM_SCALE, offsetX = 0f, offsetY = 0f)
        }
    }

    fun computeRegionFocusTransform(
        preset: ChartFocusPreset,
        viewportWidth: Float,
        viewportHeight: Float,
    ): ViewerTransformState {
        val w = viewportWidth.coerceAtLeast(1f)
        val h = viewportHeight.coerceAtLeast(1f)
        return when (preset) {
            ChartFocusPreset.FULL -> ViewerTransformState(1f, 0f, 0f)
            ChartFocusPreset.TOP_TOOLBAR -> {
                val scale = 2.6f
                val (cx, cy) = clampOffset(w * 0.55f, h * 0.65f, scale, w, h)
                ViewerTransformState(scale, cx, cy)
            }
            ChartFocusPreset.RIGHT_PRICE_SCALE -> {
                val scale = 3.0f
                val (cx, cy) = clampOffset(-w * 0.95f, 0f, scale, w, h)
                ViewerTransformState(scale, cx, cy)
            }
            ChartFocusPreset.BOTTOM_TIME_AXIS -> {
                val scale = 2.6f
                val (cx, cy) = clampOffset(0f, -h * 0.72f, scale, w, h)
                ViewerTransformState(scale, cx, cy)
            }
            ChartFocusPreset.CENTER_POSITION_TOOL -> {
                val scale = 2.2f
                ViewerTransformState(scale, 0f, 0f)
            }
        }
    }
}

/**
 * Institutional Full-Screen Interactive Screenshot Viewer (Quantum Titanium X):
 * - Pinch-to-zoom (1x..5x), double-tap zoom (1x <-> 2.75x), clamped pan while zoomed
 * - Quick TradingView chart region focus presets (Top Bar, Price Scale, Time Axis, Position Tool)
 * - Grouped multi-screenshot gallery switcher (1..8 screenshots per trade)
 * - Original-resolution file metadata & memory-safe Coil rendering
 */
@Composable
fun FullScreenScreenshotViewer(
    screenshots: List<TradeScreenshot>,
    initialIndex: Int = 0,
    title: String = "Chart Inspector",
    onDismiss: () -> Unit,
) {
    if (screenshots.isEmpty()) return
    val tradingColors = LocalTradingColors.current
    val context = LocalContext.current

    var currentIndex by remember(screenshots, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, screenshots.lastIndex))
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var activePreset by remember { mutableStateOf(ChartFocusPreset.FULL) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val currentShot = screenshots[currentIndex]

    LaunchedEffect(currentIndex) {
        scale = 1f
        offset = Offset.Zero
        activePreset = ChartFocusPreset.FULL
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBlack)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("fullscreen_screenshot_viewer"),
        ) {
            // Interactive Zoom & Pan Canvas
            val imageModel: Any = remember(currentShot.localPath) {
                if (currentShot.localPath.startsWith("/")) File(currentShot.localPath) else currentShot.localPath
            }
            val imageRequest = remember(imageModel) {
                ImageRequest.Builder(context)
                    .data(imageModel)
                    .crossfade(true)
                    .build()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(currentIndex, viewportSize) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = ViewerTransformMath.clampScale(scale * zoom)
                            val rawOffset = if (nextScale > 1.01f) offset + pan else Offset.Zero
                            val (clampedX, clampedY) = ViewerTransformMath.clampOffset(
                                offsetX = rawOffset.x,
                                offsetY = rawOffset.y,
                                scale = nextScale,
                                viewportWidth = viewportSize.width.toFloat(),
                                viewportHeight = viewportSize.height.toFloat(),
                            )
                            scale = nextScale
                            offset = Offset(clampedX, clampedY)
                            if (nextScale <= 1.01f) {
                                activePreset = ChartFocusPreset.FULL
                            }
                        }
                    }
                    .pointerInput(currentIndex) {
                        detectTapGestures(
                            onDoubleTap = {
                                val toggled = ViewerTransformMath.toggleDoubleTap(scale)
                                scale = toggled.scale
                                offset = Offset(toggled.offsetX, toggled.offsetY)
                                activePreset = if (toggled.scale <= 1.01f) ChartFocusPreset.FULL else activePreset
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = "Full-screen ${currentShot.stageEnum().label}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }

            // Top Command Header Overlay
            Surface(
                color = ObsidianBlack.copy(alpha = 0.84f),
                border = BorderStroke(1.dp, tradingColors.cardBorder.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "$title (${currentIndex + 1}/${screenshots.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                                StatusPill(
                                    text = currentShot.stageEnum().label.replace(" Screenshot", "").uppercase(Locale.US),
                                    color = tradingColors.gold,
                                    containerColor = tradingColors.goldContainer,
                                )
                            }
                            val resMeta = buildString {
                                if (currentShot.widthPx > 0 && currentShot.heightPx > 0) {
                                    append("${currentShot.widthPx}×${currentShot.heightPx}px")
                                }
                                if (currentShot.fileSizeBytes > 0L) {
                                    if (isNotEmpty()) append(" · ")
                                    append(String.format(Locale.US, "%.2f MB", currentShot.fileSizeBytes / (1024.0 * 1024.0)))
                                }
                                if (isNotEmpty()) append(" · ")
                                append("${String.format(Locale.US, "%.1f", scale)}× zoom")
                            }
                            Text(
                                text = resMeta,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = Color.White.copy(alpha = 0.72f),
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val next = ViewerTransformMath.clampScale(scale - 0.75f)
                                    val (cx, cy) = ViewerTransformMath.clampOffset(
                                        offset.x, offset.y, next,
                                        viewportSize.width.toFloat(), viewportSize.height.toFloat(),
                                    )
                                    scale = next
                                    offset = Offset(cx, cy)
                                },
                                modifier = Modifier.testTag("viewer_zoom_out_button"),
                            ) {
                                Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    val next = ViewerTransformMath.clampScale(scale + 0.75f)
                                    val (cx, cy) = ViewerTransformMath.clampOffset(
                                        offset.x, offset.y, next,
                                        viewportSize.width.toFloat(), viewportSize.height.toFloat(),
                                    )
                                    scale = next
                                    offset = Offset(cx, cy)
                                },
                                modifier = Modifier.testTag("viewer_zoom_in_button"),
                            ) {
                                Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    scale = 1f
                                    offset = Offset.Zero
                                    activePreset = ChartFocusPreset.FULL
                                },
                                modifier = Modifier.testTag("viewer_reset_zoom_button"),
                            ) {
                                Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Reset zoom", tint = tradingColors.holographicBlue)
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("viewer_close_button"),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Close viewer", tint = Color.White)
                            }
                        }
                    }

                    // Quick TradingView Region Focus Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ChartFocusPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = activePreset == preset,
                                onClick = {
                                    activePreset = preset
                                    val focus = ViewerTransformMath.computeRegionFocusTransform(
                                        preset = preset,
                                        viewportWidth = viewportSize.width.toFloat(),
                                        viewportHeight = viewportSize.height.toFloat(),
                                    )
                                    scale = focus.scale
                                    offset = Offset(focus.offsetX, focus.offsetY)
                                },
                                label = { Text(preset.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color.White.copy(alpha = 0.08f),
                                    labelColor = Color.White.copy(alpha = 0.85f),
                                    selectedContainerColor = tradingColors.goldContainer,
                                    selectedLabelColor = tradingColors.gold,
                                ),
                                modifier = Modifier.testTag("viewer_focus_${preset.name.lowercase(Locale.US)}"),
                            )
                        }
                    }
                }
            }

            // Bottom Multi-Screenshot Switcher Strip
            if (screenshots.size > 1) {
                Surface(
                    color = ObsidianBlack.copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, tradingColors.cardBorder.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            onClick = { if (currentIndex > 0) currentIndex-- },
                            enabled = currentIndex > 0,
                            modifier = Modifier.testTag("viewer_prev_button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Previous screenshot",
                                tint = if (currentIndex > 0) Color.White else Color.White.copy(alpha = 0.3f),
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            screenshots.forEachIndexed { idx, shot ->
                                val thumbModel: Any = if (shot.localPath.startsWith("/")) File(shot.localPath) else shot.localPath
                                val isSelected = idx == currentIndex
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) tradingColors.gold else Color.White.copy(alpha = 0.25f),
                                    ),
                                    modifier = Modifier
                                        .size(width = 72.dp, height = 52.dp)
                                        .clickable { currentIndex = idx }
                                        .testTag("viewer_thumb_$idx"),
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        AsyncImage(
                                            model = thumbModel,
                                            contentDescription = "Screenshot ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                            color = Color.White,
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .background(ObsidianBlack.copy(alpha = 0.7f))
                                                .padding(horizontal = 4.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                            }
                        }

                        IconButton(
                            onClick = { if (currentIndex < screenshots.lastIndex) currentIndex++ },
                            enabled = currentIndex < screenshots.lastIndex,
                            modifier = Modifier.testTag("viewer_next_button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Next screenshot",
                                tint = if (currentIndex < screenshots.lastIndex) Color.White else Color.White.copy(alpha = 0.3f),
                            )
                        }
                    }
                }
            }
        }
    }
}
