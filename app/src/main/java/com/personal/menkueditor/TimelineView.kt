package com.personal.menkueditor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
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
    onTrimClipStart: (Clip, Long) -> Unit = { _, _ -> },
    onTrimClipEnd: (Clip, Long) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    // Zoom control state: allows shrinking down to 10% (0.1f) for long 20-min timelines!
    var zoomFactor by remember { mutableFloatStateOf(1.0f) }
    val basePixelsPerSecondDp = 80.dp
    val pixelsPerSecondDp = basePixelsPerSecondDp * zoomFactor

    val density = LocalDensity.current
    val pxPerSecond = with(density) { pixelsPerSecondDp.toPx() }
    val pxPerMs = pxPerSecond / 1000f

    var isLayerPanelVisible by remember { mutableStateOf(true) }
    var isVisualDeckExpanded by remember { mutableStateOf(true) }
    var isAudioDeckExpanded by remember { mutableStateOf(true) }

    val horizontalScrollState = rememberScrollState()
    val verticalScrollState = rememberScrollState()

    LaunchedEffect(horizontalScrollState.isScrollInProgress) {
        if (horizontalScrollState.isScrollInProgress) {
            onUserInteracting()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF141414))
    ) {
        // --- Transport Header: Timecode + Zoom Controls ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val totalSeconds = currentPlayheadMs / 1000
            val millis = (currentPlayheadMs % 1000) / 10
            val formattedTime = String.format(Locale.US, "%02d:%02d.%02d", totalSeconds / 60, totalSeconds % 60, millis)

            Text(
                text = "Playhead: $formattedTime",
                color = Color(0xFF03DAC5),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )

            // Zoom In / Out Buttons (now zooms down to 10%!)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { zoomFactor = (zoomFactor - 0.2f).coerceAtLeast(0.1f) },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = "Zoom Out", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = "${(zoomFactor * 100).toInt()}%",
                    color = Color.Gray,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                IconButton(
                    onClick = { zoomFactor = (zoomFactor + 0.2f).coerceAtMost(3.0f) },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Zoom In", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                }
            }
        }

        Divider(color = Color(0xFF222222), thickness = 1.dp)

        Row(modifier = Modifier.fillMaxSize()) {

            // LEFT COLUMN: Layer Headers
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

                    DeckAccordionHeader(
                        title = "VISUAL DECK",
                        isExpanded = isVisualDeckExpanded,
                        onToggle = { isVisualDeckExpanded = !isVisualDeckExpanded }
                    )

                    if (isVisualDeckExpanded) {
                        project.tracks.forEach { track ->
                            TrackHeader(
                                track = track,
                                isSelected = track.id == selectedTrackId,
                                onSelect = { onSelectTrack(track.id) },
                                onDelete = { onDeleteTrack(track) }
                            )
                        }
                    }

                    DeckAccordionHeader(
                        title = "AUDIO DECK",
                        isExpanded = isAudioDeckExpanded,
                        onToggle = { isAudioDeckExpanded = !isAudioDeckExpanded }
                    )

                    if (isAudioDeckExpanded) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(45.dp)
                                .border(0.5.dp, Color(0xFF262626))
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text("BGM / SFX", color = Color(0xFF8E24AA), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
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

            // RIGHT COLUMN: Timeline Canvas (Tap empty space to deselect anywhere!)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        detectTapGestures {
                            // Touch empty timeline space = Deselect clip!
                            onSelectClip(null)
                        }
                    }
            ) {
                val halfViewportWidth = maxWidth / 2
                val totalTimelineWidthDp = with(density) { ((project.durationMs * pxPerMs)).toDp().coerceAtLeast(600.dp) }

                LaunchedEffect(horizontalScrollState.value, horizontalScrollState.isScrollInProgress) {
                    if (horizontalScrollState.isScrollInProgress) {
                        val centerSeekMs = (horizontalScrollState.value / pxPerMs).toLong()
                        onSeek(centerSeekMs.coerceIn(0L, project.durationMs))
                    }
                }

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

                        Spacer(modifier = Modifier.height(24.dp))

                        if (isVisualDeckExpanded) {
                            project.tracks.forEach { track ->
                                val trackClips = project.clips.filter { it.trackId == track.id }
                                TrackLane(
                                    track = track,
                                    clips = trackClips,
                                    pxPerMs = pxPerMs,
                                    selectedClipId = selectedClipId,
                                    onSelectClip = onSelectClip,
                                    onClipMoved = onClipMoved,
                                    onTrimClipStart = onTrimClipStart,
                                    onTrimClipEnd = onTrimClipEnd
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(30.dp)
                                    .background(Color(0xFF202020))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text("Visual Deck Collapsed", color = Color.Gray, fontSize = 9.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        if (isAudioDeckExpanded) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(45.dp)
                                    .border(0.5.dp, Color(0xFF242424))
                                    .background(Color(0xFF16101A))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text("Audio Lane (Music & Sound Effects)", color = Color.DarkGray, fontSize = 10.sp)
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(30.dp)
                                    .background(Color(0xFF16101A))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text("Audio Deck Collapsed", color = Color.Gray, fontSize = 9.sp)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(halfViewportWidth))
                }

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
}

@Composable
fun DeckAccordionHeader(
    title: String,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(Color(0xFF262626))
            .clickable { onToggle() }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color.LightGray, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        Icon(
            if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = Color.Gray,
            modifier = Modifier.size(14.dp)
        )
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
    onClipMoved: (Clip, Long) -> Unit,
    onTrimClipStart: (Clip, Long) -> Unit,
    onTrimClipEnd: (Clip, Long) -> Unit
) {
    val density = LocalDensity.current
    val currentPxPerMs by rememberUpdatedState(pxPerMs)
    val currentOnSelectClip by rememberUpdatedState(onSelectClip)
    val currentOnClipMoved by rememberUpdatedState(onClipMoved)
    val currentOnTrimStart by rememberUpdatedState(onTrimClipStart)
    val currentOnTrimEnd by rememberUpdatedState(onTrimClipEnd)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .border(0.5.dp, Color(0xFF242424))
            .background(Color(0xFF121212))
            .clickable {
                // Clicking an empty part of a track deselects any active clip!
                currentOnSelectClip(null)
            }
    ) {
        clips.forEach { clip ->
            val currentClip by rememberUpdatedState(clip)
            val isSelected = clip.id == selectedClipId
            val startOffsetDp = with(density) { (clip.timelineStartMs * pxPerMs).toDp() }
            val minWidthDp = if (isSelected) 44.dp else 30.dp
            val clipWidthDp = with(density) { ((clip.durationMs * pxPerMs)).toDp().coerceAtLeast(minWidthDp) }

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
                            currentOnSelectClip(if (isSelected) null else currentClip.id)
                        }
                    }
                    .pointerInput(clip.id) {
                        var accumPx = 0f
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                accumPx = 0f
                                currentOnSelectClip(currentClip.id)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accumPx += dragAmount.x
                                val deltaMs = (accumPx / currentPxPerMs).toLong()
                                if (deltaMs != 0L) {
                                    accumPx -= deltaMs * currentPxPerMs
                                    currentOnClipMoved(currentClip, deltaMs)
                                }
                            }
                        )
                    }
            ) {
                val textStartPad = if (isSelected) 16.dp else 6.dp
                val textEndPad = if (isSelected) 16.dp else 6.dp

                Text(
                    text = clip.title,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = textStartPad, end = textEndPad, top = 5.dp)
                )

                // Keyframe Visual Diamonds rendered at exact clip timestamps
                val diamondSize = 8.dp
                val maxOffsetDp = (clipWidthDp - diamondSize - 4.dp).coerceAtLeast(2.dp)
                clip.keyframes
                    .filter { it.timeOffsetMs in 0L..clip.durationMs }
                    .forEach { kf ->
                        val kfCenterDp = with(density) { (kf.timeOffsetMs * pxPerMs).toDp() }
                        val clampedX = (kfCenterDp - (diamondSize / 2)).coerceIn(2.dp, maxOffsetDp)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .offset(x = clampedX, y = (-4).dp)
                                .size(diamondSize)
                                .rotate(45f)
                                .background(Color(0xFF03DAC5))
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) Color.White else Color(0xFF101010)
                                )
                        )
                    }

                // LEFT & RIGHT TRIM HANDLES (Visible on selected clip)
                if (isSelected) {
                    // Left Trim Handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(16.dp)
                            .fillMaxHeight()
                            .pointerInput(clip.id) {
                                var trimAccumPx = 0f
                                detectDragGestures(
                                    onDragStart = { trimAccumPx = 0f },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        trimAccumPx += dragAmount.x
                                        val deltaMs = (trimAccumPx / currentPxPerMs).toLong()
                                        if (deltaMs != 0L) {
                                            trimAccumPx -= deltaMs * currentPxPerMs
                                            currentOnTrimStart(currentClip, deltaMs)
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .width(11.dp)
                                .fillMaxHeight()
                                .background(
                                    Color.White,
                                    RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(16.dp)
                                    .background(Color(0xFF141414), RoundedCornerShape(1.dp))
                            )
                        }
                    }

                    // Right Trim Handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(16.dp)
                            .fillMaxHeight()
                            .pointerInput(clip.id) {
                                var trimAccumPx = 0f
                                detectDragGestures(
                                    onDragStart = { trimAccumPx = 0f },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        trimAccumPx += dragAmount.x
                                        val deltaMs = (trimAccumPx / currentPxPerMs).toLong()
                                        if (deltaMs != 0L) {
                                            trimAccumPx -= deltaMs * currentPxPerMs
                                            currentOnTrimEnd(currentClip, deltaMs)
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .width(11.dp)
                                .fillMaxHeight()
                                .background(
                                    Color.White,
                                    RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(16.dp)
                                    .background(Color(0xFF141414), RoundedCornerShape(1.dp))
                            )
                        }
                    }
                }
            }
        }
    }
}
