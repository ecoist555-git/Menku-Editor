package com.personal.menkueditor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun StudioActionBar(
    hasSelection: Boolean,
    canSplit: Boolean,
    onPickMedia: () -> Unit,
    onSplit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDeleteClip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF181818))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        // + MEDIA
        IconButton(onClick = onPickMedia, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.VideoLibrary, contentDescription = "Add Media", tint = Color(0xFF03DAC5), modifier = Modifier.size(18.dp))
        }

        // ✂️ SPLIT TOOL
        IconButton(onClick = onSplit, enabled = canSplit, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.ContentCut, contentDescription = "Split", tint = if (canSplit) Color(0xFFFFD54F) else Color.DarkGray, modifier = Modifier.size(18.dp))
        }

        // ⬆ SMART MOVE UP
        IconButton(onClick = onMoveUp, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up / Swap Track", tint = if (hasSelection) Color(0xFF03DAC5) else Color.DarkGray, modifier = Modifier.size(18.dp))
        }

        // ⬇ SMART MOVE DOWN
        IconButton(onClick = onMoveDown, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down / Swap Track", tint = if (hasSelection) Color(0xFF03DAC5) else Color.DarkGray, modifier = Modifier.size(18.dp))
        }

        // 🗑️ DELETE CLIP
        IconButton(onClick = onDeleteClip, enabled = hasSelection, modifier = Modifier.size(32.dp)) {
            Icon(Icons.Default.Delete, contentDescription = "Delete Clip", tint = if (hasSelection) Color(0xFFE57373) else Color.DarkGray, modifier = Modifier.size(18.dp))
        }
    }
}
