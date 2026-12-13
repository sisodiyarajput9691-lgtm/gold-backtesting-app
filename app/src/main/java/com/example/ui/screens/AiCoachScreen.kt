package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.AiCoachBriefing
import com.example.analytics.AiCoachSnapshot
import com.example.analytics.CoachInsightCard
import com.example.analytics.CoachInsightTone
import com.example.analytics.CoachLanguage
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TerminalCard
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily

@Composable
fun AiCoachScreen(
    snapshot: AiCoachSnapshot,
    briefing: AiCoachBriefing?,
    isGeneratingBriefing: Boolean,
    briefingError: String?,
    onGenerateBriefing: () -> Unit,
    onOpenHeatmap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tradingColors = LocalTradingColors.current
    var language by rememberSaveable { mutableStateOf(CoachLanguage.BILINGUAL) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("ai_coach_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header & Sample Size Grounding Card
        item {
            TerminalCard(glowAccent = tradingColors.holographicBlue) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Filled.Psychology,
                                contentDescription = null,
                                tint = tradingColors.holographicBlue,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "AI Strategy Coach",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        StatusPill(
                            text = "VERIFIED DATA ONLY",
                            color = tradingColors.holographicBlue,
                            containerColor = tradingColors.holographicBlue.copy(alpha = 0.14f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = "SAMPLE: ${snapshot.sampleSize} (${snapshot.resolvedCount} CLOSED)",
                            color = tradingColors.gold,
                            containerColor = tradingColors.goldContainer,
                        )
                        val rangeLabel = if (snapshot.dateRangeStartIst != null && snapshot.dateRangeEndIst != null) {
                            "${snapshot.dateRangeStartIst} → ${snapshot.dateRangeEndIst} IST"
                        } else {
                            "No IST Date Range Yet"
                        }
                        StatusPill(
                            text = rangeLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }

                    // Bilingual Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CoachLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = language == lang,
                                onClick = { language = lang },
                                label = { Text(lang.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("coach_lang_${lang.name.lowercase()}"),
                            )
                        }
                    }

                    Button(
                        onClick = onGenerateBriefing,
                        enabled = !isGeneratingBriefing && snapshot.sampleSize > 0,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tradingColors.gold,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("generate_ai_coach_briefing_button"),
                    ) {
                        if (isGeneratingBriefing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Generating Bilingual Gemini Coaching...")
                        } else {
                            Icon(
                                if (briefing == null) Icons.Filled.AutoAwesome else Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (briefing == null) "Generate Deep Gemini Briefing (EN + हिन्दी)" else "Refresh Gemini Coaching Briefing")
                        }
                    }
                }
            }
        }

        // Insufficient-Data Honesty Warning
        if (!snapshot.hasSufficientData && snapshot.insufficiencyNoticeEn != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = tradingColors.goldContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, tradingColors.gold.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = "Sample size notice",
                            tint = tradingColors.gold,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Honest Sample Size Notice",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = tradingColors.gold,
                            )
                            if (language != CoachLanguage.HINDI) {
                                Text(
                                    text = snapshot.insufficiencyNoticeEn,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (language != CoachLanguage.ENGLISH && snapshot.insufficiencyNoticeHi != null) {
                                Text(
                                    text = snapshot.insufficiencyNoticeHi,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Briefing Error Card
        if (briefingError != null) {
            item {
                TerminalCard(borderColor = tradingColors.loss.copy(alpha = 0.7f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = tradingColors.loss)
                        Text(
                            text = briefingError,
                            style = MaterialTheme.typography.bodySmall,
                            color = tradingColors.loss,
                        )
                    }
                }
            }
        }

        // Gemini Deep Briefing Result Card
        if (briefing != null) {
            item {
                TerminalCard(glowAccent = tradingColors.gold) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Gemini Quantitative Briefing",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tradingColors.gold,
                            )
                            StatusPill(
                                text = "${briefing.groundedSampleSize} TRADES · ${briefing.modelUsed}",
                                color = tradingColors.holographicBlue,
                                containerColor = tradingColors.holographicBlue.copy(alpha = 0.14f),
                            )
                        }

                        if (language != CoachLanguage.HINDI && briefing.englishSummary.isNotBlank()) {
                            Text(
                                text = briefing.englishSummary,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        if (language != CoachLanguage.ENGLISH && briefing.hindiSummary.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = briefing.hindiSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        if (briefing.topStrengths.isNotEmpty()) {
                            HorizontalDivider(color = tradingColors.cardBorder)
                            Text("Verified Strengths", style = MaterialTheme.typography.labelLarge, color = tradingColors.profit)
                            briefing.topStrengths.forEach { itemText ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tradingColors.profit, modifier = Modifier.size(16.dp))
                                    Text(itemText, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }

                        if (briefing.priorityFixes.isNotEmpty()) {
                            HorizontalDivider(color = tradingColors.cardBorder)
                            Text("Priority Fixes", style = MaterialTheme.typography.labelLarge, color = tradingColors.loss)
                            briefing.priorityFixes.forEach { itemText ->
                                Text("• $itemText", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        if (briefing.actionChecklist.isNotEmpty()) {
                            HorizontalDivider(color = tradingColors.cardBorder)
                            Text("Next Session Checklist", style = MaterialTheme.typography.labelLarge, color = tradingColors.gold)
                            briefing.actionChecklist.forEachIndexed { idx, step ->
                                Text("${idx + 1}. $step", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        // All 10 Deterministic Verified Intelligence Cards
        item {
            SectionHeader(
                title = "10-Pillar Real-Trade Diagnostics",
                subtitle = "Calculated live from your Room journal — zero simulated or fabricated numbers",
                badge = "10 AREAS",
            )
        }

        items(snapshot.insights, key = { it.id }) { card ->
            CoachInsightItemCard(card = card, language = language)
        }

        item {
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CoachInsightItemCard(
    card: CoachInsightCard,
    language: CoachLanguage,
) {
    val tradingColors = LocalTradingColors.current
    val (accent, container) = when (card.tone) {
        CoachInsightTone.POSITIVE -> tradingColors.profit to tradingColors.profitContainer
        CoachInsightTone.CAUTION -> tradingColors.gold to tradingColors.goldContainer
        CoachInsightTone.NEGATIVE -> tradingColors.loss to tradingColors.lossContainer
        CoachInsightTone.NEUTRAL -> tradingColors.holographicBlue to tradingColors.holographicBlue.copy(alpha = 0.14f)
    }

    TerminalCard(
        borderColor = accent.copy(alpha = 0.45f),
        modifier = Modifier.testTag("coach_card_${card.id}"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.category.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = when (language) {
                            CoachLanguage.ENGLISH -> card.titleEn
                            CoachLanguage.HINDI -> card.titleHi
                            CoachLanguage.BILINGUAL -> "${card.titleEn} · ${card.titleHi}"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                StatusPill(
                    text = card.metricHighlight,
                    color = accent,
                    containerColor = container,
                )
            }

            if (language != CoachLanguage.HINDI) {
                Text(
                    text = card.summaryEn,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (language != CoachLanguage.ENGLISH) {
                Text(
                    text = card.summaryHi,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = "Verified Sample: ${card.sampleSize} trade${if (card.sampleSize == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
