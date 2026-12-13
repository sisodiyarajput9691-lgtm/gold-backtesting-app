package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ai.AppCheckDiagnostics
import com.example.ai.AppCheckVerificationState
import com.example.analytics.IstTimeEngine
import com.example.ui.theme.LocalTradingColors

/**
 * Phone-friendly Firebase App Check Debug Token Diagnostic Card.
 *
 * SECURITY INVARIANT:
 * - Strictly rendered ONLY when `BuildConfig.DEBUG == true`.
 * - Never renders, reads, or exposes debug secrets in release builds.
 * - Displays ONLY the genuine UUID persisted by Firebase's official DebugAppCheckProvider SDK
 *   (or injected via launch intent); never fabricates or hardcodes any token.
 */
@Composable
fun DebugAppCheckDiagnosticCard(
    diagnostics: AppCheckDiagnostics,
    hasPendingRetryScreenshots: Boolean,
    onVerifyAppCheck: () -> Unit,
    onVerifyAndRetryGemini: () -> Unit,
    onRefreshSnapshot: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Hard compile-time & runtime guard: never expose debug tokens in release builds.
    if (!BuildConfig.DEBUG) return

    val tradingColors = LocalTradingColors.current
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(Unit) {
        onRefreshSnapshot()
    }

    val isVerifying = diagnostics.verificationState == AppCheckVerificationState.VERIFYING
    val isVerified = diagnostics.verificationState == AppCheckVerificationState.VERIFIED
    val isFailed = diagnostics.verificationState == AppCheckVerificationState.FAILED

    val pillColor = when (diagnostics.verificationState) {
        AppCheckVerificationState.VERIFIED -> tradingColors.profit
        AppCheckVerificationState.FAILED -> tradingColors.loss
        AppCheckVerificationState.VERIFYING -> tradingColors.info
        AppCheckVerificationState.PENDING -> tradingColors.gold
    }
    val pillContainer = when (diagnostics.verificationState) {
        AppCheckVerificationState.VERIFIED -> tradingColors.profitContainer
        AppCheckVerificationState.FAILED -> tradingColors.lossContainer
        AppCheckVerificationState.VERIFYING -> tradingColors.info.copy(alpha = 0.16f)
        AppCheckVerificationState.PENDING -> tradingColors.goldContainer
    }
    val cardBorder = when {
        isVerified -> tradingColors.profit.copy(alpha = 0.6f)
        isFailed -> tradingColors.loss.copy(alpha = 0.7f)
        else -> tradingColors.gold.copy(alpha = 0.55f)
    }

    TerminalCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("debug_app_check_card"),
        borderColor = cardBorder,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (isVerified) Icons.Filled.VerifiedUser else Icons.Filled.Security,
                        contentDescription = "Debug App Check Diagnostics",
                        tint = pillColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "Debug App Check Setup",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tradingColors.gold,
                        )
                        Text(
                            text = "DEBUG BUILD ONLY · Phone Registration",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                StatusPill(
                    text = diagnostics.verificationState.badge,
                    color = pillColor,
                    containerColor = pillContainer,
                )
            }

            Text(
                text = "Provider: ${diagnostics.providerInstalled}\nApp Package: ${diagnostics.packageName}\nSource: ${diagnostics.debugTokenSource.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Genuine Firebase SDK Debug Token Box
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, tradingColors.cardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Genuine Firebase SDK Debug Token (This Installation)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = tradingColors.gold,
                    )
                    val token = diagnostics.debugSecretToken
                    if (!token.isNullOrBlank()) {
                        SelectionContainer {
                            Text(
                                text = token,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("debug_app_check_token_value"),
                            )
                        }
                    } else {
                        Text(
                            text = "Waiting for Firebase Debug SDK to persist this installation's token. Tap \"Verify App Check\" below to trigger SDK token generation (never fabricated).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("debug_app_check_token_pending"),
                        )
                    }
                }
            }

            // Copy Token Button
            val copyableToken = diagnostics.debugSecretToken
            Button(
                enabled = !copyableToken.isNullOrBlank(),
                onClick = {
                    if (!copyableToken.isNullOrBlank()) {
                        clipboard.setText(AnnotatedString(copyableToken))
                        onShowMessage("Debug App Check token copied to clipboard")
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = tradingColors.gold,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("copy_debug_app_check_token_button"),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Copy Debug Token")
            }

            // Step-by-step Phone Registration Instructions
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, tradingColors.cardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = "How to Register on Your Phone (No PC or ADB Needed)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "1. Tap \"Copy Debug Token\" above.\n" +
                            "2. Open Firebase Console in your phone browser:\n" +
                            "   Firebase Console → App Check → Apps → com.aistudio.goldedge.vxkrmn → Manage debug tokens.\n" +
                            "3. Tap \"Add debug token\", paste this exact token, give it a name (e.g. My Phone), and save.\n" +
                            "4. Return to GOLD EDGE and tap \"Verify App Check\" below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Important: The token registered in Firebase Console must match the token generated by this exact installation. Reinstalling the app or clearing app storage generates a new token.",
                        style = MaterialTheme.typography.labelSmall,
                        color = tradingColors.gold,
                    )
                }
            }

            // Live Verification Result Banner
            if (isVerified) {
                val expiryText = diagnostics.tokenExpireTimeMillis?.let { exp ->
                    val ist = IstTimeEngine.fromEpochMillis(exp)
                    " · Valid until ${ist.dateString} ${IstTimeEngine.formatStoredTime12Hour(ist.timeString)} IST"
                }.orEmpty()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tradingColors.profit, modifier = Modifier.size(18.dp))
                    Text(
                        text = "App Check authorized — Gemini Vision ready$expiryText",
                        style = MaterialTheme.typography.bodySmall,
                        color = tradingColors.profit,
                    )
                }
            } else if (!diagnostics.lastVerificationMessage.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = if (isFailed) tradingColors.loss else tradingColors.gold,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = diagnostics.lastVerificationMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFailed) tradingColors.loss else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Verify App Check & Retry Gemini Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    enabled = !isVerifying,
                    onClick = onVerifyAppCheck,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("verify_app_check_button"),
                ) {
                    if (isVerifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = tradingColors.gold,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Verifying…")
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Verify App Check")
                    }
                }

                if (hasPendingRetryScreenshots) {
                    Button(
                        enabled = !isVerifying,
                        onClick = onVerifyAndRetryGemini,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tradingColors.profit,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("verify_and_retry_gemini_button"),
                    ) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Verify & Retry AI")
                    }
                }
            }
        }
    }
}
