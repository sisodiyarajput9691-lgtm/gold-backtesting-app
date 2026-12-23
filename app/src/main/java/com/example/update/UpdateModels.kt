package com.example.update

/**
 * Metadata describing a published GOLD EDGE stable release.
 */
data class UpdateMetadata(
    val versionCode: Int,
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val sha256: String,
    val minSdk: Int = 24,
    val expectedPackageName: String = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
    val expectedCertSha256: String = "",
    val isPrerelease: Boolean = false,
    val publishedAt: String = "",
    val metadataSource: String = "GitHub Releases",
)

/**
 * Real installed APK metadata read from Android PackageManager.
 */
data class InstalledAppInfo(
    val packageName: String,
    val versionCode: Int,
    val versionName: String,
    val certSha256s: Set<String>,
    val deviceSdkInt: Int,
) {
    val primaryCertFull: String
        get() = certSha256s.firstOrNull()?.let { UpdateSecurityVerifier.normalizeHexFingerprint(it) } ?: ""

    val primaryCertFormatted: String
        get() = primaryCertFull.takeIf { it.isNotEmpty() }
            ?.let { UpdateSecurityVerifier.formatFingerprintWithColons(it) }
            ?: "Unavailable"

    val primaryCertShort: String
        get() = primaryCertFull.takeIf { it.isNotEmpty() }?.let { fp ->
            if (fp.length >= 16) "${fp.take(8)}…${fp.takeLast(8)}" else fp
        } ?: "Unavailable"
}

enum class UpdateStage {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    INSTALL_PERMISSION_REQUIRED,
    INSTALLING,
    INSTALL_PENDING_APPROVAL,
    INSTALLED,
    ERROR,
}

data class ApkVerificationResult(
    val isValid: Boolean,
    val sha256Matched: Boolean = false,
    val packageMatched: Boolean = false,
    val signatureMatched: Boolean = false,
    val versionIncreased: Boolean = false,
    val minSdkSupported: Boolean = false,
    val computedSha256: String = "",
    val archivePackageName: String = "",
    val archiveVersionCode: Int = 0,
    val archiveVersionName: String = "",
    val archiveMinSdk: Int = 0,
    val archiveCertSha256s: Set<String> = emptySet(),
    val isSignatureMismatch: Boolean = false,
    val failureReason: String? = null,
)

data class UpdateUiState(
    val stage: UpdateStage = UpdateStage.IDLE,
    val installedInfo: InstalledAppInfo? = null,
    val availableUpdate: UpdateMetadata? = null,
    val showDownloadConfirmDialog: Boolean = false,
    val bannerDismissedForVersion: Int? = null,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedFilePath: String? = null,
    val verificationResult: ApkVerificationResult? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val canRetry: Boolean = false,
    val isSignatureMismatch: Boolean = false,
    val lastCheckedEpochMs: Long = 0L,
    val releaseEndpoint: String = UpdateSecurityVerifier.DEFAULT_RELEASES_API_URL,
) {
    val isUpdateAvailable: Boolean
        get() = availableUpdate != null && stage in setOf(
            UpdateStage.UPDATE_AVAILABLE,
            UpdateStage.DOWNLOADING,
            UpdateStage.VERIFYING,
            UpdateStage.READY_TO_INSTALL,
            UpdateStage.INSTALL_PERMISSION_REQUIRED,
            UpdateStage.INSTALLING,
            UpdateStage.INSTALL_PENDING_APPROVAL,
        )

    val shouldShowDashboardBanner: Boolean
        get() = isUpdateAvailable &&
            availableUpdate?.versionCode != bannerDismissedForVersion
}
