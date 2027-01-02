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
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File

class ProxyService : Service() {

    private data class ProxyJob(
        val clipId: String,
        val inputUri: Uri,
        val outputName: String
    )

    private val CHANNEL_ID = "menku_proxy_channel"
    private val NOTIFICATION_ID = 101

    private val pendingQueue = ArrayDeque<ProxyJob>()
    private var activeJob: ProxyJob? = null
    private var activeTransformer: Transformer? = null
    private var activeTempFile: File? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MenkuEditor::ProxyWakeLock")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_ENQUEUE
        val clipId = intent?.getStringExtra(EXTRA_CLIP_ID) ?: ""

        if (action == ACTION_CANCEL && clipId.isNotEmpty()) {
            cancelJob(clipId)
            return START_NOT_STICKY
        }

        val inputUri = intent?.data ?: intent?.getStringExtra(EXTRA_INPUT_URI)?.let { Uri.parse(it) }
        val outputName = intent?.getStringExtra(EXTRA_OUTPUT_NAME)
            ?: "proxy_${clipId.ifEmpty { System.currentTimeMillis().toString() }}.mp4"

        if (inputUri != null && clipId.isNotEmpty()) {
            pendingQueue.removeAll { it.clipId == clipId }
            pendingQueue.addLast(ProxyJob(clipId, inputUri, outputName))

            val queueCount = pendingQueue.size + if (activeJob != null) 1 else 0
            startForeground(NOTIFICATION_ID, buildNotification("Preparing 360p proxy ($queueCount in queue)..."))
            acquireWakeLock()

            if (activeJob == null) {
                processNextJob()
            } else {
                updateNotification("360p Proxy: ${activeJob?.outputName} (${pendingQueue.size} waiting)")
            }
        } else if (activeJob == null && pendingQueue.isEmpty()) {
            stopSelfCleanly()
        }

        return START_NOT_STICKY
    }

    private fun cancelJob(clipId: String) {
        pendingQueue.removeAll { it.clipId == clipId }
        if (activeJob?.clipId == clipId) {
            try {
                activeTransformer?.cancel()
            } catch (_: Exception) {
            }
            activeTransformer = null
            activeTempFile?.let { if (it.exists()) it.delete() }
            activeTempFile = null
            activeJob = null
            processNextJob()
        } else if (activeJob == null && pendingQueue.isEmpty()) {
            stopSelfCleanly()
        }
    }

    private fun processNextJob() {
        val next = pendingQueue.removeFirstOrNull()
        if (next == null) {
            stopSelfCleanly()
            return
        }

        activeJob = next
        updateNotification("Proxying 360p (${pendingQueue.size} remaining)...")
        startTranscoding(next)
    }

    private fun startTranscoding(job: ProxyJob) {
        val proxyDir = File(getExternalFilesDir(null), "proxies")
        if (!proxyDir.exists()) proxyDir.mkdirs()

        val finalFile = File(proxyDir, job.outputName)
        val tempFile = File(proxyDir, "${job.outputName}.tmp")
        if (tempFile.exists()) tempFile.delete()
        if (finalFile.exists()) finalFile.delete()
        activeTempFile = tempFile

        val encoderFactory = DefaultEncoderFactory.Builder(applicationContext)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(500_000)
                    .build()
            )
            .build()

        val transformer = Transformer.Builder(applicationContext)
            .setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    val renamed = tempFile.renameTo(finalFile)
                    val outPath = if (renamed) finalFile.absolutePath else tempFile.absolutePath

                    val doneIntent = Intent(BROADCAST_COMPLETE).apply {
                        setPackage(packageName)
                        putExtra(EXTRA_CLIP_ID, job.clipId)
                        putExtra(EXTRA_INPUT_URI, job.inputUri.toString())
                        putExtra(EXTRA_OUTPUT_PATH, outPath)
                    }
                    sendBroadcast(doneIntent)

                    activeTransformer = null
                    activeTempFile = null
                    activeJob = null
                    processNextJob()
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    if (tempFile.exists()) tempFile.delete()
                    val rootCause = exportException.cause?.message ?: exportException.message ?: "Unknown error"

                    val errIntent = Intent(BROADCAST_ERROR).apply {
                        setPackage(packageName)
                        putExtra(EXTRA_CLIP_ID, job.clipId)
                        putExtra(EXTRA_ERROR_MSG, rootCause)
                    }
                    sendBroadcast(errIntent)

                    activeTransformer = null
                    activeTempFile = null
                    activeJob = null
                    processNextJob()
                }
            })
            .build()

        activeTransformer = transformer

        val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(job.inputUri))
            .setEffects(
                Effects(
                    listOf(),
                    listOf(Presentation.createForHeight(360))
                )
            )
            .build()

        transformer.start(editedMediaItem, tempFile.absolutePath)
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(10 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun stopSelfCleanly() {
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        try {
            activeTransformer?.cancel()
        } catch (_: Exception) {
        }
        activeTempFile?.let { if (it.exists()) it.delete() }
        releaseWakeLock()
        super.onDestroy()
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

    companion object {
        const val ACTION_ENQUEUE = "com.personal.menkueditor.ACTION_ENQUEUE_PROXY"
        const val ACTION_CANCEL = "com.personal.menkueditor.ACTION_CANCEL_PROXY"
        const val BROADCAST_COMPLETE = "MENKU_PROXY_COMPLETE"
        const val BROADCAST_ERROR = "MENKU_PROXY_ERROR"

        const val EXTRA_CLIP_ID = "CLIP_ID"
        const val EXTRA_INPUT_URI = "INPUT_URI"
        const val EXTRA_OUTPUT_NAME = "OUTPUT_NAME"
        const val EXTRA_OUTPUT_PATH = "OUTPUT_PATH"
        const val EXTRA_ERROR_MSG = "ERROR_MSG"
    }
}
