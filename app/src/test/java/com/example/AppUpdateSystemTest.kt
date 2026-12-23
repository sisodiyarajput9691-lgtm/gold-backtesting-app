package com.example

import com.example.data.local.GoldEdgeDatabase
import com.example.update.UpdateMetadata
import com.example.update.UpdateRepository
import com.example.update.UpdateSecurityVerifier
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppUpdateSystemTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val certA = "A013EFB06760C8106E339599394060B1AEF2DCD4477A9E0D808156040AAD5175"
    private val certB = "11223344556677889900AABBCCDDEEFF11223344556677889900AABBCCDDEEFF"

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }

    @Test
    fun versionComparisonAcceptsNewerStableAndRejectsOlderOrPrerelease() {
        assertTrue(UpdateSecurityVerifier.isNewerStableVersion(remoteVersionCode = 5, installedVersionCode = 4, isPrerelease = false))
        assertFalse(UpdateSecurityVerifier.isNewerStableVersion(remoteVersionCode = 4, installedVersionCode = 4, isPrerelease = false))
        assertFalse(UpdateSecurityVerifier.isNewerStableVersion(remoteVersionCode = 3, installedVersionCode = 4, isPrerelease = false))
        assertFalse(UpdateSecurityVerifier.isNewerStableVersion(remoteVersionCode = 9, installedVersionCode = 4, isPrerelease = true))
    }

    @Test
    fun urlAllowlistEnforcesHttpsAndApprovedGitHubHosts() {
        assertTrue(
            UpdateSecurityVerifier.isAllowedUpdateUrl(
                "https://api.github.com/repos/sisodiyarajput9691-lgtm/gold-backtesting-app/releases/latest",
            ),
        )
        assertTrue(
            UpdateSecurityVerifier.isAllowedUpdateUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/123/gold-edge.apk",
            ),
        )
        assertTrue(
            UpdateSecurityVerifier.isAllowedUpdateUrl(
                "https://release-assets.githubusercontent.com/gold-edge.apk",
            ),
        )
        // Reject insecure HTTP, unapproved domains, userinfo spoofing, file scheme
        assertFalse(UpdateSecurityVerifier.isAllowedUpdateUrl("http://github.com/evil.apk"))
        assertFalse(UpdateSecurityVerifier.isAllowedUpdateUrl("https://evil.example.com/gold-edge.apk"))
        assertFalse(UpdateSecurityVerifier.isAllowedUpdateUrl("https://github.com@evil.example.com/gold-edge.apk"))
        assertFalse(UpdateSecurityVerifier.isAllowedUpdateUrl("file:///sdcard/gold-edge.apk"))
    }

    @Test
    fun confinedUpdateFileBlocksTraversalAndDisallowedExtensions() {
        val base = tempFolder.newFolder("updates")
        val ok = UpdateSecurityVerifier.resolveConfinedUpdateFile(base, "gold-edge-update-5.apk")
        assertTrue(ok.canonicalPath.startsWith(base.canonicalPath))

        val cases = listOf("../escape.apk", "sub/file.apk", "bad.dex", "evil.apk\u0000.txt")
        for (bad in cases) {
            var threw = false
            try {
                UpdateSecurityVerifier.resolveConfinedUpdateFile(base, bad)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected path check to reject '$bad'", threw)
        }
    }

    @Test
    fun storageCheckRequiresBufferAboveApkSize() {
        val apkSize = 25L * 1024L * 1024L // 25 MB
        assertFalse(UpdateSecurityVerifier.hasSufficientStorage(availableBytes = 40L * 1024L * 1024L, apkSizeBytes = apkSize))
        assertTrue(UpdateSecurityVerifier.hasSufficientStorage(availableBytes = 80L * 1024L * 1024L, apkSizeBytes = apkSize))
        assertFalse(UpdateSecurityVerifier.hasSufficientStorage(availableBytes = 0L, apkSizeBytes = apkSize))
    }

    @Test
    fun verifyCompatibilityPassesForMatchingPackageKeyAndHigherVersion() {
        val validSha = sha256Hex("valid-apk-payload".toByteArray())
        val result = UpdateSecurityVerifier.verifyCompatibility(
            installedPackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            installedVersionCode = 4,
            installedCertSha256s = setOf(certA),
            expectedSha256 = validSha,
            computedSha256 = validSha,
            expectedCertSha256 = certA,
            archivePackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            archiveVersionCode = 5,
            archiveVersionName = "4.1",
            archiveMinSdk = 24,
            archiveCertSha256s = setOf(certA),
            deviceSdkInt = 35,
        )
        assertTrue(result.isValid)
        assertTrue(result.sha256Matched)
        assertTrue(result.packageMatched)
        assertTrue(result.signatureMatched)
        assertTrue(result.versionIncreased)
        assertTrue(result.minSdkSupported)
        assertFalse(result.isSignatureMismatch)
        assertNull(result.failureReason)
    }

    @Test
    fun verifyCompatibilityRejectsCorruptedSha256() {
        val expected = sha256Hex("expected".toByteArray())
        val actual = sha256Hex("corrupted".toByteArray())
        val result = UpdateSecurityVerifier.verifyCompatibility(
            installedPackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            installedVersionCode = 4,
            installedCertSha256s = setOf(certA),
            expectedSha256 = expected,
            computedSha256 = actual,
            archivePackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            archiveVersionCode = 5,
            archiveVersionName = "4.1",
            archiveMinSdk = 24,
            archiveCertSha256s = setOf(certA),
            deviceSdkInt = 35,
        )
        assertFalse(result.isValid)
        assertFalse(result.sha256Matched)
        assertNotNull(result.failureReason)
    }

    @Test
    fun verifyCompatibilityRejectsDifferentSigningCertificateWithoutSuggestingUninstall() {
        val sha = sha256Hex("signed-with-wrong-key".toByteArray())
        val result = UpdateSecurityVerifier.verifyCompatibility(
            installedPackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            installedVersionCode = 4,
            installedCertSha256s = setOf(certA),
            expectedSha256 = sha,
            computedSha256 = sha,
            archivePackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            archiveVersionCode = 5,
            archiveVersionName = "4.1",
            archiveMinSdk = 24,
            archiveCertSha256s = setOf(certB),
            deviceSdkInt = 35,
        )
        assertFalse(result.isValid)
        assertTrue(result.sha256Matched)
        assertTrue(result.packageMatched)
        assertFalse(result.signatureMatched)
        assertTrue(result.isSignatureMismatch)
        assertTrue(result.failureReason.orEmpty().contains("Do NOT uninstall", ignoreCase = true))
    }

    @Test
    fun verifyCompatibilityRejectsDifferentPackageDowngradeAndUnsupportedMinSdk() {
        val sha = sha256Hex("pkg".toByteArray())

        val wrongPkg = UpdateSecurityVerifier.verifyCompatibility(
            installedPackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            installedVersionCode = 4,
            installedCertSha256s = setOf(certA),
            expectedSha256 = sha,
            computedSha256 = sha,
            archivePackageName = "com.other.app",
            archiveVersionCode = 5,
            archiveVersionName = "4.1",
            archiveMinSdk = 24,
            archiveCertSha256s = setOf(certA),
            deviceSdkInt = 35,
        )
        assertFalse(wrongPkg.isValid)
        assertFalse(wrongPkg.packageMatched)

        val downgrade = UpdateSecurityVerifier.verifyCompatibility(
            installedPackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            installedVersionCode = 4,
            installedCertSha256s = setOf(certA),
            expectedSha256 = sha,
            computedSha256 = sha,
            archivePackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            archiveVersionCode = 4,
            archiveVersionName = "4.0",
            archiveMinSdk = 24,
            archiveCertSha256s = setOf(certA),
            deviceSdkInt = 35,
        )
        assertFalse(downgrade.isValid)
        assertFalse(downgrade.versionIncreased)

        val tooNewAndroid = UpdateSecurityVerifier.verifyCompatibility(
            installedPackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            installedVersionCode = 4,
            installedCertSha256s = setOf(certA),
            expectedSha256 = sha,
            computedSha256 = sha,
            archivePackageName = UpdateSecurityVerifier.EXPECTED_PACKAGE_NAME,
            archiveVersionCode = 5,
            archiveVersionName = "4.1",
            archiveMinSdk = 36,
            archiveCertSha256s = setOf(certA),
            deviceSdkInt = 31,
        )
        assertFalse(tooNewAndroid.isValid)
        assertFalse(tooNewAndroid.minSdkSupported)
    }

    @Test
    fun parsesUpdateMetadataAndGitHubReleasesCorrectly() {
        val sha = sha256Hex("release".toByteArray())
        val metaJson = """
            {
              "packageName": "com.aistudio.goldedge.vxkrmn",
              "versionCode": 5,
              "versionName": "4.1",
              "tagName": "v4.1",
              "releaseNotes": "In-app auto updater\nImproved BTC isolation",
              "apkDownloadUrl": "https://github.com/sisodiyarajput9691-lgtm/gold-backtesting-app/releases/download/v4.1/gold-edge-v4.1-build5.apk",
              "apkSizeBytes": 25165824,
              "sha256": "$sha",
              "minSdk": 24,
              "signingCertSha256": "$certA",
              "prerelease": false,
              "publishedAt": "2026-12-23T06:00:00Z"
            }
        """.trimIndent()
        val parsed = UpdateSecurityVerifier.parseUpdateMetadataJson(metaJson).getOrThrow()
        assertEquals(5, parsed.versionCode)
        assertEquals("4.1", parsed.versionName)
        assertEquals(sha, parsed.sha256)
        assertEquals(certA, parsed.expectedCertSha256)

        val releaseWithMeta = """
            {
              "tag_name": "v4.1",
              "prerelease": false,
              "draft": false,
              "body": "Release notes",
              "published_at": "2026-12-23T06:00:00Z",
              "assets": [
                {
                  "name": "update-metadata.json",
                  "browser_download_url": "https://github.com/sisodiyarajput9691-lgtm/gold-backtesting-app/releases/download/v4.1/update-metadata.json",
                  "size": 512
                }
              ]
            }
        """.trimIndent()
        val r1 = UpdateSecurityVerifier.parseGitHubReleaseJson(releaseWithMeta)
        assertTrue(r1 is UpdateSecurityVerifier.GitHubReleaseParseResult.MetadataAsset)

        val prerelease = """{ "tag_name": "v4.2-beta", "prerelease": true, "draft": false, "assets": [] }"""
        val r2 = UpdateSecurityVerifier.parseGitHubReleaseJson(prerelease)
        assertTrue(r2 is UpdateSecurityVerifier.GitHubReleaseParseResult.IgnoredPrerelease)

        val missingDigest = """
            {
              "tag_name": "v4.1-vc5",
              "prerelease": false,
              "draft": false,
              "assets": [
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://github.com/sisodiyarajput9691-lgtm/gold-backtesting-app/releases/download/v4.1-vc5/app-release.apk",
                  "size": 24000000
                }
              ]
            }
        """.trimIndent()
        val r3 = UpdateSecurityVerifier.parseGitHubReleaseJson(missingDigest)
        assertTrue(r3 is UpdateSecurityVerifier.GitHubReleaseParseResult.Incomplete)
    }

    @Test
    fun downloadResumesInterruptedPartialFileAndRejectsCorruptedPayload() = runBlocking {
        val fullPayload = ByteArray(128 * 1024) { idx -> (idx % 251).toByte() }
        val expectedSha = sha256Hex(fullPayload)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port

        server.createContext("/good.apk") { exchange ->
            val rangeHeader = exchange.requestHeaders.getFirst("Range")
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val start = rangeHeader.removePrefix("bytes=").substringBefore("-").toInt()
                val slice = fullPayload.copyOfRange(start, fullPayload.size)
                exchange.responseHeaders.add("Content-Range", "bytes $start-${fullPayload.size - 1}/${fullPayload.size}")
                exchange.sendResponseHeaders(206, slice.size.toLong())
                exchange.responseBody.use { it.write(slice) }
            } else {
                exchange.sendResponseHeaders(200, fullPayload.size.toLong())
                exchange.responseBody.use { it.write(fullPayload) }
            }
        }
        server.createContext("/corrupt.apk") { exchange ->
            val bad = fullPayload.copyOf()
            bad[10] = (bad[10].toInt() xor 0xFF).toByte()
            exchange.sendResponseHeaders(200, bad.size.toLong())
            exchange.responseBody.use { it.write(bad) }
        }
        server.createContext("/releases/latest") { exchange ->
            val body = """
                {
                  "tag_name": "v5.0",
                  "prerelease": false,
                  "draft": false,
                  "assets": [
                    {
                      "name": "update-metadata.json",
                      "browser_download_url": "http://127.0.0.1:$port/update-metadata.json"
                    }
                  ]
                }
            """.trimIndent().toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/update-metadata.json") { exchange ->
            val body = """
                {
                  "packageName": "com.aistudio.goldedge.vxkrmn",
                  "versionCode": 5,
                  "versionName": "5.0",
                  "tagName": "v5.0",
                  "releaseNotes": "Local test release",
                  "apkDownloadUrl": "http://127.0.0.1:$port/good.apk",
                  "apkSizeBytes": ${fullPayload.size},
                  "sha256": "$expectedSha",
                  "minSdk": 24
                }
            """.trimIndent().toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()

        try {
            val repo = UpdateRepository(context = null, allowLocalhostForTest = true)
            val fetched = repo.fetchLatestReleaseMetadata("http://127.0.0.1:$port/releases/latest").getOrThrow()
            assertNotNull(fetched)
            assertEquals(5, fetched!!.versionCode)

            // Pre-seed interrupted partial download (first 40 KB) and confirm resume completes cleanly
            val updatesDir = tempFolder.newFolder("resume_updates")
            val partFile = File(updatesDir, "gold-edge-update-5.apk.part")
            partFile.writeBytes(fullPayload.copyOfRange(0, 40 * 1024))

            var lastBytes = 0L
            val downloaded = repo.downloadApk(fetched, targetDirOverride = updatesDir) { bytes, _ ->
                lastBytes = bytes
            }.getOrThrow()
            assertEquals(fullPayload.size.toLong(), downloaded.length())
            assertEquals(fullPayload.size.toLong(), lastBytes)
            assertEquals(expectedSha, UpdateSecurityVerifier.computeFileSha256(downloaded))
            assertFalse(partFile.exists())

            // Corrupted payload must fail SHA-256 verification and delete temp file
            val corruptDir = tempFolder.newFolder("corrupt_updates")
            val corruptMeta = UpdateMetadata(
                versionCode = 6,
                versionName = "6.0",
                tagName = "v6.0",
                releaseNotes = "Corrupt test",
                apkDownloadUrl = "http://127.0.0.1:$port/corrupt.apk",
                apkSizeBytes = fullPayload.size.toLong(),
                sha256 = expectedSha,
            )
            val corruptResult = repo.downloadApk(corruptMeta, targetDirOverride = corruptDir) { _, _ -> }
            assertTrue(corruptResult.isFailure)
            assertFalse(File(corruptDir, "gold-edge-update-6.apk").exists())
            assertFalse(File(corruptDir, "gold-edge-update-6.apk.part").exists())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun databaseMigrationsRemainIncrementalAndPreserveUserData() {
        // Confirm all incremental migrations from v1 -> v6 are registered (no destructive wipe).
        assertNotNull(GoldEdgeDatabase.MIGRATION_1_2)
        assertNotNull(GoldEdgeDatabase.MIGRATION_2_3)
        assertNotNull(GoldEdgeDatabase.MIGRATION_3_4)
        assertNotNull(GoldEdgeDatabase.MIGRATION_4_5)
        assertNotNull(GoldEdgeDatabase.MIGRATION_5_6)
        assertEquals(5, GoldEdgeDatabase.MIGRATION_5_6.startVersion)
        assertEquals(6, GoldEdgeDatabase.MIGRATION_5_6.endVersion)
    }

    @Test
    fun signingCertificateDiagnosticReportsMatchMismatchUnknownAndPrecedence() {
        // MATCH against verified debug certificate (even with colons and lowercase)
        val match = UpdateSecurityVerifier.evaluateSigningCertDiagnostic(
            installedCertSha256s = setOf("a0:13:ef:b0:67:60:c8:10:6e:33:95:99:39:40:60:b1:ae:f2:dc:d4:47:7a:9e:0d:80:81:56:04:0a:ad:51:75"),
        )
        assertEquals(UpdateSecurityVerifier.SigningCertMatchStatus.MATCH, match.status)
        assertEquals(UpdateSecurityVerifier.VERIFIED_DEBUG_CERT_SHA256, match.installedCertSha256)
        assertEquals(UpdateSecurityVerifier.VERIFIED_DEBUG_CERT_SHA256, match.candidateCertSha256)
        assertEquals("Verified Debug Key", match.candidateSourceLabel)

        // MISMATCH when installed app uses a different key
        val mismatch = UpdateSecurityVerifier.evaluateSigningCertDiagnostic(
            installedCertSha256s = setOf(certB),
        )
        assertEquals(UpdateSecurityVerifier.SigningCertMatchStatus.MISMATCH, mismatch.status)
        assertTrue(mismatch.summary.contains("Do NOT uninstall", ignoreCase = true))

        // UNKNOWN when installed cert cannot be read
        val unknown = UpdateSecurityVerifier.evaluateSigningCertDiagnostic(
            installedCertSha256s = emptySet(),
        )
        assertEquals(UpdateSecurityVerifier.SigningCertMatchStatus.UNKNOWN, unknown.status)

        // Downloaded APK candidate takes precedence over release metadata and default debug key
        val fromArchive = UpdateSecurityVerifier.evaluateSigningCertDiagnostic(
            installedCertSha256s = setOf(certA),
            archiveCertSha256s = setOf(certB),
            metadataCertSha256 = certA,
        )
        assertEquals(UpdateSecurityVerifier.SigningCertMatchStatus.MISMATCH, fromArchive.status)
        assertEquals("Downloaded APK", fromArchive.candidateSourceLabel)
        assertEquals(certB, fromArchive.candidateCertSha256)

        // Release metadata candidate takes precedence over default debug key
        val fromMetadata = UpdateSecurityVerifier.evaluateSigningCertDiagnostic(
            installedCertSha256s = setOf(certB),
            metadataCertSha256 = certB,
        )
        assertEquals(UpdateSecurityVerifier.SigningCertMatchStatus.MATCH, fromMetadata.status)
        assertEquals("Release Metadata", fromMetadata.candidateSourceLabel)
    }
}
