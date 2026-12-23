package com.example.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordinates update checks, user-confirmed downloads, SHA-256 + signing certificate
 * verification, and in-place upgrades via Android's official PackageInstaller API.
 */
class UpdateManager private constructor(
    private val appContext: Context,
) {
    private val repository = UpdateRepository(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        UpdateUiState(
            installedInfo = repository.getInstalledAppInfo(),
            lastCheckedEpochMs = prefs.getLong(KEY_LAST_CHECKED_MS, 0L),
        ),
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private var activeDownloadJob: Job? = null
    private var hasAutoCheckedThisProcess = false

    fun autoCheckOncePerSession() {
        if (hasAutoCheckedThisProcess) return
        hasAutoCheckedThisProcess = true
        checkForUpdates(silent = true)
    }

    fun checkForUpdates(silent: Boolean = false) {
        val currentStage = _state.value.stage
        if (currentStage == UpdateStage.CHECKING ||
            currentStage == UpdateStage.DOWNLOADING ||
            currentStage == UpdateStage.VERIFYING ||
            currentStage == UpdateStage.INSTALLING
        ) {
            return
        }

        val installed = repository.getInstalledAppInfo()
        _state.update {
            it.copy(
                installedInfo = installed,
                stage = if (silent) it.stage else UpdateStage.CHECKING,
                errorMessage = null,
                isSignatureMismatch = false,
                canRetry = false,
                statusMessage = if (silent) it.statusMessage else "Checking GitHub Releases for latest stable version…",
            )
        }

        scope.launch {
            val result = repository.fetchLatestReleaseMetadata()
            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_CHECKED_MS, now).apply()

            result.onSuccess { remote ->
                if (remote == null) {
                    _state.update {
                        it.copy(
                            stage = UpdateStage.UP_TO_DATE,
                            availableUpdate = null,
                            lastCheckedEpochMs = now,
                            statusMessage = "No newer stable release found (pre-releases are skipped).",
                            errorMessage = null,
                        )
                    }
                    return@onSuccess
                }

                val isNewer = UpdateSecurityVerifier.isNewerStableVersion(
                    remoteVersionCode = remote.versionCode,
                    installedVersionCode = installed.versionCode,
                    isPrerelease = remote.isPrerelease,
                )

                if (isNewer) {
                    _state.update {
                        it.copy(
                            stage = UpdateStage.UPDATE_AVAILABLE,
                            availableUpdate = remote,
                            totalBytes = remote.apkSizeBytes,
                            lastCheckedEpochMs = now,
                            statusMessage = "GOLD EDGE ${remote.versionName} (build ${remote.versionCode}) is available.",
                            errorMessage = null,
                            canRetry = false,
                            isSignatureMismatch = false,
                        )
                    }
                } else {
                    repository.cleanupStaleFiles(keepVersionCode = null)
                    _state.update {
                        it.copy(
                            stage = UpdateStage.UP_TO_DATE,
                            availableUpdate = remote,
                            lastCheckedEpochMs = now,
                            downloadedFilePath = null,
                            verificationResult = null,
                            statusMessage = "You are running the latest stable version (${installed.versionName}, build ${installed.versionCode}).",
                            errorMessage = null,
                        )
                    }
                }
            }.onFailure { err ->
                if (silent) {
                    _state.update { it.copy(lastCheckedEpochMs = now) }
                } else {
                    _state.update {
                        it.copy(
                            stage = UpdateStage.ERROR,
                            lastCheckedEpochMs = now,
                            statusMessage = null,
                            errorMessage = err.message ?: "Could not reach the release server. Check your internet connection.",
                            canRetry = true,
                        )
                    }
                }
            }
        }
    }

    fun requestDownloadConfirmation() {
        if (_state.value.availableUpdate == null) return
        _state.update { it.copy(showDownloadConfirmDialog = true) }
    }

    fun dismissDownloadConfirmation() {
        _state.update { it.copy(showDownloadConfirmDialog = false) }
    }

    fun dismissDashboardBanner() {
        val versionCode = _state.value.availableUpdate?.versionCode ?: return
        _state.update { it.copy(bannerDismissedForVersion = versionCode) }
    }

    fun confirmAndDownload() {
        val metadata = _state.value.availableUpdate ?: return
        val installed = _state.value.installedInfo ?: repository.getInstalledAppInfo()
        _state.update {
            it.copy(
                showDownloadConfirmDialog = false,
                stage = UpdateStage.DOWNLOADING,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                totalBytes = metadata.apkSizeBytes,
                errorMessage = null,
                isSignatureMismatch = false,
                canRetry = false,
                verificationResult = null,
                statusMessage = "Downloading GOLD EDGE ${metadata.versionName}…",
            )
        }

        activeDownloadJob?.cancel()
        activeDownloadJob = scope.launch {
            val downloadResult = try {
                repository.downloadApk(metadata) { downloaded, total ->
                    val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    _state.update {
                        it.copy(
                            downloadedBytes = downloaded,
                            totalBytes = total,
                            downloadProgress = fraction,
                            statusMessage = "Downloading… ${UpdateSecurityVerifier.formatBytes(downloaded)} / ${UpdateSecurityVerifier.formatBytes(total)}",
                        )
                    }
                }
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(
                        stage = UpdateStage.UPDATE_AVAILABLE,
                        statusMessage = "Download paused. Tap Download Update or Retry to resume.",
                        canRetry = true,
                    )
                }
                return@launch
            }

            downloadResult.onSuccess { apkFile ->
                _state.update {
                    it.copy(
                        stage = UpdateStage.VERIFYING,
                        downloadProgress = 1f,
                        downloadedFilePath = apkFile.absolutePath,
                        statusMessage = "Verifying SHA-256 checksum, package ID, and signing certificate…",
                    )
                }

                val verification = repository.verifyDownloadedApk(apkFile, metadata, installed)
                if (verification.isValid) {
                    val needsPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        !appContext.packageManager.canRequestPackageInstalls()
                    _state.update {
                        it.copy(
                            stage = if (needsPerm) UpdateStage.INSTALL_PERMISSION_REQUIRED else UpdateStage.READY_TO_INSTALL,
                            verificationResult = verification,
                            errorMessage = null,
                            isSignatureMismatch = false,
                            canRetry = false,
                            statusMessage = if (needsPerm) {
                                "APK verified! Allow GOLD EDGE to install updates, then tap Install Update."
                            } else {
                                "SHA-256, package ID, and signing certificate verified. Ready to install in-place."
                            },
                        )
                    }
                } else {
                    // Reject and remove incompatible or corrupted APK; never touch user data.
                    repository.deleteFileSafely(apkFile.absolutePath)
                    _state.update {
                        it.copy(
                            stage = UpdateStage.ERROR,
                            downloadedFilePath = null,
                            verificationResult = verification,
                            isSignatureMismatch = verification.isSignatureMismatch,
                            errorMessage = verification.failureReason ?: "APK verification failed.",
                            statusMessage = "Update blocked for your safety.",
                            canRetry = !verification.isSignatureMismatch,
                        )
                    }
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        stage = UpdateStage.ERROR,
                        errorMessage = err.message ?: "Download failed. Check your connection and retry.",
                        statusMessage = null,
                        canRetry = true,
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
    }

    fun retryDownload() {
        if (_state.value.availableUpdate == null) {
            checkForUpdates(silent = false)
        } else {
            confirmAndDownload()
        }
    }

    /**
     * Re-checks whether Android's "Install unknown apps" permission has been granted after the
     * user returns from system settings.
     */
    fun refreshInstallPermissionState() {
        val current = _state.value
        if (current.stage == UpdateStage.INSTALL_PERMISSION_REQUIRED &&
            current.verificationResult?.isValid == true &&
            !current.downloadedFilePath.isNullOrBlank()
        ) {
            val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                appContext.packageManager.canRequestPackageInstalls()
            if (allowed) {
                _state.update {
                    it.copy(
                        stage = UpdateStage.READY_TO_INSTALL,
                        statusMessage = "Permission granted! Tap Install Update to start Android's in-place upgrade.",
                        errorMessage = null,
                    )
                }
            }
        }
    }

    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e("UpdateManager", "Could not open unknown app sources settings", e)
            _state.update {
                it.copy(
                    errorMessage = "Could not open Android install permission settings. Open Settings → Apps → GOLD EDGE → Install unknown apps.",
                )
            }
        }
    }

    /**
     * Commits the verified APK to Android's official PackageInstaller session API so the OS
     * validates the signature and prompts the user to approve the in-place upgrade.
     */
    fun installVerifiedUpdate(context: Context) {
        val snapshot = _state.value
        val verification = snapshot.verificationResult
        val apkPath = snapshot.downloadedFilePath
        if (verification == null || !verification.isValid || apkPath.isNullOrBlank()) {
            _state.update {
                it.copy(
                    stage = UpdateStage.ERROR,
                    errorMessage = "Cannot install: APK has not passed SHA-256 and signature verification.",
                    canRetry = true,
                )
            }
            return
        }

        val apkFile = File(apkPath)
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            _state.update {
                it.copy(
                    stage = UpdateStage.ERROR,
                    downloadedFilePath = null,
                    errorMessage = "Verified APK file is no longer available. Tap Retry Download.",
                    canRetry = true,
                )
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            _state.update {
                it.copy(
                    stage = UpdateStage.INSTALL_PERMISSION_REQUIRED,
                    statusMessage = "Please enable \"Allow from this source\" for GOLD EDGE to install updates.",
                )
            }
            openUnknownSourcesSettings(context)
            return
        }

        _state.update {
            it.copy(
                stage = UpdateStage.INSTALLING,
                errorMessage = null,
                statusMessage = "Preparing verified package for Android Installer…",
            )
        }

        scope.launch {
            val commitResult = withContext(Dispatchers.IO) {
                runCatching {
                    val installer = appContext.packageManager.packageInstaller
                    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                        setAppPackageName(UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME)
                        setSize(apkFile.length())
                    }
                    val sessionId = installer.createSession(params)
                    installer.openSession(sessionId).use { session ->
                        session.openWrite("gold_edge_update.apk", 0, apkFile.length()).use { out ->
                            FileInputStream(apkFile).use { input ->
                                val buffer = ByteArray(32 * 1024)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    out.write(buffer, 0, read)
                                }
                            }
                            session.fsync(out)
                        }

                        val callbackIntent = Intent(appContext, UpdateInstallReceiver::class.java).apply {
                            setPackage(appContext.packageName)
                        }
                        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                        val pendingIntent = PendingIntent.getBroadcast(
                            appContext,
                            sessionId,
                            callbackIntent,
                            flags,
                        )
                        session.commit(pendingIntent.intentSender)
                    }
                }
            }

            commitResult.onFailure { err ->
                Log.e("UpdateManager", "PackageInstaller session commit failed", err)
                _state.update {
                    it.copy(
                        stage = UpdateStage.ERROR,
                        errorMessage = "Could not start Android Installer: ${err.message ?: "unknown error"}. Your existing app and data are untouched.",
                        canRetry = true,
                    )
                }
            }
        }
    }

    internal fun onInstallPendingUserApproval() {
        _state.update {
            it.copy(
                stage = UpdateStage.INSTALL_PENDING_APPROVAL,
                statusMessage = "Waiting for your approval in Android's installer dialog…",
                errorMessage = null,
            )
        }
    }

    internal fun onInstallSucceeded() {
        repository.cleanupStaleFiles(keepVersionCode = null)
        _state.update {
            it.copy(
                stage = UpdateStage.INSTALLED,
                installedInfo = repository.getInstalledAppInfo(),
                downloadedFilePath = null,
                statusMessage = "Update complete! All trades, strategies, settings, and screenshots were preserved.",
                errorMessage = null,
                canRetry = false,
            )
        }
    }

    internal fun onInstallCancelled() {
        _state.update {
            it.copy(
                stage = UpdateStage.READY_TO_INSTALL,
                statusMessage = "Installation cancelled. Tap Install Update whenever you're ready.",
                errorMessage = null,
            )
        }
    }

    internal fun onInstallFailed(message: String, isSignatureMismatch: Boolean) {
        _state.update {
            it.copy(
                stage = UpdateStage.ERROR,
                errorMessage = message,
                isSignatureMismatch = isSignatureMismatch,
                canRetry = !isSignatureMismatch,
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "gold_edge_update_prefs"
        private const val KEY_LAST_CHECKED_MS = "last_checked_epoch_ms"

        @Volatile
        private var instance: UpdateManager? = null

        fun getInstance(context: Context): UpdateManager =
            instance ?: synchronized(this) {
                instance ?: UpdateManager(context.applicationContext).also { instance = it }
            }
    }
}
