package com.personal.menkueditor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun StudioActionBar(
    hasSelection: Boolean,
    selectedMediaType: MediaType? = null,
    canExtractAudio: Boolean = false,
    canSplit: Boolean,
    isCameraMode: Boolean = false,
    isCameraTrayOpen: Boolean = false,
    onDeselect: () -> Unit,
    onPickVideo: () -> Unit,
    onPickImage: () -> Unit,
    onAddText: () -> Unit,
    onPickAudio: () -> Unit = {},
    onEnterCamera: () -> Unit = {},
    onExitCamera: () -> Unit = {},
    onToggleCameraTray: () -> Unit = {},
    onResetCamera: () -> Unit = {},
    onSplit: () -> Unit,
    onTransform: () -> Unit,
    onTransition: () -> Unit = {},
    onEffects: () -> Unit = {},
    onAudioSettings: () -> Unit = {},
    onExtractAudio: () -> Unit = {},
    onReplace: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDuplicate: () -> Unit,
    onDeleteClip: () -> Unit,
    onViewLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF141414))
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .horizontalScroll(scrollState),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!hasSelection && !isCameraMode) {
            // GLOBAL MODE
            ToolButton(icon = Icons.Default.VideoLibrary, label = "Video", tint = Color(0xFF03DAC5), onClick = onPickVideo)
            ToolButton(icon = Icons.Default.Image, label = "Photo", tint = Color(0xFF4CAF50), onClick = onPickImage)
            ToolButton(icon = Icons.Default.TextFields, label = "Text", tint = Color(0xFFFF9800), onClick = onAddText)
            ToolButton(icon = Icons.Default.MusicNote, label = "Audio", tint = Color(0xFFCE93D8), onClick = onPickAudio)
            ToolButton(icon = Icons.Default.Videocam, label = "Camera", tint = Color(0xFFFFB74D), onClick = onEnterCamera)
            ToolButton(icon = Icons.Default.Description, label = "Logs", tint = Color(0xFF90CAF9), onClick = onViewLogs)
        } else if (!hasSelection && isCameraMode) {
            // 2D VIRTUAL CAMERA MODE
            ToolButton(icon = Icons.AutoMirrored.Filled.ArrowBack, label = "Back", tint = Color.LightGray, onClick = onExitCamera)
            ToolButton(
                icon = if (isCameraTrayOpen) Icons.Default.ViewTimeline else Icons.Default.Tune,
                label = if (isCameraTrayOpen) "Timeline" else "Cam Sliders",
                tint = Color(0xFF03DAC5),
                onClick = onToggleCameraTray
            )
            ToolButton(icon = Icons.Default.Refresh, label = "Reset Cam", tint = Color(0xFFFFB74D), onClick = onResetCamera)
            ToolButton(icon = Icons.Default.Description, label = "Logs", tint = Color(0xFF90CAF9), onClick = onViewLogs)
        } else if (selectedMediaType == MediaType.AUDIO) {
            // AUDIO CLIP EDIT MODE
            ToolButton(icon = Icons.AutoMirrored.Filled.ArrowBack, label = "Back", tint = Color.LightGray, onClick = onDeselect)
            ToolButton(icon = Icons.AutoMirrored.Filled.VolumeUp, label = "Volume", tint = Color(0xFFCE93D8), onClick = onAudioSettings)
            ToolButton(icon = Icons.Default.ContentCut, label = "Split", tint = if (canSplit) Color(0xFFFFD54F) else Color.DarkGray, enabled = canSplit, onClick = onSplit)
            ToolButton(icon = Icons.Default.Sync, label = "Replace", tint = Color(0xFF00E676), onClick = onReplace)
            ToolButton(icon = Icons.Default.ArrowUpward, label = "Move Up", tint = Color(0xFF80D8FF), onClick = onMoveUp)
            ToolButton(icon = Icons.Default.ArrowDownward, label = "Move Down", tint = Color(0xFF80D8FF), onClick = onMoveDown)
            ToolButton(icon = Icons.Default.ContentCopy, label = "Duplicate", tint = Color(0xFFB388FF), onClick = onDuplicate)
            ToolButton(icon = Icons.Default.Delete, label = "Delete", tint = Color(0xFFE57373), onClick = onDeleteClip)
        } else {
            // VISUAL CLIP EDIT MODE (PowerDirector style)
            ToolButton(icon = Icons.AutoMirrored.Filled.ArrowBack, label = "Back", tint = Color.LightGray, onClick = onDeselect)
            ToolButton(icon = Icons.Default.CropRotate, label = "Transform", tint = Color(0xFF03DAC5), onClick = onTransform)
            ToolButton(icon = Icons.Default.AutoAwesome, label = "Transition", tint = Color(0xFFCE93D8), onClick = onTransition)
            ToolButton(icon = Icons.Default.AutoFixHigh, label = "Effects", tint = Color(0xFF80CBC4), onClick = onEffects)
            if (selectedMediaType == MediaType.VIDEO) {
                ToolButton(icon = Icons.AutoMirrored.Filled.VolumeUp, label = "Volume", tint = Color(0xFFCE93D8), onClick = onAudioSettings)
                if (canExtractAudio) {
                    ToolButton(icon = Icons.Default.AudioFile, label = "Extract", tint = Color(0xFFE1BEE7), onClick = onExtractAudio)
                }
            }
            ToolButton(icon = Icons.Default.ContentCut, label = "Split", tint = if (canSplit) Color(0xFFFFD54F) else Color.DarkGray, enabled = canSplit, onClick = onSplit)
            ToolButton(icon = Icons.Default.Sync, label = "Replace", tint = Color(0xFF00E676), onClick = onReplace)
            ToolButton(icon = Icons.Default.ArrowUpward, label = "Move Up", tint = Color(0xFF80D8FF), onClick = onMoveUp)
            ToolButton(icon = Icons.Default.ArrowDownward, label = "Move Down", tint = Color(0xFF80D8FF), onClick = onMoveDown)
            ToolButton(icon = Icons.Default.ContentCopy, label = "Duplicate", tint = Color(0xFFB388FF), onClick = onDuplicate)
            ToolButton(icon = Icons.Default.Delete, label = "Delete", tint = Color(0xFFE57373), onClick = onDeleteClip)
        }
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 2.dp)
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(icon, contentDescription = label, tint = if (enabled) tint else Color.DarkGray, modifier = Modifier.size(20.dp))
        }
        Text(
            text = label,
            color = if (enabled) Color.LightGray else Color.DarkGray,
            fontSize = 9.sp
        )
    }
}
