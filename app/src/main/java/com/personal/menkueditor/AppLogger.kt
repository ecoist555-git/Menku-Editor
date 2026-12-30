package com.personal.menkueditor

import android.os.Environment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLogger {
    private val logChannel = Channel<String>(capacity = 500)
    private var sessionFile: File? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun init() {
        try {
            val logsDir = File(Environment.getExternalStorageDirectory(), "MenkuEditor/logs")
            if (!logsDir.exists()) logsDir.mkdirs()

            // Keep only the newest 5 session logs to protect phone storage
            val sessionFiles = logsDir.listFiles { file ->
                file.name.startsWith("session_") && file.name.endsWith(".txt")
            }?.sortedByDescending { it.lastModified() } ?: emptyList()

            if (sessionFiles.size >= 5) {
                sessionFiles.drop(4).forEach { it.delete() }
            }

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            sessionFile = File(logsDir, "session_$timestamp.txt")
            sessionFile?.writeText("=== MENKU EDITOR SESSION STARTED [$timestamp] ===\n\n")

            // Quiet background worker to write logs without UI lag
            scope.launch {
                for (line in logChannel) {
                    try {
                        sessionFile?.appendText("$line\n")
                    } catch (e: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
        }
    }

    fun log(tag: String, message: String) {
        val time = timeFormat.format(Date())
        val formatted = "[$time] [$tag] $message"
        logChannel.trySend(formatted)
    }
}
