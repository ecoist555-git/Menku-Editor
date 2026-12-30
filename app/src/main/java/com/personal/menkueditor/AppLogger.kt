package com.personal.menkueditor

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLogger {
    private var sessionFile: File? = null
    private var appContext: Context? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun init(context: Context) {
        appContext = context.applicationContext
        try {
            val logsDir = File(Environment.getExternalStorageDirectory(), "MenkuEditor/logs")
            if (!logsDir.exists()) logsDir.mkdirs()

            // Keep only the newest 5 session logs
            val sessionFiles = logsDir.listFiles { file ->
                file.name.startsWith("session_") && file.name.endsWith(".txt")
            }?.sortedByDescending { it.lastModified() } ?: emptyList()

            if (sessionFiles.size >= 5) {
                sessionFiles.drop(4).forEach { it.delete() }
            }

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            sessionFile = File(logsDir, "session_$timestamp.txt")
            sessionFile?.writeText("=== MENKU STUDIO SESSION LOG [$timestamp] ===\n\n")

            // Force Xiaomi File Manager to index the new log file immediately!
            notifyMediaScanner(sessionFile)
        } catch (e: Exception) {
        }
    }

    fun log(tag: String, message: String) {
        val time = timeFormat.format(Date())
        val formattedLine = "[$time] [$tag] $message\n"

        scope.launch {
            try {
                sessionFile?.appendText(formattedLine)
            } catch (e: Exception) {
            }
        }
    }

    private fun notifyMediaScanner(file: File?) {
        val ctx = appContext ?: return
        val path = file?.absolutePath ?: return
        try {
            MediaScannerConnection.scanFile(ctx, arrayOf(path), null, null)
        } catch (e: Exception) {
        }
    }
}
