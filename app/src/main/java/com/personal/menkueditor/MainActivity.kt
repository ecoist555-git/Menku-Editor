package com.personal.menkueditor

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupCrashLogger()

        AppLogger.init(applicationContext)
        AppLogger.log("APP", "Menku Studio launched on Redmi 15C")

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.navigationBars())

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF101010)
                ) {
                    EditorStudioScreen()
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

                val crashDetails = "CRASH ON THREAD: ${thread.name}\n\n$sw"
                logFile.writeText(crashDetails)
                AppLogger.log("CRASH", crashDetails)
            } catch (e: Exception) {
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}

@Composable
fun EditorStudioScreen() {
    val context = LocalContext.current
    val activity = context as? ComponentActivity

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = false
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.clearVideoTextureView(null)
            exoPlayer.release()
        }
    }

    var project by remember {
        mutableStateOf(
            Project(
                name = "My Menku Cut",
                durationMs = 15000L,
                tracks = mutableListOf(
                    Track(id = "layer_1", name = "Layer 1", zIndex = 2),
                    Track(id = "layer_2", name = "Layer 2", zIndex = 1),
                    Track(id = "layer_3", name = "Layer 3", zIndex = 0)
                ),
                clips = mutableListOf(
                    Clip(
                        trackId = "layer_1",
                        title = "Sample Video",
                        mediaType = MediaType.VIDEO,
                        sourceUri = "",
                        timelineStartMs = 0L,
                        durationMs = 10000L
                    ),
                    Clip(
                        trackId = "layer_2",
                        title = "Sample Photo",
                        mediaType = MediaType.IMAGE,
                        sourceUri = "",
                        timelineStartMs = 2000L,
                        durationMs = 5000L
                    ),
                    Clip(
                        trackId = "layer_3",
                        title = "Sample Text",
                        mediaType = MediaType.TEXT,
                        sourceUri = "",
                        timelineStartMs = 1000L,
                        durationMs = 4000L
                    )
                )
            )
        )
    }

    var playheadMs by remember { mutableStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    var selectedClipId by remember { mutableStateOf<String?>(null) }
    var selectedTrackId by remember { mutableStateOf("layer_1") }
    var loadedVideoUri by remember { mutableStateOf<String?>(null) }

    var pendingTrackSwap by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showTransformSheet by remember { mutableStateOf(false) }
    var isSnappingEnabled by remember { mutableStateOf(true) }

    fun hasCollision(trackId: String, startMs: Long, durationMs: Long, excludeClipId: String): Boolean {
        val endMs = startMs + durationMs
        return project.clips.any {
            it.trackId == trackId && it.id != excludeClipId &&
                maxOf(startMs, it.timelineStartMs) < minOf(endMs, it.timelineStartMs + it.durationMs)
        }
    }

    val activeVideoClip = project.clips.find {
        it.mediaType == MediaType.VIDEO &&
            it.sourceUri.isNotEmpty() &&
            playheadMs >= it.timelineStartMs &&
            playheadMs < (it.timelineStartMs + it.durationMs)
    }

    // Playback Engine
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            exoPlayer.pause()
            return@LaunchedEffect
        }

        var lastWallTime = System.currentTimeMillis()
        while (isPlaying && playheadMs < project.durationMs) {
            delay(16L)
            val now = System.currentTimeMillis()
            val delta = now - lastWallTime
            lastWallTime = now

            val currentVideo = project.clips.find {
                it.mediaType == MediaType.VIDEO &&
                    it.sourceUri.isNotEmpty() &&
                    playheadMs >= it.timelineStartMs &&
                    playheadMs < (it.timelineStartMs + it.durationMs)
            }

            if (currentVideo != null) {
                if (loadedVideoUri != currentVideo.sourceUri) {
                    loadedVideoUri = currentVideo.sourceUri
                    exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(currentVideo.sourceUri)))
                    exoPlayer.prepare()
                    val targetMediaTime = (playheadMs - currentVideo.timelineStartMs) + currentVideo.sourceStartMs
                    exoPlayer.seekTo(targetMediaTime)
                    exoPlayer.play()
                } else if (!exoPlayer.playWhenReady) {
                    val targetMediaTime = (playheadMs - currentVideo.timelineStartMs) + currentVideo.sourceStartMs
                    exoPlayer.seekTo(targetMediaTime)
                    exoPlayer.play()
                }

                val clipPos = exoPlayer.currentPosition
                val syncPlayhead = currentVideo.timelineStartMs + (clipPos - currentVideo.sourceStartMs)
                val clipEnd = currentVideo.timelineStartMs + currentVideo.durationMs

                if (syncPlayhead >= clipEnd) {
                    exoPlayer.pause()
                    playheadMs = clipEnd
                } else {
                    playheadMs = maxOf(playheadMs, syncPlayhead)
                }
            } else {
                if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
                    exoPlayer.pause()
                }
                playheadMs = (playheadMs + delta).coerceAtMost(project.durationMs)
            }
        }

        if (playheadMs >= project.durationMs) {
            isPlaying = false
            exoPlayer.pause()
        }
    }

    // Scrubbing Engine
    LaunchedEffect(playheadMs) {
        if (!isPlaying) {
            if (activeVideoClip != null) {
                if (loadedVideoUri != activeVideoClip.sourceUri) {
                    loadedVideoUri = activeVideoClip.sourceUri
                    exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(activeVideoClip.sourceUri)))
                    exoPlayer.prepare()
                }
                val targetMediaTime = (playheadMs - activeVideoClip.timelineStartMs) + activeVideoClip.sourceStartMs
                exoPlayer.seekTo(targetMediaTime)
            } else {
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                }
                if (playheadMs == 0L && loadedVideoUri != null) {
                    exoPlayer.seekTo(0L)
                }
            }
        }
    }

    // Ripple Insert Engine
    fun insertClipWithRipple(newClip: Clip) {
        val targetTrack = newClip.trackId
        val insertStartMs = newClip.timelineStartMs
        val insertDurationMs = newClip.durationMs
        val insertEndMs = insertStartMs + insertDurationMs

        val updatedClips = mutableListOf<Clip>()
        for (c in project.clips) {
            if (c.trackId == targetTrack) {
                val clipStart = c.timelineStartMs
                val clipEnd = clipStart + c.durationMs

                if (clipStart >= insertStartMs) {
                    updatedClips.add(c.copy(timelineStartMs = clipStart + insertDurationMs))
                } else if (clipStart < insertStartMs && clipEnd > insertStartMs) {
                    val firstDuration = insertStartMs - clipStart
                    val secondDuration = clipEnd - insertStartMs
                    updatedClips.add(c.copy(durationMs = firstDuration))
                    updatedClips.add(
                        c.copy(
                            id = UUID.randomUUID().toString(),
                            title = "${c.title} (Part 2)",
                            timelineStartMs = insertEndMs,
                            durationMs = secondDuration,
                            sourceStartMs = c.sourceStartMs + firstDuration
                        )
                    )
                } else {
                    updatedClips.add(c)
                }
            } else {
                updatedClips.add(c)
            }
        }
        updatedClips.add(newClip)
        val newDuration = maxOf(project.durationMs + insertDurationMs, insertEndMs + 2000L)
        selectedClipId = newClip.id
        project = project.copy(clips = updatedClips, durationMs = newDuration)
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val insertDurationMs = durationStr?.toLongOrNull() ?: 5000L
                retriever.release()

                val newClip = Clip(
                    id = UUID.randomUUID().toString(),
                    trackId = selectedTrackId,
                    title = "Video Clip",
                    mediaType = MediaType.VIDEO,
                    sourceUri = uri.toString(),
                    timelineStartMs = playheadMs,
                    durationMs = insertDurationMs
                )
                insertClipWithRipple(newClip)
                AppLogger.log("IMPORT_VIDEO", "Added video ($insertDurationMs ms) at ${playheadMs}ms")
                loadedVideoUri = uri.toString()
                exoPlayer.setMediaItem(MediaItem.fromUri(uri))
                exoPlayer.prepare()
                exoPlayer.seekTo(0L)
            } catch (e: Exception) {
                AppLogger.log("IMPORT_ERROR", e.message ?: "Failed video import")
            }
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val newClip = Clip(
                id = UUID.randomUUID().toString(),
                trackId = selectedTrackId,
                title = "Photo",
                mediaType = MediaType.IMAGE,
                sourceUri = uri.toString(),
                timelineStartMs = playheadMs,
                durationMs = 4000L
            )
            insertClipWithRipple(newClip)
            AppLogger.log("IMPORT_PHOTO", "Added photo at ${playheadMs}ms on $selectedTrackId")
        }
    }

    val replacePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val selected = project.clips.find { it.id == selectedClipId } ?: return@rememberLauncherForActivityResult
            val updated = project.clips.map {
                if (it.id == selected.id) {
                    it.copy(
                        sourceUri = uri.toString(),
                        title = "Replaced (${it.mediaType})"
                    )
                } else it
            }
            project = project.copy(clips = updated.toMutableList())
            AppLogger.log("REPLACE", "Replaced source for clip '${selected.title}'")
            if (selected.mediaType == MediaType.VIDEO) {
                loadedVideoUri = uri.toString()
                exoPlayer.setMediaItem(MediaItem.fromUri(uri))
                exoPlayer.prepare()
            }
        }
    }

    fun addTextClip() {
        val newClip = Clip(
            id = UUID.randomUUID().toString(),
            trackId = selectedTrackId,
            title = "Title Text",
            mediaType = MediaType.TEXT,
            sourceUri = "",
            timelineStartMs = playheadMs,
            durationMs = 4000L,
            textContent = "Title Text"
        )
        insertClipWithRipple(newClip)
        AppLogger.log("ADD_TEXT", "Added text at ${playheadMs}ms on $selectedTrackId")
    }

    fun duplicateSelectedClip() {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val newStart = selected.timelineStartMs + selected.durationMs
        val cloned = selected.copy(
            id = UUID.randomUUID().toString(),
            title = "${selected.title} (Copy)",
            timelineStartMs = newStart
        )
        insertClipWithRipple(cloned)
        AppLogger.log("DUPLICATE", "Duplicated '${selected.title}' with ripple to ${newStart}ms")
    }

    fun executeTrackSwap(fromIdx: Int, toIdx: Int) {
        val updatedTracks = project.tracks.toMutableList()
        val temp = updatedTracks[fromIdx]
        updatedTracks[fromIdx] = updatedTracks[toIdx]
        updatedTracks[toIdx] = temp
        updatedTracks.forEachIndexed { i, t -> t.zIndex = updatedTracks.size - 1 - i }
        project = project.copy(tracks = updatedTracks)
        AppLogger.log("LAYER", "Swapped track '${temp.name}' with '${updatedTracks[fromIdx].name}'")
    }

    fun moveSelectedClipUp() {
        val clip = project.clips.find { it.id == selectedClipId } ?: return
        val currentTrackIndex = project.tracks.indexOfFirst { it.id == clip.trackId }
        if (currentTrackIndex > 0) {
            val targetTrack = project.tracks[currentTrackIndex - 1]
            val isOccupied = hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)
            if (!isOccupied) {
                val updatedClips = project.clips.map {
                    if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                }
                project = project.copy(clips = updatedClips.toMutableList())
                selectedTrackId = targetTrack.id
                AppLogger.log("LAYER", "Clip '${clip.title}' moved up to: ${targetTrack.name}")
            } else {
                pendingTrackSwap = Pair(currentTrackIndex, currentTrackIndex - 1)
            }
        }
    }

    fun moveSelectedClipDown() {
        val clip = project.clips.find { it.id == selectedClipId } ?: return
        val currentTrackIndex = project.tracks.indexOfFirst { it.id == clip.trackId }
        if (currentTrackIndex < project.tracks.size - 1 && currentTrackIndex != -1) {
            val targetTrack = project.tracks[currentTrackIndex + 1]
            val isOccupied = hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)
            if (!isOccupied) {
                val updatedClips = project.clips.map {
                    if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                }
                project = project.copy(clips = updatedClips.toMutableList())
                selectedTrackId = targetTrack.id
                AppLogger.log("LAYER", "Clip '${clip.title}' moved down to: ${targetTrack.name}")
            } else {
                pendingTrackSwap = Pair(currentTrackIndex, currentTrackIndex + 1)
            }
        }
    }

    fun deleteTrack(track: Track) {
        val updatedTracks = project.tracks.filter { it.id != track.id }.toMutableList()
        val updatedClips = project.clips.filter { it.trackId != track.id }.toMutableList()
        updatedTracks.forEachIndexed { i, t -> t.zIndex = updatedTracks.size - 1 - i }
        project = project.copy(tracks = updatedTracks, clips = updatedClips)
        if (selectedClipId != null && updatedClips.none { it.id == selectedClipId }) {
            selectedClipId = null
        }
        if (selectedTrackId == track.id) {
            selectedTrackId = updatedTracks.firstOrNull()?.id ?: ""
        }
        AppLogger.log("TRACK", "Deleted track: ${track.name}")
    }

    fun deleteSelectedClip() {
        if (selectedClipId == null) return
        val clip = project.clips.find { it.id == selectedClipId }
        val updatedClips = project.clips.filter { it.id != selectedClipId }.toMutableList()
        selectedClipId = null
        project = project.copy(clips = updatedClips)
        AppLogger.log("CLIP", "Deleted clip: '${clip?.title}'")
    }

    fun splitSelectedClip() {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val clipStart = selected.timelineStartMs
        val clipEnd = clipStart + selected.durationMs

        if (playheadMs > clipStart && playheadMs < clipEnd) {
            val firstDuration = playheadMs - clipStart
            val secondDuration = clipEnd - playheadMs

            val firstPart = selected.copy(durationMs = firstDuration)
            val secondPart = selected.copy(
                id = UUID.randomUUID().toString(),
                title = "${selected.title} (Part 2)",
                timelineStartMs = playheadMs,
                durationMs = secondDuration,
                sourceStartMs = selected.sourceStartMs + firstDuration
            )

            val updatedClips = project.clips.map {
                if (it.id == selected.id) firstPart else it
            }.toMutableList()
            updatedClips.add(secondPart)

            selectedClipId = secondPart.id
            project = project.copy(clips = updatedClips)
            AppLogger.log("SPLIT", "Split clip '${selected.title}' at ${playheadMs}ms")
        }
    }

    fun onClipMoved(clip: Clip, deltaMs: Long) {
        val target = project.clips.find { it.id == clip.id } ?: return
        val newStart = (target.timelineStartMs + deltaMs).coerceAtLeast(0L)

        if (hasCollision(target.trackId, newStart, target.durationMs, target.id)) {
            AppLogger.log("DRAG_BLOCKED", "Collision prevented for clip '${target.title}' at ${newStart}ms")
            return
        }

        var newDuration = project.durationMs
        if (newStart + target.durationMs > newDuration) {
            newDuration = newStart + target.durationMs + 2000L
        }

        val updatedClips = project.clips.map {
            if (it.id == target.id) it.copy(timelineStartMs = newStart) else it
        }.toMutableList()

        project = project.copy(clips = updatedClips, durationMs = newDuration)
    }

    // LIVE GIZMO TRANSFORM UPDATER
    fun onUpdateTransform(deltaX: Float, deltaY: Float, deltaScale: Float, deltaRot: Float) {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val t = selected.transform

        var newX = t.x + deltaX
        var newY = t.y + deltaY

        // Magnet Snapping to dead-center (0,0)
        if (isSnappingEnabled) {
            if (kotlin.math.abs(newX) < 12f) newX = 0f
            if (kotlin.math.abs(newY) < 12f) newY = 0f
        }

        val newScale = (t.scale + deltaScale).coerceIn(0.1f, 3.5f)
        val newRot = (t.rotation + deltaRot) % 360f

        val updated = project.clips.map {
            if (it.id == selected.id) {
                it.copy(transform = ClipTransform(newX, newY, newScale, newRot, t.opacity))
            } else it
        }
        project = project.copy(clips = updated.toMutableList())
    }

    val selectedClip = project.clips.find { it.id == selectedClipId }
    val canSplit = selectedClip != null &&
        playheadMs > selectedClip.timelineStartMs &&
        playheadMs < (selectedClip.timelineStartMs + selectedClip.durationMs)

    // SAFEGUARD DIALOG
    if (pendingTrackSwap != null) {
        val (fromIdx, toIdx) = pendingTrackSwap!!
        val fromName = project.tracks.getOrNull(fromIdx)?.name ?: "Track"
        val toName = project.tracks.getOrNull(toIdx)?.name ?: "Track"

        AlertDialog(
            onDismissRequest = { pendingTrackSwap = null },
            title = { Text("Swap Whole Tracks?", fontWeight = FontWeight.Bold, color = Color.White) },
            text = {
                Text(
                    "The target lane is occupied at this timestamp. Do you want to swap the order of '$fromName' and '$toName'?",
                    color = Color.LightGray,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        executeTrackSwap(fromIdx, toIdx)
                        pendingTrackSwap = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF03DAC5))
                ) {
                    Text("Swap Tracks", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTrackSwap = null }) {
                    Text("Cancel", color = Color.Gray)
                }
            },
            containerColor = Color(0xFF1E1E1E),
            shape = RoundedCornerShape(12.dp)
        )
    }

    // IN-APP LOG VIEWER (Reads Live RAM buffer directly!)
    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            title = { Text("Session Activity Log", fontWeight = FontWeight.Bold, color = Color(0xFF03DAC5)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .verticalScroll(rememberScrollState())
                        .background(Color(0xFF121212), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    Text(
                        text = AppLogger.getLiveLog(),
                        color = Color.LightGray,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogsDialog = false }) {
                    Text("Close", color = Color(0xFF03DAC5))
                }
            },
            containerColor = Color(0xFF1E1E1E),
            shape = RoundedCornerShape(12.dp)
        )
    }

    // TRANSFORM SLIDERS DRAWER SHEET
    if (showTransformSheet && selectedClip != null) {
        val t = selectedClip.transform
        AlertDialog(
            onDismissRequest = { showTransformSheet = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Transform Controls", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
                    IconButton(onClick = { showTransformSheet = false }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.Gray)
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    // Position X Slider
                    Text("Position X: ${t.x.toInt()}px", color = Color.LightGray, fontSize = 11.sp)
                    Slider(
                        value = t.x,
                        onValueChange = { onUpdateTransform(it - t.x, 0f, 0f, 0f) },
                        valueRange = -300f..300f,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFF03DAC5), activeTrackColor = Color(0xFF03DAC5))
                    )

                    // Position Y Slider
                    Text("Position Y: ${t.y.toInt()}px", color = Color.LightGray, fontSize = 11.sp)
                    Slider(
                        value = t.y,
                        onValueChange = { onUpdateTransform(0f, it - t.y, 0f, 0f) },
                        valueRange = -300f..300f,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFF03DAC5), activeTrackColor = Color(0xFF03DAC5))
                    )

                    // Scale Slider
                    Text("Scale: String.format('%.2f', ${t.scale})x", color = Color.LightGray, fontSize = 11.sp)
                    Slider(
                        value = t.scale,
                        onValueChange = { onUpdateTransform(0f, 0f, it - t.scale, 0f) },
                        valueRange = 0.2f..3.0f,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFFFFB74D), activeTrackColor = Color(0xFFFFB74D))
                    )

                    // Rotation Slider
                    Text("Rotation: ${t.rotation.toInt()}°", color = Color.LightGray, fontSize = 11.sp)
                    Slider(
                        value = t.rotation,
                        onValueChange = { onUpdateTransform(0f, 0f, 0f, it - t.rotation) },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFFB388FF), activeTrackColor = Color(0xFFB388FF))
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Magnet Snapping Switch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Center Magnet Snapping", color = Color.White, fontSize = 12.sp)
                        Switch(
                            checked = isSnappingEnabled,
                            onCheckedChange = { isSnappingEnabled = it },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF03DAC5))
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTransformSheet = false }) {
                    Text("Done", color = Color(0xFF03DAC5), fontWeight = FontWeight.Bold)
                }
            },
            containerColor = Color(0xFF1E1E1E),
            shape = RoundedCornerShape(12.dp)
        )
    }

    // MAIN COMPOSABLE LAYOUT
    Column(modifier = Modifier.fillMaxSize()) {

        // 1. 16:9 Canvas + Live Transform Gizmo
        PreviewCanvas(
            exoPlayer = exoPlayer,
            activeVideoClip = activeVideoClip,
            selectedClip = selectedClip,
            onUpdateTransform = { dx, dy, ds, dr -> onUpdateTransform(dx, dy, ds, dr) },
            modifier = Modifier.weight(0.42f)
        )

        // 2. Transport Bar
        StudioTransportBar(
            playheadMs = playheadMs,
            isPlaying = isPlaying,
            onTogglePlay = {
                if (playheadMs >= project.durationMs) {
                    playheadMs = 0L
                }
                isPlaying = !isPlaying
                AppLogger.log("PLAYBACK", if (isPlaying) "Playing from ${playheadMs}ms" else "Paused at ${playheadMs}ms")
            },
            onAddTrack = {
                val nextNum = project.tracks.size + 1
                val newId = "layer_$nextNum"
                val updated = project.tracks.toMutableList()
                updated.add(Track(id = newId, name = "Layer $nextNum", zIndex = 0))
                updated.forEachIndexed { i, t -> t.zIndex = updated.size - 1 - i }
                project = project.copy(tracks = updated)
                selectedTrackId = newId
                AppLogger.log("TRACK", "Added Layer $nextNum")
            },
            onExit = {
                AppLogger.log("APP", "User tapped Exit Studio")
                activity?.finish()
            }
        )

        // 3. Interactive Fixed Center Timeline
        TimelineView(
            project = project,
            currentPlayheadMs = playheadMs,
            onSeek = { seekTime ->
                playheadMs = seekTime
            },
            isPlaying = isPlaying,
            onUserInteracting = {
                if (isPlaying) {
                    isPlaying = false
                    AppLogger.log("USER", "Paused playback via timeline touch")
                }
            },
            selectedClipId = selectedClipId,
            selectedTrackId = selectedTrackId,
            onSelectClip = { clipId ->
                selectedClipId = clipId
                val clip = project.clips.find { it.id == clipId }
                if (clip != null) {
                    selectedTrackId = clip.trackId
                    AppLogger.log("SELECTION", "Selected clip: '${clip.title}' on ${clip.trackId}")
                }
            },
            onSelectTrack = { trackId ->
                selectedTrackId = trackId
                AppLogger.log("SELECTION", "Active target layer set to: $trackId")
            },
            onDeleteTrack = { track ->
                deleteTrack(track)
            },
            onClipMoved = { clip, deltaMs ->
                onClipMoved(clip, deltaMs)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.58f)
        )

        // 4. Action Bar Docked at the Very Bottom
        StudioActionBar(
            hasSelection = selectedClipId != null,
            canSplit = canSplit,
            onDeselect = { selectedClipId = null },
            onPickVideo = { videoPickerLauncher.launch("video/*") },
            onPickImage = { imagePickerLauncher.launch("image/*") },
            onAddText = { addTextClip() },
            onSplit = { splitSelectedClip() },
            onTransform = { showTransformSheet = true },
            onReplace = {
                val selected = project.clips.find { it.id == selectedClipId }
                if (selected?.mediaType == MediaType.VIDEO) {
                    replacePickerLauncher.launch("video/*")
                } else {
                    replacePickerLauncher.launch("image/*")
                }
            },
            onMoveUp = { moveSelectedClipUp() },
            onMoveDown = { moveSelectedClipDown() },
            onDuplicate = { duplicateSelectedClip() },
            onDeleteClip = { deleteSelectedClip() },
            onViewLogs = { showLogsDialog = true }
        )
    }
}
