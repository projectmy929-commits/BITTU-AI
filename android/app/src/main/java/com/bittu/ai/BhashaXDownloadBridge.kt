package com.bittu.ai

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import android.webkit.JavascriptInterface
import java.io.File
import java.util.concurrent.Executors

/**
 * Receives only the PDF/TXT blob exports created by the first-party BhashaX page.
 * Files are size-limited, named safely and saved to Downloads/BITTU on Android 10+.
 */
class BhashaXDownloadBridge(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    @JavascriptInterface
    fun saveDownload(fileName: String, mimeType: String, base64Data: String) {
        if (base64Data.length > MAX_BASE64_CHARS) {
            showMessage("Export 40 MB se bada hai. Chhota PDF try karein.")
            return
        }
        executor.execute {
            try {
                val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                if (bytes.isEmpty() || bytes.size > MAX_DOWNLOAD_BYTES) {
                    throw IllegalArgumentException("File size limit exceeded.")
                }
                val safeName = safeFileName(fileName)
                val safeMime = when {
                    safeName.endsWith(".pdf", true) && mimeType.startsWith("application/pdf") ->
                        "application/pdf"
                    safeName.endsWith(".txt", true) && mimeType.startsWith("text/plain") ->
                        "text/plain"
                    else -> throw IllegalArgumentException("Only PDF and TXT exports are allowed.")
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    saveToPublicDownloads(safeName, safeMime, bytes)
                } else {
                    saveToAppDownloads(safeName, bytes)
                }
                showMessage("Downloads/BITTU mein save ho gaya: $safeName")
            } catch (_: Exception) {
                showMessage("Export save nahi ho paya. Dobara try karein.")
            }
        }
    }

    private fun saveToPublicDownloads(fileName: String, mimeType: String, bytes: ByteArray) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/BITTU")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = appContext.contentResolver.insert(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            values
        ) ?: throw IllegalStateException("Could not create download.")
        try {
            appContext.contentResolver.openOutputStream(uri, "w")?.use { it.write(bytes) }
                ?: throw IllegalStateException("Could not write download.")
            appContext.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null
            )
        } catch (error: Exception) {
            appContext.contentResolver.delete(uri, null, null)
            throw error
        }
    }

    private fun saveToAppDownloads(fileName: String, bytes: ByteArray) {
        val directory = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: appContext.filesDir
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create app download folder.")
        }
        File(directory, fileName).writeBytes(bytes)
    }

    private fun safeFileName(value: String): String {
        val base = value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(100)
        val normalized = if (base.isBlank()) "BhashaX-export.txt" else base
        require(normalized.endsWith(".pdf", true) || normalized.endsWith(".txt", true)) {
            "Unsupported export type."
        }
        return normalized
    }

    private fun showMessage(message: String) {
        mainHandler.post {
            Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
        }
    }

    fun close() {
        executor.shutdown()
    }

    companion object {
        private const val MAX_DOWNLOAD_BYTES = 40 * 1024 * 1024
        private const val MAX_BASE64_CHARS = MAX_DOWNLOAD_BYTES * 4 / 3 + 4096
    }
}
