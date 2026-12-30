package com.personal.menkueditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun TransformTray(
    selectedClip: Clip,
    isSnappingEnabled: Boolean,
    onToggleSnapping: (Boolean) -> Unit,
    onUpdateTransform: (deltaX: Float, deltaY: Float, deltaScale: Float, deltaRot: Float) -> Unit,
    onSetExactTransform: (x: Float?, y: Float?, scale: Float?, rot: Float?) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = selectedClip.transform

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
                text = "Transform: ${selectedClip.title}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Done", tint = Color(0xFF03DAC5))
            }
        }

        Divider(color = Color(0xFF262626), thickness = 1.dp, modifier = Modifier.padding(vertical = 4.dp))

        // Position X Control
        TransformRow(
            label = "Pos X",
            value = t.x,
            valueRange = -400f..400f,
            formatSuffix = "px",
            onSliderChange = { onUpdateTransform(it - t.x, 0f, 0f, 0f) },
            onReset = { onSetExactTransform(0f, null, null, null) },
            onTextChange = { num -> onSetExactTransform(num, null, null, null) },
            color = Color(0xFF03DAC5)
        )

        // Position Y Control
        TransformRow(
            label = "Pos Y",
            value = t.y,
            valueRange = -400f..400f,
            formatSuffix = "px",
            onSliderChange = { onUpdateTransform(0f, it - t.y, 0f, 0f) },
            onReset = { onSetExactTransform(null, 0f, null, null) },
            onTextChange = { num -> onSetExactTransform(null, num, null, null) },
            color = Color(0xFF03DAC5)
        )

        // Scale Control
        TransformRow(
            label = "Scale",
            value = t.scale,
            valueRange = 0.1f..3.0f,
            formatSuffix = "x",
            isDecimal = true,
            onSliderChange = { onUpdateTransform(0f, 0f, it - t.scale, 0f) },
            onReset = { onSetExactTransform(null, null, 1.0f, null) },
            onTextChange = { num -> onSetExactTransform(null, null, num.coerceIn(0.1f, 3.5f), null) },
            color = Color(0xFFFFB74D)
        )

        // Rotation Control
        TransformRow(
            label = "Rotate",
            value = t.rotation,
            valueRange = 0f..360f,
            formatSuffix = "°",
            onSliderChange = { onUpdateTransform(0f, 0f, 0f, it - t.rotation) },
            onReset = { onSetExactTransform(null, null, null, 0f) },
            onTextChange = { num -> onSetExactTransform(null, null, null, (num % 360f)) },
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
            .height(38.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = Color.Gray, fontSize = 11.sp, modifier = Modifier.width(42.dp))

        Slider(
            value = value,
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
