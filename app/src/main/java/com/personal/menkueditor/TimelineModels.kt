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
    EASE_IN,
    EASE_OUT,
    EASE_IN_OUT,
    CUBIC_BEZIER
}

data class BezierControlPoints(
    val p1x: Float = 0.42f,
    val p1y: Float = 0.0f,
    val p2x: Float = 0.58f,
    val p2y: Float = 1.0f
)

enum class AnimProperty {
    POSITION_X,
    POSITION_Y,
    SCALE,
    ROTATION,
    OPACITY
}

data class Keyframe(
    val id: String = UUID.randomUUID().toString(),
    var timeMs: Long,
    var value: Float,
    var easing: EasingCurve = EasingCurve.EASE_IN_OUT,
    var controlPoints: BezierControlPoints = BezierControlPoints()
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

    // Trimming in-points (for cutting 1-hour files down to 10 seconds!)
    var sourceStartMs: Long = 0L,

    // Transform & Keyframes
    var transform: ClipTransform = ClipTransform(),
    var keyframes: MutableList<Keyframe> = mutableListOf(),
    var dropShadow: DropShadow = DropShadow(),

    // Compound Transition Options
    var applyTransitionToLayersBelow: Boolean = false,

    // Text specific payload
    var textContent: String = "",
    var textColorHex: String = "#FFFFFF",
    var textSizeSp: Float = 24f
)

data class Track(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    var zIndex: Int, // Controls visual stacking order: higher zIndex draws in front!
    var isMuted: Boolean = false,
    var isLocked: Boolean = false
)

data class VirtualCamera(
    var x: Float = 0f,
    var y: Float = 0f,
    var zoom: Float = 1.0f,
    var rotation: Float = 0f,
    var keyframes: MutableList<Keyframe> = mutableListOf()
)

data class Project(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Untitled Project",
    var width: Int = 1920,
    var height: Int = 1080,
    var fps: Int = 30,
    var durationMs: Long = 10000L, // Default 10 seconds
    var camera: VirtualCamera = VirtualCamera(),
    var tracks: MutableList<Track> = mutableListOf(),
    var clips: MutableList<Clip> = mutableListOf()
)
