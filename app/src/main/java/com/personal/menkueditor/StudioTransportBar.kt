package com.personal.menkueditor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Diamond
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun StudioTransportBar(
    playheadMs: Long,
    isPlaying: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    canKeyframe: Boolean,
    hasKeyframeAtPlayhead: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleKeyframe: () -> Unit,
    onTogglePlay: () -> Unit,
    onAddTrack: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF1E1E1E))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left Controls: Exit + Undo / Redo
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onExit,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Exit", tint = Color(0xFFE57373), modifier = Modifier.size(18.dp))
            }

            Spacer(modifier = Modifier.width(2.dp))

            IconButton(
                onClick = onUndo,
                enabled = canUndo,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (canUndo) Color.White else Color.DarkGray,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onRedo,
                enabled = canRedo,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (canRedo) Color.White else Color.DarkGray,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Center Transport: Timecode + Play Button + Keyframe Diamond!
        Row(verticalAlignment = Alignment.CenterVertically) {
            val sec = playheadMs / 1000
            val ms = (playheadMs % 1000) / 10
            Text(
                text = String.format(Locale.US, "%02d:%02d.%02d", sec / 60, sec % 60, ms),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.width(8.dp))

            // Play / Pause Button
            IconButton(
                onClick = onTogglePlay,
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

            Spacer(modifier = Modifier.width(6.dp))

            // Keyframe Diamond Button
            IconButton(
                onClick = onToggleKeyframe,
                enabled = canKeyframe,
                modifier = Modifier.size(30.dp)
            ) {
                if (hasKeyframeAtPlayhead) {
                    Icon(
                        Icons.Default.Diamond,
                        contentDescription = "Remove Keyframe",
                        tint = Color(0xFF03DAC5),
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Icon(
                        Icons.Outlined.Diamond,
                        contentDescription = "Add Keyframe",
                        tint = if (canKeyframe) Color(0xFFFFD54F) else Color.DarkGray,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Add Layer Button
        Button(
            onClick = onAddTrack,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E2E2E)),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            shape = RoundedCornerShape(6.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFF03DAC5), modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(2.dp))
            Text("Layer", color = Color.White, fontSize = 11.sp)
        }
    }
}
