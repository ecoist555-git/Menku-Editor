package com.personal.menkueditor

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupCrashLogger()

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF121212)
                ) {
                    MainScreen()
                }
            }
        }
    }

    private fun setupCrashLogger() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val baseDir = File(Environment.getExternalStorageDirectory(), "MenkuEditor/logs")
                if (!baseDir.exists()) baseDir.mkdirs()

                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val logFile = File(baseDir, "crash_$timeStamp.txt")

                val sw = StringWriter()
                val pw = PrintWriter(sw)
                throwable.printStackTrace(pw)

                logFile.writeText("CRASH ON THREAD: ${thread.name}\n\n$sw")
            } catch (_: Exception) {
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}

@Composable
fun MainScreen() {
    val context = LocalContext.current
    var statusText by remember { mutableStateOf("Ready to ingest video.") }
    var isProcessing by remember { mutableStateOf(false) }
    var proxyFilePath by remember { mutableStateOf<String?>(null) }
    var isPlayingPreview by remember { mutableStateOf(false) }

    // ExoPlayer for instant proxy playback test
    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    // 1. Notification Permission Launcher
    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasNotificationPermission = isGranted
    }

    LaunchedEffect(Unit) {
        if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 2. BroadcastReceiver for Proxy Service events
    DisposableEffect(context) {
        val filter = IntentFilter().apply {
            addAction("MENKU_PROXY_COMPLETE")
            addAction("MENKU_PROXY_ERROR")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                isProcessing = false
                when (intent?.action) {
                    "MENKU_PROXY_COMPLETE" -> {
                        val path = intent.getStringExtra("OUTPUT_PATH") ?: ""
                        proxyFilePath = path
                        val file = File(path)
                        val bytes = file.length()
                        val sizeFormatted = if (bytes >= 1024 * 1024) {
                            String.format(Locale.US, "%.2f MB", bytes.toDouble() / (1024 * 1024))
                        } else {
                            String.format(Locale.US, "%.1f KB", bytes.toDouble() / 1024)
                        }
                        statusText = "Proxy Created! ✅\nFile: ${file.name}\nSize: $sizeFormatted (360p)"

                        // Load into ExoPlayer
                        exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                        exoPlayer.prepare()
                    }
                    "MENKU_PROXY_ERROR" -> {
                        val err = intent.getStringExtra("ERROR_MSG") ?: "Unknown error"
                        statusText = "Error: $err ❌"
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            context.unregisterReceiver(receiver)
        }
    }

    // 3. Video Picker
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isProcessing = true
            isPlayingPreview = false
            statusText = "Transcoding to 360p proxy in background..."

            val intent = Intent(context, ProxyService::class.java).apply {
                data = uri
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra("INPUT_URI", uri.toString())
                putExtra("OUTPUT_NAME", "proxy_${System.currentTimeMillis()}.mp4")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Menku Editor",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = "Phase 2: Ingest & Proxy Engine",
            color = Color(0xFF03DAC5),
            fontSize = 14.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "360p Proxy Transcoder",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = statusText,
                    color = Color.LightGray,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))

                if (isProcessing) {
                    CircularProgressIndicator(color = Color(0xFF03DAC5))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("HyperOS background lock active...", color = Color.Gray, fontSize = 12.sp)
                } else {
                    Button(
                        onClick = {
                            videoPickerLauncher.launch("video/*")
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF03DAC5))
                    ) {
                        Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = Color.Black)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pick Video to Test", color = Color.Black, fontWeight = FontWeight.Bold)
                    }

                    if (proxyFilePath != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                isPlayingPreview = !isPlayingPreview
                                if (isPlayingPreview) exoPlayer.play() else exoPlayer.pause()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFBB86FC))
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isPlayingPreview) "Pause Preview" else "Play 360p Proxy", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // If proxy ready and user taps play, show player view
                if (isPlayingPreview && proxyFilePath != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = exoPlayer
                                useController = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                    )
                }
            }
        }
    }
}
