package com.personal.menkueditor

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun EffectsTray(
    selectedClip: Clip,
    onUpdateChromaKey: (ChromaKey) -> Unit,
    onUpdateDropShadow: (DropShadow) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Chroma Key, 1 = Drop Shadow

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
                text = selectedClip.title,
                color = Color(0xFF80CBC4),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                EffectsTabPill(label = "Chroma Key", isSelected = activeTab == 0) { activeTab = 0 }
                Spacer(modifier = Modifier.width(4.dp))
                EffectsTabPill(label = "Shadow", isSelected = activeTab == 1) { activeTab = 1 }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Done", tint = Color(0xFF03DAC5))
                }
            }
        }

        Divider(color = Color(0xFF262626), thickness = 1.dp, modifier = Modifier.padding(vertical = 4.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            if (activeTab == 0) {
                ChromaKeyPanel(
                    chroma = selectedClip.chromaKey,
                    onUpdate = onUpdateChromaKey
                )
            } else {
                DropShadowPanel(
                    shadow = selectedClip.dropShadow,
                    onUpdate = onUpdateDropShadow
                )
            }
        }
    }
}

@Composable
private fun EffectsTabPill(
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
private fun ChromaKeyPanel(
    chroma: ChromaKey,
    onUpdate: (ChromaKey) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Enable Chroma Key", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("Removes green/blue/solid backgrounds via GPU shader", color = Color.Gray, fontSize = 10.sp)
        }
        Switch(
            checked = chroma.isEnabled,
            onCheckedChange = { onUpdate(chroma.copy(isEnabled = it)) },
            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF03DAC5))
        )
    }

    Spacer(modifier = Modifier.height(6.dp))

    Text("Key Color", color = Color.Gray, fontSize = 10.sp, modifier = Modifier.padding(bottom = 6.dp))
    val keyColors = listOf(
        "#00FF00" to "Green",
        "#0000FF" to "Blue",
        "#00FFFF" to "Cyan",
        "#FF00FF" to "Magenta",
        "#000000" to "Black",
        "#FFFFFF" to "White"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        keyColors.forEach { (hex, name) ->
            val selected = chroma.colorHex.equals(hex, ignoreCase = true)
            val parsed = try { Color(AndroidColor.parseColor(hex)) } catch (_: Exception) { Color.Green }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(parsed, CircleShape)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) Color(0xFF03DAC5) else Color.Gray,
                            shape = CircleShape
                        )
                        .clickable {
                            onUpdate(chroma.copy(colorHex = hex, isEnabled = true))
                        }
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(name, color = if (selected) Color(0xFF03DAC5) else Color.Gray, fontSize = 9.sp)
            }
        }
    }

    EffectSliderRow(
        label = "Similarity",
        value = chroma.similarity,
        valueRange = 0.05f..0.85f,
        displayText = "${(chroma.similarity * 100).toInt()}%",
        enabled = chroma.isEnabled,
        color = Color(0xFF03DAC5),
        onValueChange = { onUpdate(chroma.copy(similarity = it)) },
        onReset = { onUpdate(chroma.copy(similarity = 0.35f)) }
    )

    EffectSliderRow(
        label = "Smooth",
        value = chroma.smoothness,
        valueRange = 0.01f..0.40f,
        displayText = "${(chroma.smoothness * 100).toInt()}%",
        enabled = chroma.isEnabled,
        color = Color(0xFF80CBC4),
        onValueChange = { onUpdate(chroma.copy(smoothness = it)) },
        onReset = { onUpdate(chroma.copy(smoothness = 0.10f)) }
    )
}

@Composable
private fun DropShadowPanel(
    shadow: DropShadow,
    onUpdate: (DropShadow) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Enable Drop Shadow", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("Soft directional blur for text, PNGs & video layers", color = Color.Gray, fontSize = 10.sp)
        }
        Switch(
            checked = shadow.isEnabled,
            onCheckedChange = { onUpdate(shadow.copy(isEnabled = it)) },
            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF03DAC5))
        )
    }

    Spacer(modifier = Modifier.height(6.dp))

    Text("Shadow Color", color = Color.Gray, fontSize = 10.sp, modifier = Modifier.padding(bottom = 6.dp))
    val shadowColors = listOf(
        "#B0000000" to "Black",
        "#C80D1B2A" to "Navy",
        "#C003DAC5" to "Cyan",
        "#C0FFFFFF" to "White",
        "#C0E53935" to "Red",
        "#C0FFB74D" to "Gold"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        shadowColors.forEach { (hex, name) ->
            val selected = shadow.colorHex.equals(hex, ignoreCase = true)
            val parsed = try { Color(AndroidColor.parseColor(hex)) } catch (_: Exception) { Color.Black }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(parsed, CircleShape)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) Color(0xFF03DAC5) else Color.Gray,
                            shape = CircleShape
                        )
                        .clickable {
                            onUpdate(shadow.copy(colorHex = hex, isEnabled = true))
                        }
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(name, color = if (selected) Color(0xFF03DAC5) else Color.Gray, fontSize = 9.sp)
            }
        }
    }

    EffectSliderRow(
        label = "Offset X",
        value = shadow.offsetX,
        valueRange = -40f..40f,
        displayText = "${shadow.offsetX.toInt()}px",
        enabled = shadow.isEnabled,
        color = Color(0xFF03DAC5),
        onValueChange = { onUpdate(shadow.copy(offsetX = it)) },
        onReset = { onUpdate(shadow.copy(offsetX = 8f)) }
    )

    EffectSliderRow(
        label = "Offset Y",
        value = shadow.offsetY,
        valueRange = -40f..40f,
        displayText = "${shadow.offsetY.toInt()}px",
        enabled = shadow.isEnabled,
        color = Color(0xFF03DAC5),
        onValueChange = { onUpdate(shadow.copy(offsetY = it)) },
        onReset = { onUpdate(shadow.copy(offsetY = 8f)) }
    )

    EffectSliderRow(
        label = "Softness",
        value = shadow.blurRadius,
        valueRange = 0f..30f,
        displayText = String.format(Locale.US, "%.0fpx", shadow.blurRadius),
        enabled = shadow.isEnabled,
        color = Color(0xFFFFB74D),
        onValueChange = { onUpdate(shadow.copy(blurRadius = it)) },
        onReset = { onUpdate(shadow.copy(blurRadius = 10f)) }
    )
}

@Composable
private fun EffectSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayText: String,
    enabled: Boolean,
    color: Color,
    onValueChange: (Float) -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.Gray, fontSize = 11.sp, modifier = Modifier.width(56.dp))
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = displayText,
            color = if (enabled) Color.White else Color.DarkGray,
            fontSize = 10.sp,
            modifier = Modifier.width(36.dp)
        )
        IconButton(onClick = onReset, enabled = enabled, modifier = Modifier.size(24.dp)) {
            Icon(Icons.Default.Refresh, contentDescription = "Reset", tint = Color.Gray, modifier = Modifier.size(14.dp))
        }
    }
}
