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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupCrashLogger()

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
    // Top of list = Top visual layer (front)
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

    // Instant swap reordering: 0 lag, instant recompose
    fun moveTrackUp(index: Int) {
        if (index > 0) {
            val updated = project.tracks.toMutableList()
            val temp = updated[index]
            updated[index] = updated[index - 1]
            updated[index - 1] = temp

            // Recalculate zIndex so top of list is highest depth
            updated.forEachIndexed { i, t -> t.zIndex = updated.size - 1 - i }
            project = project.copy(tracks = updated)
        }
    }

    fun moveTrackDown(index: Int) {
        if (index < project.tracks.size - 1) {
            val updated = project.tracks.toMutableList()
            val temp = updated[index]
            updated[index] = updated[index + 1]
            updated[index + 1] = temp

            updated.forEachIndexed { i, t -> t.zIndex = updated.size - 1 - i }
            project = project.copy(tracks = updated)
        }
    }

    fun deleteTrack(track: Track) {
        // Remove track and any clips sitting on that track
        val updatedTracks = project.tracks.filter { it.id != track.id }.toMutableList()
        val updatedClips = project.clips.filter { it.trackId != track.id }.toMutableList()
        updatedTracks.forEachIndexed { i, t -> t.zIndex = updatedTracks.size - 1 - i }
        project = project.copy(tracks = updatedTracks, clips = updatedClips)
        if (selectedClipId != null && updatedClips.none { it.id == selectedClipId }) {
            selectedClipId = null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {

        // --- TOP AREA: Preview Box Placeholder ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.42f)
                .background(Color(0xFF000000)),
            contentAlignment = Alignment.Center
        ) {
            val selectedClip = project.clips.find { it.id == selectedClipId }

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
                        text = "Selected: ${selectedClip.title} (${selectedClip.mediaType})",
                        color = Color(0xFF03DAC5),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Layer Depth (Z): ${project.tracks.find { it.id == selectedClip.trackId }?.zIndex}",
                        color = Color.LightGray,
                        fontSize = 11.sp
                    )
                } else {
                    Text(
                        text = "Tap any clip below on the timeline to select it",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // --- MIDDLE ACTION BAR: Quick Tool Buttons ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E1E1E))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "MENKU STUDIO",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Button(
                onClick = {
                    val nextNumber = project.tracks.size + 1
                    val updated = project.tracks.toMutableList()
                    // Add new track at top (index 0)
                    updated.add(0, Track(name = "Layer $nextNumber", zIndex = updated.size))
                    updated.forEachIndexed { i, t -> t.zIndex = updated.size - 1 - i }
                    project = project.copy(tracks = updated)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF03DAC5)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Track", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // --- BOTTOM AREA: The Interactive Multi-Track Timeline ---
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
            onMoveTrackUp = { index ->
                moveTrackUp(index)
            },
            onMoveTrackDown = { index ->
                moveTrackDown(index)
            },
            onDeleteTrack = { track ->
                deleteTrack(track)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.58f)
        )
    }
}
