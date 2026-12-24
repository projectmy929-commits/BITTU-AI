package com.bittu.ai

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import java.io.File
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Receives BhashaX PDF/TXT exports in small Base64 chunks to avoid large WebView
 * bridge transactions. Android 10+ writes to Downloads/BITTU; older versions
 * write to BITTU's app-specific Downloads directory.
 */
class BhashaXDownloadBridge(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pending = ConcurrentHashMap<String, PendingDownload>()

    private data class PendingDownload(
        val fileName: String,
        val mimeType: String,
        val output: OutputStream,
        val uri: Uri? = null,
        val fallbackFile: File? = null,
        var size: Long = 0L
    )

    @JavascriptInterface
    fun beginDownload(downloadId: String, fileName: String, mimeType: String): Boolean {
        if (!downloadId.matches(Regex("[A-Za-z0-9_-]{1,80}"))) return false
        return try {
            val safeName = safeFileName(fileName)
            val safeMime = allowedMimeType(safeName, mimeType)
            val session = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                beginPublicDownload(safeName, safeMime)
            } else {
                beginAppDownload(safeName, safeMime)
            }
            pending.putIfAbsent(downloadId, session)?.let {
                session.output.close()
                session.uri?.let { uri -> appContext.contentResolver.delete(uri, null, null) }
                session.fallbackFile?.delete()
                return false
            }
            true
        } catch (_: Exception) {
            showMessage("Export start nahi ho paya. Dobara try karein.")
            false
        }
    }

    @JavascriptInterface
    fun appendDownloadChunk(downloadId: String, base64Chunk: String): Boolean {
        val session = pending[downloadId] ?: return false
        if (base64Chunk.isBlank() || base64Chunk.length > MAX_CHUNK_CHARS) return false
        return try {
            val bytes = Base64.decode(base64Chunk, Base64.DEFAULT)
            synchronized(session) {
                if (session.size + bytes.size > MAX_DOWNLOAD_BYTES) {
                    abortDownload(downloadId)
                    return false
                }
                session.output.write(bytes)
                session.size += bytes.size
            }
            true
        } catch (_: Exception) {
            abortDownload(downloadId)
            false
        }
    }

    @JavascriptInterface
    fun finishDownload(downloadId: String): Boolean {
        val session = pending.remove(downloadId) ?: return false
        return try {
            synchronized(session) {
                session.output.flush()
                session.output.close()
                if (session.size <= 0L) throw IllegalStateException("Empty export.")
                session.uri?.let { uri ->
                    appContext.contentResolver.update(
                        uri,
                        ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                        null,
                        null
                    )
                }
            }
            showMessage("Downloads/BITTU mein save ho gaya: ${session.fileName}")
            true
        } catch (_: Exception) {
            cleanup(session)
            showMessage("Export save nahi ho paya. Dobara try karein.")
            false
        }
    }

    @JavascriptInterface
    fun abortDownload(downloadId: String) {
        pending.remove(downloadId)?.let { cleanup(it) }
    }

    private fun beginPublicDownload(fileName: String, mimeType: String): PendingDownload {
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
        return try {
            val output = appContext.contentResolver.openOutputStream(uri, "w")
                ?: throw IllegalStateException("Could not open download.")
            PendingDownload(fileName, mimeType, output, uri = uri)
        } catch (error: Exception) {
            appContext.contentResolver.delete(uri, null, null)
            throw error
        }
    }

    private fun beginAppDownload(fileName: String, mimeType: String): PendingDownload {
        val directory = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: appContext.filesDir
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create app download folder.")
        }
        val file = File(directory, fileName)
        return PendingDownload(fileName, mimeType, file.outputStream(), fallbackFile = file)
    }

    private fun allowedMimeType(fileName: String, mimeType: String): String = when {
        fileName.endsWith(".pdf", true) && mimeType.startsWith("application/pdf") ->
            "application/pdf"
        fileName.endsWith(".txt", true) && mimeType.startsWith("text/plain") ->
            "text/plain"
        else -> throw IllegalArgumentException("Only PDF and TXT exports are allowed.")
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

    private fun cleanup(session: PendingDownload) {
        runCatching { session.output.close() }
        session.uri?.let { runCatching { appContext.contentResolver.delete(it, null, null) } }
        session.fallbackFile?.delete()
    }

    private fun showMessage(message: String) {
        mainHandler.post { Toast.makeText(appContext, message, Toast.LENGTH_LONG).show() }
    }

    fun close() {
        pending.keys.toList().forEach { abortDownload(it) }
    }

    companion object {
        private const val MAX_DOWNLOAD_BYTES = 40L * 1024 * 1024
        private const val MAX_CHUNK_CHARS = 512 * 1024
    }
}
