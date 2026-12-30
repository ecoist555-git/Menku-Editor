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
                // Primary: App private storage (Android 14 never blocks this)
                val appLogsDir = File(context.getExternalFilesDir(null), "logs")
                if (!appLogsDir.exists()) appLogsDir.mkdirs()
                sessionFile = File(appLogsDir, "session_$timestamp.txt")
                sessionFile?.writeText(header)

                // Secondary backup: Public storage
                val publicDir = File(Environment.getExternalStorageDirectory(), "MenkuEditor/logs")
                if (!publicDir.exists()) publicDir.mkdirs()
                val publicFile = File(publicDir, "session_$timestamp.txt")
                publicFile.writeText(header)
                MediaScannerConnection.scanFile(context, arrayOf(publicFile.absolutePath), null, null)
            } catch (e: Exception) {
            }
        }
    }

    fun log(tag: String, message: String) {
        val time = timeFormat.format(Date())
        val formatted = "[$time] [$tag] $message\n"

        synchronized(liveBuffer) {
            liveBuffer.append(formatted)
        }

        scope.launch {
            try {
                sessionFile?.appendText(formatted)
            } catch (e: Exception) {
            }
        }
    }

    // Live RAM Buffer: Guarantees in-app log viewer displays 100% of actions instantly!
    fun getLiveLog(): String {
        return synchronized(liveBuffer) {
            liveBuffer.toString()
        }
    }
}
