package com.personal.menkueditor

import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.UUID

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupCrashLogger()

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

                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(Date())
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
fun EditorStudioScreen() {
    val activity = LocalContext.current as? ComponentActivity

    var project by remember {
        mutableStateOf(
            Project(
                name = "My First Menku Cut",
                durationMs = 15000L,
                tracks = mutableListOf(
                    Track(id = "track_overlay", name = "Overlay Text", zIndex = 2),
                    Track(id = "track_pip", name = "Picture-in-Picture", zIndex = 1),
                    Track(id = "track_main", name = "Main Video", zIndex = 0)
                ),
                clips = mutableListOf(
                    Clip(
                        trackId = "track_main",
                        title = "Main Clip (0s-10s)",
                        mediaType = MediaType.VIDEO,
                        sourceUri = "",
                        timelineStartMs = 0L,
                        durationMs = 10000L
                    ),
                    Clip(
                        trackId = "track_pip",
                        title = "Logo / Photo",
                        mediaType = MediaType.IMAGE,
                        sourceUri = "",
                        timelineStartMs = 2000L,
                        durationMs = 5000L
                    ),
                    Clip(
                        trackId = "track_overlay",
                        title = "Title Text",
                        mediaType = MediaType.TEXT,
                        sourceUri = "",
                        timelineStartMs = 1000L,
                        durationMs = 4000L
                    )
                )
            )
        )
    }

    var playheadMs by remember { mutableStateOf(2500L) }
    var selectedClipId by remember { mutableStateOf<String?>(null) }

    fun deleteTrack(track: Track) {
        val updatedTracks = project.tracks.filter { it.id != track.id }.toMutableList()
        val updatedClips = project.clips.filter { it.trackId != track.id }.toMutableList()
        updatedTracks.forEachIndexed { i, t -> t.zIndex = updatedTracks.size - 1 - i }
        project = project.copy(tracks = updatedTracks, clips = updatedClips)
        if (selectedClipId != null && updatedClips.none { it.id == selectedClipId }) {
            selectedClipId = null
        }
    }

    // TRUE LAYER SWAP (BRING FORWARD ⬆️):
    // The track holding this clip switches places with the track above it!
    fun bringSelectedClipForward() {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val currentTrackIndex = project.tracks.indexOfFirst { it.id == selected.trackId }

        if (currentTrackIndex > 0) {
            val updatedTracks = project.tracks.toMutableList()
            // Swap places with track above (index - 1)
            val temp = updatedTracks[currentTrackIndex]
            updatedTracks[currentTrackIndex] = updatedTracks[currentTrackIndex - 1]
            updatedTracks[currentTrackIndex - 1] = temp

            // Update zIndexes so top row remains highest depth
            updatedTracks.forEachIndexed { i, t -> t.zIndex = updatedTracks.size - 1 - i }
            project = project.copy(tracks = updatedTracks)
        }
    }

    // TRUE LAYER SWAP (SEND BACKWARD ⬇️):
    // The track holding this clip switches places with the track below it!
    fun sendSelectedClipBackward() {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val currentTrackIndex = project.tracks.indexOfFirst { it.id == selected.trackId }

        if (currentTrackIndex < project.tracks.size - 1 && currentTrackIndex != -1) {
            val updatedTracks = project.tracks.toMutableList()
            // Swap places with track below (index + 1)
            val temp = updatedTracks[currentTrackIndex]
            updatedTracks[currentTrackIndex] = updatedTracks[currentTrackIndex + 1]
            updatedTracks[currentTrackIndex + 1] = temp

            updatedTracks.forEachIndexed { i, t -> t.zIndex = updatedTracks.size - 1 - i }
            project = project.copy(tracks = updatedTracks)
        }
    }

    // SPLIT / CUT TOOL (✂️)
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
        }
    }

    fun onClipMoved(clip: Clip, deltaMs: Long) {
        val target = project.clips.find { it.id == clip.id } ?: return
        val newStart = (target.timelineStartMs + deltaMs).coerceAtLeast(0L)

        var newDuration = project.durationMs
        if (newStart + target.durationMs > newDuration) {
            newDuration = newStart + target.durationMs + 2000L
        }

        val updatedClips = project.clips.map {
            if (it.id == target.id) it.copy(timelineStartMs = newStart) else it
        }.toMutableList()

        project = project.copy(clips = updatedClips, durationMs = newDuration)
    }

    val selectedClip = project.clips.find { it.id == selectedClipId }
    val canSplit = selectedClip != null &&
        playheadMs > selectedClip.timelineStartMs &&
        playheadMs < (selectedClip.timelineStartMs + selectedClip.durationMs)

    Column(modifier = Modifier.fillMaxSize()) {

        // --- TOP AREA: Preview Box Placeholder ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.42f)
                .background(Color(0xFF000000)),
            contentAlignment = Alignment.Center
        ) {
            val currentTrack = project.tracks.find { it.id == selectedClip?.trackId }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "CANVAS PREVIEW (1080p Target)",
                    color = Color.DarkGray,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))

                if (selectedClip != null) {
                    Text(
                        text = "Selected: ${selectedClip.title}",
                        color = Color(0xFF03DAC5),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Layer: ${currentTrack?.name} (Depth Z: ${currentTrack?.zIndex}) | Starts: ${selectedClip.timelineStartMs / 1000f}s | Len: ${selectedClip.durationMs / 1000f}s",
                        color = Color.LightGray,
                        fontSize = 11.sp
                    )
                } else {
                    Text(
                        text = "Tap any clip on the timeline to select, split & layer it",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // --- MIDDLE ACTION BAR ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E1E1E))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { activity?.finish() },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Exit Studio",
                        tint = Color(0xFFE57373),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "MENKU",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                val hasSelection = selectedClipId != null

                // ✂️ SPLIT / CUT BUTTON
                IconButton(
                    onClick = { splitSelectedClip() },
                    enabled = canSplit,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.ContentCut,
                        contentDescription = "Split Clip",
                        tint = if (canSplit) Color(0xFFFFD54F) else Color.DarkGray,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                // ⬇️ Send Layer Backward (Swaps Seat with track below)
                IconButton(
                    onClick = { sendSelectedClipBackward() },
                    enabled = hasSelection,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.ArrowDownward,
                        contentDescription = "Send Layer Backward",
                        tint = if (hasSelection) Color(0xFF03DAC5) else Color.DarkGray,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // ⬆️ Bring Layer Forward (Swaps Seat with track above)
                IconButton(
                    onClick = { bringSelectedClipForward() },
                    enabled = hasSelection,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.ArrowUpward,
                        contentDescription = "Bring Layer Forward",
                        tint = if (hasSelection) Color(0xFF03DAC5) else Color.DarkGray,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Button(
                    onClick = {
                        val nextNumber = project.tracks.size + 1
                        val updated = project.tracks.toMutableList()
                        updated.add(0, Track(name = "Layer $nextNumber", zIndex = updated.size))
                        updated.forEachIndexed { i, t -> t.zIndex = updated.size - 1 - i }
                        project = project.copy(tracks = updated)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF03DAC5)),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Color.Black, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("Track", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // --- BOTTOM AREA: Interactive Timeline ---
        TimelineView(
            project = project,
            currentPlayheadMs = playheadMs,
            onSeek = { seekTime ->
                playheadMs = seekTime
            },
            selectedClipId = selectedClipId,
            onSelectClip = { clipId ->
                selectedClipId = clipId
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
    }
}
