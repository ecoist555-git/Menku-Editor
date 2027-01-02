package com.personal.menkueditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AudioTray(
    selectedClip: Clip,
    onUpdateAudio: (volume: Float, isMuted: Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF161616))
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Tray Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Audio: ${selectedClip.title}",
                color = Color(0xFFCE93D8),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Done", tint = Color(0xFF03DAC5))
            }
        }

        Divider(color = Color(0xFF262626), thickness = 1.dp, modifier = Modifier.padding(vertical = 4.dp))

        // Volume Slider
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = if (selectedClip.isMuted || selectedClip.volume <= 0.01f) {
                    Icons.AutoMirrored.Filled.VolumeOff
                } else {
                    Icons.AutoMirrored.Filled.VolumeUp
                },
                contentDescription = "Volume",
                tint = if (selectedClip.isMuted) Color.Gray else Color(0xFFCE93D8),
                modifier = Modifier.size(18.dp)
            )

            Spacer(modifier = Modifier.width(6.dp))

            Slider(
                value = selectedClip.volume.coerceIn(0f, 1f),
                onValueChange = { newVol ->
                    onUpdateAudio(newVol, selectedClip.isMuted)
                },
                valueRange = 0f..1f,
                enabled = !selectedClip.isMuted,
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFFCE93D8),
                    activeTrackColor = Color(0xFFCE93D8)
                ),
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = if (selectedClip.isMuted) "Muted" else "${(selectedClip.volume * 100).toInt()}%",
                color = if (selectedClip.isMuted) Color(0xFFE57373) else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(42.dp)
            )

            IconButton(
                onClick = { onUpdateAudio(1.0f, false) },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Reset Volume", tint = Color.Gray, modifier = Modifier.size(14.dp))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Mute Switch Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1D1D1D), RoundedCornerShape(8.dp))
                .border(
                    width = 0.5.dp,
                    color = if (selectedClip.isMuted) Color(0xFFE57373) else Color(0xFF2B2B2B),
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Mute Clip Audio",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (selectedClip.mediaType == MediaType.VIDEO) {
                        "Silences this video clip's audio track"
                    } else {
                        "Silences this audio clip during playback"
                    },
                    color = Color.Gray,
                    fontSize = 10.sp
                )
            }
            Switch(
                checked = selectedClip.isMuted,
                onCheckedChange = { muted ->
                    onUpdateAudio(selectedClip.volume, muted)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFFE57373),
                    checkedTrackColor = Color(0xFF5C1A1A)
                )
            )
        }
    }
}
