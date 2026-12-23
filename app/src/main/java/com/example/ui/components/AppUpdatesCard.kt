package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalTradingColors
import com.example.ui.theme.MonoFontFamily
import com.example.update.ApkVerificationResult
import com.example.update.UpdateSecurityVerifier
import com.example.update.UpdateStage
import com.example.update.UpdateUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Compact Dashboard notification card shown whenever a newer stable release is detected.
 */
@Composable
fun DashboardUpdateBanner(
    updateState: UpdateUiState,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val meta = updateState.availableUpdate ?: return
    if (!updateState.shouldShowDashboardBanner) return
    val tradingColors = LocalTradingColors.current

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = tradingColors.goldContainer.copy(alpha = 0.28f),
        border = BorderStroke(1.dp, tradingColors.gold.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dashboard_update_banner"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = "Update available",
                        tint = tradingColors.gold,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Update Available · v${meta.versionName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = tradingColors.gold,
                        )
                        Text(
                            text = "Build ${meta.versionCode} · ${UpdateSecurityVerifier.formatBytes(meta.apkSizeBytes)} · In-place upgrade keeps all data",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dashboard_update_dismiss_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss update banner",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (updateState.stage == UpdateStage.DOWNLOADING) {
                LinearProgressIndicator(
                    progress = { updateState.downloadProgress },
                    color = tradingColors.gold,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val actionLabel = when (updateState.stage) {
                    UpdateStage.READY_TO_INSTALL -> "Install Update"
                    UpdateStage.DOWNLOADING -> "View Progress"
                    UpdateStage.VERIFYING -> "Verifying…"
                    UpdateStage.INSTALL_PERMISSION_REQUIRED -> "Allow & Install"
                    else -> "Update Now"
                }
                Button(
                    onClick = onUpdateNow,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tradingColors.gold,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("dashboard_update_now_button"),
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(actionLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Full Settings → App Updates card managing check, confirmation, download progress,
 * SHA-256 + signing verification status, unknown-sources permission flow, and installation.
 */
@Composable
fun AppUpdatesCard(
    updateState: UpdateUiState,
    onCheckForUpdates: () -> Unit,
    onRequestDownload: () -> Unit,
    onConfirmDownload: () -> Unit,
    onDismissDownloadConfirm: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onShowMessage: (String) -> Unit = {},
) {
    val tradingColors = LocalTradingColors.current
    val installed = updateState.installedInfo
    val latest = updateState.availableUpdate

    val (pillText, pillColor, pillBg) = when (updateState.stage) {
        UpdateStage.IDLE -> Triple("READY", tradingColors.holographicBlue, tradingColors.holographicBlue.copy(alpha = 0.14f))
        UpdateStage.CHECKING -> Triple("CHECKING", tradingColors.gold, tradingColors.goldContainer)
        UpdateStage.UP_TO_DATE -> Triple("UP TO DATE", tradingColors.profit, tradingColors.profitContainer)
        UpdateStage.UPDATE_AVAILABLE -> Triple("UPDATE READY", tradingColors.gold, tradingColors.goldContainer)
        UpdateStage.DOWNLOADING -> Triple("DOWNLOADING", tradingColors.holographicBlue, tradingColors.holographicBlue.copy(alpha = 0.16f))
        UpdateStage.VERIFYING -> Triple("VERIFYING", tradingColors.gold, tradingColors.goldContainer)
        UpdateStage.READY_TO_INSTALL -> Triple("VERIFIED", tradingColors.profit, tradingColors.profitContainer)
        UpdateStage.INSTALL_PERMISSION_REQUIRED -> Triple("ALLOW INSTALL", tradingColors.gold, tradingColors.goldContainer)
        UpdateStage.INSTALLING, UpdateStage.INSTALL_PENDING_APPROVAL -> Triple("INSTALLING", tradingColors.holographicBlue, tradingColors.holographicBlue.copy(alpha = 0.16f))
        UpdateStage.INSTALLED -> Triple("COMPLETE", tradingColors.profit, tradingColors.profitContainer)
        UpdateStage.ERROR -> Triple(
            if (updateState.isSignatureMismatch) "KEY MISMATCH" else "ERROR",
            tradingColors.loss,
            tradingColors.lossContainer,
        )
    }

    TerminalCard(
        glowAccent = if (updateState.isUpdateAvailable) tradingColors.gold else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_app_updates_card"),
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
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = tradingColors.gold,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "App Updates",
                        style = MaterialTheme.typography.titleMedium,
                        color = tradingColors.gold,
                        fontWeight = FontWeight.Bold,
                    )
                }
                StatusPill(text = pillText, color = pillColor, containerColor = pillBg)
            }

            // Version Details Table
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                UpdateInfoRow(
                    label = "Current Installed",
                    value = installed?.let { "v${it.versionName} (build ${it.versionCode})" } ?: "Unknown",
                )
                UpdateInfoRow(
                    label = "Latest Available",
                    value = latest?.let { "v${it.versionName} (build ${it.versionCode})" } ?: "Not checked yet",
                    valueHighlight = updateState.isUpdateAvailable,
                )
                if (latest != null && latest.apkSizeBytes > 0L) {
                    UpdateInfoRow(
                        label = "APK File Size",
                        value = UpdateSecurityVerifier.formatBytes(latest.apkSizeBytes),
                    )
                }
                UpdateInfoRow(
                    label = "App Package ID",
                    value = installed?.packageName ?: UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
                )
                if (updateState.lastCheckedEpochMs > 0L) {
                    UpdateInfoRow(
                        label = "Last Checked (IST)",
                        value = formatIstTimestamp(updateState.lastCheckedEpochMs),
                    )
                }
            }

            // Read-Only Signing Certificate Compatibility Diagnostic (PackageManager vs Candidate APK)
            SigningCertificateDiagnosticPanel(
                updateState = updateState,
                onShowMessage = onShowMessage,
            )

            // Status Message
            updateState.statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = when (updateState.stage) {
                        UpdateStage.UP_TO_DATE, UpdateStage.READY_TO_INSTALL, UpdateStage.INSTALLED -> tradingColors.profit
                        UpdateStage.ERROR -> tradingColors.loss
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            // Error Banner (never asks user to uninstall!)
            updateState.errorMessage?.let { err ->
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
                            contentDescription = "Update error",
                            tint = tradingColors.loss,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = tradingColors.loss,
                        )
                    }
                }
            }

            // Release Notes
            if (latest != null && updateState.isUpdateAvailable && latest.releaseNotes.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "Release Notes (${latest.tagName})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = latest.releaseNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Download Progress
            if (updateState.stage == UpdateStage.DOWNLOADING) {
                val pct = (updateState.downloadProgress * 100f).toInt().coerceIn(0, 100)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${UpdateSecurityVerifier.formatBytes(updateState.downloadedBytes)} / ${UpdateSecurityVerifier.formatBytes(updateState.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = tradingColors.gold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { updateState.downloadProgress },
                        color = tradingColors.gold,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .testTag("update_download_progress"),
                    )
                }
            }

            // Verification Checklist
            updateState.verificationResult?.let { vr ->
                VerificationChecklist(vr)
            }

            // Action Buttons
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (updateState.stage) {
                    UpdateStage.CHECKING, UpdateStage.VERIFYING, UpdateStage.INSTALLING -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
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
                                text = when (updateState.stage) {
                                    UpdateStage.CHECKING -> "Checking GitHub Releases…"
                                    UpdateStage.VERIFYING -> "Verifying APK integrity & signature…"
                                    else -> "Opening Android Installer…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = tradingColors.gold,
                            )
                        }
                    }

                    UpdateStage.DOWNLOADING -> {
                        OutlinedButton(
                            onClick = onCancelDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("update_cancel_download_button"),
                        ) {
                            Text("Pause / Cancel Download")
                        }
                    }

                    UpdateStage.UPDATE_AVAILABLE -> {
                        Button(
                            onClick = onRequestDownload,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tradingColors.gold,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("update_download_button"),
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Download Update", fontWeight = FontWeight.Bold)
                        }
                    }

                    UpdateStage.INSTALL_PERMISSION_REQUIRED -> {
                        Button(
                            onClick = onOpenInstallPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tradingColors.gold,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("update_allow_install_button"),
                        ) {
                            Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Allow GOLD EDGE to Install Updates", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onInstallUpdate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("update_install_button"),
                        ) {
                            Icon(Icons.Filled.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Install Update")
                        }
                    }

                    UpdateStage.READY_TO_INSTALL, UpdateStage.INSTALL_PENDING_APPROVAL -> {
                        Button(
                            onClick = onInstallUpdate,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tradingColors.profit,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("update_install_button"),
                        ) {
                            Icon(Icons.Filled.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Install Update (In-Place)", fontWeight = FontWeight.Bold)
                        }
                    }

                    UpdateStage.ERROR -> {
                        if (updateState.canRetry) {
                            Button(
                                onClick = onRetryDownload,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = tradingColors.gold,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("update_retry_button"),
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Retry Download", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    UpdateStage.IDLE, UpdateStage.UP_TO_DATE, UpdateStage.INSTALLED -> Unit
                }

                OutlinedButton(
                    onClick = onCheckForUpdates,
                    enabled = updateState.stage != UpdateStage.CHECKING &&
                        updateState.stage != UpdateStage.DOWNLOADING &&
                        updateState.stage != UpdateStage.VERIFYING &&
                        updateState.stage != UpdateStage.INSTALLING,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("check_for_updates_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Check for Updates")
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Source: GitHub Releases (HTTPS) · SHA-256, package ID, and signing key verified before Android Installer opens. All trades, screenshots, and settings remain intact.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (updateState.showDownloadConfirmDialog && latest != null) {
        AlertDialog(
            onDismissRequest = onDismissDownloadConfirm,
            title = {
                Text(
                    text = "Download GOLD EDGE v${latest.versionName}?",
                    color = tradingColors.gold,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Build ${latest.versionCode} · Size: ${UpdateSecurityVerifier.formatBytes(latest.apkSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = MonoFontFamily,
                    )
                    Text(
                        text = latest.releaseNotes.ifBlank { "Stable release update with improvements and fixes." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "The APK will be checked for integrity and matching signing certificate before Android asks you to approve the in-place upgrade. Your trades, strategies, settings, and screenshots will be preserved.",
                        style = MaterialTheme.typography.labelSmall,
                        color = tradingColors.profit,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmDownload,
                    colors = ButtonDefaults.buttonColors(containerColor = tradingColors.gold),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("update_confirm_download_button"),
                ) {
                    Text("Download Now", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissDownloadConfirm,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text("Not Now")
                }
            },
        )
    }
}

@Composable
private fun UpdateInfoRow(
    label: String,
    value: String,
    valueHighlight: Boolean = false,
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
            fontWeight = if (valueHighlight) FontWeight.Bold else FontWeight.Medium,
            color = if (valueHighlight) tradingColors.gold else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun VerificationChecklist(result: ApkVerificationResult) {
    val tradingColors = LocalTradingColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Verification Checks", style = MaterialTheme.typography.labelLarge)
        ChecklistRow("SHA-256 Checksum", result.sha256Matched, tradingColors.profit, tradingColors.loss)
        ChecklistRow("Package ID Match", result.packageMatched, tradingColors.profit, tradingColors.loss)
        ChecklistRow("Version Upgrade Check", result.versionIncreased, tradingColors.profit, tradingColors.loss)
        ChecklistRow("Android Compatibility", result.minSdkSupported, tradingColors.profit, tradingColors.loss)
        ChecklistRow("Signing Key Match", result.signatureMatched, tradingColors.profit, tradingColors.loss)
    }
}

@Composable
private fun ChecklistRow(
    label: String,
    passed: Boolean,
    passColor: androidx.compose.ui.graphics.Color,
    failColor: androidx.compose.ui.graphics.Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (passed) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            contentDescription = if (passed) "Passed" else "Failed",
            tint = if (passed) passColor else failColor,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "$label: ${if (passed) "Verified" else "Failed"}",
            style = MaterialTheme.typography.labelSmall,
            color = if (passed) passColor else failColor,
        )
    }
}

@Composable
private fun SigningCertificateDiagnosticPanel(
    updateState: UpdateUiState,
    onShowMessage: (String) -> Unit,
) {
    val tradingColors = LocalTradingColors.current
    val context = LocalContext.current

    val diagnostic = UpdateSecurityVerifier.evaluateSigningCertDiagnostic(
        installedCertSha256s = updateState.installedInfo?.certSha256s.orEmpty(),
        archiveCertSha256s = updateState.verificationResult?.archiveCertSha256s.orEmpty(),
        metadataCertSha256 = updateState.availableUpdate?.expectedCertSha256.orEmpty(),
    )

    val (badgeText, badgeColor, badgeBg) = when (diagnostic.status) {
        UpdateSecurityVerifier.SigningCertMatchStatus.MATCH ->
            Triple("MATCH", tradingColors.profit, tradingColors.profitContainer)
        UpdateSecurityVerifier.SigningCertMatchStatus.MISMATCH ->
            Triple("MISMATCH", tradingColors.loss, tradingColors.lossContainer)
        UpdateSecurityVerifier.SigningCertMatchStatus.UNKNOWN ->
            Triple("UNKNOWN", tradingColors.gold, tradingColors.goldContainer)
    }

    val borderColor = when (diagnostic.status) {
        UpdateSecurityVerifier.SigningCertMatchStatus.MATCH -> tradingColors.profit.copy(alpha = 0.5f)
        UpdateSecurityVerifier.SigningCertMatchStatus.MISMATCH -> tradingColors.loss.copy(alpha = 0.65f)
        UpdateSecurityVerifier.SigningCertMatchStatus.UNKNOWN -> MaterialTheme.colorScheme.outlineVariant
    }

    fun copyToClipboard(label: String, value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        onShowMessage("$label copied to clipboard")
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("signing_cert_diagnostic_panel"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Signing Certificate Check",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                StatusPill(
                    text = badgeText,
                    color = badgeColor,
                    containerColor = badgeBg,
                )
            }

            // Installed App Certificate SHA-256 (read-only from PackageManager)
            FingerprintBlock(
                label = "Installed App Certificate SHA-256",
                value = diagnostic.installedCertSha256.ifBlank { "Unavailable" },
                canCopy = diagnostic.installedCertSha256.isNotBlank(),
                copyTag = "copy_installed_cert_button",
                onCopy = {
                    copyToClipboard("Installed App SHA-256", diagnostic.installedCertSha256)
                },
            )

            // Candidate APK Certificate SHA-256
            FingerprintBlock(
                label = "Candidate APK Certificate SHA-256 (${diagnostic.candidateSourceLabel})",
                value = diagnostic.candidateCertSha256,
                canCopy = diagnostic.candidateCertSha256.isNotBlank(),
                copyTag = "copy_candidate_cert_button",
                onCopy = {
                    copyToClipboard("Candidate APK SHA-256", diagnostic.candidateCertSha256)
                },
            )

            Text(
                text = diagnostic.summary,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
            )
        }
    }
}

@Composable
private fun FingerprintBlock(
    label: String,
    value: String,
    canCopy: Boolean,
    copyTag: String,
    onCopy: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (canCopy) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag(copyTag),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy $label",
                        tint = LocalTradingColors.current.gold,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        SelectionContainer {
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    lineHeight = 15.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

private fun formatIstTimestamp(epochMs: Long): String {
    val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.US)
    sdf.timeZone = TimeZone.getTimeZone("Asia/Kolkata")
    return sdf.format(Date(epochMs))
}
