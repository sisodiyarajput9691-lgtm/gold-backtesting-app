package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterAltOff
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.analytics.AnalyticsEngine
import com.example.analytics.IstTimeEngine
import com.example.model.DateRangeFilter
import com.example.model.TradeDirection
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily

@Composable
fun TerminalCard(
    modifier: Modifier = Modifier,
    borderColor: Color = LocalTradingColors.current.cardBorder,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    glowAccent: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val shape = RoundedCornerShape(18.dp)
    val surfaceBrush = if (tradingColors.isDark && containerColor == MaterialTheme.colorScheme.surface) {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            colors = listOf(
                tradingColors.titaniumTop.copy(alpha = 0.94f),
                tradingColors.titaniumBottom.copy(alpha = 0.98f),
            ),
        )
    } else {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            colors = listOf(containerColor, containerColor),
        )
    }
    val effectiveBorderBrush = androidx.compose.ui.graphics.Brush.linearGradient(
        colors = listOf(
            (glowAccent ?: borderColor).copy(alpha = if (tradingColors.isDark) 0.72f else 0.55f),
            borderColor.copy(alpha = 0.35f),
            (glowAccent ?: tradingColors.holoBlue).copy(alpha = if (tradingColors.isDark) 0.32f else 0.18f),
        ),
    )

    Surface(
        shape = shape,
        color = Color.Transparent,
        shadowElevation = if (tradingColors.isDark) 6.dp else 2.dp,
        border = BorderStroke(1.dp, effectiveBorderBrush),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(brush = surfaceBrush, shape = shape),
        ) {
            if (tradingColors.isDark && glowAccent != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    glowAccent.copy(alpha = 0.85f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                content = content,
            )
        }
    }
}

@Composable
fun KpiMetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    subValue: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    formulaHint: String? = null,
) {
    val tradingColors = LocalTradingColors.current
    var showFormula by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(15.dp)
    val bgBrush = if (tradingColors.isDark) {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            colors = listOf(
                tradingColors.titaniumTop.copy(alpha = 0.86f),
                tradingColors.titaniumBottom.copy(alpha = 0.96f),
            ),
        )
    } else {
        androidx.compose.ui.graphics.Brush.verticalGradient(
            colors = listOf(
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            ),
        )
    }

    Surface(
        shape = shape,
        color = Color.Transparent,
        shadowElevation = if (tradingColors.isDark) 4.dp else 1.dp,
        border = BorderStroke(1.dp, tradingColors.cardBorder.copy(alpha = 0.8f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgBrush, shape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (formulaHint != null) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = "Formula for $label",
                        tint = tradingColors.holoBlue.copy(alpha = 0.75f),
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { showFormula = true },
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                ),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subValue.isNullOrBlank()) {
                Text(
                    text = subValue,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    if (showFormula && formulaHint != null) {
        AlertDialog(
            onDismissRequest = { showFormula = false },
            title = { Text(label, style = MaterialTheme.typography.titleLarge) },
            text = { Text(formulaHint, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { showFormula = false }) { Text("Close") }
            },
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    badge: String? = "IST (UTC+05:30)",
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = tradingColors.goldContainer,
                border = BorderStroke(1.dp, tradingColors.gold.copy(alpha = 0.55f)),
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = tradingColors.goldBright,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
fun DemoModeBanner(
    onExitDemo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = tradingColors.goldContainer,
        border = BorderStroke(1.dp, tradingColors.gold),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Filled.Science,
                    contentDescription = null,
                    tint = tradingColors.gold,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "DEMO PREVIEW MODE — Isolated sample XAUUSD data (not mixed with your real journal)",
                    style = MaterialTheme.typography.bodySmall,
                    color = tradingColors.gold,
                )
            }
            TextButton(onClick = onExitDemo) {
                Text("Exit Demo", color = tradingColors.gold, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun GlobalFilterBar(
    filter: AnalyticsEngine.FilterCriteria,
    strategyNames: List<String>,
    onDateRangeChange: (DateRangeFilter, String, String) -> Unit,
    onStrategyChange: (String?) -> Unit,
    onDirectionChange: (TradeDirection?) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    var showStrategyMenu by remember { mutableStateOf(false) }
    var showCustomDateDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DateRangeFilter.entries.forEach { range ->
                val selected = filter.dateRange == range
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (range == DateRangeFilter.CUSTOM) {
                            showCustomDateDialog = true
                        } else {
                            onDateRangeChange(range, "", "")
                        }
                    },
                    label = { Text(range.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedLabelColor = tradingColors.gold,
                    ),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Strategy selector chip
            Box {
                FilterChip(
                    selected = !filter.strategyName.isNullOrBlank(),
                    onClick = { showStrategyMenu = true },
                    label = {
                        Text(
                            text = "Strategy: ${filter.strategyName ?: "All"}",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = tradingColors.goldContainer,
                        selectedLabelColor = tradingColors.gold,
                    ),
                )
                DropdownMenu(
                    expanded = showStrategyMenu,
                    onDismissRequest = { showStrategyMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("All Strategies") },
                        onClick = {
                            onStrategyChange(null)
                            showStrategyMenu = false
                        },
                    )
                    strategyNames.forEach { sName ->
                        DropdownMenuItem(
                            text = { Text(sName) },
                            onClick = {
                                onStrategyChange(sName)
                                showStrategyMenu = false
                            },
                        )
                    }
                }
            }

            // Direction chips
            FilterChip(
                selected = filter.direction == null,
                onClick = { onDirectionChange(null) },
                label = { Text("All Sides", style = MaterialTheme.typography.labelMedium) },
            )
            FilterChip(
                selected = filter.direction == TradeDirection.BUY,
                onClick = {
                    onDirectionChange(if (filter.direction == TradeDirection.BUY) null else TradeDirection.BUY)
                },
                label = { Text("BUY", style = MaterialTheme.typography.labelMedium) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tradingColors.profitContainer,
                    selectedLabelColor = tradingColors.profit,
                ),
            )
            FilterChip(
                selected = filter.direction == TradeDirection.SELL,
                onClick = {
                    onDirectionChange(if (filter.direction == TradeDirection.SELL) null else TradeDirection.SELL)
                },
                label = { Text("SELL", style = MaterialTheme.typography.labelMedium) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = tradingColors.lossContainer,
                    selectedLabelColor = tradingColors.loss,
                ),
            )

            val hasActiveFilter = filter.dateRange != DateRangeFilter.ALL_TIME ||
                !filter.strategyName.isNullOrBlank() ||
                filter.direction != null
            if (hasActiveFilter) {
                IconButton(onClick = onReset) {
                    Icon(
                        imageVector = Icons.Filled.FilterAltOff,
                        contentDescription = "Reset filters",
                        tint = tradingColors.gold,
                    )
                }
            }
        }
    }

    if (showCustomDateDialog) {
        var startInput by remember { mutableStateOf(filter.customStartDateIst.ifBlank { "2026-01-01" }) }
        var endInput by remember { mutableStateOf(filter.customEndDateIst.ifBlank { "2026-12-31" }) }
        var showStartDatePicker by remember { mutableStateOf(false) }
        var showEndDatePicker by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCustomDateDialog = false },
            title = { Text("Custom IST Date Range") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter dates in yyyy-MM-dd format (Asia/Kolkata) or tap the calendar icon.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = startInput,
                        onValueChange = { startInput = it },
                        label = { Text("Start Date (IST)") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showStartDatePicker = true }) {
                                Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick start date")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = endInput,
                        onValueChange = { endInput = it },
                        label = { Text("End Date (IST)") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { showEndDatePicker = true }) {
                                Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick end date")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onDateRangeChange(DateRangeFilter.CUSTOM, startInput.trim(), endInput.trim())
                    showCustomDateDialog = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDateDialog = false }) { Text("Cancel") }
            },
        )
        if (showStartDatePicker) {
            IstDatePickerDialog(
                initialDateIst = startInput,
                onConfirm = { picked ->
                    startInput = picked
                    showStartDatePicker = false
                },
                onDismiss = { showStartDatePicker = false },
            )
        }
        if (showEndDatePicker) {
            IstDatePickerDialog(
                initialDateIst = endInput,
                onConfirm = { picked ->
                    endInput = picked
                    showEndDatePicker = false
                },
                onDismiss = { showEndDatePicker = false },
            )
        }
    }
}

@Composable
fun EmptyJournalState(
    title: String,
    subtitle: String,
    onAddTrade: () -> Unit,
    onEnableDemo: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    TerminalCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = tradingColors.goldContainer,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Timeline,
                        contentDescription = null,
                        tint = tradingColors.gold,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onAddTrade,
                    modifier = Modifier.testTag("empty_add_trade_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Log Trade")
                }
                if (onEnableDemo != null) {
                    OutlinedButton(
                        onClick = onEnableDemo,
                        modifier = Modifier.testTag("empty_demo_mode_button"),
                    ) {
                        Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Demo Preview")
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun ErrorBanner(
    message: String,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = tradingColors.lossContainer,
        border = BorderStroke(1.dp, tradingColors.loss.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = tradingColors.loss,
                modifier = Modifier.weight(1f),
            )
            if (onDismiss != null) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Dismiss error", tint = tradingColors.loss)
                }
            }
        }
    }
}

/**
 * Material 3 12-hour AM/PM Time Picker Dialog locked to 12-hour mode (is24Hour = false)
 * for all IST time inputs across Gold Edge.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IstTimePickerDialog(
    title: String,
    initialTimeText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val (initHour, initMinute) = remember(initialTimeText) {
        IstTimeEngine.parseTimeToHourMinute(initialTimeText) ?: (13 to 0)
    }
    val timePickerState = rememberTimePickerState(
        initialHour = initHour,
        initialMinute = initMinute,
        is24Hour = false,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Asia/Kolkata (IST · 12-hour AM/PM)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                TimePicker(state = timePickerState)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val formatted = IstTimeEngine.formatTime12Hour(
                        hour24 = timePickerState.hour,
                        minute = timePickerState.minute,
                    )
                    onConfirm(formatted)
                },
                modifier = Modifier.testTag("time_picker_confirm_button"),
            ) {
                Text("Select")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

/**
 * Material 3 Date Picker Dialog returning yyyy-MM-dd formatted IST calendar dates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IstDatePickerDialog(
    initialDateIst: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialUtcMillis = remember(initialDateIst) {
        IstTimeEngine.dateStringToUtcMidnightMillis(initialDateIst)
            ?: IstTimeEngine.dateStringToUtcMidnightMillis(IstTimeEngine.nowIst().dateString)
    }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = {
                    val selected = datePickerState.selectedDateMillis
                    if (selected != null) {
                        onConfirm(IstTimeEngine.utcMidnightMillisToDateString(selected))
                    } else {
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("date_picker_confirm_button"),
            ) {
                Text("Select")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    ) {
        DatePicker(state = datePickerState)
    }
}
