package com.personal.menkueditor

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer

@Composable
fun PreviewCanvas(
    exoPlayer: ExoPlayer,
    activeVideoClip: Clip?,
    selectedClip: Clip?,
    onUpdateTransform: (deltaX: Float, deltaY: Float, deltaScale: Float, deltaRot: Float) -> Unit,
    modifier: Modifier = Modifier
) {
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

        // 16:9 Viewport Box
        Box(
            modifier = Modifier
                .size(canvasWidth, canvasHeight)
                .background(Color.Black)
                // TRACKPAD MODE: Drag anywhere on canvas to move selected clip (even off-screen!)
                .pointerInput(selectedClip?.id) {
                    if (selectedClip != null) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onUpdateTransform(dragAmount.x, dragAmount.y, 0f, 0f)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // Video Surface
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        exoPlayer.setVideoTextureView(this)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Placeholder / Text overlay when no video is active
            if (activeVideoClip == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "CANVAS PREVIEW (16:9)",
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
                                text = "Tap a track, then '+ Media' to add video",
                                color = Color.Gray,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // --- THE TRANSFORM GIZMO (4 Corner Dots + Rotation Arc Handle) ---
            if (selectedClip != null) {
                val t = selectedClip.transform
                Box(
                    modifier = Modifier
                        .offset(x = (t.x).dp, y = (t.y).dp)
                        .graphicsLayer(
                            scaleX = t.scale,
                            scaleY = t.scale,
                            rotationZ = t.rotation
                        )
                        .size(160.dp, 90.dp) // Scalable bounding quad
                        .border(1.5.dp, Color(0xFF03DAC5))
                ) {
                    // 4 Corner Dots for scaling
                    GizmoDot(Modifier.align(Alignment.TopStart)) { delta -> onUpdateTransform(0f, 0f, -delta / 100f, 0f) }
                    GizmoDot(Modifier.align(Alignment.TopEnd)) { delta -> onUpdateTransform(0f, 0f, delta / 100f, 0f) }
                    GizmoDot(Modifier.align(Alignment.BottomStart)) { delta -> onUpdateTransform(0f, 0f, -delta / 100f, 0f) }
                    GizmoDot(Modifier.align(Alignment.BottomEnd)) { delta -> onUpdateTransform(0f, 0f, delta / 100f, 0f) }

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
                                    onUpdateTransform(0f, 0f, 0f, dragAmount.x)
                                }
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.GizmoDot(modifier: Modifier, onDragCorner: (Float) -> Unit) {
    Box(
        modifier = modifier
            .size(14.dp)
            .background(Color.White, CircleShape)
            .border(1.5.dp, Color(0xFF03DAC5), CircleShape)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDragCorner(dragAmount.x + dragAmount.y)
                }
            }
    )
}
