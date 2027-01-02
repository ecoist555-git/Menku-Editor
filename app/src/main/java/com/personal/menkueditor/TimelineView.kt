package com.personal.menkueditor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs

@Composable
fun TimelineView(
    project: Project,
    currentPlayheadMs: Long,
    onSeek: (Long) -> Unit,
    isPlaying: Boolean,
    onUserInteracting: () -> Unit,
    selectedClipId: String?,
    selectedTrackId: String,
    selectedAudioTrackId: String = "audio_1",
    onSelectClip: (String?) -> Unit,
    onSelectTrack: (String) -> Unit,
    onSelectAudioTrack: (String) -> Unit = {},
    onToggleTrackMute: (Track) -> Unit = {},
    onAddAudioTrack: () -> Unit = {},
    onDeleteTrack: (Track) -> Unit,
    onClipMoved: (Clip, Long) -> Unit,
    onTrimClipStart: (Clip, Long) -> Unit = { _, _ -> },
    onTrimClipEnd: (Clip, Long) -> Unit = { _, _ -> },
    onOpenTransition: (String) -> Unit = {},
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
    var isSnapEnabled by remember { mutableStateOf(true) }
    var activeSnapLineMs by remember { mutableStateOf<Long?>(null) }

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
        // --- Transport Header: Timecode + Snap Toggle + Zoom Controls ---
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

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Timeline Magnetic Snap Toggle Pill
                Row(
                    modifier = Modifier
                        .background(
                            color = if (isSnapEnabled) Color(0xFF163230) else Color(0xFF202020),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .border(
                            width = 0.5.dp,
                            color = if (isSnapEnabled) Color(0xFF03DAC5) else Color(0xFF363636),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { isSnapEnabled = !isSnapEnabled }
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = "Toggle Timeline Snapping",
                        tint = if (isSnapEnabled) Color(0xFF03DAC5) else Color.Gray,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Snap",
                        color = if (isSnapEnabled) Color(0xFF03DAC5) else Color.Gray,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Zoom In / Out Buttons (now zooms down to 10%!)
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
                        onToggle = { isAudioDeckExpanded = !isAudioDeckExpanded },
                        onAdd = onAddAudioTrack
                    )

                    if (isAudioDeckExpanded) {
                        project.audioTracks.forEach { audioTrack ->
                            AudioTrackHeader(
                                track = audioTrack,
                                isSelected = audioTrack.id == selectedAudioTrackId,
                                onSelect = { onSelectAudioTrack(audioTrack.id) },
                                onToggleMute = { onToggleTrackMute(audioTrack) }
                            )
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

                    Box(
                        modifier = Modifier
                            .width(totalTimelineWidthDp)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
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
                                        allClips = project.clips,
                                        currentPlayheadMs = currentPlayheadMs,
                                        pxPerMs = pxPerMs,
                                        isSnapEnabled = isSnapEnabled,
                                        isAudioLane = false,
                                        selectedClipId = selectedClipId,
                                        onSelectClip = onSelectClip,
                                        onClipMoved = onClipMoved,
                                        onTrimClipStart = onTrimClipStart,
                                        onTrimClipEnd = onTrimClipEnd,
                                        onOpenTransition = onOpenTransition,
                                        onActiveSnapLine = { activeSnapLineMs = it }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(24.dp))

                            if (isAudioDeckExpanded) {
                                project.audioTracks.forEach { audioTrack ->
                                    val trackClips = project.clips.filter { it.trackId == audioTrack.id }
                                    TrackLane(
                                        track = audioTrack,
                                        clips = trackClips,
                                        allClips = project.clips,
                                        currentPlayheadMs = currentPlayheadMs,
                                        pxPerMs = pxPerMs,
                                        isSnapEnabled = isSnapEnabled,
                                        isAudioLane = true,
                                        selectedClipId = selectedClipId,
                                        onSelectClip = onSelectClip,
                                        onClipMoved = onClipMoved,
                                        onTrimClipStart = onTrimClipStart,
                                        onTrimClipEnd = onTrimClipEnd,
                                        onOpenTransition = {},
                                        onActiveSnapLine = { activeSnapLineMs = it }
                                    )
                                }
                            }
                        }

                        // Subtle Snap Guide Line across tracks when snapped
                        if (activeSnapLineMs != null) {
                            val snapLineOffsetDp = with(density) { (activeSnapLineMs!! * pxPerMs).toDp() }
                            Box(
                                modifier = Modifier
                                    .offset(x = snapLineOffsetDp)
                                    .width(1.5.dp)
                                    .fillMaxHeight()
                                    .background(Color(0xFFFFD54F).copy(alpha = 0.85f))
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(halfViewportWidth))
                }

                // Fixed Center Cyan Playhead Needle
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
    onToggle: () -> Unit,
    onAdd: (() -> Unit)? = null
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onAdd != null) {
                IconButton(onClick = onAdd, modifier = Modifier.size(18.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "Add Track", tint = Color(0xFFCE93D8), modifier = Modifier.size(13.dp))
                }
                Spacer(modifier = Modifier.width(2.dp))
            }
            Icon(
                if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = Color.Gray,
                modifier = Modifier.size(14.dp)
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
fun AudioTrackHeader(
    track: Track,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onToggleMute: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .border(
                width = if (isSelected) 1.5.dp else 0.5.dp,
                color = if (isSelected) Color(0xFFCE93D8) else Color(0xFF262626)
            )
            .background(if (isSelected) Color(0xFF23192B) else Color(0xFF17121C))
            .clickable { onSelect() }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                color = if (isSelected) Color(0xFFCE93D8) else Color(0xFFE1BEE7),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (track.isMuted) "Muted" else if (isSelected) "Audio Target" else "Audio Lane",
                color = if (track.isMuted) Color(0xFFE57373) else Color.Gray,
                fontSize = 9.sp
            )
        }

        IconButton(onClick = onToggleMute, modifier = Modifier.size(22.dp)) {
            Icon(
                imageVector = if (track.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Mute Track",
                tint = if (track.isMuted) Color(0xFFE57373) else Color(0xFFCE93D8),
                modifier = Modifier.size(15.dp)
            )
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

private fun findNearestSnapTarget(
    rawMs: Long,
    clipId: String,
    allClips: List<Clip>,
    playheadMs: Long,
    snapWindowMs: Long,
    includeZero: Boolean = true,
    includeClipEnds: Boolean = false
): Long? {
    var bestTarget: Long? = null
    var bestDist = Long.MAX_VALUE

    fun checkCandidate(candidate: Long) {
        val dist = abs(rawMs - candidate)
        if (dist <= snapWindowMs && dist < bestDist) {
            bestDist = dist
            bestTarget = candidate
        }
    }

    if (includeZero) checkCandidate(0L)
    checkCandidate(playheadMs)
    allClips.forEach { other ->
        if (other.id != clipId) {
            checkCandidate(other.timelineStartMs)
            if (includeClipEnds) {
                checkCandidate(other.timelineStartMs + other.durationMs)
            }
        }
    }
    return bestTarget
}

@Composable
fun TrackLane(
    track: Track,
    clips: List<Clip>,
    allClips: List<Clip>,
    currentPlayheadMs: Long,
    pxPerMs: Float,
    isSnapEnabled: Boolean,
    isAudioLane: Boolean,
    selectedClipId: String?,
    onSelectClip: (String?) -> Unit,
    onClipMoved: (Clip, Long) -> Unit,
    onTrimClipStart: (Clip, Long) -> Unit,
    onTrimClipEnd: (Clip, Long) -> Unit,
    onOpenTransition: (String) -> Unit,
    onActiveSnapLine: (Long?) -> Unit
) {
    val density = LocalDensity.current
    val snapThresholdPx = with(density) { 7.dp.toPx() }

    val currentPxPerMs by rememberUpdatedState(pxPerMs)
    val currentAllClips by rememberUpdatedState(allClips)
    val currentTrackClips by rememberUpdatedState(clips)
    val currentPlayhead by rememberUpdatedState(currentPlayheadMs)
    val currentSnapEnabled by rememberUpdatedState(isSnapEnabled)
    val currentOnSelectClip by rememberUpdatedState(onSelectClip)
    val currentOnClipMoved by rememberUpdatedState(onClipMoved)
    val currentOnTrimStart by rememberUpdatedState(onTrimClipStart)
    val currentOnTrimEnd by rememberUpdatedState(onTrimClipEnd)
    val currentOnOpenTransition by rememberUpdatedState(onOpenTransition)
    val currentOnSnapLine by rememberUpdatedState(onActiveSnapLine)

    val sortedClips = clips.sortedBy { it.timelineStartMs }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .border(0.5.dp, Color(0xFF242424))
            .background(if (isAudioLane) Color(0xFF15101A) else Color(0xFF121212))
            .clickable {
                currentOnSelectClip(null)
            }
    ) {
        sortedClips.forEach { clip ->
            val currentClip by rememberUpdatedState(clip)
            val isSelected = clip.id == selectedClipId
            val startOffsetDp = with(density) { (clip.timelineStartMs * pxPerMs).toDp() }
            val minWidthDp = if (isSelected) 44.dp else 30.dp
            val clipWidthDp = with(density) { ((clip.durationMs * pxPerMs)).toDp().coerceAtLeast(minWidthDp) }

            val clipColor = when (clip.mediaType) {
                MediaType.VIDEO -> Color(0xFF1E88E5)
                MediaType.IMAGE -> Color(0xFF43A047)
                MediaType.TEXT -> Color(0xFFFB8C00)
                MediaType.AUDIO -> if (clip.isMuted || track.isMuted) Color(0xFF4A3459) else Color(0xFF7B1FA2)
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
                        var rawStartMs = 0L

                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                accumPx = 0f
                                rawStartMs = currentClip.timelineStartMs
                                currentOnSelectClip(currentClip.id)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accumPx += dragAmount.x
                                val deltaMs = (accumPx / currentPxPerMs).toLong()
                                if (deltaMs != 0L) {
                                    accumPx -= deltaMs * currentPxPerMs
                                    val c = currentClip
                                    val leftEnd = currentTrackClips
                                        .filter { it.id != c.id && (it.timelineStartMs + it.durationMs) <= c.timelineStartMs }
                                        .maxOfOrNull { it.timelineStartMs + it.durationMs } ?: 0L
                                    val rightStart = currentTrackClips
                                        .filter { it.id != c.id && it.timelineStartMs >= (c.timelineStartMs + c.durationMs) }
                                        .minOfOrNull { it.timelineStartMs } ?: Long.MAX_VALUE
                                    val maxStart = if (rightStart == Long.MAX_VALUE) {
                                        Long.MAX_VALUE
                                    } else {
                                        (rightStart - c.durationMs).coerceAtLeast(leftEnd)
                                    }

                                    rawStartMs = (rawStartMs + deltaMs).coerceIn(leftEnd, maxStart)

                                    val snapWindowMs = (snapThresholdPx / currentPxPerMs).toLong().coerceIn(25L, 500L)
                                    val snapped = if (currentSnapEnabled) {
                                        findNearestSnapTarget(
                                            rawMs = rawStartMs,
                                            clipId = c.id,
                                            allClips = currentAllClips,
                                            playheadMs = currentPlayhead,
                                            snapWindowMs = snapWindowMs,
                                            includeZero = true,
                                            includeClipEnds = false
                                        )?.coerceIn(leftEnd, maxStart)
                                    } else null

                                    currentOnSnapLine(snapped)
                                    val targetStart = snapped ?: rawStartMs
                                    val stepDelta = targetStart - c.timelineStartMs
                                    if (stepDelta != 0L) {
                                        currentOnClipMoved(c, stepDelta)
                                    }
                                }
                            },
                            onDragEnd = { currentOnSnapLine(null) },
                            onDragCancel = { currentOnSnapLine(null) }
                        )
                    }
            ) {
                // Pre-cached Audio Waveform Peaks
                if (clip.mediaType == MediaType.AUDIO && clip.waveformPeaks.isNotEmpty()) {
                    val peaks = clip.waveformPeaks
                    val barColor = if (clip.isMuted || track.isMuted) {
                        Color.Gray.copy(alpha = 0.45f)
                    } else {
                        Color(0xFFE1BEE7).copy(alpha = 0.72f)
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        val count = peaks.size
                        val slotW = size.width / count.toFloat()
                        val strokeW = (slotW * 0.65f).coerceIn(1.5f, 4f)
                        val midY = size.height / 2f
                        for (idx in 0 until count) {
                            val x = (idx + 0.5f) * slotW
                            val halfH = (peaks[idx].coerceIn(0.05f, 1f) * midY).coerceAtLeast(2f)
                            drawLine(
                                color = barColor,
                                start = Offset(x, midY - halfH),
                                end = Offset(x, midY + halfH),
                                strokeWidth = strokeW
                            )
                        }
                    }
                }

                // Transition Window Overlay Shading on Left Edge (Visual clips only)
                if (!isAudioLane && clip.transitionId != TransitionRegistry.NONE_ID) {
                    val effectiveTransMs = clip.transitionDurationMs.coerceIn(100L, clip.durationMs)
                    val transWidthDp = with(density) { (effectiveTransMs * pxPerMs).toDp() }
                        .coerceIn(6.dp, clipWidthDp)
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(transWidthDp)
                            .fillMaxHeight()
                            .background(
                                color = if (clip.applyTransitionToLayersBelow) {
                                    Color(0xFFCE93D8).copy(alpha = 0.45f)
                                } else {
                                    Color(0xFF7E57C2).copy(alpha = 0.40f)
                                },
                                shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp)
                            )
                    )
                }

                val textStartPad = if (isSelected) 16.dp else 6.dp
                val textEndPad = if (isSelected) 16.dp else 6.dp

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = textStartPad, end = textEndPad, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (clip.isMuted || (isAudioLane && track.isMuted)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "Muted",
                            tint = Color(0xFFFFCDD2),
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                    }
                    Text(
                        text = clip.title,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Keyframe Visual Diamonds rendered at exact clip timestamps (Visual clips only)
                if (!isAudioLane) {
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
                }

                // LEFT & RIGHT TRIM HANDLES (Visible on selected clip; snap to clip starts & ends!)
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(16.dp)
                            .fillMaxHeight()
                            .pointerInput(clip.id) {
                                var trimAccumPx = 0f
                                var rawTrimStartMs = 0L

                                detectDragGestures(
                                    onDragStart = {
                                        trimAccumPx = 0f
                                        rawTrimStartMs = currentClip.timelineStartMs
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        trimAccumPx += dragAmount.x
                                        val deltaMs = (trimAccumPx / currentPxPerMs).toLong()
                                        if (deltaMs != 0L) {
                                            trimAccumPx -= deltaMs * currentPxPerMs
                                            val c = currentClip
                                            val leftEnd = currentTrackClips
                                                .filter { it.id != c.id && it.timelineStartMs < c.timelineStartMs }
                                                .maxOfOrNull { minOf(it.timelineStartMs + it.durationMs, c.timelineStartMs) } ?: 0L
                                            val minStart = if ((c.mediaType == MediaType.VIDEO || c.mediaType == MediaType.AUDIO) && c.sourceUri.isNotEmpty()) {
                                                maxOf(leftEnd, c.timelineStartMs - c.sourceStartMs)
                                            } else {
                                                leftEnd
                                            }
                                            val maxStart = (c.timelineStartMs + c.durationMs - 200L).coerceAtLeast(minStart)

                                            rawTrimStartMs = (rawTrimStartMs + deltaMs).coerceIn(minStart, maxStart)

                                            val snapWindowMs = (snapThresholdPx / currentPxPerMs).toLong().coerceIn(25L, 500L)
                                            val snapped = if (currentSnapEnabled) {
                                                findNearestSnapTarget(
                                                    rawMs = rawTrimStartMs,
                                                    clipId = c.id,
                                                    allClips = currentAllClips,
                                                    playheadMs = currentPlayhead,
                                                    snapWindowMs = snapWindowMs,
                                                    includeZero = true,
                                                    includeClipEnds = true
                                                )?.coerceIn(minStart, maxStart)
                                            } else null

                                            currentOnSnapLine(snapped)
                                            val targetStart = snapped ?: rawTrimStartMs
                                            val stepDelta = targetStart - c.timelineStartMs
                                            if (stepDelta != 0L) {
                                                currentOnTrimStart(c, stepDelta)
                                            }
                                        }
                                    },
                                    onDragEnd = { currentOnSnapLine(null) },
                                    onDragCancel = { currentOnSnapLine(null) }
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

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(16.dp)
                            .fillMaxHeight()
                            .pointerInput(clip.id) {
                                var trimAccumPx = 0f
                                var rawTrimEndMs = 0L

                                detectDragGestures(
                                    onDragStart = {
                                        trimAccumPx = 0f
                                        rawTrimEndMs = currentClip.timelineStartMs + currentClip.durationMs
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        trimAccumPx += dragAmount.x
                                        val deltaMs = (trimAccumPx / currentPxPerMs).toLong()
                                        if (deltaMs != 0L) {
                                            trimAccumPx -= deltaMs * currentPxPerMs
                                            val c = currentClip
                                            val minEnd = c.timelineStartMs + 200L
                                            val rightStart = currentTrackClips
                                                .filter { it.id != c.id && it.timelineStartMs >= (c.timelineStartMs + c.durationMs) }
                                                .minOfOrNull { it.timelineStartMs } ?: Long.MAX_VALUE
                                            var maxEnd = rightStart
                                            if ((c.mediaType == MediaType.VIDEO || c.mediaType == MediaType.AUDIO) && c.sourceUri.isNotEmpty() && c.sourceDurationMs != Long.MAX_VALUE) {
                                                val sourceLimit = c.timelineStartMs + (c.sourceDurationMs - c.sourceStartMs).coerceAtLeast(200L)
                                                maxEnd = minOf(maxEnd, sourceLimit)
                                            }
                                            maxEnd = maxEnd.coerceAtLeast(minEnd)

                                            rawTrimEndMs = (rawTrimEndMs + deltaMs).coerceIn(minEnd, maxEnd)

                                            val snapWindowMs = (snapThresholdPx / currentPxPerMs).toLong().coerceIn(25L, 500L)
                                            val snapped = if (currentSnapEnabled) {
                                                findNearestSnapTarget(
                                                    rawMs = rawTrimEndMs,
                                                    clipId = c.id,
                                                    allClips = currentAllClips,
                                                    playheadMs = currentPlayhead,
                                                    snapWindowMs = snapWindowMs,
                                                    includeZero = false,
                                                    includeClipEnds = true
                                                )?.coerceIn(minEnd, maxEnd)
                                            } else null

                                            currentOnSnapLine(snapped)
                                            val targetEnd = snapped ?: rawTrimEndMs
                                            val stepDelta = targetEnd - (c.timelineStartMs + c.durationMs)
                                            if (stepDelta != 0L) {
                                                currentOnTrimEnd(c, stepDelta)
                                            }
                                        }
                                    },
                                    onDragEnd = { currentOnSnapLine(null) },
                                    onDragCancel = { currentOnSnapLine(null) }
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

        // MIDPOINT JUNCTION BUTTONS ([⧓]) BETWEEN TOUCHING VISUAL CLIPS
        if (!isAudioLane) {
            for (i in 0 until sortedClips.size - 1) {
                val prevClip = sortedClips[i]
                val nextClip = sortedClips[i + 1]
                val prevEnd = prevClip.timelineStartMs + prevClip.durationMs
                if (abs(prevEnd - nextClip.timelineStartMs) <= 80L) {
                    val seamOffsetDp = with(density) { (nextClip.timelineStartMs * pxPerMs).toDp() }
                    val hasTransition = nextClip.transitionId != TransitionRegistry.NONE_ID

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .offset(x = (seamOffsetDp - 11.dp).coerceAtLeast(0.dp))
                            .size(22.dp)
                            .background(
                                color = if (hasTransition) Color(0xFFCE93D8) else Color(0xFF222222),
                                shape = RoundedCornerShape(5.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = Color.White,
                                shape = RoundedCornerShape(5.dp)
                            )
                            .clickable {
                                currentOnOpenTransition(nextClip.id)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CompareArrows,
                            contentDescription = "Edit Junction Transition",
                            tint = if (hasTransition) Color.Black else Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}