package com.personal.menkueditor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.hypot

@Composable
fun TransformTray(
    selectedClip: Clip?,
    camera: VirtualCamera = VirtualCamera(),
    cameraKeyframes: List<TransformKeyframe> = emptyList(),
    isCameraMode: Boolean = false,
    projectDurationMs: Long = 15000L,
    playheadMs: Long,
    hasKeyframeAtPlayhead: Boolean = false,
    onSeek: (Long) -> Unit = {},
    onToggleKeyframe: () -> Unit = {},
    isSnappingEnabled: Boolean,
    onToggleSnapping: (Boolean) -> Unit,
    onUpdateTransform: (deltaX: Float, deltaY: Float, deltaScale: Float, deltaRot: Float) -> Unit,
    onSetExactTransform: (x: Float?, y: Float?, scale: Float?, rot: Float?) -> Unit,
    onUpdateKeyframeCurve: (keyframeId: String, easing: EasingCurve, p1x: Float, p1y: Float, p2x: Float, p2y: Float) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val curX = if (isCameraMode) camera.x else (selectedClip?.transform?.x ?: 0f)
    val curY = if (isCameraMode) camera.y else (selectedClip?.transform?.y ?: 0f)
    val curScale = if (isCameraMode) camera.zoom else (selectedClip?.transform?.scale ?: 1.0f)
    val curRot = if (isCameraMode) camera.rotation else (selectedClip?.transform?.rotation ?: 0f)

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Transform, 1 = Motion Curve

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF161616))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        // Tray Header with Mode Tabs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isCameraMode) "2D Virtual Camera" else (selectedClip?.title ?: "Transform"),
                color = if (isCameraMode) Color(0xFFFFB74D) else Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                TrayTabPill(label = if (isCameraMode) "Camera" else "Transform", isSelected = activeTab == 0) { activeTab = 0 }
                Spacer(modifier = Modifier.width(4.dp))
                TrayTabPill(label = "Curve", isSelected = activeTab == 1) { activeTab = 1 }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Done", tint = Color(0xFF03DAC5))
                }
            }
        }

        Divider(color = Color(0xFF262626), thickness = 1.dp, modifier = Modifier.padding(vertical = 4.dp))

        // Pinned Focused Clip / Camera Keyframe Track
        FocusedKeyframeTrackStrip(
            selectedClip = selectedClip,
            cameraKeyframes = cameraKeyframes,
            isCameraMode = isCameraMode,
            projectDurationMs = projectDurationMs,
            playheadMs = playheadMs,
            hasKeyframeAtPlayhead = hasKeyframeAtPlayhead,
            onSeek = onSeek,
            onToggleKeyframe = onToggleKeyframe
        )

        Spacer(modifier = Modifier.height(6.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            if (activeTab == 0) {
                // Position X Control
                TransformRow(
                    label = if (isCameraMode) "Cam X" else "Pos X",
                    value = curX,
                    valueRange = -400f..400f,
                    formatSuffix = "px",
                    onSliderChange = { onUpdateTransform(it - curX, 0f, 0f, 0f) },
                    onReset = { onSetExactTransform(0f, null, null, null) },
                    onTextChange = { num -> onSetExactTransform(num, null, null, null) },
                    color = Color(0xFF03DAC5)
                )

                // Position Y Control
                TransformRow(
                    label = if (isCameraMode) "Cam Y" else "Pos Y",
                    value = curY,
                    valueRange = -400f..400f,
                    formatSuffix = "px",
                    onSliderChange = { onUpdateTransform(0f, it - curY, 0f, 0f) },
                    onReset = { onSetExactTransform(null, 0f, null, null) },
                    onTextChange = { num -> onSetExactTransform(null, num, null, null) },
                    color = Color(0xFF03DAC5)
                )

                // Scale / Zoom Control
                TransformRow(
                    label = if (isCameraMode) "Zoom" else "Scale",
                    value = curScale,
                    valueRange = if (isCameraMode) 0.25f..3.0f else 0.1f..3.0f,
                    formatSuffix = "x",
                    isDecimal = true,
                    onSliderChange = { onUpdateTransform(0f, 0f, it - curScale, 0f) },
                    onReset = { onSetExactTransform(null, null, 1.0f, null) },
                    onTextChange = { num -> onSetExactTransform(null, null, num.coerceIn(0.1f, 3.5f), null) },
                    color = Color(0xFFFFB74D)
                )

                // Rotation / Camera Tilt Control
                TransformRow(
                    label = if (isCameraMode) "Tilt" else "Rotate",
                    value = curRot,
                    valueRange = if (isCameraMode) -180f..180f else 0f..360f,
                    formatSuffix = "°",
                    onSliderChange = { onUpdateTransform(0f, 0f, 0f, it - curRot) },
                    onReset = { onSetExactTransform(null, null, null, 0f) },
                    onTextChange = { num ->
                        val clamped = if (isCameraMode) num.coerceIn(-180f, 180f) else (num % 360f)
                        onSetExactTransform(null, null, null, clamped)
                    },
                    color = Color(0xFFB388FF)
                )

                // Center Magnet Snapping Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Center Magnet Snapping", color = Color.LightGray, fontSize = 11.sp)
                    Switch(
                        checked = isSnappingEnabled,
                        onCheckedChange = onToggleSnapping,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF03DAC5))
                    )
                }
            } else {
                val keyframesSource = if (isCameraMode) cameraKeyframes else (selectedClip?.keyframes ?: emptyList())
                val startOffsetMs = if (isCameraMode) 0L else (selectedClip?.timelineStartMs ?: 0L)
                MotionCurveEditor(
                    keyframes = keyframesSource,
                    baseStartMs = startOffsetMs,
                    playheadMs = playheadMs,
                    isCameraMode = isCameraMode,
                    onUpdateKeyframeCurve = onUpdateKeyframeCurve
                )
            }
        }
    }
}

@Composable
private fun FocusedKeyframeTrackStrip(
    selectedClip: Clip?,
    cameraKeyframes: List<TransformKeyframe>,
    isCameraMode: Boolean,
    projectDurationMs: Long,
    playheadMs: Long,
    hasKeyframeAtPlayhead: Boolean,
    onSeek: (Long) -> Unit,
    onToggleKeyframe: () -> Unit
) {
    val startMs = if (isCameraMode) 0L else (selectedClip?.timelineStartMs ?: 0L)
    val durationMs = if (isCameraMode) projectDurationMs else (selectedClip?.durationMs ?: 1000L)
    val keyframes = if (isCameraMode) cameraKeyframes else (selectedClip?.keyframes ?: emptyList())

    val stripColor = if (isCameraMode) {
        Color(0xFF5D4037)
    } else {
        when (selectedClip?.mediaType) {
            MediaType.VIDEO -> Color(0xFF1E88E5)
            MediaType.IMAGE -> Color(0xFF43A047)
            MediaType.TEXT -> Color(0xFFFB8C00)
            MediaType.AUDIO -> Color(0xFF8E24AA)
            null -> Color(0xFF2E2E2E)
        }
    }

    val density = LocalDensity.current
    val pixelsPerSecondDp = 64.dp
    val pxPerMs = with(density) { pixelsPerSecondDp.toPx() } / 1000f
    val currentPxPerMs by rememberUpdatedState(pxPerMs)
    val currentStartMs by rememberUpdatedState(startMs)
    val currentDurationMs by rememberUpdatedState(durationMs)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val scrollState = rememberScrollState()

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .background(Color(0xFF101010), RoundedCornerShape(6.dp))
                .border(0.5.dp, Color(0xFF2A2A2A), RoundedCornerShape(6.dp))
        ) {
            val halfWidth = maxWidth / 2
            val stripWidthDp = with(density) { (durationMs * pxPerMs).toDp().coerceAtLeast(36.dp) }

            LaunchedEffect(scrollState.value, scrollState.isScrollInProgress) {
                if (scrollState.isScrollInProgress) {
                    val relMs = (scrollState.value / currentPxPerMs).toLong().coerceIn(0L, currentDurationMs)
                    currentOnSeek(currentStartMs + relMs)
                }
            }

            LaunchedEffect(playheadMs, startMs, durationMs) {
                if (!scrollState.isScrollInProgress) {
                    val relMs = (playheadMs - startMs).coerceIn(0L, durationMs)
                    scrollState.scrollTo((relMs * pxPerMs).toInt())
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(scrollState)
            ) {
                Spacer(modifier = Modifier.width(halfWidth))

                Column(
                    modifier = Modifier
                        .width(stripWidthDp)
                        .fillMaxHeight()
                ) {
                    // Mini Second Ticks
                    val totalSecs = (durationMs / 1000L).toInt() + 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                            .background(Color(0xFF181818))
                    ) {
                        for (s in 0 until totalSecs) {
                            val remainingMs = (durationMs - s * 1000L).coerceIn(0L, 1000L)
                            if (remainingMs > 0L) {
                                val cellDp = with(density) { (remainingMs * pxPerMs).toDp() }
                                val labelSec = (startMs / 1000L) + s
                                Box(
                                    modifier = Modifier
                                        .width(cellDp)
                                        .fillMaxHeight()
                                        .border(0.5.dp, Color(0xFF242424))
                                        .padding(start = 3.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text("${labelSec}s", color = Color.Gray, fontSize = 8.sp, maxLines = 1)
                                }
                            }
                        }
                    }

                    // Active Clip / Camera Strip + Interactive Keyframe Diamonds
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .padding(vertical = 2.dp)
                            .background(stripColor, RoundedCornerShape(5.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                    ) {
                        Text(
                            text = if (isCameraMode) "2D Camera Timeline" else (selectedClip?.title ?: ""),
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )

                        val diamondSize = 9.dp
                        val maxOffsetDp = (stripWidthDp - diamondSize - 4.dp).coerceAtLeast(2.dp)
                        keyframes
                            .filter { it.timeOffsetMs in 0L..durationMs }
                            .forEach { kf ->
                                val kfCenterDp = with(density) { (kf.timeOffsetMs * pxPerMs).toDp() }
                                val clampedX = (kfCenterDp - (diamondSize / 2)).coerceIn(2.dp, maxOffsetDp)
                                val isAtPlayhead = kotlin.math.abs((startMs + kf.timeOffsetMs) - playheadMs) <= 60L

                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .offset(x = clampedX, y = (-3).dp)
                                        .size(diamondSize)
                                        .rotate(45f)
                                        .background(if (isAtPlayhead) Color(0xFFFFD54F) else Color(0xFF03DAC5))
                                        .border(1.dp, Color.White)
                                        .clickable {
                                            currentOnSeek(startMs + kf.timeOffsetMs)
                                        }
                                )
                            }
                    }
                }

                Spacer(modifier = Modifier.width(halfWidth))
            }

            // Fixed Center Cyan Needle
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(2.dp)
                    .align(Alignment.Center)
                    .background(Color(0xFF03DAC5))
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        // Direct Keyframe Add / Remove Button inside the Tray
        IconButton(
            onClick = onToggleKeyframe,
            modifier = Modifier
                .size(38.dp)
                .background(Color(0xFF222222), RoundedCornerShape(8.dp))
                .border(
                    0.5.dp,
                    if (hasKeyframeAtPlayhead) Color(0xFF03DAC5) else Color(0xFF333333),
                    RoundedCornerShape(8.dp)
                )
        ) {
            Icon(
                imageVector = if (hasKeyframeAtPlayhead) Icons.Default.Diamond else Icons.Outlined.Diamond,
                contentDescription = if (hasKeyframeAtPlayhead) "Remove Keyframe" else "Add Keyframe",
                tint = if (hasKeyframeAtPlayhead) Color(0xFF03DAC5) else Color(0xFFFFD54F),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun TrayTabPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .background(
                if (isSelected) Color(0xFF03DAC5) else Color(0xFF262626),
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isSelected) Color.Black else Color.LightGray,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun MotionCurveEditor(
    keyframes: List<TransformKeyframe>,
    baseStartMs: Long,
    playheadMs: Long,
    isCameraMode: Boolean,
    onUpdateKeyframeCurve: (keyframeId: String, easing: EasingCurve, p1x: Float, p1y: Float, p2x: Float, p2y: Float) -> Unit
) {
    val sortedKfs = keyframes.sortedBy { it.timeOffsetMs }
    if (sortedKfs.size < 2) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .background(Color(0xFF101010), RoundedCornerShape(8.dp))
                .border(0.5.dp, Color(0xFF2A2A2A), RoundedCornerShape(8.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isCameraMode) {
                    "Scrub the track above and tap ◇+ at 2 timestamps to shape camera curves."
                } else {
                    "Scrub the clip track above and tap ◇+ at 2 timestamps to shape motion curves."
                },
                color = Color.Gray,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val relMs = playheadMs - baseStartMs
    val idx = sortedKfs.indexOfLast { it.timeOffsetMs <= relMs }
    val segIndex = when {
        idx < 0 -> 0
        idx >= sortedKfs.size - 1 -> sortedKfs.size - 2
        else -> idx
    }
    val k1 = sortedKfs[segIndex]
    val k2 = sortedKfs[segIndex + 1]

    val segmentFraction = if (relMs in k1.timeOffsetMs..k2.timeOffsetMs) {
        val span = (k2.timeOffsetMs - k1.timeOffsetMs).toFloat().coerceAtLeast(1f)
        ((relMs - k1.timeOffsetMs) / span).coerceIn(0f, 1f)
    } else null

    Text(
        text = String.format(
            Locale.US,
            "%s Kf #%d → Kf #%d (%.2fs → %.2fs)",
            if (isCameraMode) "Cam" else "Segment",
            segIndex + 1,
            segIndex + 2,
            k1.timeOffsetMs / 1000f,
            k2.timeOffsetMs / 1000f
        ),
        color = Color(0xFF80CBC4),
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 6.dp)
    )

    // Curve Preset Selector Chips
    val presets = listOf(
        EasingCurve.LINEAR to "Linear",
        EasingCurve.EASE_IN to "Ease In",
        EasingCurve.EASE_OUT to "Ease Out",
        EasingCurve.EASE_IN_OUT to "In-Out",
        EasingCurve.OVERSHOOT to "Spring",
        EasingCurve.BOUNCE to "Bounce",
        EasingCurve.CUSTOM_BEZIER to "Custom"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        presets.forEach { (curve, label) ->
            val selected = k1.easing == curve
            Box(
                modifier = Modifier
                    .background(
                        if (selected) Color(0xFF03DAC5) else Color(0xFF242424),
                        RoundedCornerShape(6.dp)
                    )
                    .border(
                        0.5.dp,
                        if (selected) Color(0xFF03DAC5) else Color(0xFF3A3A3A),
                        RoundedCornerShape(6.dp)
                    )
                    .clickable {
                        val pts = presetBezierPoints(curve)
                        onUpdateKeyframeCurve(k1.id, curve, pts[0], pts[1], pts[2], pts[3])
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.Black else Color.LightGray,
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }

    // Visual Interactive Cubic Bezier Curve Graph
    CubicBezierGraph(
        keyframe = k1,
        playheadFraction = segmentFraction,
        onDragHandle = { p1x, p1y, p2x, p2y ->
            onUpdateKeyframeCurve(k1.id, EasingCurve.CUSTOM_BEZIER, p1x, p1y, p2x, p2y)
        }
    )
}

@Composable
private fun CubicBezierGraph(
    keyframe: TransformKeyframe,
    playheadFraction: Float?,
    onDragHandle: (p1x: Float, p1y: Float, p2x: Float, p2y: Float) -> Unit
) {
    val currentKf by rememberUpdatedState(keyframe)
    val currentOnDragHandle by rememberUpdatedState(onDragHandle)
    val touchRadiusPx = with(LocalDensity.current) { 36.dp.toPx() }

    val minY = -0.4f
    val maxY = 1.6f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .background(Color(0xFF101010), RoundedCornerShape(8.dp))
            .border(0.5.dp, Color(0xFF2B2B2B), RoundedCornerShape(8.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(keyframe.id) {
                    var activeHandle = 0 // 1 = P1, 2 = P2

                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val padH = 22.dp.toPx()
                            val padV = 14.dp.toPx()
                            val innerW = (size.width - padH * 2).coerceAtLeast(1f)
                            val innerH = (size.height - padV * 2).coerceAtLeast(1f)

                            fun toSX(x: Float) = padH + x * innerW
                            fun toSY(y: Float) = padV + (maxY - y) / (maxY - minY) * innerH

                            val kf = currentKf
                            if (kf.easing == EasingCurve.BOUNCE) {
                                activeHandle = 0
                                return@detectDragGestures
                            }

                            val p1Screen = Offset(toSX(kf.bezierP1X), toSY(kf.bezierP1Y))
                            val p2Screen = Offset(toSX(kf.bezierP2X), toSY(kf.bezierP2Y))
                            val d1 = hypot(startOffset.x - p1Screen.x, startOffset.y - p1Screen.y)
                            val d2 = hypot(startOffset.x - p2Screen.x, startOffset.y - p2Screen.y)

                            activeHandle = when {
                                d1 <= d2 && d1 <= touchRadiusPx -> 1
                                d2 < d1 && d2 <= touchRadiusPx -> 2
                                else -> 0
                            }
                        },
                        onDrag = { change, _ ->
                            if (activeHandle == 0) return@detectDragGestures
                            change.consume()

                            val padH = 22.dp.toPx()
                            val padV = 14.dp.toPx()
                            val innerW = (size.width - padH * 2).coerceAtLeast(1f)
                            val innerH = (size.height - padV * 2).coerceAtLeast(1f)

                            val normX = ((change.position.x - padH) / innerW).coerceIn(0f, 1f)
                            val normY = (maxY - ((change.position.y - padV) / innerH) * (maxY - minY)).coerceIn(minY, maxY)

                            val kf = currentKf
                            if (activeHandle == 1) {
                                currentOnDragHandle(normX, normY, kf.bezierP2X, kf.bezierP2Y)
                            } else {
                                currentOnDragHandle(kf.bezierP1X, kf.bezierP1Y, normX, normY)
                            }
                        },
                        onDragEnd = { activeHandle = 0 },
                        onDragCancel = { activeHandle = 0 }
                    )
                }
        ) {
            val padH = 22.dp.toPx()
            val padV = 14.dp.toPx()
            val innerW = (size.width - padH * 2).coerceAtLeast(1f)
            val innerH = (size.height - padV * 2).coerceAtLeast(1f)

            fun toSX(x: Float) = padH + x * innerW
            fun toSY(y: Float) = padV + (maxY - y) / (maxY - minY) * innerH

            // Unit square [0..1] x [0..1] bounds + grid
            val left = toSX(0f)
            val right = toSX(1f)
            val top = toSY(1f)
            val bottom = toSY(0f)

            for (i in 0..4) {
                val frac = i / 4f
                val gx = toSX(frac)
                val gy = toSY(frac)
                val gridColor = if (i == 0 || i == 4) Color(0xFF363636) else Color(0xFF202020)
                drawLine(gridColor, Offset(gx, top), Offset(gx, bottom), strokeWidth = 1.dp.toPx())
                drawLine(gridColor, Offset(left, gy), Offset(right, gy), strokeWidth = 1.dp.toPx())
            }

            // Linear reference diagonal
            drawLine(
                color = Color(0xFF2C2C2C),
                start = Offset(left, bottom),
                end = Offset(right, top),
                strokeWidth = 1.dp.toPx()
            )

            // Sampled Motion Curve Path
            val path = Path()
            val steps = 48
            for (i in 0..steps) {
                val fx = i / steps.toFloat()
                val fy = evaluateEasing(
                    fraction = fx,
                    easing = keyframe.easing,
                    p1x = keyframe.bezierP1X,
                    p1y = keyframe.bezierP1Y,
                    p2x = keyframe.bezierP2X,
                    p2y = keyframe.bezierP2Y
                )
                val sx = toSX(fx)
                val sy = toSY(fy)
                if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            }
            drawPath(
                path = path,
                color = Color(0xFF03DAC5),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )

            // Tangent Handles (hidden for procedural Bounce curve)
            if (keyframe.easing != EasingCurve.BOUNCE) {
                val p1 = Offset(toSX(keyframe.bezierP1X), toSY(keyframe.bezierP1Y))
                val p2 = Offset(toSX(keyframe.bezierP2X), toSY(keyframe.bezierP2Y))

                drawLine(Color(0xFFFFB74D), Offset(left, bottom), p1, strokeWidth = 1.5.dp.toPx())
                drawLine(Color(0xFFB388FF), Offset(right, top), p2, strokeWidth = 1.5.dp.toPx())

                val handleR = 7.dp.toPx()
                drawCircle(Color(0xFFFFB74D), radius = handleR, center = p1)
                drawCircle(Color.White, radius = handleR, center = p1, style = Stroke(width = 1.5.dp.toPx()))

                drawCircle(Color(0xFFB388FF), radius = handleR, center = p2)
                drawCircle(Color.White, radius = handleR, center = p2, style = Stroke(width = 1.5.dp.toPx()))
            }

            // Live Playhead Progress Dot along the curve
            if (playheadFraction != null) {
                val py = evaluateEasing(
                    fraction = playheadFraction,
                    easing = keyframe.easing,
                    p1x = keyframe.bezierP1X,
                    p1y = keyframe.bezierP1Y,
                    p2x = keyframe.bezierP2X,
                    p2y = keyframe.bezierP2Y
                )
                val dotCenter = Offset(toSX(playheadFraction), toSY(py))
                drawCircle(Color(0xFFFFD54F), radius = 5.dp.toPx(), center = dotCenter)
                drawCircle(Color.Black, radius = 5.dp.toPx(), center = dotCenter, style = Stroke(width = 1.dp.toPx()))
            }
        }

        // Handle numeric readout in bottom-right corner
        Text(
            text = if (keyframe.easing == EasingCurve.BOUNCE) {
                "Procedural Bounce"
            } else {
                String.format(
                    Locale.US,
                    "P1(%.2f, %.2f)  P2(%.2f, %.2f)",
                    keyframe.bezierP1X,
                    keyframe.bezierP1Y,
                    keyframe.bezierP2X,
                    keyframe.bezierP2Y
                )
            },
            color = Color.Gray,
            fontSize = 9.sp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun TransformRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    formatSuffix: String,
    isDecimal: Boolean = false,
    onSliderChange: (Float) -> Unit,
    onReset: () -> Unit,
    onTextChange: (Float) -> Unit,
    color: Color
) {
    val displayVal = if (isDecimal) {
        String.format(Locale.US, "%.2f", value)
    } else {
        value.toInt().toString()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = Color.Gray, fontSize = 11.sp, modifier = Modifier.width(46.dp))

        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onSliderChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(6.dp))

        // Direct Editable Number Box
        Box(
            modifier = Modifier
                .width(55.dp)
                .height(24.dp)
                .background(Color(0xFF222222), RoundedCornerShape(4.dp))
                .border(0.5.dp, Color(0xFF333333), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicTextField(
                value = "$displayVal$formatSuffix",
                onValueChange = { str ->
                    val clean = str.replace(formatSuffix, "").trim()
                    clean.toFloatOrNull()?.let { onTextChange(it) }
                },
                textStyle = TextStyle(color = Color.White, fontSize = 10.sp, textAlign = TextAlign.Center),
                cursorBrush = SolidColor(Color(0xFF03DAC5)),
                singleLine = true
            )
        }

        // Reset Button
        IconButton(onClick = onReset, modifier = Modifier.size(24.dp)) {
            Icon(Icons.Default.Refresh, contentDescription = "Reset", tint = Color.Gray, modifier = Modifier.size(14.dp))
        }
    }
}
