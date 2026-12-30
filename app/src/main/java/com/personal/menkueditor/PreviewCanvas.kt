package com.personal.menkueditor

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

        Box(
            modifier = Modifier
                .size(canvasWidth, canvasHeight)
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        exoPlayer.setVideoTextureView(this)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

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
        }
    }
}
