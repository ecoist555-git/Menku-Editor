package com.personal.menkueditor

import java.util.UUID

enum class MediaType {
    VIDEO,
    IMAGE,
    TEXT,
    AUDIO
}

enum class EasingCurve {
    LINEAR,
    EASE_IN_OUT
}

// Stores animation state at an exact point in time
data class TransformKeyframe(
    val id: String = UUID.randomUUID().toString(),
    var timeOffsetMs: Long, // Milliseconds from the start of the clip!
    var x: Float,
    var y: Float,
    var scale: Float,
    var rotation: Float,
    var easing: EasingCurve = EasingCurve.EASE_IN_OUT
)

data class DropShadow(
    var isEnabled: Boolean = false,
    var colorHex: String = "#80000000",
    var offsetX: Float = 8f,
    var offsetY: Float = 8f,
    var blurRadius: Float = 10f
)

data class ClipTransform(
    var x: Float = 0f,
    var y: Float = 0f,
    var scale: Float = 1.0f,
    var rotation: Float = 0f,
    var opacity: Float = 1.0f
)

data class Clip(
    val id: String = UUID.randomUUID().toString(),
    var trackId: String,
    var title: String,
    var mediaType: MediaType,
    var sourceUri: String,
    var proxyPath: String? = null,

    // Timeline Placement (in milliseconds)
    var timelineStartMs: Long,
    var durationMs: Long,

    var sourceStartMs: Long = 0L,

    // Base Transform & Keyframe Animation Track
    var transform: ClipTransform = ClipTransform(),
    var keyframes: MutableList<TransformKeyframe> = mutableListOf(),
    var dropShadow: DropShadow = DropShadow(),

    var applyTransitionToLayersBelow: Boolean = false,

    var textContent: String = "",
    var textColorHex: String = "#FFFFFF",
    var textSizeSp: Float = 24f
)

data class Track(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    var zIndex: Int,
    var isMuted: Boolean = false,
    var isLocked: Boolean = false
)

data class VirtualCamera(
    var x: Float = 0f,
    var y: Float = 0f,
    var zoom: Float = 1.0f,
    var rotation: Float = 0f
)

data class Project(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Untitled Project",
    var width: Int = 1920,
    var height: Int = 1080,
    var fps: Int = 30,
    var durationMs: Long = 15000L,
    var camera: VirtualCamera = VirtualCamera(),
    var tracks: MutableList<Track> = mutableListOf(),
    var clips: MutableList<Clip> = mutableListOf()
)
