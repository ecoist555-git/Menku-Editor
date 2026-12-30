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
    private val liveBuffer = StringBuilder()
    private var sessionFile: File? = null
    private var appContext: Context? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun init(context: Context) {
        appContext = context.applicationContext
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val header = "=== MENKU STUDIO SESSION [$timestamp] ===\n\n"
        
        synchronized(liveBuffer) {
            liveBuffer.clear()
            liveBuffer.append(header)
        }

        scope.launch {
            try {
                val appLogsDir = File(context.getExternalFilesDir(null), "logs")
                if (!appLogsDir.exists()) appLogsDir.mkdirs()
                sessionFile = File(appLogsDir, "session_$timestamp.txt")
                sessionFile?.writeText(header)
            } catch (e: Exception) {
            }
        }
    }

    fun log(tag: String, message: String) {
        val time = timeFormat.format(Date())
        val formattedLine = "[$time] [$tag] $message\n"

        synchronized(liveBuffer) {
            liveBuffer.append(formattedLine)
        }

        scope.launch {
            try {
                sessionFile?.appendText(formattedLine)
            } catch (e: Exception) {
            }
        }
    }

    fun getLiveLog(): String {
        return synchronized(liveBuffer) {
            liveBuffer.toString()
        }
    }

    // Direct On-Demand Exporter to /sdcard/MenkuEditor/logs/
    fun exportLogsToPublicFolder(context: Context): String {
        return try {
            val publicDir = File(Environment.getExternalStorageDirectory(), "MenkuEditor/logs")
            if (!publicDir.exists()) publicDir.mkdirs()
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val exportFile = File(publicDir, "session_export_$timestamp.txt")
            exportFile.writeText(getLiveLog())
            MediaScannerConnection.scanFile(context, arrayOf(exportFile.absolutePath), null, null)
            "Exported: ${exportFile.name}"
        } catch (e: Exception) {
            "Export failed: ${e.message}"
        }
    }
}
