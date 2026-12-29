package com.personal.menkueditor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun TimelineView(
    project: Project,
    currentPlayheadMs: Long,
    onSeek: (Long) -> Unit,
    isPlaying: Boolean,
    onUserInteracting: () -> Unit,
    selectedClipId: String?,
    selectedTrackId: String,
    onSelectClip: (String?) -> Unit,
    onSelectTrack: (String) -> Unit,
    onDeleteTrack: (Track) -> Unit,
    onClipMoved: (Clip, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val pixelsPerSecondDp = 80.dp

    // Accurately convert Dp to physical screen Pixels for your Redmi 15C display density
    val density = LocalDensity.current
    val pxPerSecond = with(density) { pixelsPerSecondDp.toPx() }
    val pxPerMs = pxPerSecond / 1000f

    var isLayerPanelVisible by remember { mutableStateOf(true) }

    val horizontalScrollState = rememberScrollState()
    val verticalScrollState = rememberScrollState()

    // Stop playback immediately the instant the user begins touching/scrolling
    LaunchedEffect(horizontalScrollState.isScrollInProgress) {
        if (horizontalScrollState.isScrollInProgress) {
            onUserInteracting()
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF141414))
    ) {
        // --- 1. COLLAPSIBLE LEFT COLUMN: Layer Headers ---
        AnimatedVisibility(visible = isLayerPanelVisible) {
            Column(
                modifier = Modifier
                    .width(115.dp)
                    .fillMaxHeight()
                    .verticalScroll(verticalScrollState)
                    .background(Color(0xFF1A1A1A))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .background(Color(0xFF222222))
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("LAYERS", color = Color.Gray, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    IconButton(
                        onClick = { isLayerPanelVisible = false },
                        modifier = Modifier.size(20.dp)
                    ) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Collapse", tint = Color.LightGray)
                    }
                }

                project.tracks.forEach { track ->
                    TrackHeader(
                        track = track,
                        isSelected = track.id == selectedTrackId,
                        onSelect = { onSelectTrack(track.id) },
                        onDelete = { onDeleteTrack(track) }
                    )
                }
            }
        }

        if (!isLayerPanelVisible) {
            Box(
                modifier = Modifier
                    .width(22.dp)
                    .fillMaxHeight()
                    .background(Color(0xFF1E1E1E))
                    .clickable { isLayerPanelVisible = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = "Expand", tint = Color(0xFF03DAC5), modifier = Modifier.size(18.dp))
            }
        }

        // --- 2. RIGHT COLUMN: Fixed-Center Scrolling Timeline ---
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            val halfViewportWidth = maxWidth / 2
            val totalTimelineWidthDp = with(density) { ((project.durationMs * pxPerMs)).toDp().coerceAtLeast(600.dp) }

            // Density-calibrated 1:1 scroll synchronization
            LaunchedEffect(horizontalScrollState.value, horizontalScrollState.isScrollInProgress) {
                if (horizontalScrollState.isScrollInProgress) {
                    val centerSeekMs = (horizontalScrollState.value / pxPerMs).toLong()
                    onSeek(centerSeekMs.coerceIn(0L, project.durationMs))
                }
            }

            // Sync timeline during playback
            LaunchedEffect(currentPlayheadMs) {
                if (!horizontalScrollState.isScrollInProgress) {
                    val targetScrollPx = (currentPlayheadMs * pxPerMs).toInt()
                    horizontalScrollState.scrollTo(targetScrollPx)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(horizontalScrollState)
            ) {
                Spacer(modifier = Modifier.width(halfViewportWidth))

                Column(
                    modifier = Modifier
                        .width(totalTimelineWidthDp)
                        .fillMaxHeight()
                        .verticalScroll(verticalScrollState)
                ) {
                    TimeRuler(
                        durationMs = project.durationMs,
                        pixelsPerSecondDp = pixelsPerSecondDp
                    )

                    project.tracks.forEach { track ->
                        val trackClips = project.clips.filter { it.trackId == track.id }
                        TrackLane(
                            track = track,
                            clips = trackClips,
                            pxPerMs = pxPerMs,
                            selectedClipId = selectedClipId,
                            onSelectClip = onSelectClip,
                            onClipMoved = onClipMoved
                        )
                    }
                }

                Spacer(modifier = Modifier.width(halfViewportWidth))
            }

            // Fixed Center Needle
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(2.dp)
                    .align(Alignment.Center)
                    .background(Color(0xFF03DAC5))
            )
        }
    }
}

@Composable
fun TrackHeader(
    track: Track,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) Color(0xFF03DAC5) else Color(0xFF262626)
            )
            .background(if (isSelected) Color(0xFF242A2A) else Color.Transparent)
            .clickable { onSelect() }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                color = if (isSelected) Color(0xFF03DAC5) else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isSelected) "Active Target" else "Z: ${track.zIndex}",
                color = if (isSelected) Color(0xFF80CBC4) else Color.Gray,
                fontSize = 9.sp
            )
        }

        IconButton(onClick = onDelete, modifier = Modifier.size(22.dp)) {
            Icon(Icons.Default.Delete, contentDescription = "Delete Track", tint = Color(0xFFE57373), modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
fun TimeRuler(
    durationMs: Long,
    pixelsPerSecondDp: Dp
) {
    val totalSeconds = (durationMs / 1000).toInt() + 1

    Row(
        modifier = Modifier
            .height(30.dp)
            .background(Color(0xFF1E1E1E))
    ) {
        for (sec in 0..totalSeconds) {
            Box(
                modifier = Modifier
                    .width(pixelsPerSecondDp)
                    .fillMaxHeight()
                    .border(0.5.dp, Color(0xFF2A2A2A))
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
    pxPerMs: Float,
    selectedClipId: String?,
    onSelectClip: (String?) -> Unit,
    onClipMoved: (Clip, Long) -> Unit
) {
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .border(0.5.dp, Color(0xFF242424))
            .background(Color(0xFF121212))
    ) {
        clips.forEach { clip ->
            val startOffsetDp = with(density) { (clip.timelineStartMs * pxPerMs).toDp() }
            val clipWidthDp = with(density) { ((clip.durationMs * pxPerMs)).toDp().coerceAtLeast(30.dp) }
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
                    .pointerInput(clip.id) {
                        detectTapGestures {
                            onSelectClip(if (isSelected) null else clip.id)
                        }
                    }
                    .pointerInput(clip.id) {
                        detectDragGestures(
                            onDragStart = { onSelectClip(clip.id) },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val deltaMs = (dragAmount.x / pxPerMs).toLong()
                                if (deltaMs != 0L) {
                                    onClipMoved(clip, deltaMs)
                                }
                            }
                        )
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = clip.title,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
