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

    // 1. MASTER PLAYBACK ENGINE: Video hardware clock drives timeline smoothly
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            var lastWallTime = System.currentTimeMillis()
            while (isPlaying && playheadMs < project.durationMs) {
                delay(20L) // 50 FPS clock
                val now = System.currentTimeMillis()
                val elapsed = now - lastWallTime
                lastWallTime = now

                val currentVideo = project.clips.find {
                    it.mediaType == MediaType.VIDEO &&
                        it.sourceUri.isNotEmpty() &&
                        playheadMs >= it.timelineStartMs &&
                        playheadMs < (it.timelineStartMs + it.durationMs)
                }

                if (currentVideo != null && exoPlayer.isPlaying) {
                    val clipInternalPos = exoPlayer.currentPosition
                    val targetPlayhead = currentVideo.timelineStartMs + (clipInternalPos - currentVideo.sourceStartMs)
                    playheadMs = targetPlayhead.coerceIn(currentVideo.timelineStartMs, currentVideo.timelineStartMs + currentVideo.durationMs)
                    if (playheadMs >= currentVideo.timelineStartMs + currentVideo.durationMs) {
                        exoPlayer.pause()
                    }
                } else {
                    playheadMs = (playheadMs + elapsed).coerceAtMost(project.durationMs)
                }
            }
            if (playheadMs >= project.durationMs) {
                isPlaying = false
                exoPlayer.pause()
            }
        } else {
            exoPlayer.pause()
        }
    }

    // 2. SCRUBBING ENGINE: Rewinds or Fast-forwards frame-by-frame when paused
    LaunchedEffect(playheadMs, isPlaying) {
        if (activeVideoClip != null) {
            if (loadedVideoUri != activeVideoClip.sourceUri) {
                loadedVideoUri = activeVideoClip.sourceUri
                exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(activeVideoClip.sourceUri)))
                exoPlayer.prepare()
            }
            val targetMediaTime = (playheadMs - activeVideoClip.timelineStartMs) + activeVideoClip.sourceStartMs

            if (isPlaying) {
                if (!exoPlayer.isPlaying) {
                    exoPlayer.seekTo(targetMediaTime)
                    exoPlayer.play()
                }
            } else {
                // User is scrubbing with finger: pause and seek exact frame
                exoPlayer.pause()
                exoPlayer.seekTo(targetMediaTime)
            }
        } else {
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
            }
        }
    }

    // 3. RIPPLE INSERT: Drops video at playhead and pushes everything on that track forward!
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val insertDurationMs = durationStr?.toLongOrNull() ?: 5000L
                retriever.release()

                val targetTrack = selectedTrackId
                val insertStartMs = playheadMs
                val insertEndMs = insertStartMs + insertDurationMs

                val updatedClips = mutableListOf<Clip>()

                // Ripple existing clips on the target track
                for (c in project.clips) {
                    if (c.trackId == targetTrack) {
                        val clipStart = c.timelineStartMs
                        val clipEnd = clipStart + c.durationMs

                        if (clipStart >= insertStartMs) {
                            // Fully after playhead -> push forward
                            updatedClips.add(c.copy(timelineStartMs = clipStart + insertDurationMs))
                        } else if (clipStart < insertStartMs && clipEnd > insertStartMs) {
                            // Split right at playhead and push tail forward
                            val firstDuration = insertStartMs - clipStart
                            val secondDuration = clipEnd - insertStartMs
                            val part1 = c.copy(durationMs = firstDuration)
                            val part2 = c.copy(
                                id = UUID.randomUUID().toString(),
                                title = "${c.title} (Part 2)",
                                timelineStartMs = insertEndMs,
                                durationMs = secondDuration,
                                sourceStartMs = c.sourceStartMs + firstDuration
                            )
                            updatedClips.add(part1)
                            updatedClips.add(part2)
                        } else {
                            updatedClips.add(c)
                        }
                    } else {
                        updatedClips.add(c)
                    }
                }

                // Insert the new video clip exactly at the playhead!
                val newClip = Clip(
                    id = UUID.randomUUID().toString(),
                    trackId = targetTrack,
                    title = "Video Clip",
                    mediaType = MediaType.VIDEO,
                    sourceUri = uri.toString(),
                    timelineStartMs = insertStartMs,
                    durationMs = insertDurationMs
                )
                updatedClips.add(newClip)

                val newProjectDuration = maxOf(project.durationMs + insertDurationMs, insertEndMs + 2000L)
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

    // 4. SMART UP (Empty Lane -> Move Clip; Occupied Lane -> Swap Whole Tracks!)
    fun moveSelectedClipUp() {
        val clip = project.clips.find { it.id == selectedClipId } ?: return
        val currentTrackIndex = project.tracks.indexOfFirst { it.id == clip.trackId }
        if (currentTrackIndex > 0) {
            val targetTrack = project.tracks[currentTrackIndex - 1]
            val isOccupied = hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)

            if (!isOccupied) {
                // Empty lane: move just this cut clip into lane above
                val updatedClips = project.clips.map {
                    if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                }
                project = project.copy(clips = updatedClips.toMutableList())
                selectedTrackId = targetTrack.id
            } else {
                // Occupied: Swap the two whole tracks!
                val updatedTracks = project.tracks.toMutableList()
                val temp = updatedTracks[currentTrackIndex]
                updatedTracks[currentTrackIndex] = updatedTracks[currentTrackIndex - 1]
                updatedTracks[currentTrackIndex - 1] = temp
                updatedTracks.forEachIndexed { i, t -> t.zIndex = updatedTracks.size - 1 - i }
                project = project.copy(tracks = updatedTracks)
            }
        }
    }

    // 5. SMART DOWN (Empty Lane -> Move Clip; Occupied Lane -> Swap Whole Tracks!)
    fun moveSelectedClipDown() {
        val clip = project.clips.find { it.id == selectedClipId } ?: return
        val currentTrackIndex = project.tracks.indexOfFirst { it.id == clip.trackId }
        if (currentTrackIndex < project.tracks.size - 1 && currentTrackIndex != -1) {
            val targetTrack = project.tracks[currentTrackIndex + 1]
            val isOccupied = hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)

            if (!isOccupied) {
                // Empty lane: move just this cut clip into lane below
                val updatedClips = project.clips.map {
                    if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                }
                project = project.copy(clips = updatedClips.toMutableList())
                selectedTrackId = targetTrack.id
            } else {
                // Occupied: Swap the two whole tracks!
                val updatedTracks = project.tracks.toMutableList()
                val temp = updatedTracks[currentTrackIndex]
                updatedTracks[currentTrackIndex] = updatedTracks[currentTrackIndex + 1]
                updatedTracks[currentTrackIndex + 1] = temp
                updatedTracks.forEachIndexed { i, t -> t.zIndex = updatedTracks.size - 1 - i }
                project = project.copy(tracks = updatedTracks)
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

            // + MEDIA (Drops video at Playhead with Ripple!)
            IconButton(onClick = { mediaPickerLauncher.launch("video/*") }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.VideoLibrary, contentDescription = "Add Media", tint = Color(0xFF03DAC5), modifier = Modifier.size(18.dp))
            }

            // ✂️ SPLIT TOOL
            IconButton(onClick = { splitSelectedClip() }, enabled = canSplit, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ContentCut, contentDescription = "Split", tint = if (canSplit) Color(0xFFFFD54F) else Color.DarkGray, modifier = Modifier.size(18.dp))
            }

            // ⬆ SMART MOVE UP (Empty space -> move clip; Occupied space -> swap tracks!)
            IconButton(onClick = { moveSelectedClipUp() }, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up / Swap Track", tint = if (hasSelection) Color(0xFF03DAC5) else Color.DarkGray, modifier = Modifier.size(18.dp))
            }

            // ⬇ SMART MOVE DOWN (Empty space -> move clip; Occupied space -> swap tracks!)
            IconButton(onClick = { moveSelectedClipDown() }, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down / Swap Track", tint = if (hasSelection) Color(0xFF03DAC5) else Color.DarkGray, modifier = Modifier.size(18.dp))
            }

            // 🗑️ DELETE CLIP
            IconButton(onClick = { deleteSelectedClip() }, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Clip", tint = if (hasSelection) Color(0xFFE57373) else Color.DarkGray, modifier = Modifier.size(18.dp))
            }
        }

        // --- BOTTOM AREA: Interactive Fixed Center Timeline ---
        TimelineView(
            project = project,
            currentPlayheadMs = playheadMs,
            onSeek = { seekTime ->
                playheadMs = seekTime
            },
            isPlaying = isPlaying,
            onUserInteracting = {
                isPlaying = false
            },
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
