package com.example.update

import java.io.File
import java.io.FileInputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

/**
 * Pure-JVM security, integrity, compatibility, and metadata parsing logic for GOLD EDGE updates.
 * Kept free of Android framework dependencies so every rule is verified by local JVM unit tests.
 */
object UpdateSecurityVerifier {
    const val EXPECTED_PACKAGE_NAME = "com.aistudio.goldedge.vxkrmn"
    const val DEFAULT_REPO_OWNER = "sisodiyarajput9691-lgtm"
    const val DEFAULT_REPO_NAME = "gold-backtesting-app"
    const val DEFAULT_RELEASES_API_URL =
        "https://api.github.com/repos/$DEFAULT_REPO_OWNER/$DEFAULT_REPO_NAME/releases/latest"
    const val METADATA_ASSET_NAME = "update-metadata.json"

    /**
     * Read-only SHA-256 fingerprint of this repository's verified debug.keystore.base64
     * used strictly as a comparison candidate (never used to generate or replace a key).
     */
    const val VERIFIED_DEBUG_CERT_SHA256 =
        "A013EFB06760C8106E339599394060B1AEF2DCD4477A9E0D808156040AAD5175"

    enum class SigningCertMatchStatus {
        MATCH,
        MISMATCH,
        UNKNOWN,
    }

    data class SigningCertDiagnostic(
        val status: SigningCertMatchStatus,
        val installedCertSha256: String,
        val candidateCertSha256: String,
        val candidateSourceLabel: String,
        val summary: String,
    )

    /**
     * Compares the currently installed app's signing certificate SHA-256 (from Android PackageManager)
     * against the highest-priority candidate APK certificate:
     * 1. Downloaded APK archive certificate (if inspected)
     * 2. Release metadata pinned certificate (if available)
     * 3. Verified repository debug.keystore.base64 certificate (default read-only reference)
     */
    fun evaluateSigningCertDiagnostic(
        installedCertSha256s: Set<String>,
        archiveCertSha256s: Set<String> = emptySet(),
        metadataCertSha256: String = "",
        defaultCandidateCertSha256: String = VERIFIED_DEBUG_CERT_SHA256,
    ): SigningCertDiagnostic {
        val normInstalled = installedCertSha256s
            .map(::normalizeHexFingerprint)
            .filter { it.isNotEmpty() }
            .toSet()
        val normArchive = archiveCertSha256s
            .map(::normalizeHexFingerprint)
            .filter { it.isNotEmpty() }
            .toSet()
        val normMetadata = normalizeHexFingerprint(metadataCertSha256)
        val normDefault = normalizeHexFingerprint(defaultCandidateCertSha256)

        val (candidateSet, candidateDisplay, sourceLabel) = when {
            normArchive.isNotEmpty() -> Triple(normArchive, normArchive.first(), "Downloaded APK")
            isValidSha256Hex(normMetadata) -> Triple(setOf(normMetadata), normMetadata, "Release Metadata")
            else -> Triple(setOf(normDefault), normDefault, "Verified Debug Key")
        }

        val installedDisplay = normInstalled.firstOrNull().orEmpty()
        if (normInstalled.isEmpty()) {
            return SigningCertDiagnostic(
                status = SigningCertMatchStatus.UNKNOWN,
                installedCertSha256 = "",
                candidateCertSha256 = candidateDisplay,
                candidateSourceLabel = sourceLabel,
                summary = "Could not read this installed app's signing certificate from Android PackageManager.",
            )
        }

        val matched = normInstalled.intersect(candidateSet).isNotEmpty()
        return if (matched) {
            SigningCertDiagnostic(
                status = SigningCertMatchStatus.MATCH,
                installedCertSha256 = installedDisplay,
                candidateCertSha256 = candidateDisplay,
                candidateSourceLabel = sourceLabel,
                summary = "Compatible for direct in-place updates using this exact signing certificate. Your trades and settings will stay intact.",
            )
        } else {
            SigningCertDiagnostic(
                status = SigningCertMatchStatus.MISMATCH,
                installedCertSha256 = installedDisplay,
                candidateCertSha256 = candidateDisplay,
                candidateSourceLabel = sourceLabel,
                summary = "Certificates do NOT match. An APK signed with this candidate key cannot update your installed app in-place. Do NOT uninstall GOLD EDGE — your existing data is safe.",
            )
        }
    }

    val ALLOWED_UPDATE_HOSTS: Set<String> = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "codeload.github.com",
    )

    private const val MIN_EXTRA_STORAGE_BYTES = 32L * 1024L * 1024L // 32 MB buffer

    /**
     * Rejects non-HTTPS schemes, embedded credentials, non-allowlisted hosts, and malformed URLs.
     * Localhost HTTP is permitted only when explicitly enabled for isolated unit tests.
     */
    fun isAllowedUpdateUrl(
        urlString: String,
        allowLocalhostForTest: Boolean = false,
    ): Boolean {
        if (urlString.isBlank()) return false
        val uri = try {
            URI(urlString.trim())
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (uri.userInfo != null) return false

        if (allowLocalhostForTest && scheme == "http" && (host == "127.0.0.1" || host == "localhost")) {
            return true
        }
        if (scheme != "https") return false
        return host in ALLOWED_UPDATE_HOSTS
    }

    /**
     * Confines update file operations strictly to the private updates directory.
     */
    fun resolveConfinedUpdateFile(baseDir: File, fileName: String): File {
        require(fileName.isNotBlank()) { "Update filename must not be empty." }
        require(!fileName.contains('\u0000')) { "Invalid character in update filename." }
        require(!fileName.contains('/') && !fileName.contains('\\') && !fileName.contains("..")) {
            "Update filename must not contain path separators or traversal segments."
        }
        require(fileName.endsWith(".apk") || fileName.endsWith(".apk.part")) {
            "Update filename must end with .apk or .apk.part."
        }

        val canonicalBase = baseDir.canonicalFile
        val target = File(canonicalBase, fileName).canonicalFile
        val basePrefix = canonicalBase.path.trimEnd(File.separatorChar) + File.separator
        require(target.path.startsWith(basePrefix)) {
            "Update file path escaped the private updates directory."
        }
        return target
    }

    fun normalizeHexFingerprint(value: String): String =
        value.replace(":", "")
            .replace(" ", "")
            .replace("-", "")
            .trim()
            .uppercase(Locale.ROOT)

    fun formatFingerprintWithColons(rawHex: String): String {
        val norm = normalizeHexFingerprint(rawHex)
        return norm.chunked(2).joinToString(":")
    }

    fun constantTimeEqualsIgnoreCase(a: String, b: String): Boolean {
        val normA = normalizeHexFingerprint(a)
        val normB = normalizeHexFingerprint(b)
        if (normA.isEmpty() || normA.length != normB.length) return false
        var diff = 0
        for (i in normA.indices) {
            diff = diff or (normA[i].code xor normB[i].code)
        }
        return diff == 0
    }

    fun isValidSha256Hex(value: String): Boolean {
        val norm = normalizeHexFingerprint(value)
        return norm.length == 64 && norm.all { it in '0'..'9' || it in 'A'..'F' }
    }

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02X".format(it) }
    }

    fun isNewerStableVersion(
        remoteVersionCode: Int,
        installedVersionCode: Int,
        isPrerelease: Boolean,
    ): Boolean = !isPrerelease && remoteVersionCode > installedVersionCode

    fun hasSufficientStorage(availableBytes: Long, apkSizeBytes: Long): Boolean {
        if (availableBytes <= 0L) return false
        val safeApkSize = apkSizeBytes.coerceAtLeast(1024L)
        val requiredBytes = maxOf(safeApkSize * 2L, safeApkSize + MIN_EXTRA_STORAGE_BYTES)
        return availableBytes >= requiredBytes
    }

    fun requiredStorageBytes(apkSizeBytes: Long): Long {
        val safeApkSize = apkSizeBytes.coerceAtLeast(1024L)
        return maxOf(safeApkSize * 2L, safeApkSize + MIN_EXTRA_STORAGE_BYTES)
    }

    /**
     * Verifies SHA-256 checksum, package name, versionCode increase, minSdk compatibility,
     * and signing certificate match before allowing Android's installer to run.
     */
    fun verifyCompatibility(
        installedPackageName: String,
        installedVersionCode: Int,
        installedCertSha256s: Set<String>,
        expectedSha256: String,
        computedSha256: String,
        expectedPackageName: String = EXPECTED_PACKAGE_NAME,
        expectedCertSha256: String = "",
        archivePackageName: String,
        archiveVersionCode: Int,
        archiveVersionName: String,
        archiveMinSdk: Int,
        archiveCertSha256s: Set<String>,
        deviceSdkInt: Int,
    ): ApkVerificationResult {
        val normExpectedSha = normalizeHexFingerprint(expectedSha256)
        val normComputedSha = normalizeHexFingerprint(computedSha256)
        val shaMatched = isValidSha256Hex(normExpectedSha) &&
            isValidSha256Hex(normComputedSha) &&
            constantTimeEqualsIgnoreCase(normExpectedSha, normComputedSha)

        if (!shaMatched) {
            return ApkVerificationResult(
                isValid = false,
                sha256Matched = false,
                computedSha256 = normComputedSha,
                archivePackageName = archivePackageName,
                archiveVersionCode = archiveVersionCode,
                archiveVersionName = archiveVersionName,
                archiveMinSdk = archiveMinSdk,
                archiveCertSha256s = archiveCertSha256s,
                failureReason = "Downloaded APK failed SHA-256 integrity verification (file may be corrupted or tampered with). Update blocked; your data is safe.",
            )
        }

        val packageMatched = archivePackageName == expectedPackageName &&
            archivePackageName == installedPackageName
        if (!packageMatched) {
            return ApkVerificationResult(
                isValid = false,
                sha256Matched = true,
                packageMatched = false,
                computedSha256 = normComputedSha,
                archivePackageName = archivePackageName,
                archiveVersionCode = archiveVersionCode,
                archiveVersionName = archiveVersionName,
                archiveMinSdk = archiveMinSdk,
                archiveCertSha256s = archiveCertSha256s,
                failureReason = "Package name mismatch (expected $expectedPackageName, got ${archivePackageName.ifBlank { "unknown" }}). Update blocked so your existing app stays safe.",
            )
        }

        val versionIncreased = archiveVersionCode > installedVersionCode
        if (!versionIncreased) {
            return ApkVerificationResult(
                isValid = false,
                sha256Matched = true,
                packageMatched = true,
                versionIncreased = false,
                computedSha256 = normComputedSha,
                archivePackageName = archivePackageName,
                archiveVersionCode = archiveVersionCode,
                archiveVersionName = archiveVersionName,
                archiveMinSdk = archiveMinSdk,
                archiveCertSha256s = archiveCertSha256s,
                failureReason = "Downloaded APK version ($archiveVersionCode) is not newer than your installed version ($installedVersionCode). Downgrades are blocked.",
            )
        }

        val minSdkSupported = archiveMinSdk <= 0 || deviceSdkInt >= archiveMinSdk
        if (!minSdkSupported) {
            return ApkVerificationResult(
                isValid = false,
                sha256Matched = true,
                packageMatched = true,
                versionIncreased = true,
                minSdkSupported = false,
                computedSha256 = normComputedSha,
                archivePackageName = archivePackageName,
                archiveVersionCode = archiveVersionCode,
                archiveVersionName = archiveVersionName,
                archiveMinSdk = archiveMinSdk,
                archiveCertSha256s = archiveCertSha256s,
                failureReason = "This update requires Android API $archiveMinSdk or newer, but your device runs API $deviceSdkInt.",
            )
        }

        val normInstalledCerts = installedCertSha256s.map(::normalizeHexFingerprint).filter { it.isNotEmpty() }.toSet()
        val normArchiveCerts = archiveCertSha256s.map(::normalizeHexFingerprint).filter { it.isNotEmpty() }.toSet()
        val normPinnedCert = normalizeHexFingerprint(expectedCertSha256)

        val certPresent = normInstalledCerts.isNotEmpty() && normArchiveCerts.isNotEmpty()
        val matchesInstalled = certPresent && normInstalledCerts.intersect(normArchiveCerts).isNotEmpty()
        val matchesPinned = normPinnedCert.isEmpty() || normArchiveCerts.contains(normPinnedCert)
        val signatureMatched = matchesInstalled && matchesPinned

        if (!signatureMatched) {
            val installedShort = normInstalledCerts.firstOrNull()?.take(12) ?: "unavailable"
            val archiveShort = normArchiveCerts.firstOrNull()?.take(12) ?: "missing"
            val reason = when {
                normArchiveCerts.isEmpty() ->
                    "Downloaded APK has no readable signing certificate. Update blocked."
                normInstalledCerts.isEmpty() ->
                    "Could not read the currently installed app's signing certificate to verify an in-place upgrade."
                !matchesInstalled ->
                    "Signing certificate mismatch! Installed key starts with $installedShort…, downloaded APK starts with $archiveShort…. Android only allows in-place updates signed with the exact same key. Do NOT uninstall GOLD EDGE — your existing trades and settings remain completely intact."
                else ->
                    "Downloaded APK signing certificate does not match the release metadata fingerprint. Update blocked."
            }
            return ApkVerificationResult(
                isValid = false,
                sha256Matched = true,
                packageMatched = true,
                versionIncreased = true,
                minSdkSupported = true,
                signatureMatched = false,
                computedSha256 = normComputedSha,
                archivePackageName = archivePackageName,
                archiveVersionCode = archiveVersionCode,
                archiveVersionName = archiveVersionName,
                archiveMinSdk = archiveMinSdk,
                archiveCertSha256s = normArchiveCerts,
                isSignatureMismatch = true,
                failureReason = reason,
            )
        }

        return ApkVerificationResult(
            isValid = true,
            sha256Matched = true,
            packageMatched = true,
            signatureMatched = true,
            versionIncreased = true,
            minSdkSupported = true,
            computedSha256 = normComputedSha,
            archivePackageName = archivePackageName,
            archiveVersionCode = archiveVersionCode,
            archiveVersionName = archiveVersionName,
            archiveMinSdk = archiveMinSdk,
            archiveCertSha256s = normArchiveCerts,
            isSignatureMismatch = false,
            failureReason = null,
        )
    }

    /**
     * Parses a published update-metadata.json document generated by the release workflow.
     */
    fun parseUpdateMetadataJson(
        json: String,
        allowLocalhostForTest: Boolean = false,
    ): Result<UpdateMetadata> = runCatching {
        val root = MinimalJsonParser.parseObject(json)
        val packageName = root.optString("packageName").ifBlank { EXPECTED_PACKAGE_NAME }
        val versionCode = root.optInt("versionCode")
            ?: error("Release metadata is missing a valid integer versionCode.")
        val versionName = root.optString("versionName").ifBlank { versionCode.toString() }
        val tagName = root.optString("tagName").ifBlank { "v$versionName" }
        val releaseNotes = root.optString("releaseNotes").ifBlank { "Bug fixes and improvements." }
        val apkDownloadUrl = root.optString("apkDownloadUrl").trim()
        require(isAllowedUpdateUrl(apkDownloadUrl, allowLocalhostForTest)) {
            "Release APK download URL is missing or uses an unapproved host/protocol."
        }
        val sha256 = normalizeHexFingerprint(root.optString("sha256"))
        require(isValidSha256Hex(sha256)) {
            "Release metadata is missing a valid 64-character SHA-256 checksum."
        }
        val apkSizeBytes = root.optLong("apkSizeBytes") ?: 0L
        val minSdk = root.optInt("minSdk") ?: 24
        val certSha256 = normalizeHexFingerprint(root.optString("signingCertSha256"))
        val isPrerelease = root.optBoolean("prerelease") ?: false
        val publishedAt = root.optString("publishedAt")

        UpdateMetadata(
            versionCode = versionCode,
            versionName = versionName,
            tagName = tagName,
            releaseNotes = releaseNotes,
            apkDownloadUrl = apkDownloadUrl,
            apkSizeBytes = apkSizeBytes,
            sha256 = sha256,
            minSdk = minSdk,
            expectedPackageName = packageName,
            expectedCertSha256 = certSha256,
            isPrerelease = isPrerelease,
            publishedAt = publishedAt,
            metadataSource = METADATA_ASSET_NAME,
        )
    }

    /**
     * Parses a GitHub Releases API JSON payload (`/releases/latest`) and returns either the
     * URL of the dedicated `update-metadata.json` asset or a fallback `UpdateMetadata`
     * when a release includes an `.apk` asset with a `sha256:` digest.
     */
    sealed interface GitHubReleaseParseResult {
        data class MetadataAsset(
            val metadataUrl: String,
            val tagName: String,
            val releaseNotes: String,
            val isPrerelease: Boolean,
            val publishedAt: String,
        ) : GitHubReleaseParseResult

        data class DirectApk(val metadata: UpdateMetadata) : GitHubReleaseParseResult
        data class IgnoredPrerelease(val tagName: String) : GitHubReleaseParseResult
        data class Incomplete(val reason: String) : GitHubReleaseParseResult
    }

    fun parseGitHubReleaseJson(
        json: String,
        allowLocalhostForTest: Boolean = false,
    ): GitHubReleaseParseResult {
        return try {
            val root = MinimalJsonParser.parseObject(json)
            val tagName = root.optString("tag_name")
            val isPrerelease = root.optBoolean("prerelease") ?: false
            val isDraft = root.optBoolean("draft") ?: false
            val releaseNotes = root.optString("body").ifBlank { "No release notes provided." }
            val publishedAt = root.optString("published_at")

            if (isDraft || isPrerelease) {
                return GitHubReleaseParseResult.IgnoredPrerelease(tagName)
            }

            val assets = root.optArray("assets")
            var metadataAssetUrl = ""
            var apkAssetUrl = ""
            var apkAssetSize = 0L
            var apkDigestSha256 = ""

            for (item in assets) {
                val obj = item as? Map<*, *> ?: continue
                val name = (obj["name"] as? String).orEmpty()
                val downloadUrl = (obj["browser_download_url"] as? String).orEmpty()
                if (name.equals(METADATA_ASSET_NAME, ignoreCase = true) &&
                    isAllowedUpdateUrl(downloadUrl, allowLocalhostForTest)
                ) {
                    metadataAssetUrl = downloadUrl
                } else if (name.endsWith(".apk", ignoreCase = true) &&
                    isAllowedUpdateUrl(downloadUrl, allowLocalhostForTest) &&
                    apkAssetUrl.isBlank()
                ) {
                    apkAssetUrl = downloadUrl
                    apkAssetSize = (obj["size"] as? Number)?.toLong() ?: 0L
                    val digest = (obj["digest"] as? String).orEmpty()
                    if (digest.startsWith("sha256:", ignoreCase = true)) {
                        apkDigestSha256 = normalizeHexFingerprint(digest.substringAfter(":"))
                    }
                }
            }

            if (metadataAssetUrl.isNotBlank()) {
                return GitHubReleaseParseResult.MetadataAsset(
                    metadataUrl = metadataAssetUrl,
                    tagName = tagName,
                    releaseNotes = releaseNotes,
                    isPrerelease = false,
                    publishedAt = publishedAt,
                )
            }

            if (apkAssetUrl.isBlank()) {
                return GitHubReleaseParseResult.Incomplete(
                    "Latest GitHub release ($tagName) does not include an APK or $METADATA_ASSET_NAME asset.",
                )
            }
            if (!isValidSha256Hex(apkDigestSha256)) {
                return GitHubReleaseParseResult.Incomplete(
                    "Latest GitHub release ($tagName) is missing $METADATA_ASSET_NAME and a verified SHA-256 digest. Unverified APKs cannot be installed.",
                )
            }
            val parsedCode = parseVersionCodeFromTag(tagName)
                ?: return GitHubReleaseParseResult.Incomplete(
                    "Latest GitHub release ($tagName) does not specify a numeric versionCode.",
                )

            GitHubReleaseParseResult.DirectApk(
                UpdateMetadata(
                    versionCode = parsedCode,
                    versionName = tagName.removePrefix("v").removePrefix("V").ifBlank { parsedCode.toString() },
                    tagName = tagName,
                    releaseNotes = releaseNotes,
                    apkDownloadUrl = apkAssetUrl,
                    apkSizeBytes = apkAssetSize,
                    sha256 = apkDigestSha256,
                    isPrerelease = false,
                    publishedAt = publishedAt,
                    metadataSource = "GitHub Release Asset",
                ),
            )
        } catch (e: Exception) {
            GitHubReleaseParseResult.Incomplete(
                "Could not parse release response: ${e.message ?: "invalid JSON"}",
            )
        }
    }

    /**
     * Parses a versionCode from tags such as `v5`, `v5.0-vc5`, or `v4.1+7` only when unambiguous.
     */
    fun parseVersionCodeFromTag(tagName: String): Int? {
        val vcMatch = Regex("(?:vc|build|code)[-_]?(\\d+)", RegexOption.IGNORE_CASE).find(tagName)
        if (vcMatch != null) return vcMatch.groupValues[1].toIntOrNull()
        val plusMatch = Regex("\\+(\\d+)$").find(tagName.trim())
        if (plusMatch != null) return plusMatch.groupValues[1].toIntOrNull()
        return null
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
            else -> "$bytes B"
        }
    }

    private fun Map<String, Any?>.optString(key: String): String =
        (this[key] as? String)?.trim().orEmpty()

    private fun Map<String, Any?>.optInt(key: String): Int? =
        (this[key] as? Number)?.toInt()

    private fun Map<String, Any?>.optLong(key: String): Long? =
        (this[key] as? Number)?.toLong()

    private fun Map<String, Any?>.optBoolean(key: String): Boolean? =
        this[key] as? Boolean

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.optArray(key: String): List<Any?> =
        (this[key] as? List<Any?>).orEmpty()
}

/**
 * Lightweight, zero-dependency recursive-descent JSON parser so update metadata parsing works
 * identically on Android runtime and pure-JVM unit tests (avoiding stubbed org.json classes).
 */
internal class MinimalJsonParser private constructor(private val input: String) {
    private var index = 0

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun parseObject(json: String): Map<String, Any?> {
            val parser = MinimalJsonParser(json)
            parser.skipWhitespace()
            val value = parser.parseValue()
            parser.skipWhitespace()
            require(parser.index == parser.input.length) { "Unexpected trailing characters in JSON." }
            return value as? Map<String, Any?> ?: error("JSON root must be an object.")
        }
    }

    private fun parseValue(): Any? {
        skipWhitespace()
        require(index < input.length) { "Unexpected end of JSON input." }
        return when (input[index]) {
            '{' -> parseObjectInternal()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> error("Unexpected token '${input[index]}' at index $index.")
        }
    }

    private fun parseObjectInternal(): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        index++ // '{'
        skipWhitespace()
        if (peek() == '}') {
            index++
            return result
        }
        while (true) {
            skipWhitespace()
            require(peek() == '"') { "Expected string key at index $index." }
            val key = parseString()
            skipWhitespace()
            require(peek() == ':') { "Expected ':' after key '$key' at index $index." }
            index++
            val value = parseValue()
            result[key] = value
            skipWhitespace()
            when (peek()) {
                ',' -> index++
                '}' -> {
                    index++
                    return result
                }
                else -> error("Expected ',' or '}' in object at index $index.")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        val result = ArrayList<Any?>()
        index++ // '['
        skipWhitespace()
        if (peek() == ']') {
            index++
            return result
        }
        while (true) {
            result.add(parseValue())
            skipWhitespace()
            when (peek()) {
                ',' -> index++
                ']' -> {
                    index++
                    return result
                }
                else -> error("Expected ',' or ']' in array at index $index.")
            }
        }
    }

    private fun parseString(): String {
        index++ // opening '"'
        val sb = StringBuilder()
        while (index < input.length) {
            val ch = input[index++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    require(index < input.length) { "Unterminated escape sequence." }
                    val esc = input[index++]
                    when (esc) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            require(index + 4 <= input.length) { "Invalid unicode escape." }
                            val hex = input.substring(index, index + 4)
                            index += 4
                            sb.append(hex.toInt(16).toChar())
                        }
                        else -> error("Invalid escape '\\$esc'.")
                    }
                }
                else -> sb.append(ch)
            }
        }
        error("Unterminated JSON string.")
    }

    private fun parseLiteral(literal: String, value: Any?): Any? {
        require(input.startsWith(literal, index)) { "Expected '$literal' at index $index." }
        index += literal.length
        return value
    }

    private fun parseNumber(): Number {
        val start = index
        if (peek() == '-') index++
        while (index < input.length && input[index] in '0'..'9') index++
        var isFloat = false
        if (peek() == '.') {
            isFloat = true
            index++
            while (index < input.length && input[index] in '0'..'9') index++
        }
        if (peek() == 'e' || peek() == 'E') {
            isFloat = true
            index++
            if (peek() == '+' || peek() == '-') index++
            while (index < input.length && input[index] in '0'..'9') index++
        }
        val raw = input.substring(start, index)
        return if (isFloat) raw.toDouble() else raw.toLong()
    }

    private fun skipWhitespace() {
        while (index < input.length && input[index].isWhitespace()) index++
    }

    private fun peek(): Char? = if (index < input.length) input[index] else null
}
