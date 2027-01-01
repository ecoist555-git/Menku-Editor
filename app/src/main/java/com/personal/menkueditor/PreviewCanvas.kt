package com.personal.menkueditor

import android.opengl.GLSurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import java.util.Locale
import kotlin.math.abs

@Composable
fun PreviewCanvas(
    exoPlayer: ExoPlayer,
    visibleLayers: List<RenderLayerData>,
    activeTransition: ActiveTransitionState? = null,
    shouldSnapshotPrimaryVideo: Boolean = false,
    selectedClip: Clip?,
    camera: VirtualCamera = VirtualCamera(),
    isCameraMode: Boolean = false,
    isSnappingEnabled: Boolean = true,
    onUpdateTransform: (deltaX: Float, deltaY: Float, deltaScale: Float, deltaRot: Float) -> Unit,
    onUpdateCamera: (deltaX: Float, deltaY: Float, deltaZoom: Float, deltaRot: Float) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density

    val currentOnUpdateTransform by rememberUpdatedState(onUpdateTransform)
    val currentOnUpdateCamera by rememberUpdatedState(onUpdateCamera)
    val currentSelectedClip by rememberUpdatedState(selectedClip)
    val currentCamera by rememberUpdatedState(camera)
    val currentIsCameraMode by rememberUpdatedState(isCameraMode)
    val currentSnappingEnabled by rememberUpdatedState(isSnappingEnabled)

    var videoWidth by remember { mutableIntStateOf(16) }
    var videoHeight by remember { mutableIntStateOf(9) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    var glViewRef by remember { mutableStateOf<GLSurfaceView?>(null) }

    val renderer = remember(context) {
        GlVideoRenderer(
            context = context,
            onRequestRender = { glViewRef?.requestRender() },
            onVideoSurfaceReady = { surface ->
                glViewRef?.post {
                    exoPlayer.setVideoSurface(surface)
                }
            }
        )
    }

    DisposableEffect(renderer) {
        onDispose {
            exoPlayer.clearVideoSurface()
            renderer.release()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        val containerWidth = maxWidth
        val containerHeight = maxHeight
        val targetRatio = 16f / 9f
        val containerRatio = containerWidth / containerHeight

        val (canvasWidth, canvasHeight) = if (containerRatio > targetRatio) {
            Pair(containerHeight * targetRatio, containerHeight)
        } else {
            Pair(containerWidth, containerWidth / targetRatio)
        }

        // Push latest scene state (including transitions & FBO snapshot flags) to OpenGL Renderer
        SideEffect {
            renderer.updateScene(
                RenderSceneSnapshot(
                    layers = visibleLayers,
                    activeTransition = activeTransition,
                    shouldSnapshotPrimaryVideo = shouldSnapshotPrimaryVideo,
                    camera = camera,
                    canvasWidthDp = canvasWidth.value,
                    canvasHeightDp = canvasHeight.value,
                    videoWidth = videoWidth,
                    videoHeight = videoHeight
                )
            )
            glViewRef?.requestRender()
        }

        // 16:9 Viewport Box
        Box(
            modifier = Modifier
                .size(canvasWidth, canvasHeight)
                .clipToBounds()
                .background(Color.Black)
                // TRACKPAD MODE: Drag anywhere on canvas to pan Camera or move Selected Clip
                .pointerInput(selectedClip?.id, isCameraMode) {
                    if (isCameraMode || selectedClip != null) {
                        var rawX = 0f
                        var rawY = 0f
                        var lastAppliedX = 0f
                        var lastAppliedY = 0f

                        detectDragGestures(
                            onDragStart = {
                                if (currentIsCameraMode) {
                                    rawX = currentCamera.x
                                    rawY = currentCamera.y
                                } else {
                                    val t = currentSelectedClip?.transform
                                    rawX = t?.x ?: 0f
                                    rawY = t?.y ?: 0f
                                }
                                lastAppliedX = rawX
                                lastAppliedY = rawY
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val stepX = dragAmount.x / density
                                val stepY = dragAmount.y / density

                                if (currentIsCameraMode) {
                                    rawX -= stepX
                                    rawY -= stepY
                                } else {
                                    rawX += stepX
                                    rawY += stepY
                                }

                                val targetX = if (currentSnappingEnabled && abs(rawX) <= 12f) 0f else rawX
                                val targetY = if (currentSnappingEnabled && abs(rawY) <= 12f) 0f else rawY

                                val dx = targetX - lastAppliedX
                                val dy = targetY - lastAppliedY
                                lastAppliedX = targetX
                                lastAppliedY = targetY

                                if (dx != 0f || dy != 0f) {
                                    if (currentIsCameraMode) {
                                        currentOnUpdateCamera(dx, dy, 0f, 0f)
                                    } else {
                                        currentOnUpdateTransform(dx, dy, 0f, 0f)
                                    }
                                }
                            }
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // 1. Permanent OpenGL ES 2.0 Multi-Layer Surface
            AndroidView(
                factory = { ctx ->
                    GLSurfaceView(ctx).apply {
                        setEGLContextClientVersion(2)
                        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
                        preserveEGLContextOnPause = true
                        setRenderer(renderer)
                        renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                        glViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Empty canvas hint when no layers exist at playhead
            if (visibleLayers.isEmpty() && !isCameraMode) {
                Text(
                    text = "Tap a track, then '+ Video / Photo / Text'",
                    color = Color.DarkGray,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // 2. Transform Gizmo Overlay (Mirrors 2D Virtual Camera matrix)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        translationX = -camera.x * density,
                        translationY = -camera.y * density,
                        scaleX = camera.zoom,
                        scaleY = camera.zoom,
                        rotationZ = -camera.rotation
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selectedClip != null && !isCameraMode) {
                    val t = selectedClip.transform
                    Box(
                        modifier = Modifier
                            .offset(x = (t.x).dp, y = (t.y).dp)
                            .graphicsLayer(
                                scaleX = t.scale,
                                scaleY = t.scale,
                                rotationZ = t.rotation
                            )
                            .size(160.dp, 90.dp)
                            .border(1.5.dp, Color(0xFF03DAC5))
                    ) {
                        GizmoDot(selectedClip.id, Modifier.align(Alignment.TopStart)) { delta ->
                            currentOnUpdateTransform(0f, 0f, -delta / 100f, 0f)
                        }
                        GizmoDot(selectedClip.id, Modifier.align(Alignment.TopEnd)) { delta ->
                            currentOnUpdateTransform(0f, 0f, delta / 100f, 0f)
                        }
                        GizmoDot(selectedClip.id, Modifier.align(Alignment.BottomStart)) { delta ->
                            currentOnUpdateTransform(0f, 0f, -delta / 100f, 0f)
                        }
                        GizmoDot(selectedClip.id, Modifier.align(Alignment.BottomEnd)) { delta ->
                            currentOnUpdateTransform(0f, 0f, delta / 100f, 0f)
                        }

                        // Rotation Handle Stalk at bottom
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = 22.dp)
                                .size(16.dp)
                                .background(Color(0xFFFFB74D), CircleShape)
                                .border(1.dp, Color.White, CircleShape)
                                .pointerInput(selectedClip.id) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        currentOnUpdateTransform(0f, 0f, 0f, dragAmount.x)
                                    }
                                }
                        )
                    }
                }
            }

            // 3. Virtual Camera Viewfinder HUD Overlay
            if (isCameraMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(1.5.dp, Color(0xFFFFB74D).copy(alpha = 0.85f))
                ) {
                    Text(
                        text = String.format(Locale.US, "CAM  %.2fx  %.0f°", camera.zoom, camera.rotation),
                        color = Color(0xFFFFB74D),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.GizmoDot(
    clipId: String,
    modifier: Modifier,
    onDragCorner: (Float) -> Unit
) {
    val currentOnDragCorner by rememberUpdatedState(onDragCorner)

    Box(
        modifier = modifier
            .size(14.dp)
            .background(Color.White, CircleShape)
            .border(1.5.dp, Color(0xFF03DAC5), CircleShape)
            .pointerInput(clipId) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    currentOnDragCorner(dragAmount.x + dragAmount.y)
                }
            }
    )
}
