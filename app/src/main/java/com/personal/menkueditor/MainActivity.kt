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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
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

                logFile.writeText("CRASH ON THREAD: ${thread.name}\n\n$sw")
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
            exoPlayer.release()
        }
    }

    var project by remember {
        mutableStateOf(
            Project(
                name = "My Menku Cut",
                durationMs = 15000L,
                tracks = mutableListOf(
                    Track(id = "layer_3", name = "Layer 3", zIndex = 2),
                    Track(id = "layer_2", name = "Layer 2", zIndex = 1),
                    Track(id = "layer_1", name = "Layer 1", zIndex = 0)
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

    // Helper: collision detection
    fun hasCollision(trackId: String, startMs: Long, durationMs: Long, excludeClipId: String): Boolean {
        val endMs = startMs + durationMs
        return project.clips.any {
            it.trackId == trackId && it.id != excludeClipId &&
                maxOf(startMs, it.timelineStartMs) < minOf(endMs, it.timelineStartMs + it.durationMs)
        }
    }

    // Active video clip at playhead
    val activeVideoClip = project.clips.find {
        it.mediaType == MediaType.VIDEO &&
            it.sourceUri.isNotEmpty() &&
            playheadMs >= it.timelineStartMs &&
            playheadMs < (it.timelineStartMs + it.durationMs)
    }

    // PLAYBACK SYNC: Only plays ExoPlayer when needle is INSIDE a video clip!
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (isPlaying && playheadMs < project.durationMs) {
                delay(33L)
                playheadMs = (playheadMs + 33L).coerceAtMost(project.durationMs)
            }
            if (playheadMs >= project.durationMs) {
                isPlaying = false
            }
        }
    }

    LaunchedEffect(playheadMs, isPlaying) {
        if (activeVideoClip != null) {
            if (loadedVideoUri != activeVideoClip.sourceUri) {
                loadedVideoUri = activeVideoClip.sourceUri
                exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(activeVideoClip.sourceUri)))
                exoPlayer.prepare()
            }
            val internalTime = (playheadMs - activeVideoClip.timelineStartMs) + activeVideoClip.sourceStartMs
            exoPlayer.seekTo(internalTime)
            if (isPlaying && !exoPlayer.isPlaying) {
                exoPlayer.play()
            } else if (!isPlaying && exoPlayer.isPlaying) {
                exoPlayer.pause()
            }
        } else {
            // Outside video range: pause playback!
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
            }
        }
    }

    // REAL MEDIA PICKER: Drops video onto the explicitly selected track!
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val realDurationMs = durationStr?.toLongOrNull() ?: 5000L
                retriever.release()

                // Target track is the user's selected track!
                val targetTrack = selectedTrackId

                val newClip = Clip(
                    id = UUID.randomUUID().toString(),
                    trackId = targetTrack,
                    title = "Video Clip",
                    mediaType = MediaType.VIDEO,
                    sourceUri = uri.toString(),
                    timelineStartMs = playheadMs,
                    durationMs = realDurationMs
                )

                val updatedClips = project.clips.toMutableList().apply { add(newClip) }
                val newProjectDuration = maxOf(project.durationMs, playheadMs + realDurationMs + 2000L)

                selectedClipId = newClip.id
                project = project.copy(clips = updatedClips, durationMs = newProjectDuration)

                loadedVideoUri = uri.toString()
                exoPlayer.setMediaItem(MediaItem.fromUri(uri))
                exoPlayer.prepare()
                exoPlayer.seekTo(0L)
            } catch (e: Exception) {
            }
        }
    }

    // MOVE CLIP UP (with collision protection!)
    fun moveSelectedClipUp() {
        val clip = project.clips.find { it.id == selectedClipId } ?: return
        val currentTrackIndex = project.tracks.indexOfFirst { it.id == clip.trackId }
        if (currentTrackIndex > 0) {
            val targetTrack = project.tracks[currentTrackIndex - 1]
            if (!hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)) {
                val updatedClips = project.clips.map {
                    if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                }
                project = project.copy(clips = updatedClips.toMutableList())
                selectedTrackId = targetTrack.id
            }
        }
    }

    // MOVE CLIP DOWN (with collision protection!)
    fun moveSelectedClipDown() {
        val clip = project.clips.find { it.id == selectedClipId } ?: return
        val currentTrackIndex = project.tracks.indexOfFirst { it.id == clip.trackId }
        if (currentTrackIndex < project.tracks.size - 1 && currentTrackIndex != -1) {
            val targetTrack = project.tracks[currentTrackIndex + 1]
            if (!hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)) {
                val updatedClips = project.clips.map {
                    if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                }
                project = project.copy(clips = updatedClips.toMutableList())
                selectedTrackId = targetTrack.id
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
    }

    fun deleteSelectedClip() {
        if (selectedClipId == null) return
        val updatedClips = project.clips.filter { it.id != selectedClipId }.toMutableList()
        selectedClipId = null
        project = project.copy(clips = updatedClips)
    }

    // UNIVERSAL SPLIT: Works on video, text, image, audio!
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

        // Prevent dragging into another clip on same track
        if (hasCollision(target.trackId, newStart, target.durationMs, target.id)) {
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

    val selectedClip = project.clips.find { it.id == selectedClipId }
    val canSplit = selectedClip != null &&
        playheadMs > selectedClip.timelineStartMs &&
        playheadMs < (selectedClip.timelineStartMs + selectedClip.durationMs)

    val activeClipAtPlayhead = project.clips.find {
        playheadMs >= it.timelineStartMs && playheadMs < (it.timelineStartMs + it.durationMs)
    }

    Column(modifier = Modifier.fillMaxSize()) {

        // --- TOP AREA: Live Canvas Preview Box ---
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.44f)
                .background(Color(0xFF000000)),
            contentAlignment = Alignment.Center
        ) {
            if (loadedVideoUri != null && activeVideoClip != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "CANVAS PREVIEW",
                        color = Color.DarkGray,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    if (selectedClip != null) {
                        Text(
                            text = "${selectedClip.title} (${selectedClip.mediaType})",
                            color = Color(0xFF03DAC5),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Text(
                            text = "Tap a track header, then '+ Media' to add video",
                            color = Color.Gray,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // --- MIDDLE TRANSPORT BAR ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E1E1E))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { activity?.finish() },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Exit", tint = Color(0xFFE57373), modifier = Modifier.size(18.dp))
            }

            // Timecode + Play/Pause Button
            Row(verticalAlignment = Alignment.CenterVertically) {
                val sec = playheadMs / 1000
                val ms = (playheadMs % 1000) / 10
                Text(
                    text = String.format(Locale.US, "%02d:%02d.%02d", sec / 60, sec % 60, ms),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.width(12.dp))

                IconButton(
                    onClick = { isPlaying = !isPlaying },
                    modifier = Modifier
                        .size(36.dp)
                        .background(Color(0xFF03DAC5), RoundedCornerShape(18.dp))
                ) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Add Layer Button
            Button(
                onClick = {
                    val nextNum = project.tracks.size + 1
                    val newId = "layer_$nextNum"
                    val updated = project.tracks.toMutableList()
                    updated.add(0, Track(id = newId, name = "Layer $nextNum", zIndex = updated.size))
                    updated.forEachIndexed { i, t -> t.zIndex = updated.size - 1 - i }
                    project = project.copy(tracks = updated)
                    selectedTrackId = newId
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E2E2E)),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                shape = RoundedCornerShape(6.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFF03DAC5), modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(2.dp))
                Text("Layer", color = Color.White, fontSize = 11.sp)
            }
        }

        // --- SUB-ACTION BAR ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF181818))
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            val hasSelection = selectedClipId != null

            // + MEDIA (Loads video to the SELECTED TRACK)
            IconButton(onClick = { mediaPickerLauncher.launch("video/*") }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.VideoLibrary, contentDescription = "Add Media", tint = Color(0xFF03DAC5), modifier = Modifier.size(18.dp))
            }

            // ✂️ SPLIT TOOL
            IconButton(onClick = { splitSelectedClip() }, enabled = canSplit, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ContentCut, contentDescription = "Split", tint = if (canSplit) Color(0xFFFFD54F) else Color.DarkGray, modifier = Modifier.size(18.dp))
            }

            // ⬆ MOVE CLIP UP
            IconButton(onClick = { moveSelectedClipUp() }, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ArrowUpward, contentDescription = "Move Clip Up", tint = if (hasSelection) Color(0xFF03DAC5) else Color.DarkGray, modifier = Modifier.size(18.dp))
            }

            // ⬇ MOVE CLIP DOWN
            IconButton(onClick = { moveSelectedClipDown() }, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ArrowDownward, contentDescription = "Move Clip Down", tint = if (hasSelection) Color(0xFF03DAC5) else Color.DarkGray, modifier = Modifier.size(18.dp))
            }

            // 🗑️ DELETE CLIP
            IconButton(onClick = { deleteSelectedClip() }, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Clip", tint = if (hasSelection) Color(0xFFE57373) else Color.DarkGray, modifier = Modifier.size(18.dp))
            }
        }

        // --- BOTTOM AREA: Fixed Center Playhead Timeline ---
        TimelineView(
            project = project,
            currentPlayheadMs = playheadMs,
            onSeek = { seekTime ->
                playheadMs = seekTime
            },
            isPlaying = isPlaying,
            selectedClipId = selectedClipId,
            selectedTrackId = selectedTrackId,
            onSelectClip = { clipId ->
                selectedClipId = clipId
                val clip = project.clips.find { it.id == clipId }
                if (clip != null) {
                    selectedTrackId = clip.trackId
                }
            },
            onSelectTrack = { trackId ->
                selectedTrackId = trackId
            },
            onDeleteTrack = { track ->
                deleteTrack(track)
            },
            onClipMoved = { clip, deltaMs ->
                onClipMoved(clip, deltaMs)
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.56f)
        )
    }
}
