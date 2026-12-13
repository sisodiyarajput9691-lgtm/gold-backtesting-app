package com.example.data.local

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import com.example.model.ScreenshotStage
import com.example.model.TradeScreenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

/**
 * Copies user-selected gallery screenshots into app-private storage (filesDir/trade_screenshots/)
 * so they survive app restarts, phone reboots, and Photo Picker temporary URI permission revocation.
 * Computes SHA-256 content hashes for reliable duplicate detection.
 */
class ScreenshotStorageManager(private val context: Context) {

    data class StorageStats(
        val fileCount: Int = 0,
        val totalBytes: Long = 0L,
    )

    private val screenshotsDir: File
        get() = File(context.filesDir, DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    suspend fun importFromUri(
        uri: Uri,
        tradeId: String = "",
        stage: ScreenshotStage = ScreenshotStage.SETUP,
        caption: String = "",
    ): Result<TradeScreenshot> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri)?.lowercase(Locale.US) ?: "image/png"
            val ext = when {
                mime.contains("webp") -> "webp"
                mime.contains("jpeg") || mime.contains("jpg") -> "jpg"
                mime.contains("png") -> "png"
                else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "png"
            }

            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read selected screenshot."))

            if (bytes.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Selected image file is empty."))
            }

            val hash = sha256Hex(bytes)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)

            // Deduplicate on disk by hash prefix + unique id so deleting one trade never deletes another's image
            val fileId = UUID.randomUUID().toString()
            val outFile = File(screenshotsDir, "ge_${fileId.take(12)}.$ext")
            outFile.writeBytes(bytes)

            Result.success(
                TradeScreenshot(
                    id = fileId,
                    tradeId = tradeId,
                    localPath = outFile.absolutePath,
                    stage = stage.name,
                    sha256Hash = hash,
                    mimeType = mime,
                    widthPx = bounds.outWidth.coerceAtLeast(0),
                    heightPx = bounds.outHeight.coerceAtLeast(0),
                    fileSizeBytes = outFile.length(),
                    caption = caption,
                    createdAtMillis = System.currentTimeMillis(),
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val files = screenshotsDir.listFiles()?.filter { it.isFile }.orEmpty()
        StorageStats(
            fileCount = files.size,
            totalBytes = files.sumOf { it.length() },
        )
    }

    suspend fun deleteFileIfPrivate(localPath: String): Boolean = withContext(Dispatchers.IO) {
        if (localPath.isBlank()) return@withContext false
        val file = File(localPath)
        val rootPath = screenshotsDir.canonicalPath
        if (file.exists() && file.canonicalPath.startsWith(rootPath)) {
            file.delete()
        } else {
            false
        }
    }

    suspend fun cleanupOrphanFiles(referencedPaths: Set<String>): Int = withContext(Dispatchers.IO) {
        val normalizedRefs = referencedPaths.mapNotNull { path ->
            runCatching { File(path).canonicalPath }.getOrNull()
        }.toSet()
        val files = screenshotsDir.listFiles()?.filter { it.isFile }.orEmpty()
        var deleted = 0
        files.forEach { file ->
            val canon = runCatching { file.canonicalPath }.getOrNull()
            if (canon != null && canon !in normalizedRefs) {
                if (file.delete()) deleted++
            }
        }
        deleted
    }

    companion object {
        private const val DIR_NAME = "trade_screenshots"

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(Locale.US, it) }
        }

        fun formatBytes(bytes: Long): String = when {
            bytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
            bytes >= 1_024L -> String.format(Locale.US, "%.1f KB", bytes / 1_024.0)
            else -> "$bytes B"
        }
    }
}
