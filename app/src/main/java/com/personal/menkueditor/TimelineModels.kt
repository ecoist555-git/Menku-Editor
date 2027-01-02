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
    OVERSHOOT,
    BOUNCE,
    CUSTOM_BEZIER
}

fun presetBezierPoints(easing: EasingCurve): FloatArray {
    return when (easing) {
        EasingCurve.LINEAR -> floatArrayOf(0.0f, 0.0f, 1.0f, 1.0f)
        EasingCurve.EASE_IN -> floatArrayOf(0.42f, 0.0f, 1.0f, 1.0f)
        EasingCurve.EASE_OUT -> floatArrayOf(0.0f, 0.0f, 0.58f, 1.0f)
        EasingCurve.EASE_IN_OUT -> floatArrayOf(0.42f, 0.0f, 0.58f, 1.0f)
        EasingCurve.OVERSHOOT -> floatArrayOf(0.34f, 1.56f, 0.64f, 1.0f)
        EasingCurve.BOUNCE -> floatArrayOf(0.33f, 0.0f, 0.67f, 1.0f)
        EasingCurve.CUSTOM_BEZIER -> floatArrayOf(0.42f, 0.0f, 0.58f, 1.0f)
    }
}

private fun cubicBezierCoord(u: Float, p1: Float, p2: Float): Float {
    val inv = 1f - u
    return 3f * inv * inv * u * p1 + 3f * inv * u * u * p2 + u * u * u
}

fun evaluateCubicBezier(x: Float, p1x: Float, p1y: Float, p2x: Float, p2y: Float): Float {
    val clampedX = x.coerceIn(0f, 1f)
    if (clampedX <= 0f) return 0f
    if (clampedX >= 1f) return 1f

    var low = 0f
    var high = 1f
    repeat(14) {
        val mid = (low + high) * 0.5f
        if (cubicBezierCoord(mid, p1x, p2x) < clampedX) {
            low = mid
        } else {
            high = mid
        }
    }
    val u = (low + high) * 0.5f
    return cubicBezierCoord(u, p1y, p2y)
}

fun evaluateEasing(
    fraction: Float,
    easing: EasingCurve,
    p1x: Float = 0.42f,
    p1y: Float = 0f,
    p2x: Float = 0.58f,
    p2y: Float = 1f
): Float {
    val t = fraction.coerceIn(0f, 1f)
    return when (easing) {
        EasingCurve.LINEAR -> t
        EasingCurve.EASE_IN -> evaluateCubicBezier(t, 0.42f, 0f, 1f, 1f)
        EasingCurve.EASE_OUT -> evaluateCubicBezier(t, 0f, 0f, 0.58f, 1f)
        EasingCurve.EASE_IN_OUT -> evaluateCubicBezier(t, 0.42f, 0f, 0.58f, 1f)
        EasingCurve.OVERSHOOT -> evaluateCubicBezier(t, 0.34f, 1.56f, 0.64f, 1f)
        EasingCurve.BOUNCE -> {
            val n1 = 7.5625f
            val d1 = 2.75f
            when {
                t < 1f / d1 -> n1 * t * t
                t < 2f / d1 -> {
                    val u = t - 1.5f / d1
                    n1 * u * u + 0.75f
                }
                t < 2.5f / d1 -> {
                    val u = t - 2.25f / d1
                    n1 * u * u + 0.9375f
                }
                else -> {
                    val u = t - 2.625f / d1
                    n1 * u * u + 0.984375f
                }
            }
        }
        EasingCurve.CUSTOM_BEZIER -> evaluateCubicBezier(t, p1x, p1y, p2x, p2y)
    }
}

// Stores animation state at an exact point in time
data class TransformKeyframe(
    val id: String = UUID.randomUUID().toString(),
    var timeOffsetMs: Long, // Milliseconds from the start of the clip (or timeline start for Camera)!
    var x: Float,
    var y: Float,
    var scale: Float,
    var rotation: Float,
    var easing: EasingCurve = EasingCurve.EASE_IN_OUT,
    var bezierP1X: Float = 0.42f,
    var bezierP1Y: Float = 0f,
    var bezierP2X: Float = 0.58f,
    var bezierP2Y: Float = 1f
)

data class DropShadow(
    var isEnabled: Boolean = false,
    var colorHex: String = "#B0000000",
    var offsetX: Float = 8f,
    var offsetY: Float = 8f,
    var blurRadius: Float = 10f
)

data class ChromaKey(
    var isEnabled: Boolean = false,
    var colorHex: String = "#00FF00",
    var similarity: Float = 0.35f,
    var smoothness: Float = 0.10f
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
    var isProxying: Boolean = false,

    // Timeline Placement (in milliseconds)
    var timelineStartMs: Long,
    var durationMs: Long,

    var sourceStartMs: Long = 0L,
    var sourceDurationMs: Long = Long.MAX_VALUE,

    // Audio Properties & Pre-Cached Waveform Peaks
    var volume: Float = 1.0f,
    var isMuted: Boolean = false,
    var waveformPeaks: List<Float> = emptyList(),

    // Base Transform & Keyframe Animation Track
    var transform: ClipTransform = ClipTransform(),
    var keyframes: MutableList<TransformKeyframe> = mutableListOf(),
    var dropShadow: DropShadow = DropShadow(),
    var chromaKey: ChromaKey = ChromaKey(),

    // Built-in & Compound Entry Transition
    var transitionId: String = TransitionRegistry.NONE_ID,
    var transitionDurationMs: Long = 800L,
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
    var cameraKeyframes: MutableList<TransformKeyframe> = mutableListOf(),
    var tracks: MutableList<Track> = mutableListOf(),
    var audioTracks: MutableList<Track> = mutableListOf(),
    var clips: MutableList<Clip> = mutableListOf()
)
