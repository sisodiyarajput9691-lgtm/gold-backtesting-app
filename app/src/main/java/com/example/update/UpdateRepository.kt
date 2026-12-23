package com.example.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import com.example.BuildConfig
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Handles HTTPS release metadata fetching, resumable streaming APK downloads,
 * SHA-256 verification, and Android PackageManager signature/compatibility inspection.
 */
class UpdateRepository(
    private val context: Context? = null,
    private val allowLocalhostForTest: Boolean = false,
) {
    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val MAX_REDIRECTS = 5
        const val MAX_METADATA_BYTES = 1024 * 1024 // 1 MB safety cap
        const val DOWNLOAD_BUFFER_BYTES = 16 * 1024
        const val UPDATES_DIR_NAME = "updates"
    }

    private val updatesDir: File by lazy {
        val base = context?.filesDir ?: File(System.getProperty("java.io.tmpdir"), "gold_edge_updates")
        File(base, UPDATES_DIR_NAME).apply { mkdirs() }
    }

    /**
     * Reads the currently installed package metadata and signing certificate SHA-256 fingerprints.
     */
    fun getInstalledAppInfo(): InstalledAppInfo {
        val ctx = context ?: return InstalledAppInfo(
            packageName = BuildConfig.APPLICATION_ID,
            versionCode = BuildConfig.VERSION_CODE,
            versionName = BuildConfig.VERSION_NAME,
            certSha256s = emptySet(),
            deviceSdkInt = Build.VERSION.SDK_INT,
        )
        val pm = ctx.packageManager
        val pkgName = ctx.packageName
        val info = getPackageInfoCompat(pm, pkgName)
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
        val certs = extractCertSha256s(info)
        return InstalledAppInfo(
            packageName = pkgName,
            versionCode = versionCode,
            versionName = info.versionName ?: BuildConfig.VERSION_NAME,
            certSha256s = certs,
            deviceSdkInt = Build.VERSION.SDK_INT,
        )
    }

    /**
     * Fetches the latest release metadata from the controlled GitHub Releases endpoint.
     */
    suspend fun fetchLatestReleaseMetadata(
        endpointUrl: String = UpdateSecurityVerifier.DEFAULT_RELEASES_API_URL,
    ): Result<UpdateMetadata?> = withContext(Dispatchers.IO) {
        runCatching {
            val responseBody = fetchTextWithValidatedRedirects(
                urlString = endpointUrl,
                acceptHeader = "application/vnd.github+json",
            )
            when (val parsed = UpdateSecurityVerifier.parseGitHubReleaseJson(responseBody, allowLocalhostForTest)) {
                is UpdateSecurityVerifier.GitHubReleaseParseResult.MetadataAsset -> {
                    val metaJson = fetchTextWithValidatedRedirects(
                        urlString = parsed.metadataUrl,
                        acceptHeader = "application/json",
                    )
                    UpdateSecurityVerifier.parseUpdateMetadataJson(metaJson, allowLocalhostForTest)
                        .getOrThrow()
                }
                is UpdateSecurityVerifier.GitHubReleaseParseResult.DirectApk -> parsed.metadata
                is UpdateSecurityVerifier.GitHubReleaseParseResult.IgnoredPrerelease -> null
                is UpdateSecurityVerifier.GitHubReleaseParseResult.Incomplete ->
                    throw IOException(parsed.reason)
            }
        }
    }

    /**
     * Streams an APK into the app-private updates directory, supporting Range resume for
     * interrupted downloads and verifying SHA-256 before moving into its final filename.
     */
    suspend fun downloadApk(
        metadata: UpdateMetadata,
        targetDirOverride: File? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(UpdateSecurityVerifier.isAllowedUpdateUrl(metadata.apkDownloadUrl, allowLocalhostForTest)) {
                "Download blocked: unapproved URL scheme or host."
            }
            require(UpdateSecurityVerifier.isValidSha256Hex(metadata.sha256)) {
                "Download blocked: release metadata is missing a valid SHA-256 checksum."
            }

            val baseDir = (targetDirOverride ?: updatesDir).apply { mkdirs() }
            val finalFile = UpdateSecurityVerifier.resolveConfinedUpdateFile(
                baseDir = baseDir,
                fileName = "gold-edge-update-${metadata.versionCode}.apk",
            )
            val partFile = UpdateSecurityVerifier.resolveConfinedUpdateFile(
                baseDir = baseDir,
                fileName = "gold-edge-update-${metadata.versionCode}.apk.part",
            )

            // If a previously completed file already matches SHA-256, reuse it cleanly.
            if (finalFile.exists() && finalFile.length() > 0L) {
                val existingSha = UpdateSecurityVerifier.computeFileSha256(finalFile)
                if (UpdateSecurityVerifier.constantTimeEqualsIgnoreCase(existingSha, metadata.sha256)) {
                    onProgress(finalFile.length(), finalFile.length())
                    return@runCatching finalFile
                }
                finalFile.delete()
            }

            // Verify available free storage before writing.
            val availableBytes = queryAvailableBytes(baseDir)
            if (availableBytes > 0L && !UpdateSecurityVerifier.hasSufficientStorage(availableBytes, metadata.apkSizeBytes)) {
                val needed = UpdateSecurityVerifier.formatBytes(
                    UpdateSecurityVerifier.requiredStorageBytes(metadata.apkSizeBytes),
                )
                val free = UpdateSecurityVerifier.formatBytes(availableBytes)
                throw IOException("Insufficient storage space ($free free, $needed required to download and install safely). Your data is untouched.")
            }

            val existingPartBytes = if (partFile.exists()) partFile.length() else 0L
            val conn = openValidatedConnection(
                urlString = metadata.apkDownloadUrl,
                acceptHeader = "application/vnd.android.package-archive, application/octet-stream, */*",
                rangeStartByte = existingPartBytes.takeIf { it > 0L },
            )
            try {
                val status = conn.responseCode
                val resuming = status == HttpURLConnection.HTTP_PARTIAL && existingPartBytes > 0L
                val restarting = status == HttpURLConnection.HTTP_OK
                if (!resuming && !restarting) {
                    if (status == 416) {
                        // Range not satisfiable — clear stale partial file and fail cleanly for retry.
                        partFile.delete()
                        throw IOException("Previous partial download could not be resumed. Tap Retry Download to start fresh.")
                    }
                    throw IOException("Download server returned HTTP $status.")
                }

                val contentLength = conn.contentLengthLong.coerceAtLeast(0L)
                val totalExpectedBytes = when {
                    resuming && contentLength > 0L -> existingPartBytes + contentLength
                    metadata.apkSizeBytes > 0L -> metadata.apkSizeBytes
                    else -> contentLength
                }

                var downloaded = if (resuming) existingPartBytes else 0L
                onProgress(downloaded, totalExpectedBytes)

                BufferedInputStream(conn.inputStream, DOWNLOAD_BUFFER_BYTES).use { input ->
                    FileOutputStream(partFile, resuming).use { output ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, totalExpectedBytes.coerceAtLeast(downloaded))
                        }
                        output.fd.sync()
                    }
                }

                // Double-check download length if server declared one.
                if (metadata.apkSizeBytes > 0L && partFile.length() != metadata.apkSizeBytes) {
                    throw IOException(
                        "Download interrupted (${UpdateSecurityVerifier.formatBytes(partFile.length())} of ${UpdateSecurityVerifier.formatBytes(metadata.apkSizeBytes)} received). Tap Retry Download to resume.",
                    )
                }

                val computedSha = UpdateSecurityVerifier.computeFileSha256(partFile)
                if (!UpdateSecurityVerifier.constantTimeEqualsIgnoreCase(computedSha, metadata.sha256)) {
                    partFile.delete()
                    throw IOException(
                        "Downloaded APK failed SHA-256 verification and was removed for your safety. Tap Retry Download to try again.",
                    )
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                finalFile
            } finally {
                conn.disconnect()
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
        }
    }

    /**
     * Reads archive APK package name, version, minSdk, and signing certificates using Android
     * PackageManager and runs all compatibility checks against the currently installed app.
     */
    suspend fun verifyDownloadedApk(
        apkFile: File,
        metadata: UpdateMetadata,
        installed: InstalledAppInfo,
    ): ApkVerificationResult = withContext(Dispatchers.IO) {
        val ctx = context ?: return@withContext ApkVerificationResult(
            isValid = false,
            failureReason = "Android context unavailable for APK certificate verification.",
        )
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return@withContext ApkVerificationResult(
                isValid = false,
                failureReason = "Downloaded APK file is missing or empty.",
            )
        }
        val computedSha = try {
            UpdateSecurityVerifier.computeFileSha256(apkFile)
        } catch (e: Exception) {
            return@withContext ApkVerificationResult(
                isValid = false,
                failureReason = "Could not calculate APK SHA-256 checksum: ${e.message}",
            )
        }

        val archiveInfo = getArchiveInfoCompat(ctx.packageManager, apkFile.absolutePath)
            ?: return@withContext ApkVerificationResult(
                isValid = false,
                sha256Matched = UpdateSecurityVerifier.constantTimeEqualsIgnoreCase(computedSha, metadata.sha256),
                computedSha256 = computedSha,
                failureReason = "Downloaded file is not a valid Android APK package.",
            )

        val archiveVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.versionCode
        }
        val archiveMinSdk = archiveInfo.applicationInfo?.minSdkVersion ?: metadata.minSdk
        val archiveCerts = extractCertSha256s(archiveInfo)

        UpdateSecurityVerifier.verifyCompatibility(
            installedPackageName = installed.packageName,
            installedVersionCode = installed.versionCode,
            installedCertSha256s = installed.certSha256s,
            expectedSha256 = metadata.sha256,
            computedSha256 = computedSha,
            expectedPackageName = metadata.expectedPackageName,
            expectedCertSha256 = metadata.expectedCertSha256,
            archivePackageName = archiveInfo.packageName.orEmpty(),
            archiveVersionCode = archiveVersionCode,
            archiveVersionName = archiveInfo.versionName.orEmpty(),
            archiveMinSdk = archiveMinSdk,
            archiveCertSha256s = archiveCerts,
            deviceSdkInt = installed.deviceSdkInt,
        )
    }

    /**
     * Deletes only update cache files inside the private updates directory.
     * Never touches Room database, DataStore preferences, screenshots, or backups.
     */
    fun cleanupStaleFiles(keepVersionCode: Int? = null) {
        val keepName = keepVersionCode?.let { "gold-edge-update-$it.apk" }
        updatesDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name != keepName) {
                file.delete()
            }
        }
    }

    fun deleteFileSafely(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path).canonicalFile
            val base = updatesDir.canonicalFile.path.trimEnd(File.separatorChar) + File.separator
            if (file.path.startsWith(base) && file.exists()) {
                file.delete()
            }
        }
    }

    private fun fetchTextWithValidatedRedirects(
        urlString: String,
        acceptHeader: String,
    ): String {
        val conn = openValidatedConnection(urlString, acceptHeader, rangeStartByte = null)
        return try {
            val status = conn.responseCode
            if (status !in 200..299) {
                val hint = if (status == 404) {
                    "No published GitHub Release found yet."
                } else {
                    "Update server returned HTTP $status."
                }
                throw IOException(hint)
            }
            val bytes = conn.inputStream.use { input ->
                val out = ArrayList<Byte>()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    total += read
                    if (total > MAX_METADATA_BYTES) {
                        throw IOException("Release metadata exceeded maximum allowed size.")
                    }
                    for (i in 0 until read) out.add(buffer[i])
                }
                out.toByteArray()
            }
            String(bytes, Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    private fun openValidatedConnection(
        urlString: String,
        acceptHeader: String,
        rangeStartByte: Long?,
    ): HttpURLConnection {
        var currentUrl = urlString
        var redirects = 0
        while (true) {
            if (!UpdateSecurityVerifier.isAllowedUpdateUrl(currentUrl, allowLocalhostForTest)) {
                throw SecurityException("Blocked update redirect to unapproved host or non-HTTPS URL.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", "GOLD-EDGE-Android/${BuildConfig.VERSION_NAME}")
                if (rangeStartByte != null && rangeStartByte > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStartByte-")
                }
            }
            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Update server sent a redirect without a target URL.")
                }
                redirects++
                if (redirects > MAX_REDIRECTS) {
                    throw IOException("Too many redirects while contacting update server.")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            return conn
        }
    }

    private fun queryAvailableBytes(dir: File): Long = runCatching {
        StatFs(dir.absolutePath).availableBytes
    }.getOrDefault(dir.usableSpace)

    private fun getPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }
    }

    private fun getArchiveInfoCompat(pm: PackageManager, apkPath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkPath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }
    }

    private fun extractCertSha256s(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo == null) {
                emptyArray()
            } else if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures ?: emptyArray()
        }
        return signatures.mapNotNull { sig ->
            runCatching {
                val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                digest.joinToString("") { "%02X".format(it) }
            }.getOrNull()
        }.toSet()
    }
}
