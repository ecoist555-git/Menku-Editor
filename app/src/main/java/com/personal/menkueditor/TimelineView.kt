package com.personal.menkueditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun TimelineView(
    project: Project,
    currentPlayheadMs: Long,
    onSeek: (Long) -> Unit,
    selectedClipId: String?,
    onSelectClip: (String?) -> Unit,
    onMoveTrackUp: (Int) -> Unit,
    onMoveTrackDown: (Int) -> Unit,
    onDeleteTrack: (Track) -> Unit,
    onClipMoved: (Clip, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val pixelsPerSecond = 80f
    val pixelsPerMs = pixelsPerSecond / 1000f

    val horizontalScrollState = rememberScrollState()
    val verticalScrollState = rememberScrollState()

    val totalTimelineWidthDp = ((project.durationMs * pixelsPerMs).coerceAtLeast(600f)).dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF161616))
    ) {
        // --- 1. Transport Bar ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val totalSeconds = currentPlayheadMs / 1000
            val millis = (currentPlayheadMs % 1000) / 10
            val formattedTime = String.format(Locale.US, "%02d:%02d.%02d", totalSeconds / 60, totalSeconds % 60, millis)

            Text(
                text = "Playhead: $formattedTime",
                color = Color(0xFF03DAC5),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = "${project.tracks.size} Tracks | ${project.clips.size} Clips",
                color = Color.Gray,
                fontSize = 11.sp
            )
        }

        Divider(color = Color(0xFF2A2A2A), thickness = 1.dp)

        // --- 2. Tracks & Ruler Workspace ---
        Row(modifier = Modifier.fillMaxSize()) {

            // LEFT COLUMN: Track Headers
            Column(
                modifier = Modifier
                    .width(135.dp)
                    .verticalScroll(verticalScrollState)
                    .background(Color(0xFF1E1E1E))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .background(Color(0xFF252525)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("LAYERS (Top = Front)", color = Color.Gray, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }

                project.tracks.forEachIndexed { index, track ->
                    TrackHeader(
                        track = track,
                        canMoveUp = index > 0,
                        canMoveDown = index < project.tracks.size - 1,
                        onMoveUp = { onMoveTrackUp(index) },
                        onMoveDown = { onMoveTrackDown(index) },
                        onDelete = { onDeleteTrack(track) }
                    )
                }
            }

            // RIGHT COLUMN: Ruler + Clip Lanes
            Box(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(horizontalScrollState)
            ) {
                Column(
                    modifier = Modifier
                        .width(totalTimelineWidthDp)
                        .verticalScroll(verticalScrollState)
                ) {
                    TimeRuler(
                        durationMs = project.durationMs,
                        pixelsPerSecond = pixelsPerSecond,
                        onSeek = onSeek
                    )

                    project.tracks.forEach { track ->
                        val trackClips = project.clips.filter { it.trackId == track.id }
                        TrackLane(
                            track = track,
                            clips = trackClips,
                            pixelsPerMs = pixelsPerMs,
                            selectedClipId = selectedClipId,
                            onSelectClip = onSelectClip,
                            onClipMoved = onClipMoved
                        )
                    }
                }

                // Playhead Line
                val playheadOffsetDp = (currentPlayheadMs * pixelsPerMs).dp
                Box(
                    modifier = Modifier
                        .offset(x = playheadOffsetDp)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(Color(0xFFFF5252))
                )
            }
        }
    }
}

@Composable
fun TrackHeader(
    track: Track,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .border(0.5.dp, Color(0xFF2A2A2A))
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Z: ${track.zIndex}",
                color = Color(0xFF03DAC5),
                fontSize = 9.sp
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (canMoveUp) {
                IconButton(onClick = onMoveUp, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", tint = Color.LightGray, modifier = Modifier.size(14.dp))
                }
            } else {
                Spacer(modifier = Modifier.size(22.dp))
            }

            if (canMoveDown) {
                IconButton(onClick = onMoveDown, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", tint = Color.LightGray, modifier = Modifier.size(14.dp))
                }
            } else {
                Spacer(modifier = Modifier.size(22.dp))
            }

            IconButton(onClick = onDelete, modifier = Modifier.size(22.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Track", tint = Color(0xFFE57373), modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
fun TimeRuler(
    durationMs: Long,
    pixelsPerSecond: Float,
    onSeek: (Long) -> Unit
) {
    val totalSeconds = (durationMs / 1000).toInt() + 1

    Row(
        modifier = Modifier
            .height(30.dp)
            .background(Color(0xFF222222))
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    val seekMs = (change.position.x / (pixelsPerSecond / 1000f)).toLong()
                    onSeek(seekMs.coerceIn(0L, durationMs))
                }
            }
    ) {
        for (sec in 0..totalSeconds) {
            Box(
                modifier = Modifier
                    .width((pixelsPerSecond).dp)
                    .fillMaxHeight()
                    .border(0.5.dp, Color(0xFF333333))
                    .padding(start = 4.dp, top = 4.dp)
            ) {
                Text(
                    text = "${sec}s",
                    color = Color.Gray,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
fun TrackLane(
    track: Track,
    clips: List<Clip>,
    pixelsPerMs: Float,
    selectedClipId: String?,
    onSelectClip: (String?) -> Unit,
    onClipMoved: (Clip, Long) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .border(0.5.dp, Color(0xFF2A2A2A))
            .background(Color(0xFF141414))
    ) {
        clips.forEach { clip ->
            val startOffsetDp = (clip.timelineStartMs * pixelsPerMs).dp
            val clipWidthDp = ((clip.durationMs * pixelsPerMs).coerceAtLeast(30f)).dp
            val isSelected = clip.id == selectedClipId

            val clipColor = when (clip.mediaType) {
                MediaType.VIDEO -> Color(0xFF1E88E5)
                MediaType.IMAGE -> Color(0xFF43A047)
                MediaType.TEXT -> Color(0xFFFB8C00)
                MediaType.AUDIO -> Color(0xFF8E24AA)
            }

            Box(
                modifier = Modifier
                    .offset(x = startOffsetDp)
                    .width(clipWidthDp)
                    .height(48.dp)
                    .padding(vertical = 3.dp, horizontal = 1.dp)
                    .background(clipColor, RoundedCornerShape(6.dp))
                    .border(
                        width = if (isSelected) 2.dp else 0.5.dp,
                        color = if (isSelected) Color.White else Color.Black.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(6.dp)
                    )
                    // Slide clips horizontally across time!
                    .pointerInput(clip.id) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaMs = (dragAmount.x / pixelsPerMs).toLong()
                            onClipMoved(clip, deltaMs)
                        }
                    }
                    .clickable {
                        onSelectClip(if (isSelected) null else clip.id)
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = clip.title,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}
