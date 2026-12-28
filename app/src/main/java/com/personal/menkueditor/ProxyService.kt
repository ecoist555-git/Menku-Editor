package com.personal.menkueditor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import java.io.File

class ProxyService : Service() {

    private val CHANNEL_ID = "menku_proxy_channel"
    private val NOTIFICATION_ID = 101

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val inputUri = intent?.data ?: intent?.getStringExtra("INPUT_URI")?.let { Uri.parse(it) }
        val outputName = intent?.getStringExtra("OUTPUT_NAME") ?: "proxy_${System.currentTimeMillis()}.mp4"

        if (inputUri != null) {
            val notification = buildNotification("Processing 360p Proxy...")
            startForeground(NOTIFICATION_ID, notification)
            startTranscoding(inputUri, outputName)
        } else {
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startTranscoding(inputUri: Uri, outputName: String) {
        // Use the app's unrestricted private files directory to avoid Android 14 native path lockouts
        val proxyDir = File(getExternalFilesDir(null), "proxies")
        if (!proxyDir.exists()) proxyDir.mkdirs()
        val outputFile = File(proxyDir, outputName)

        if (outputFile.exists()) {
            outputFile.delete()
        }

        val transformer = Transformer.Builder(applicationContext)
            .setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    updateNotification("Proxy Ready: ${outputFile.name}")
                    val intent = Intent("MENKU_PROXY_COMPLETE").apply {
                        setPackage(packageName)
                        putExtra("OUTPUT_PATH", outputFile.absolutePath)
                    }
                    sendBroadcast(intent)
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    val rootCause = exportException.cause?.message ?: exportException.message ?: "Unknown error"
                    updateNotification("Transcode Failed: $rootCause")

                    val intent = Intent("MENKU_PROXY_ERROR").apply {
                        setPackage(packageName)
                        putExtra("ERROR_MSG", rootCause)
                    }
                    sendBroadcast(intent)
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            })
            .build()

        val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
            .setEffects(
                Effects(
                    listOf(),
                    listOf(Presentation.createForHeight(360))
                )
            )
            .build()

        transformer.start(editedMediaItem, outputFile.absolutePath)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Menku Background Processing",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Menku Video Engine")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }
}
