package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.AppCheckDiagnostics
import com.example.ai.AppCheckVerificationState
import com.example.ai.GeminiConnectionContract
import com.example.ai.GeminiConnectionStatus
import com.example.data.local.AppPreferences
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Dedicated Settings → AI Integration card exposing live Gemini connection management
 * backed by the existing Firebase AI Logic project (no API key hardcoded, no mock responses).
 */
@Composable
fun AiIntegrationCard(
    appPreferences: AppPreferences,
    appCheckDiag: AppCheckDiagnostics,
    firebaseProjectId: String,
    isVerifying: Boolean,
    verifyingLabel: String?,
    onConnectGemini: () -> Unit,
    onTestConnection: () -> Unit,
    onReconnectGemini: () -> Unit,
    onDisconnectGemini: () -> Unit,
    onToggleAiStrictMode: (Boolean) -> Unit,
    onToggleAiDuplicateCheck: (Boolean) -> Unit,
) {
    val tradingColors = LocalTradingColors.current

    val status = GeminiConnectionContract.resolveStatus(
        isVerifying = isVerifying,
        connectionEnabled = appPreferences.geminiConnectionEnabled,
        isConnected = appPreferences.geminiConnected,
        lastError = appPreferences.geminiLastError,
    )

    val (pillColor, pillBg) = when (status) {
        GeminiConnectionStatus.CONNECTED -> tradingColors.profit to tradingColors.profitContainer
        GeminiConnectionStatus.CONNECTING -> tradingColors.gold to tradingColors.goldContainer
        GeminiConnectionStatus.ERROR -> tradingColors.loss to tradingColors.lossContainer
        GeminiConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant to MaterialTheme.colorScheme.surfaceVariant
    }

    val currentModel = appPreferences.geminiLastModelUsed.ifBlank { GeminiConnectionContract.PRIMARY_MODEL }
    val lastConnectedText = if (appPreferences.geminiLastConnectedAtMs > 0L) {
        formatIstDateTime(appPreferences.geminiLastConnectedAtMs)
    } else {
        "Not verified yet"
    }

    TerminalCard(
        glowAccent = if (status == GeminiConnectionStatus.CONNECTED) tradingColors.profit else tradingColors.gold,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_ai_integration_card"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = tradingColors.gold,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "AI Integration",
                        style = MaterialTheme.typography.titleMedium,
                        color = tradingColors.gold,
                        fontWeight = FontWeight.Bold,
                    )
                }
                StatusPill(
                    text = status.badge,
                    color = pillColor,
                    containerColor = pillBg,
                )
            }

            // Live Connection Status Details
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AiInfoRow(
                    label = "Provider",
                    value = "Firebase AI Logic",
                )
                AiInfoRow(
                    label = "Firebase Project",
                    value = firebaseProjectId,
                )
                AiInfoRow(
                    label = "Current Model",
                    value = currentModel,
                    highlight = status == GeminiConnectionStatus.CONNECTED,
                )
                AiInfoRow(
                    label = "Fallback Model",
                    value = GeminiConnectionContract.FALLBACK_MODEL,
                )
                AiInfoRow(
                    label = "Last Connected (IST)",
                    value = lastConnectedText,
                )
                if (appPreferences.geminiConnected && appPreferences.geminiLastLatencyMs > 0L) {
                    val replyNote = appPreferences.geminiLastReplyPreview
                        .takeIf { it.isNotBlank() }
                        ?.let { " · \"$it\"" }
                        .orEmpty()
                    AiInfoRow(
                        label = "Last Live Ping",
                        value = "${appPreferences.geminiLastLatencyMs} ms$replyNote",
                        highlight = true,
                    )
                }
                AiInfoRow(
                    label = "App Check",
                    value = "${appCheckDiag.providerInstalled.substringBefore(" (")} · ${appCheckDiag.verificationState.badge}",
                )
            }

            // Error Callout (only shown on real failed Gemini request)
            if (status == GeminiConnectionStatus.ERROR && appPreferences.geminiLastError.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = tradingColors.lossContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, tradingColors.loss.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = "Gemini connection error",
                            tint = tradingColors.loss,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = appPreferences.geminiLastError,
                            style = MaterialTheme.typography.bodySmall,
                            color = tradingColors.loss,
                        )
                    }
                }
            }

            // Verified confirmation line
            if (status == GeminiConnectionStatus.CONNECTED) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Connected",
                        tint = tradingColors.profit,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Verified with a live Gemini request via Firebase AI Logic. No API key is embedded in the APK.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tradingColors.profit,
                    )
                }
            }

            // Action Controls
            if (isVerifying) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = tradingColors.gold,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = verifyingLabel ?: "Sending live Gemini verification request…",
                        style = MaterialTheme.typography.bodySmall,
                        color = tradingColors.gold,
                    )
                }
            } else {
                when (status) {
                    GeminiConnectionStatus.DISCONNECTED -> {
                        Button(
                            onClick = onConnectGemini,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tradingColors.gold,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("gemini_connect_button"),
                        ) {
                            Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Connect Gemini", fontWeight = FontWeight.Bold)
                        }
                        if (appPreferences.geminiLastConnectedAtMs > 0L) {
                            OutlinedButton(
                                onClick = onTestConnection,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("gemini_test_connection_button"),
                            ) {
                                Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Test Connection")
                            }
                        }
                    }

                    GeminiConnectionStatus.CONNECTED -> {
                        Button(
                            onClick = onTestConnection,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tradingColors.profit,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("gemini_test_connection_button"),
                        ) {
                            Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Test Connection", fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onReconnectGemini,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gemini_reconnect_button"),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Reconnect")
                            }
                            OutlinedButton(
                                onClick = onDisconnectGemini,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gemini_disconnect_button"),
                            ) {
                                Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Disconnect")
                            }
                        }
                    }

                    GeminiConnectionStatus.ERROR -> {
                        Button(
                            onClick = onReconnectGemini,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tradingColors.gold,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("gemini_reconnect_button"),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Reconnect Gemini", fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onTestConnection,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gemini_test_connection_button"),
                            ) {
                                Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Test")
                            }
                            OutlinedButton(
                                onClick = onDisconnectGemini,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("gemini_disconnect_button"),
                            ) {
                                Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Disconnect")
                            }
                        }
                    }

                    GeminiConnectionStatus.CONNECTING -> Unit
                }
            }

            if (appCheckDiag.verificationState == AppCheckVerificationState.FAILED && appCheckDiag.lastError != null) {
                Text(
                    text = "App Check note: ${appCheckDiag.lastError}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tradingColors.loss,
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Text(
                text = "AI Screenshot Analyzer Preferences",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Strict No-Guessing Mode", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Always mark unreadable fields as UNKNOWN instead of estimating",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = appPreferences.aiStrictNoGuessingMode,
                    onCheckedChange = onToggleAiStrictMode,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Automatic Duplicate Detection", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Match SHA-256 screenshot hashes and entry fingerprints before saving",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = appPreferences.aiAutoDuplicateCheck,
                    onCheckedChange = onToggleAiDuplicateCheck,
                )
            }
        }
    }
}

@Composable
private fun AiInfoRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    val tradingColors = LocalTradingColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFontFamily,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            color = if (highlight) tradingColors.profit else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun formatIstDateTime(epochMs: Long): String {
    val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
    sdf.timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    return sdf.format(Date(epochMs))
}
