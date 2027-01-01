package com.personal.menkueditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun TransitionTray(
    selectedClip: Clip,
    onSelectTransition: (transitionId: String, durationMs: Long, applyToBelow: Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val maxDurSec = (selectedClip.durationMs / 1000f).coerceIn(0.3f, 2.5f)
    val currentDurSec = (selectedClip.transitionDurationMs / 1000f).coerceIn(0.2f, maxDurSec)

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
                text = "Transition: ${selectedClip.title}",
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

        Text(
            text = "Entry Effect (Plug-and-Play GLSL Shaders)",
            color = Color.Gray,
            fontSize = 10.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )

        // Transition Preset Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TransitionChip(
                label = "None",
                isSelected = selectedClip.transitionId == TransitionRegistry.NONE_ID,
                onClick = {
                    onSelectTransition(
                        TransitionRegistry.NONE_ID,
                        selectedClip.transitionDurationMs,
                        selectedClip.applyTransitionToLayersBelow
                    )
                }
            )

            TransitionRegistry.ALL.forEach { spec ->
                TransitionChip(
                    label = spec.name,
                    isSelected = selectedClip.transitionId == spec.id,
                    onClick = {
                        onSelectTransition(
                            spec.id,
                            selectedClip.transitionDurationMs,
                            selectedClip.applyTransitionToLayersBelow
                        )
                    }
                )
            }
        }

        // Duration Slider
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Duration", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.width(58.dp))

            Slider(
                value = currentDurSec,
                onValueChange = { newSec ->
                    val newMs = (newSec * 1000f).toLong().coerceIn(200L, (maxDurSec * 1000f).toLong())
                    onSelectTransition(
                        selectedClip.transitionId,
                        newMs,
                        selectedClip.applyTransitionToLayersBelow
                    )
                },
                valueRange = 0.2f..maxDurSec,
                enabled = selectedClip.transitionId != TransitionRegistry.NONE_ID,
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFFCE93D8),
                    activeTrackColor = Color(0xFFCE93D8)
                ),
                modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = String.format(Locale.US, "%.2fs", currentDurSec),
                color = if (selectedClip.transitionId != TransitionRegistry.NONE_ID) Color.White else Color.DarkGray,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(42.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Compound Transition Toggle: [x] Apply to layers below
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1D1D1D), RoundedCornerShape(8.dp))
                .border(
                    width = 0.5.dp,
                    color = if (selectedClip.applyTransitionToLayersBelow) Color(0xFFCE93D8) else Color(0xFF2B2B2B),
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Apply to layers below",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Flattens underlying tracks into dual offscreen textures during transition",
                    color = Color.Gray,
                    fontSize = 10.sp
                )
            }
            Switch(
                checked = selectedClip.applyTransitionToLayersBelow,
                onCheckedChange = { checked ->
                    onSelectTransition(
                        selectedClip.transitionId,
                        selectedClip.transitionDurationMs,
                        checked
                    )
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFFCE93D8),
                    checkedTrackColor = Color(0xFF4A148C)
                )
            )
        }
    }
}

@Composable
private fun TransitionChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .background(
                color = if (isSelected) Color(0xFFCE93D8) else Color(0xFF242424),
                shape = RoundedCornerShape(8.dp)
            )
            .border(
                width = 0.5.dp,
                color = if (isSelected) Color(0xFFCE93D8) else Color(0xFF3A3A3A),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isSelected) Color.Black else Color.LightGray,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
