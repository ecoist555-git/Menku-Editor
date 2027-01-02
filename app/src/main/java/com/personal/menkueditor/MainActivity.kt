package com.personal.menkueditor

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val MAX_UNDO_HISTORY = 40

private data class EditorSnapshot(
    val project: Project,
    val selectedClipId: String?,
    val selectedTrackId: String,
    val selectedAudioTrackId: String
)

private fun deepCopyProject(source: Project): Project {
    return source.copy(
        camera = source.camera.copy(),
        cameraKeyframes = source.cameraKeyframes.map { it.copy() }.toMutableList(),
        tracks = source.tracks.map { it.copy() }.toMutableList(),
        audioTracks = source.audioTracks.map { it.copy() }.toMutableList(),
        clips = source.clips.map { clip ->
            clip.copy(
                transform = clip.transform.copy(),
                keyframes = clip.keyframes.map { it.copy() }.toMutableList(),
                dropShadow = clip.dropShadow.copy(),
                chromaKey = clip.chromaKey.copy()
            )
        }.toMutableList()
    )
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupCrashLogger()

        AppLogger.init(applicationContext)
        AppLogger.log("APP", "Menku Studio launched on Redmi 15C")
        TransitionRegistry.loadFromAssets(applicationContext)

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.navigationBars())

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF101010)
                ) {
                    EditorStudioScreen()
                }
            }
        }
    }

    private fun setupCrashLogger() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val baseDir = File(Environment.getExternalStorageDirectory(), "MenkuEditor/logs")
                if (!baseDir.exists()) baseDir.mkdirs()

                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val logFile = File(baseDir, "crash_$timeStamp.txt")

                val sw = StringWriter()
                val pw = PrintWriter(sw)
                throwable.printStackTrace(pw)

                val crashDetails = "CRASH ON THREAD: ${thread.name}\n\n$sw"
                logFile.writeText(crashDetails)
                AppLogger.log("CRASH", crashDetails)
            } catch (e: Exception) {
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}

fun interpolateFloat(start: Float, end: Float, curvedFraction: Float): Float {
    return start + (end - start) * curvedFraction
}

@Composable
fun EditorStudioScreen() {
    val context = LocalContext.current
    val activity = context as? ComponentActivity

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = false
        }
    }

    val audioDeckEngine = remember {
        AudioDeckEngine(context)
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.clearVideoSurface()
            exoPlayer.release()
        }
    }

    DisposableEffect(audioDeckEngine) {
        onDispose {
            audioDeckEngine.release()
        }
    }

    var project by remember {
        mutableStateOf(
            Project(
                name = "My Menku Cut",
                durationMs = 15000L,
                tracks = mutableListOf(
                    Track(id = "layer_1", name = "Layer 1", zIndex = 0),
                    Track(id = "layer_2", name = "Layer 2", zIndex = 1),
                    Track(id = "layer_3", name = "Layer 3", zIndex = 2)
                ),
                audioTracks = mutableListOf(
                    Track(id = "audio_1", name = "BGM", zIndex = 0),
                    Track(id = "audio_2", name = "SFX", zIndex = 1)
                ),
                clips = mutableListOf(
                    Clip(
                        trackId = "layer_1",
                        title = "Sample Video",
                        mediaType = MediaType.VIDEO,
                        sourceUri = "",
                        timelineStartMs = 0L,
                        durationMs = 10000L
                    ),
                    Clip(
                        trackId = "layer_2",
                        title = "Sample Photo",
                        mediaType = MediaType.IMAGE,
                        sourceUri = "",
                        timelineStartMs = 2000L,
                        durationMs = 5000L
                    ),
                    Clip(
                        trackId = "layer_3",
                        title = "Sample Text",
                        mediaType = MediaType.TEXT,
                        sourceUri = "",
                        timelineStartMs = 1000L,
                        durationMs = 4000L
                    )
                )
            )
        )
    }

    var playheadMs by remember { mutableStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    var selectedClipId by remember { mutableStateOf<String?>(null) }
    var selectedTrackId by remember { mutableStateOf("layer_1") }
    var selectedAudioTrackId by remember { mutableStateOf("audio_1") }
    var loadedVideoUri by remember { mutableStateOf<String?>(null) }

    var pendingTrackSwap by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var showTransformTray by remember { mutableStateOf(false) }
    var showTransitionTray by remember { mutableStateOf(false) }
    var showEffectsTray by remember { mutableStateOf(false) }
    var showAudioTray by remember { mutableStateOf(false) }
    var isCameraMode by remember { mutableStateOf(false) }
    var showCameraTray by remember { mutableStateOf(false) }
    var isSnappingEnabled by remember { mutableStateOf(true) }
    var exportStatusMessage by remember { mutableStateOf("") }

    // Undo / Redo Snapshot Stacks
    val undoStack = remember { mutableStateListOf<EditorSnapshot>() }
    val redoStack = remember { mutableStateListOf<EditorSnapshot>() }
    var lastContinuousEditMs by remember { mutableStateOf(0L) }

    fun closeAllTrays() {
        showTransformTray = false
        showTransitionTray = false
        showEffectsTray = false
        showAudioTray = false
    }

    fun pushUndoSnapshot(isContinuous: Boolean = false) {
        val now = System.currentTimeMillis()
        if (isContinuous) {
            if (now - lastContinuousEditMs < 500L) {
                lastContinuousEditMs = now
                return
            }
            lastContinuousEditMs = now
        } else {
            lastContinuousEditMs = 0L
        }

        undoStack.add(
            EditorSnapshot(
                project = deepCopyProject(project),
                selectedClipId = selectedClipId,
                selectedTrackId = selectedTrackId,
                selectedAudioTrackId = selectedAudioTrackId
            )
        )
        if (undoStack.size > MAX_UNDO_HISTORY) {
            undoStack.removeAt(0)
        }
        redoStack.clear()
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        isPlaying = false
        lastContinuousEditMs = 0L

        redoStack.add(
            EditorSnapshot(
                project = deepCopyProject(project),
                selectedClipId = selectedClipId,
                selectedTrackId = selectedTrackId,
                selectedAudioTrackId = selectedAudioTrackId
            )
        )
        val previous = undoStack.removeAt(undoStack.lastIndex)
        project = deepCopyProject(previous.project)
        selectedClipId = previous.selectedClipId
        selectedTrackId = previous.selectedTrackId
        selectedAudioTrackId = previous.selectedAudioTrackId
        if (selectedClipId == null) closeAllTrays()
        AppLogger.log("HISTORY", "Undo applied (undo: ${undoStack.size}, redo: ${redoStack.size})")
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        isPlaying = false
        lastContinuousEditMs = 0L

        undoStack.add(
            EditorSnapshot(
                project = deepCopyProject(project),
                selectedClipId = selectedClipId,
                selectedTrackId = selectedTrackId,
                selectedAudioTrackId = selectedAudioTrackId
            )
        )
        val next = redoStack.removeAt(redoStack.lastIndex)
        project = deepCopyProject(next.project)
        selectedClipId = next.selectedClipId
        selectedTrackId = next.selectedTrackId
        selectedAudioTrackId = next.selectedAudioTrackId
        if (selectedClipId == null) closeAllTrays()
        AppLogger.log("HISTORY", "Redo applied (undo: ${undoStack.size}, redo: ${redoStack.size})")
    }

    fun queueWaveformForUri(uriString: String) {
        if (uriString.isEmpty()) return
        audioDeckEngine.requestWaveformPeaks(uriString) { readyUri, peaks ->
            val needsUpdate = project.clips.any {
                it.mediaType == MediaType.AUDIO && it.sourceUri == readyUri && it.waveformPeaks.isEmpty()
            }
            if (needsUpdate) {
                val updated = project.clips.map { clip ->
                    if (clip.mediaType == MediaType.AUDIO && clip.sourceUri == readyUri && clip.waveformPeaks.isEmpty()) {
                        clip.copy(waveformPeaks = peaks)
                    } else clip
                }.toMutableList()
                project = project.copy(clips = updated)
            }
        }
    }

    val selectedClip = project.clips.find { it.id == selectedClipId }

    // Evaluates live animated transform taking keyframes & custom motion curves into account!
    fun getAnimatedTransform(clip: Clip, currentTimelineMs: Long): ClipTransform {
        if (clip.keyframes.isEmpty()) return clip.transform

        val clipTimeMs = currentTimelineMs - clip.timelineStartMs
        val sortedKfs = clip.keyframes.sortedBy { it.timeOffsetMs }

        if (clipTimeMs <= sortedKfs.first().timeOffsetMs) {
            val k = sortedKfs.first()
            return ClipTransform(k.x, k.y, k.scale, k.rotation, clip.transform.opacity)
        }
        if (clipTimeMs >= sortedKfs.last().timeOffsetMs) {
            val k = sortedKfs.last()
            return ClipTransform(k.x, k.y, k.scale, k.rotation, clip.transform.opacity)
        }

        for (i in 0 until sortedKfs.size - 1) {
            val k1 = sortedKfs[i]
            val k2 = sortedKfs[i + 1]
            if (clipTimeMs in k1.timeOffsetMs..k2.timeOffsetMs) {
                val span = (k2.timeOffsetMs - k1.timeOffsetMs).toFloat().coerceAtLeast(1f)
                val fraction = (clipTimeMs - k1.timeOffsetMs) / span
                val curved = evaluateEasing(
                    fraction = fraction,
                    easing = k1.easing,
                    p1x = k1.bezierP1X,
                    p1y = k1.bezierP1Y,
                    p2x = k1.bezierP2X,
                    p2y = k1.bezierP2Y
                )
                return ClipTransform(
                    x = interpolateFloat(k1.x, k2.x, curved),
                    y = interpolateFloat(k1.y, k2.y, curved),
                    scale = interpolateFloat(k1.scale, k2.scale, curved).coerceAtLeast(0.05f),
                    rotation = interpolateFloat(k1.rotation, k2.rotation, curved),
                    opacity = clip.transform.opacity
                )
            }
        }
        return clip.transform
    }

    // Evaluates live animated 2D Virtual Camera taking camera keyframes into account!
    fun getAnimatedCamera(proj: Project, currentTimelineMs: Long): VirtualCamera {
        if (proj.cameraKeyframes.isEmpty()) return proj.camera

        val sortedKfs = proj.cameraKeyframes.sortedBy { it.timeOffsetMs }

        if (currentTimelineMs <= sortedKfs.first().timeOffsetMs) {
            val k = sortedKfs.first()
            return VirtualCamera(k.x, k.y, k.scale, k.rotation)
        }
        if (currentTimelineMs >= sortedKfs.last().timeOffsetMs) {
            val k = sortedKfs.last()
            return VirtualCamera(k.x, k.y, k.scale, k.rotation)
        }

        for (i in 0 until sortedKfs.size - 1) {
            val k1 = sortedKfs[i]
            val k2 = sortedKfs[i + 1]
            if (currentTimelineMs in k1.timeOffsetMs..k2.timeOffsetMs) {
                val span = (k2.timeOffsetMs - k1.timeOffsetMs).toFloat().coerceAtLeast(1f)
                val fraction = (currentTimelineMs - k1.timeOffsetMs) / span
                val curved = evaluateEasing(
                    fraction = fraction,
                    easing = k1.easing,
                    p1x = k1.bezierP1X,
                    p1y = k1.bezierP1Y,
                    p2x = k1.bezierP2X,
                    p2y = k1.bezierP2Y
                )
                return VirtualCamera(
                    x = interpolateFloat(k1.x, k2.x, curved),
                    y = interpolateFloat(k1.y, k2.y, curved),
                    zoom = interpolateFloat(k1.scale, k2.scale, curved).coerceAtLeast(0.15f),
                    rotation = interpolateFloat(k1.rotation, k2.rotation, curved)
                )
            }
        }
        return proj.camera
    }

    val animatedSelectedClip = selectedClip?.let {
        it.copy(transform = getAnimatedTransform(it, playheadMs))
    }
    val animatedCamera = getAnimatedCamera(project, playheadMs)

    // Keyframe states for the transport button (targets Camera in Camera Mode, else Selected Visual Clip)
    val canKeyframe = if (isCameraMode) {
        true
    } else {
        selectedClip != null &&
            selectedClip.mediaType != MediaType.AUDIO &&
            playheadMs >= selectedClip.timelineStartMs &&
            playheadMs <= (selectedClip.timelineStartMs + selectedClip.durationMs)
    }

    val relativePlayheadMs = selectedClip?.let { playheadMs - it.timelineStartMs } ?: 0L
    val existingKeyframe = selectedClip?.keyframes?.find {
        kotlin.math.abs(it.timeOffsetMs - relativePlayheadMs) <= 60L
    }
    val existingCameraKeyframe = project.cameraKeyframes.find {
        kotlin.math.abs(it.timeOffsetMs - playheadMs) <= 60L
    }
    val hasKeyframeAtPlayhead = if (isCameraMode) existingCameraKeyframe != null else existingKeyframe != null

    // TOGGLE KEYFRAME (Add or Remove at Playhead for Clip or 2D Virtual Camera)
    fun toggleKeyframeAtPlayhead() {
        if (isCameraMode) {
            pushUndoSnapshot()
            val currentPlayhead = playheadMs.coerceIn(0L, project.durationMs)
            val activeCamKf = project.cameraKeyframes.find {
                kotlin.math.abs(it.timeOffsetMs - currentPlayhead) <= 60L
            }
            val updatedCamKfs = project.cameraKeyframes.map { it.copy() }.toMutableList()

            if (activeCamKf != null) {
                updatedCamKfs.removeAll { it.id == activeCamKf.id }
                AppLogger.log("CAMERA_KF", "Removed camera keyframe at ${currentPlayhead}ms")
            } else {
                val curCam = getAnimatedCamera(project, currentPlayhead)
                updatedCamKfs.add(
                    TransformKeyframe(
                        timeOffsetMs = currentPlayhead,
                        x = curCam.x,
                        y = curCam.y,
                        scale = curCam.zoom,
                        rotation = curCam.rotation
                    )
                )
                AppLogger.log("CAMERA_KF", "Added camera keyframe at ${currentPlayhead}ms (Zoom: ${curCam.zoom}x, Tilt: ${curCam.rotation}°)")
            }
            project = project.copy(cameraKeyframes = updatedCamKfs)
            return
        }

        val clip = project.clips.find { it.id == selectedClipId } ?: return
        if (clip.mediaType == MediaType.AUDIO) return
        pushUndoSnapshot()

        val currentPlayhead = playheadMs
        val currentOffset = (currentPlayhead - clip.timelineStartMs).coerceIn(0L, clip.durationMs)
        val activeKf = clip.keyframes.find {
            kotlin.math.abs(it.timeOffsetMs - (currentPlayhead - clip.timelineStartMs)) <= 60L
        }
        val updatedKfs = clip.keyframes.map { it.copy() }.toMutableList()

        if (activeKf != null) {
            updatedKfs.removeAll { it.id == activeKf.id }
            AppLogger.log("KEYFRAME", "Removed keyframe at ${currentOffset}ms on '${clip.title}'")
        } else {
            val currentT = getAnimatedTransform(clip, currentPlayhead)
            updatedKfs.add(
                TransformKeyframe(
                    timeOffsetMs = currentOffset,
                    x = currentT.x,
                    y = currentT.y,
                    scale = currentT.scale,
                    rotation = currentT.rotation
                )
            )
            AppLogger.log("KEYFRAME", "Added keyframe at ${currentOffset}ms on '${clip.title}' (Scale: ${currentT.scale}, Rot: ${currentT.rotation}°)")
        }

        val updatedClips = project.clips.map {
            if (it.id == clip.id) it.copy(keyframes = updatedKfs) else it
        }.toMutableList()
        project = project.copy(clips = updatedClips)
    }

    fun onUpdateKeyframeCurve(
        keyframeId: String,
        easing: EasingCurve,
        p1x: Float,
        p1y: Float,
        p2x: Float,
        p2y: Float
    ) {
        if (isCameraMode) {
            pushUndoSnapshot(isContinuous = true)
            val updatedCamKfs = project.cameraKeyframes.map { kf ->
                if (kf.id == keyframeId) {
                    kf.copy(
                        easing = easing,
                        bezierP1X = p1x,
                        bezierP1Y = p1y,
                        bezierP2X = p2x,
                        bezierP2Y = p2y
                    )
                } else kf
            }.toMutableList()
            project = project.copy(cameraKeyframes = updatedCamKfs)
            return
        }

        val selected = project.clips.find { it.id == selectedClipId } ?: return
        pushUndoSnapshot(isContinuous = true)

        val updatedClips = project.clips.map { clip ->
            if (clip.id == selected.id) {
                val updatedKfs = clip.keyframes.map { kf ->
                    if (kf.id == keyframeId) {
                        kf.copy(
                            easing = easing,
                            bezierP1X = p1x,
                            bezierP1Y = p1y,
                            bezierP2X = p2x,
                            bezierP2Y = p2y
                        )
                    } else kf
                }.toMutableList()
                clip.copy(keyframes = updatedKfs)
            } else clip
        }.toMutableList()

        project = project.copy(clips = updatedClips)
    }

    fun onUpdateClipTransition(transitionId: String, durationMs: Long, applyToBelow: Boolean) {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val changedDiscrete = selected.transitionId != transitionId ||
            selected.applyTransitionToLayersBelow != applyToBelow
        pushUndoSnapshot(isContinuous = !changedDiscrete)

        val updatedClips = project.clips.map { clip ->
            if (clip.id == selected.id) {
                clip.copy(
                    transitionId = transitionId,
                    transitionDurationMs = durationMs.coerceIn(100L, clip.durationMs.coerceAtLeast(100L)),
                    applyTransitionToLayersBelow = applyToBelow
                )
            } else clip
        }.toMutableList()
        project = project.copy(clips = updatedClips)
    }

    fun onUpdateClipChromaKey(newChroma: ChromaKey) {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val changedDiscrete = selected.chromaKey.isEnabled != newChroma.isEnabled ||
            selected.chromaKey.colorHex != newChroma.colorHex
        pushUndoSnapshot(isContinuous = !changedDiscrete)

        val updatedClips = project.clips.map { clip ->
            if (clip.id == selected.id) clip.copy(chromaKey = newChroma.copy()) else clip
        }.toMutableList()
        project = project.copy(clips = updatedClips)
    }

    fun onUpdateClipDropShadow(newShadow: DropShadow) {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val changedDiscrete = selected.dropShadow.isEnabled != newShadow.isEnabled ||
            selected.dropShadow.colorHex != newShadow.colorHex
        pushUndoSnapshot(isContinuous = !changedDiscrete)

        val updatedClips = project.clips.map { clip ->
            if (clip.id == selected.id) clip.copy(dropShadow = newShadow.copy()) else clip
        }.toMutableList()
        project = project.copy(clips = updatedClips)
    }

    fun onUpdateClipAudio(volume: Float, isMuted: Boolean) {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val changedDiscrete = selected.isMuted != isMuted
        pushUndoSnapshot(isContinuous = !changedDiscrete)

        val updatedClips = project.clips.map { clip ->
            if (clip.id == selected.id) {
                clip.copy(volume = volume.coerceIn(0f, 1f), isMuted = isMuted)
            } else clip
        }.toMutableList()
        project = project.copy(clips = updatedClips)
    }

    fun hasCollision(trackId: String, startMs: Long, durationMs: Long, excludeClipId: String): Boolean {
        val endMs = startMs + durationMs
        return project.clips.any {
            it.trackId == trackId && it.id != excludeClipId &&
                maxOf(startMs, it.timelineStartMs) < minOf(endMs, it.timelineStartMs + it.durationMs)
        }
    }

    val trackZMap = project.tracks.associate { it.id to it.zIndex }

    val visibleClipsAtPlayhead = project.clips.filter { clip ->
        playheadMs >= clip.timelineStartMs &&
            playheadMs < (clip.timelineStartMs + clip.durationMs)
    }

    val activeVideoClip = visibleClipsAtPlayhead
        .filter { it.mediaType == MediaType.VIDEO && it.sourceUri.isNotEmpty() }
        .maxByOrNull { trackZMap[it.trackId] ?: 0 }

    // Sync primary video volume & mute
    val primaryVideoVol = if (activeVideoClip == null || activeVideoClip.isMuted) {
        0f
    } else {
        activeVideoClip.volume.coerceIn(0f, 1f)
    }
    LaunchedEffect(activeVideoClip?.id, activeVideoClip?.isMuted, activeVideoClip?.volume) {
        exoPlayer.volume = primaryVideoVol
    }

    // Sync multi-lane Audio Deck Engine
    val activeAudioClips = visibleClipsAtPlayhead.filter { it.mediaType == MediaType.AUDIO }
    val mutedAudioTrackIds = project.audioTracks.filter { it.isMuted }.map { it.id }.toSet()
    LaunchedEffect(playheadMs, isPlaying, activeAudioClips, mutedAudioTrackIds) {
        audioDeckEngine.syncAudio(
            activeAudioClips = activeAudioClips,
            mutedTrackIds = mutedAudioTrackIds,
            playheadMs = playheadMs,
            isPlaying = isPlaying
        )
    }

    val visibleLayers = visibleClipsAtPlayhead
        .filter { it.mediaType != MediaType.AUDIO }
        .sortedBy { trackZMap[it.trackId] ?: 0 }
        .map { clip ->
            RenderLayerData(
                clip = clip,
                transform = getAnimatedTransform(clip, playheadMs),
                zIndex = trackZMap[clip.trackId] ?: 0,
                isPrimaryVideo = (clip.id == activeVideoClip?.id)
            )
        }

    val activeTransition = project.clips
        .asSequence()
        .filter { it.mediaType != MediaType.AUDIO && it.transitionId != TransitionRegistry.NONE_ID }
        .mapNotNull { inClip ->
            val outgoing = project.clips
                .filter {
                    it.trackId == inClip.trackId &&
                        it.id != inClip.id &&
                        (it.timelineStartMs + it.durationMs) <= inClip.timelineStartMs &&
                        kotlin.math.abs((it.timelineStartMs + it.durationMs) - inClip.timelineStartMs) <= 80L
                }
                .maxByOrNull { it.timelineStartMs }

            val inIsRealVideo = inClip.mediaType == MediaType.VIDEO && inClip.sourceUri.isNotEmpty()
            val windowStart: Long
            val effectiveDur: Long

            if (outgoing != null && !inIsRealVideo) {
                val maxHalf = minOf(outgoing.durationMs / 2L, inClip.durationMs / 2L).coerceAtLeast(50L)
                effectiveDur = inClip.transitionDurationMs.coerceIn(100L, maxHalf * 2L)
                windowStart = inClip.timelineStartMs - (effectiveDur / 2L)
            } else {
                effectiveDur = inClip.transitionDurationMs.coerceIn(100L, inClip.durationMs)
                windowStart = inClip.timelineStartMs
            }

            val windowEnd = windowStart + effectiveDur
            if (playheadMs < windowStart || playheadMs >= windowEnd) return@mapNotNull null

            val spec = TransitionRegistry.findById(inClip.transitionId) ?: return@mapNotNull null
            val progress = ((playheadMs - windowStart) / effectiveDur.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
            val inTrackZ = trackZMap[inClip.trackId] ?: 0

            val outgoingSampleMs = if (windowStart == 0L) -1L else (windowStart - 60L).coerceAtLeast(0L)
            val incomingSampleMs = maxOf(
                playheadMs,
                (inClip.timelineStartMs + 60L).coerceAtMost(inClip.timelineStartMs + inClip.durationMs - 1L)
            )

            val outgoingBelow = if (inClip.applyTransitionToLayersBelow && outgoingSampleMs >= 0L) {
                project.clips
                    .filter { clip ->
                        clip.mediaType != MediaType.AUDIO &&
                            (trackZMap[clip.trackId] ?: 0) > inTrackZ &&
                            outgoingSampleMs >= clip.timelineStartMs &&
                            outgoingSampleMs < (clip.timelineStartMs + clip.durationMs)
                    }
                    .sortedBy { trackZMap[it.trackId] ?: 0 }
                    .map { clip ->
                        RenderLayerData(
                            clip = clip,
                            transform = getAnimatedTransform(clip, outgoingSampleMs),
                            zIndex = trackZMap[clip.trackId] ?: 0,
                            isPrimaryVideo = false
                        )
                    }
            } else emptyList()

            val incomingBelow = if (inClip.applyTransitionToLayersBelow) {
                project.clips
                    .filter { clip ->
                        clip.mediaType != MediaType.AUDIO &&
                            (trackZMap[clip.trackId] ?: 0) > inTrackZ &&
                            incomingSampleMs >= clip.timelineStartMs &&
                            incomingSampleMs < (clip.timelineStartMs + clip.durationMs)
                    }
                    .sortedBy { trackZMap[it.trackId] ?: 0 }
                    .map { clip ->
                        RenderLayerData(
                            clip = clip,
                            transform = getAnimatedTransform(clip, incomingSampleMs),
                            zIndex = trackZMap[clip.trackId] ?: 0,
                            isPrimaryVideo = (clip.id == activeVideoClip?.id)
                        )
                    }
            } else emptyList()

            ActiveTransitionState(
                spec = spec,
                progress = progress,
                applyToLayersBelow = inClip.applyTransitionToLayersBelow,
                incomingClip = inClip,
                incomingTransform = getAnimatedTransform(inClip, playheadMs),
                incomingTrackZ = inTrackZ,
                incomingIsPrimaryVideo = (inClip.id == activeVideoClip?.id),
                outgoingClip = outgoing,
                outgoingTransform = outgoing?.let { getAnimatedTransform(it, playheadMs) },
                outgoingIsPrimaryVideo = (outgoing != null && outgoing.id == activeVideoClip?.id),
                outgoingBelowLayers = outgoingBelow,
                incomingBelowLayers = incomingBelow
            )
        }
        .maxByOrNull { it.incomingTrackZ }

    val shouldSnapshotPrimaryVideo = activeVideoClip?.let { vid ->
        val vidEnd = vid.timelineStartMs + vid.durationMs
        val nearEnd = playheadMs >= (vidEnd - 450L) && playheadMs < vidEnd
        nearEnd && project.clips.any { nextClip ->
            nextClip.trackId == vid.trackId &&
                nextClip.id != vid.id &&
                nextClip.transitionId != TransitionRegistry.NONE_ID &&
                kotlin.math.abs(nextClip.timelineStartMs - vidEnd) <= 80L
        }
    } ?: false

    // Playback Engine
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            exoPlayer.pause()
            return@LaunchedEffect
        }

        var lastWallTime = System.currentTimeMillis()
        while (isPlaying && playheadMs < project.durationMs) {
            delay(16L)
            val now = System.currentTimeMillis()
            val delta = now - lastWallTime
            lastWallTime = now

            val currentTrackZ = project.tracks.associate { it.id to it.zIndex }
            val currentVideo = project.clips
                .filter {
                    it.mediaType == MediaType.VIDEO &&
                        it.sourceUri.isNotEmpty() &&
                        playheadMs >= it.timelineStartMs &&
                        playheadMs < (it.timelineStartMs + it.durationMs)
                }
                .maxByOrNull { currentTrackZ[it.trackId] ?: 0 }

            if (currentVideo != null) {
                if (loadedVideoUri != currentVideo.sourceUri) {
                    loadedVideoUri = currentVideo.sourceUri
                    exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(currentVideo.sourceUri)))
                    exoPlayer.prepare()
                    val targetMediaTime = (playheadMs - currentVideo.timelineStartMs) + currentVideo.sourceStartMs
                    exoPlayer.seekTo(targetMediaTime)
                    exoPlayer.play()
                } else if (!exoPlayer.playWhenReady) {
                    val targetMediaTime = (playheadMs - currentVideo.timelineStartMs) + currentVideo.sourceStartMs
                    exoPlayer.seekTo(targetMediaTime)
                    exoPlayer.play()
                }

                val clipPos = exoPlayer.currentPosition
                val syncPlayhead = currentVideo.timelineStartMs + (clipPos - currentVideo.sourceStartMs)
                val clipEnd = currentVideo.timelineStartMs + currentVideo.durationMs

                if (syncPlayhead >= clipEnd) {
                    val nextContinuousVideo = project.clips
                        .filter {
                            it.mediaType == MediaType.VIDEO &&
                                it.sourceUri == currentVideo.sourceUri &&
                                it.sourceUri.isNotEmpty() &&
                                kotlin.math.abs(it.timelineStartMs - clipEnd) <= 40L &&
                                kotlin.math.abs(it.sourceStartMs - (currentVideo.sourceStartMs + currentVideo.durationMs)) <= 80L
                        }
                        .maxByOrNull { currentTrackZ[it.trackId] ?: 0 }

                    if (nextContinuousVideo != null) {
                        playheadMs = maxOf(clipEnd, nextContinuousVideo.timelineStartMs)
                    } else {
                        exoPlayer.pause()
                        playheadMs = clipEnd
                    }
                } else {
                    playheadMs = maxOf(playheadMs, syncPlayhead)
                }
            } else {
                if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
                    exoPlayer.pause()
                }
                playheadMs = (playheadMs + delta).coerceAtMost(project.durationMs)
            }
        }

        if (playheadMs >= project.durationMs) {
            isPlaying = false
            exoPlayer.pause()
        }
    }

    // Scrubbing Engine
    LaunchedEffect(playheadMs) {
        if (!isPlaying) {
            if (activeVideoClip != null) {
                if (loadedVideoUri != activeVideoClip.sourceUri) {
                    loadedVideoUri = activeVideoClip.sourceUri
                    exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(activeVideoClip.sourceUri)))
                    exoPlayer.prepare()
                }
                val targetMediaTime = (playheadMs - activeVideoClip.timelineStartMs) + activeVideoClip.sourceStartMs
                exoPlayer.seekTo(targetMediaTime)
            } else {
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                }
                if (playheadMs == 0L && loadedVideoUri != null) {
                    exoPlayer.seekTo(0L)
                }
            }
        }
    }

    fun insertClipWithRipple(newClip: Clip) {
        pushUndoSnapshot()

        val targetTrack = newClip.trackId
        val insertStartMs = newClip.timelineStartMs
        val insertDurationMs = newClip.durationMs
        val insertEndMs = insertStartMs + insertDurationMs

        val updatedClips = mutableListOf<Clip>()
        for (c in project.clips) {
            if (c.trackId == targetTrack) {
                val clipStart = c.timelineStartMs
                val clipEnd = clipStart + c.durationMs

                if (clipStart >= insertStartMs) {
                    updatedClips.add(c.copy(timelineStartMs = clipStart + insertDurationMs))
                } else if (clipStart < insertStartMs && clipEnd > insertStartMs) {
                    val firstDuration = insertStartMs - clipStart
                    val secondDuration = clipEnd - insertStartMs
                    val part1Kfs = c.keyframes
                        .filter { it.timeOffsetMs <= firstDuration }
                        .map { it.copy() }
                        .toMutableList()
                    val part2Kfs = c.keyframes
                        .filter { it.timeOffsetMs > firstDuration }
                        .map { it.copy(id = UUID.randomUUID().toString(), timeOffsetMs = it.timeOffsetMs - firstDuration) }
                        .toMutableList()

                    updatedClips.add(c.copy(durationMs = firstDuration, keyframes = part1Kfs))
                    updatedClips.add(
                        c.copy(
                            id = UUID.randomUUID().toString(),
                            title = "${c.title} (Part 2)",
                            timelineStartMs = insertEndMs,
                            durationMs = secondDuration,
                            sourceStartMs = c.sourceStartMs + firstDuration,
                            transform = c.transform.copy(),
                            keyframes = part2Kfs,
                            dropShadow = c.dropShadow.copy(),
                            chromaKey = c.chromaKey.copy(),
                            transitionId = TransitionRegistry.NONE_ID,
                            applyTransitionToLayersBelow = false
                        )
                    )
                } else {
                    updatedClips.add(c)
                }
            } else {
                updatedClips.add(c)
            }
        }
        updatedClips.add(newClip)
        val newDuration = maxOf(project.durationMs + insertDurationMs, insertEndMs + 2000L)
        selectedClipId = newClip.id
        isCameraMode = false
        showCameraTray = false
        closeAllTrays()
        project = project.copy(clips = updatedClips, durationMs = newDuration)
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val insertDurationMs = durationStr?.toLongOrNull() ?: 5000L
                retriever.release()

                val newClip = Clip(
                    id = UUID.randomUUID().toString(),
                    trackId = selectedTrackId,
                    title = "Video Clip",
                    mediaType = MediaType.VIDEO,
                    sourceUri = uri.toString(),
                    timelineStartMs = playheadMs,
                    durationMs = insertDurationMs,
                    sourceDurationMs = insertDurationMs
                )
                insertClipWithRipple(newClip)
                AppLogger.log("IMPORT_VIDEO", "Added video ($insertDurationMs ms) at ${playheadMs}ms")
                loadedVideoUri = uri.toString()
                exoPlayer.setMediaItem(MediaItem.fromUri(uri))
                exoPlayer.prepare()
                exoPlayer.seekTo(0L)
            } catch (e: Exception) {
                AppLogger.log("IMPORT_ERROR", e.message ?: "Failed video import")
            }
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val newClip = Clip(
                id = UUID.randomUUID().toString(),
                trackId = selectedTrackId,
                title = "Photo",
                mediaType = MediaType.IMAGE,
                sourceUri = uri.toString(),
                timelineStartMs = playheadMs,
                durationMs = 4000L
            )
            insertClipWithRipple(newClip)
            AppLogger.log("IMPORT_PHOTO", "Added photo at ${playheadMs}ms on $selectedTrackId")
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val titleStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val insertDurationMs = durationStr?.toLongOrNull() ?: 10000L
                retriever.release()

                val targetAudioTrack = selectedAudioTrackId.ifEmpty {
                    project.audioTracks.firstOrNull()?.id ?: "audio_1"
                }
                val uriStr = uri.toString()
                val newClip = Clip(
                    id = UUID.randomUUID().toString(),
                    trackId = targetAudioTrack,
                    title = titleStr?.takeIf { it.isNotBlank() } ?: "Audio Track",
                    mediaType = MediaType.AUDIO,
                    sourceUri = uriStr,
                    timelineStartMs = playheadMs,
                    durationMs = insertDurationMs,
                    sourceDurationMs = insertDurationMs,
                    waveformPeaks = audioDeckEngine.getCachedPeaks(uriStr) ?: emptyList()
                )
                insertClipWithRipple(newClip)
                queueWaveformForUri(uriStr)
                AppLogger.log("IMPORT_AUDIO", "Added audio ($insertDurationMs ms) on $targetAudioTrack")
            } catch (e: Exception) {
                AppLogger.log("IMPORT_ERROR", e.message ?: "Failed audio import")
            }
        }
    }

    val replacePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val selected = project.clips.find { it.id == selectedClipId } ?: return@rememberLauncherForActivityResult
            pushUndoSnapshot()

            var newSourceDuration = Long.MAX_VALUE
            if (selected.mediaType == MediaType.VIDEO || selected.mediaType == MediaType.AUDIO) {
                try {
                    val retriever = MediaMetadataRetriever()
                    retriever.setDataSource(context, uri)
                    val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    newSourceDuration = durationStr?.toLongOrNull() ?: Long.MAX_VALUE
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            val uriStr = uri.toString()
            val updated = project.clips.map {
                if (it.id == selected.id) {
                    val clampedDur = if (newSourceDuration != Long.MAX_VALUE) {
                        it.durationMs.coerceAtMost(newSourceDuration)
                    } else it.durationMs
                    it.copy(
                        sourceUri = uriStr,
                        title = "Replaced (${it.mediaType})",
                        sourceStartMs = 0L,
                        sourceDurationMs = newSourceDuration,
                        durationMs = clampedDur,
                        waveformPeaks = if (it.mediaType == MediaType.AUDIO) {
                            audioDeckEngine.getCachedPeaks(uriStr) ?: emptyList()
                        } else it.waveformPeaks
                    )
                } else it
            }
            project = project.copy(clips = updated.toMutableList())
            AppLogger.log("REPLACE", "Replaced source for clip '${selected.title}'")
            if (selected.mediaType == MediaType.VIDEO) {
                loadedVideoUri = uriStr
                exoPlayer.setMediaItem(MediaItem.fromUri(uri))
                exoPlayer.prepare()
            } else if (selected.mediaType == MediaType.AUDIO) {
                queueWaveformForUri(uriStr)
            }
        }
    }

    fun extractAudioFromSelectedVideo() {
        val videoClip = project.clips.find { it.id == selectedClipId } ?: return
        if (videoClip.mediaType != MediaType.VIDEO || videoClip.sourceUri.isEmpty()) return
        pushUndoSnapshot()

        // Pick first open audio track at this timestamp, or create a new audio lane
        var updatedAudioTracks = project.audioTracks.toMutableList()
        var targetAudioTrack = updatedAudioTracks.firstOrNull { track ->
            !hasCollision(track.id, videoClip.timelineStartMs, videoClip.durationMs, "")
        }
        if (targetAudioTrack == null) {
            val nextNum = updatedAudioTracks.size + 1
            val newAudioTrack = Track(
                id = "audio_${UUID.randomUUID().toString().take(6)}",
                name = "Audio $nextNum",
                zIndex = updatedAudioTracks.size
            )
            updatedAudioTracks.add(newAudioTrack)
            targetAudioTrack = newAudioTrack
        }

        val extractedAudio = Clip(
            id = UUID.randomUUID().toString(),
            trackId = targetAudioTrack.id,
            title = "${videoClip.title} (Audio)",
            mediaType = MediaType.AUDIO,
            sourceUri = videoClip.sourceUri,
            timelineStartMs = videoClip.timelineStartMs,
            durationMs = videoClip.durationMs,
            sourceStartMs = videoClip.sourceStartMs,
            sourceDurationMs = videoClip.sourceDurationMs,
            volume = videoClip.volume,
            isMuted = false,
            waveformPeaks = audioDeckEngine.getCachedPeaks(videoClip.sourceUri) ?: emptyList()
        )

        val updatedClips = project.clips.map { clip ->
            if (clip.id == videoClip.id) clip.copy(isMuted = true) else clip
        }.toMutableList()
        updatedClips.add(extractedAudio)

        selectedAudioTrackId = targetAudioTrack.id
        selectedClipId = extractedAudio.id
        closeAllTrays()
        project = project.copy(audioTracks = updatedAudioTracks, clips = updatedClips)
        queueWaveformForUri(videoClip.sourceUri)
        AppLogger.log("AUDIO", "Extracted audio from '${videoClip.title}' to ${targetAudioTrack.name}")
    }

    fun addTextClip() {
        val newClip = Clip(
            id = UUID.randomUUID().toString(),
            trackId = selectedTrackId,
            title = "Title Text",
            mediaType = MediaType.TEXT,
            sourceUri = "",
            timelineStartMs = playheadMs,
            durationMs = 4000L,
            textContent = "Title Text"
        )
        insertClipWithRipple(newClip)
        AppLogger.log("ADD_TEXT", "Added text at ${playheadMs}ms on $selectedTrackId")
    }

    fun duplicateSelectedClip() {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val newStart = selected.timelineStartMs + selected.durationMs
        val cloned = selected.copy(
            id = UUID.randomUUID().toString(),
            title = "${selected.title} (Copy)",
            timelineStartMs = newStart,
            transform = selected.transform.copy(),
            keyframes = selected.keyframes.map { it.copy(id = UUID.randomUUID().toString()) }.toMutableList(),
            dropShadow = selected.dropShadow.copy(),
            chromaKey = selected.chromaKey.copy()
        )
        insertClipWithRipple(cloned)
        AppLogger.log("DUPLICATE", "Duplicated '${selected.title}' with ripple to ${newStart}ms")
    }

    fun executeTrackSwap(fromIdx: Int, toIdx: Int) {
        pushUndoSnapshot()
        val swapped = project.tracks.toMutableList()
        val temp = swapped[fromIdx]
        swapped[fromIdx] = swapped[toIdx]
        swapped[toIdx] = temp
        val updatedTracks = swapped.mapIndexed { i, t ->
            t.copy(zIndex = i)
        }.toMutableList()
        project = project.copy(tracks = updatedTracks)
        AppLogger.log("LAYER", "Swapped track '${temp.name}' with '${updatedTracks[fromIdx].name}'")
    }

    fun moveSelectedClipUp() {
        val clip = project.clips.find { it.id == selectedClipId } ?: return
        if (clip.mediaType == MediaType.AUDIO) {
            val idx = project.audioTracks.indexOfFirst { it.id == clip.trackId }
            if (idx > 0) {
                val targetTrack = project.audioTracks[idx - 1]
                if (!hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)) {
                    pushUndoSnapshot()
                    val updatedClips = project.clips.map {
                        if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                    }.toMutableList()
                    project = project.copy(clips = updatedClips)
                    selectedAudioTrackId = targetTrack.id
                    AppLogger.log("AUDIO", "Moved '${clip.title}' up to ${targetTrack.name}")
                }
            }
            return
        }

        val currentTrackIndex = project.tracks.indexOfFirst { it.id == clip.trackId }
        if (currentTrackIndex > 0) {
            val targetTrack = project.tracks[currentTrackIndex - 1]
            val isOccupied = hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)
            if (!isOccupied) {
                pushUndoSnapshot()
                val updatedClips = project.clips.map {
                    if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                }
                project = project.copy(clips = updatedClips.toMutableList())
                selectedTrackId = targetTrack.id
                AppLogger.log("LAYER", "Clip '${clip.title}' moved up to: ${targetTrack.name}")
            } else {
                pendingTrackSwap = Pair(currentTrackIndex, currentTrackIndex - 1)
            }
        }
    }

    fun moveSelectedClipDown() {
        val clip = project.clips.find { it.id == selectedClipId } ?: return
        if (clip.mediaType == MediaType.AUDIO) {
            val idx = project.audioTracks.indexOfFirst { it.id == clip.trackId }
            if (idx != -1 && idx < project.audioTracks.size - 1) {
                val targetTrack = project.audioTracks[idx + 1]
                if (!hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)) {
                    pushUndoSnapshot()
                    val updatedClips = project.clips.map {
                        if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                    }.toMutableList()
                    project = project.copy(clips = updatedClips)
                    selectedAudioTrackId = targetTrack.id
                    AppLogger.log("AUDIO", "Moved '${clip.title}' down to ${targetTrack.name}")
                }
            }
            return
        }

        val currentTrackIndex = project.tracks.indexOfFirst { it.id == clip.trackId }
        if (currentTrackIndex < project.tracks.size - 1 && currentTrackIndex != -1) {
            val targetTrack = project.tracks[currentTrackIndex + 1]
            val isOccupied = hasCollision(targetTrack.id, clip.timelineStartMs, clip.durationMs, clip.id)
            if (!isOccupied) {
                pushUndoSnapshot()
                val updatedClips = project.clips.map {
                    if (it.id == clip.id) it.copy(trackId = targetTrack.id) else it
                }
                project = project.copy(clips = updatedClips.toMutableList())
                selectedTrackId = targetTrack.id
                AppLogger.log("LAYER", "Clip '${clip.title}' moved down to: ${targetTrack.name}")
            } else {
                pendingTrackSwap = Pair(currentTrackIndex, currentTrackIndex + 1)
            }
        }
    }

    fun deleteTrack(track: Track) {
        pushUndoSnapshot()
        val remainingTracks = project.tracks.filter { it.id != track.id }
        val updatedTracks = remainingTracks.mapIndexed { i, t ->
            t.copy(zIndex = i)
        }.toMutableList()
        val updatedClips = project.clips.filter { it.trackId != track.id }.toMutableList()
        project = project.copy(tracks = updatedTracks, clips = updatedClips)
        if (selectedClipId != null && updatedClips.none { it.id == selectedClipId }) {
            selectedClipId = null
            closeAllTrays()
        }
        if (selectedTrackId == track.id) {
            selectedTrackId = updatedTracks.firstOrNull()?.id ?: ""
        }
        AppLogger.log("TRACK", "Deleted track: ${track.name}")
    }

    fun deleteSelectedClip() {
        if (selectedClipId == null) return
        pushUndoSnapshot()
        val clip = project.clips.find { it.id == selectedClipId }
        val updatedClips = project.clips.filter { it.id != selectedClipId }.toMutableList()
        selectedClipId = null
        closeAllTrays()
        project = project.copy(clips = updatedClips)
        AppLogger.log("CLIP", "Deleted clip: '${clip?.title}'")
    }

    fun splitSelectedClip() {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        val clipStart = selected.timelineStartMs
        val clipEnd = clipStart + selected.durationMs

        if (playheadMs > clipStart && playheadMs < clipEnd) {
            pushUndoSnapshot()
            val firstDuration = playheadMs - clipStart
            val secondDuration = clipEnd - playheadMs

            val part1Kfs = selected.keyframes
                .filter { it.timeOffsetMs <= firstDuration }
                .map { it.copy() }
                .toMutableList()
            val part2Kfs = selected.keyframes
                .filter { it.timeOffsetMs > firstDuration }
                .map { it.copy(id = UUID.randomUUID().toString(), timeOffsetMs = it.timeOffsetMs - firstDuration) }
                .toMutableList()

            val firstPart = selected.copy(
                durationMs = firstDuration,
                keyframes = part1Kfs
            )
            val secondPart = selected.copy(
                id = UUID.randomUUID().toString(),
                title = "${selected.title} (Part 2)",
                timelineStartMs = playheadMs,
                durationMs = secondDuration,
                sourceStartMs = selected.sourceStartMs + firstDuration,
                transform = selected.transform.copy(),
                keyframes = part2Kfs,
                dropShadow = selected.dropShadow.copy(),
                chromaKey = selected.chromaKey.copy(),
                transitionId = TransitionRegistry.NONE_ID,
                applyTransitionToLayersBelow = false
            )

            val updatedClips = project.clips.map {
                if (it.id == selected.id) firstPart else it
            }.toMutableList()
            updatedClips.add(secondPart)

            selectedClipId = secondPart.id
            project = project.copy(clips = updatedClips)
            AppLogger.log("SPLIT", "Split clip '${selected.title}' at ${playheadMs}ms")
        }
    }

    fun onClipMoved(clip: Clip, deltaMs: Long) {
        val target = project.clips.find { it.id == clip.id } ?: return
        val newStart = (target.timelineStartMs + deltaMs).coerceAtLeast(0L)

        if (hasCollision(target.trackId, newStart, target.durationMs, target.id)) {
            AppLogger.log("DRAG_BLOCKED", "Collision prevented for clip '${target.title}' at ${newStart}ms")
            return
        }

        pushUndoSnapshot(isContinuous = true)

        var newDuration = project.durationMs
        if (newStart + target.durationMs > newDuration) {
            newDuration = newStart + target.durationMs + 2000L
        }

        val updatedClips = project.clips.map {
            if (it.id == target.id) it.copy(timelineStartMs = newStart) else it
        }.toMutableList()

        project = project.copy(clips = updatedClips, durationMs = newDuration)
    }

    fun onTrimClipStart(clip: Clip, deltaMs: Long) {
        val target = project.clips.find { it.id == clip.id } ?: return
        val minDurationMs = 200L

        val prevClipEndMs = project.clips
            .filter { it.trackId == target.trackId && it.id != target.id && it.timelineStartMs < target.timelineStartMs }
            .maxOfOrNull { minOf(it.timelineStartMs + it.durationMs, target.timelineStartMs) } ?: 0L

        var minAllowedDelta = prevClipEndMs - target.timelineStartMs
        if ((target.mediaType == MediaType.VIDEO || target.mediaType == MediaType.AUDIO) && target.sourceUri.isNotEmpty()) {
            minAllowedDelta = maxOf(minAllowedDelta, -target.sourceStartMs)
        }
        val maxAllowedDelta = target.durationMs - minDurationMs
        if (minAllowedDelta > maxAllowedDelta) return

        val clampedDelta = deltaMs.coerceIn(minAllowedDelta, maxAllowedDelta)
        if (clampedDelta == 0L) return

        pushUndoSnapshot(isContinuous = true)

        val newStart = target.timelineStartMs + clampedDelta
        val newDuration = target.durationMs - clampedDelta
        val newSourceStart = if ((target.mediaType == MediaType.VIDEO || target.mediaType == MediaType.AUDIO) && target.sourceUri.isNotEmpty()) {
            (target.sourceStartMs + clampedDelta).coerceAtLeast(0L)
        } else {
            target.sourceStartMs
        }
        val shiftedKeyframes = target.keyframes.map { kf ->
            kf.copy(timeOffsetMs = kf.timeOffsetMs - clampedDelta)
        }.toMutableList()

        val updatedClips = project.clips.map {
            if (it.id == target.id) {
                it.copy(
                    timelineStartMs = newStart,
                    durationMs = newDuration,
                    sourceStartMs = newSourceStart,
                    keyframes = shiftedKeyframes
                )
            } else it
        }.toMutableList()

        project = project.copy(clips = updatedClips)
    }

    fun onTrimClipEnd(clip: Clip, deltaMs: Long) {
        val target = project.clips.find { it.id == clip.id } ?: return
        val minDurationMs = 200L

        val nextClipStartMs = project.clips
            .filter { it.trackId == target.trackId && it.id != target.id && it.timelineStartMs >= (target.timelineStartMs + target.durationMs) }
            .minOfOrNull { it.timelineStartMs } ?: Long.MAX_VALUE

        var maxAllowedDuration = if (nextClipStartMs == Long.MAX_VALUE) {
            Long.MAX_VALUE
        } else {
            nextClipStartMs - target.timelineStartMs
        }

        if ((target.mediaType == MediaType.VIDEO || target.mediaType == MediaType.AUDIO) &&
            target.sourceUri.isNotEmpty() &&
            target.sourceDurationMs != Long.MAX_VALUE
        ) {
            val remainingSource = (target.sourceDurationMs - target.sourceStartMs).coerceAtLeast(minDurationMs)
            maxAllowedDuration = minOf(maxAllowedDuration, remainingSource)
        }

        val newDuration = (target.durationMs + deltaMs).coerceIn(minDurationMs, maxAllowedDuration.coerceAtLeast(minDurationMs))
        if (newDuration == target.durationMs) return

        pushUndoSnapshot(isContinuous = true)

        var newProjectDuration = project.durationMs
        if (target.timelineStartMs + newDuration > newProjectDuration) {
            newProjectDuration = target.timelineStartMs + newDuration + 2000L
        }

        val updatedClips = project.clips.map {
            if (it.id == target.id) it.copy(durationMs = newDuration) else it
        }.toMutableList()

        project = project.copy(clips = updatedClips, durationMs = newProjectDuration)
    }

    // Live Clip Transform Modifier
    fun onUpdateTransform(deltaX: Float, deltaY: Float, deltaScale: Float, deltaRot: Float) {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        if (selected.mediaType == MediaType.AUDIO) return
        pushUndoSnapshot(isContinuous = true)

        val currentPlayhead = playheadMs
        val currentT = getAnimatedTransform(selected, currentPlayhead)
        val relTimeMs = currentPlayhead - selected.timelineStartMs
        val activeKeyframe = selected.keyframes.find {
            kotlin.math.abs(it.timeOffsetMs - relTimeMs) <= 60L
        }

        var newX = currentT.x + deltaX
        var newY = currentT.y + deltaY
        if (isSnappingEnabled) {
            if (kotlin.math.abs(newX) < 12f) newX = 0f
            if (kotlin.math.abs(newY) < 12f) newY = 0f
        }
        val newScale = (currentT.scale + deltaScale).coerceIn(0.1f, 3.5f)
        val newRot = (currentT.rotation + deltaRot) % 360f

        val updatedClips = project.clips.map { clip ->
            if (clip.id == selected.id) {
                if (activeKeyframe != null) {
                    val updatedKfs = clip.keyframes.map { kf ->
                        if (kf.id == activeKeyframe.id) kf.copy(x = newX, y = newY, scale = newScale, rotation = newRot) else kf
                    }.toMutableList()
                    clip.copy(keyframes = updatedKfs)
                } else {
                    clip.copy(transform = ClipTransform(newX, newY, newScale, newRot, clip.transform.opacity))
                }
            } else clip
        }
        project = project.copy(clips = updatedClips.toMutableList())
    }

    fun onSetExactTransform(x: Float?, y: Float?, scale: Float?, rot: Float?) {
        val selected = project.clips.find { it.id == selectedClipId } ?: return
        if (selected.mediaType == MediaType.AUDIO) return
        pushUndoSnapshot(isContinuous = true)

        val currentPlayhead = playheadMs
        val currentT = getAnimatedTransform(selected, currentPlayhead)
        val relTimeMs = currentPlayhead - selected.timelineStartMs
        val activeKeyframe = selected.keyframes.find {
            kotlin.math.abs(it.timeOffsetMs - relTimeMs) <= 60L
        }

        val newX = x ?: currentT.x
        val newY = y ?: currentT.y
        val newScale = scale ?: currentT.scale
        val newRot = rot ?: currentT.rotation

        val updatedClips = project.clips.map { clip ->
            if (clip.id == selected.id) {
                if (activeKeyframe != null) {
                    val updatedKfs = clip.keyframes.map { kf ->
                        if (kf.id == activeKeyframe.id) kf.copy(x = newX, y = newY, scale = newScale, rotation = newRot) else kf
                    }.toMutableList()
                    clip.copy(keyframes = updatedKfs)
                } else {
                    clip.copy(transform = ClipTransform(newX, newY, newScale, newRot, clip.transform.opacity))
                }
            } else clip
        }
        project = project.copy(clips = updatedClips.toMutableList())
    }

    // Live 2D Virtual Camera Modifiers
    fun onUpdateCamera(deltaX: Float, deltaY: Float, deltaZoom: Float, deltaRot: Float) {
        pushUndoSnapshot(isContinuous = true)

        val currentPlayhead = playheadMs
        val curCam = getAnimatedCamera(project, currentPlayhead)
        val activeCamKf = project.cameraKeyframes.find {
            kotlin.math.abs(it.timeOffsetMs - currentPlayhead) <= 60L
        }

        var newX = curCam.x + deltaX
        var newY = curCam.y + deltaY
        if (isSnappingEnabled) {
            if (kotlin.math.abs(newX) < 12f) newX = 0f
            if (kotlin.math.abs(newY) < 12f) newY = 0f
        }
        val newZoom = (curCam.zoom + deltaZoom).coerceIn(0.25f, 3.0f)
        val newRot = (curCam.rotation + deltaRot).coerceIn(-180f, 180f)

        if (activeCamKf != null) {
            val updatedKfs = project.cameraKeyframes.map { kf ->
                if (kf.id == activeCamKf.id) kf.copy(x = newX, y = newY, scale = newZoom, rotation = newRot) else kf
            }.toMutableList()
            project = project.copy(cameraKeyframes = updatedKfs)
        } else {
            project = project.copy(camera = VirtualCamera(newX, newY, newZoom, newRot))
        }
    }

    fun onSetExactCamera(x: Float?, y: Float?, zoom: Float?, rot: Float?) {
        pushUndoSnapshot(isContinuous = true)

        val currentPlayhead = playheadMs
        val curCam = getAnimatedCamera(project, currentPlayhead)
        val activeCamKf = project.cameraKeyframes.find {
            kotlin.math.abs(it.timeOffsetMs - currentPlayhead) <= 60L
        }

        val newX = x ?: curCam.x
        val newY = y ?: curCam.y
        val newZoom = (zoom ?: curCam.zoom).coerceIn(0.25f, 3.0f)
        val newRot = (rot ?: curCam.rotation).coerceIn(-180f, 180f)

        if (activeCamKf != null) {
            val updatedKfs = project.cameraKeyframes.map { kf ->
                if (kf.id == activeCamKf.id) kf.copy(x = newX, y = newY, scale = newZoom, rotation = newRot) else kf
            }.toMutableList()
            project = project.copy(cameraKeyframes = updatedKfs)
        } else {
            project = project.copy(camera = VirtualCamera(newX, newY, newZoom, newRot))
        }
    }

    val canSplit = selectedClip != null &&
        playheadMs > selectedClip.timelineStartMs &&
        playheadMs < (selectedClip.timelineStartMs + selectedClip.durationMs)

    val canExtractAudio = selectedClip != null &&
        selectedClip.mediaType == MediaType.VIDEO &&
        selectedClip.sourceUri.isNotEmpty()

    // SAFEGUARD DIALOG
    if (pendingTrackSwap != null) {
        val (fromIdx, toIdx) = pendingTrackSwap!!
        val fromName = project.tracks.getOrNull(fromIdx)?.name ?: "Track"
        val toName = project.tracks.getOrNull(toIdx)?.name ?: "Track"

        AlertDialog(
            onDismissRequest = { pendingTrackSwap = null },
            title = { Text("Swap Whole Tracks?", fontWeight = FontWeight.Bold, color = Color.White) },
            text = {
                Text(
                    "The target lane is occupied at this timestamp. Do you want to swap the order of '$fromName' and '$toName'?",
                    color = Color.LightGray,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        executeTrackSwap(fromIdx, toIdx)
                        pendingTrackSwap = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF03DAC5))
                ) {
                    Text("Swap Tracks", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTrackSwap = null }) {
                    Text("Cancel", color = Color.Gray)
                }
            },
            containerColor = Color(0xFF1E1E1E),
            shape = RoundedCornerShape(12.dp)
        )
    }

    // IN-APP LOG VIEWER DIALOG
    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = {
                showLogsDialog = false
                exportStatusMessage = ""
            },
            title = { Text("Session Activity Log", fontWeight = FontWeight.Bold, color = Color(0xFF03DAC5)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .verticalScroll(rememberScrollState())
                        .background(Color(0xFF121212), RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    Text(
                        text = AppLogger.getLiveLog(),
                        color = Color.LightGray,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    if (exportStatusMessage.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(exportStatusMessage, color = Color(0xFF03DAC5), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Row {
                    Button(
                        onClick = {
                            exportStatusMessage = AppLogger.exportLogsToPublicFolder(context)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E2E2E)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text("Export to /logs/", color = Color(0xFF03DAC5), fontSize = 11.sp)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    TextButton(onClick = {
                        showLogsDialog = false
                        exportStatusMessage = ""
                    }) {
                        Text("Close", color = Color.Gray)
                    }
                }
            },
            containerColor = Color(0xFF1E1E1E),
            shape = RoundedCornerShape(12.dp)
        )
    }

    // MAIN COMPOSABLE LAYOUT
    Column(modifier = Modifier.fillMaxSize()) {

        // 1. 16:9 Canvas (Hide gizmo when an Audio clip is selected)
        PreviewCanvas(
            exoPlayer = exoPlayer,
            visibleLayers = visibleLayers,
            activeTransition = activeTransition,
            shouldSnapshotPrimaryVideo = shouldSnapshotPrimaryVideo,
            selectedClip = if (animatedSelectedClip?.mediaType == MediaType.AUDIO) null else animatedSelectedClip,
            camera = animatedCamera,
            isCameraMode = isCameraMode,
            isSnappingEnabled = isSnappingEnabled,
            onUpdateTransform = { dx, dy, ds, dr -> onUpdateTransform(dx, dy, ds, dr) },
            onUpdateCamera = { dx, dy, dz, dr -> onUpdateCamera(dx, dy, dz, dr) },
            modifier = Modifier.weight(0.42f)
        )

        // 2. Transport Bar
        StudioTransportBar(
            playheadMs = playheadMs,
            isPlaying = isPlaying,
            canUndo = undoStack.isNotEmpty(),
            canRedo = redoStack.isNotEmpty(),
            canKeyframe = canKeyframe,
            hasKeyframeAtPlayhead = hasKeyframeAtPlayhead,
            onUndo = { performUndo() },
            onRedo = { performRedo() },
            onToggleKeyframe = { toggleKeyframeAtPlayhead() },
            onTogglePlay = {
                if (playheadMs >= project.durationMs) {
                    playheadMs = 0L
                }
                isPlaying = !isPlaying
                AppLogger.log("PLAYBACK", if (isPlaying) "Playing from ${playheadMs}ms" else "Paused at ${playheadMs}ms")
            },
            onAddTrack = {
                pushUndoSnapshot()
                val nextNum = project.tracks.size + 1
                val newId = "layer_${UUID.randomUUID().toString().take(6)}"
                val combined = project.tracks + Track(id = newId, name = "Layer $nextNum", zIndex = 0)
                val updated = combined.mapIndexed { i, t ->
                    t.copy(zIndex = i)
                }.toMutableList()
                project = project.copy(tracks = updated)
                selectedTrackId = newId
                AppLogger.log("TRACK", "Added Layer $nextNum")
            },
            onExit = {
                AppLogger.log("APP", "User tapped Exit Studio")
                activity?.finish()
            }
        )

        // 3. Middle Area: Active Tray or TimelineView
        if (isCameraMode && showCameraTray) {
            TransformTray(
                selectedClip = null,
                camera = animatedCamera,
                cameraKeyframes = project.cameraKeyframes,
                isCameraMode = true,
                projectDurationMs = project.durationMs,
                playheadMs = playheadMs,
                hasKeyframeAtPlayhead = hasKeyframeAtPlayhead,
                onSeek = {
                    if (isPlaying) isPlaying = false
                    playheadMs = it
                },
                onToggleKeyframe = { toggleKeyframeAtPlayhead() },
                isSnappingEnabled = isSnappingEnabled,
                onToggleSnapping = { isSnappingEnabled = it },
                onUpdateTransform = { dx, dy, dz, dr -> onUpdateCamera(dx, dy, dz, dr) },
                onSetExactTransform = { x, y, z, r -> onSetExactCamera(x, y, z, r) },
                onUpdateKeyframeCurve = { id, easing, p1x, p1y, p2x, p2y ->
                    onUpdateKeyframeCurve(id, easing, p1x, p1y, p2x, p2y)
                },
                onClose = { showCameraTray = false },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.58f)
            )
        } else if (showTransformTray && selectedClip != null && selectedClip.mediaType != MediaType.AUDIO) {
            TransformTray(
                selectedClip = animatedSelectedClip ?: selectedClip,
                isCameraMode = false,
                projectDurationMs = project.durationMs,
                playheadMs = playheadMs,
                hasKeyframeAtPlayhead = hasKeyframeAtPlayhead,
                onSeek = {
                    if (isPlaying) isPlaying = false
                    playheadMs = it
                },
                onToggleKeyframe = { toggleKeyframeAtPlayhead() },
                isSnappingEnabled = isSnappingEnabled,
                onToggleSnapping = { isSnappingEnabled = it },
                onUpdateTransform = { dx, dy, ds, dr -> onUpdateTransform(dx, dy, ds, dr) },
                onSetExactTransform = { x, y, s, r -> onSetExactTransform(x, y, s, r) },
                onUpdateKeyframeCurve = { id, easing, p1x, p1y, p2x, p2y ->
                    onUpdateKeyframeCurve(id, easing, p1x, p1y, p2x, p2y)
                },
                onClose = { showTransformTray = false },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.58f)
            )
        } else if (showTransitionTray && selectedClip != null && selectedClip.mediaType != MediaType.AUDIO) {
            TransitionTray(
                selectedClip = selectedClip,
                onSelectTransition = { tid, dur, below ->
                    onUpdateClipTransition(tid, dur, below)
                },
                onClose = { showTransitionTray = false },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.58f)
            )
        } else if (showEffectsTray && selectedClip != null && selectedClip.mediaType != MediaType.AUDIO) {
            EffectsTray(
                selectedClip = selectedClip,
                onUpdateChromaKey = { onUpdateClipChromaKey(it) },
                onUpdateDropShadow = { onUpdateClipDropShadow(it) },
                onClose = { showEffectsTray = false },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.58f)
            )
        } else if (showAudioTray && selectedClip != null) {
            AudioTray(
                selectedClip = selectedClip,
                onUpdateAudio = { vol, muted -> onUpdateClipAudio(vol, muted) },
                onClose = { showAudioTray = false },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.58f)
            )
        } else {
            TimelineView(
                project = project,
                currentPlayheadMs = playheadMs,
                onSeek = { seekTime ->
                    playheadMs = seekTime
                },
                isPlaying = isPlaying,
                onUserInteracting = {
                    if (isPlaying) {
                        isPlaying = false
                        AppLogger.log("USER", "Paused playback via timeline touch")
                    }
                },
                selectedClipId = selectedClipId,
                selectedTrackId = selectedTrackId,
                selectedAudioTrackId = selectedAudioTrackId,
                onSelectClip = { clipId ->
                    selectedClipId = clipId
                    val clip = project.clips.find { it.id == clipId }
                    if (clip != null) {
                        isCameraMode = false
                        showCameraTray = false
                        if (clip.mediaType == MediaType.AUDIO) {
                            selectedAudioTrackId = clip.trackId
                        } else {
                            selectedTrackId = clip.trackId
                        }
                        AppLogger.log("SELECTION", "Selected clip: '${clip.title}' on ${clip.trackId}")
                    } else {
                        closeAllTrays()
                    }
                },
                onSelectTrack = { trackId ->
                    selectedTrackId = trackId
                    AppLogger.log("SELECTION", "Active target layer set to: $trackId")
                },
                onSelectAudioTrack = { audioTrackId ->
                    selectedAudioTrackId = audioTrackId
                    AppLogger.log("AUDIO", "Active audio lane set to: $audioTrackId")
                },
                onToggleTrackMute = { audioTrack ->
                    pushUndoSnapshot()
                    val updated = project.audioTracks.map {
                        if (it.id == audioTrack.id) it.copy(isMuted = !it.isMuted) else it
                    }.toMutableList()
                    project = project.copy(audioTracks = updated)
                },
                onAddAudioTrack = {
                    pushUndoSnapshot()
                    val nextNum = project.audioTracks.size + 1
                    val newId = "audio_${UUID.randomUUID().toString().take(6)}"
                    val updated = (project.audioTracks + Track(id = newId, name = "Audio $nextNum", zIndex = project.audioTracks.size)).toMutableList()
                    project = project.copy(audioTracks = updated)
                    selectedAudioTrackId = newId
                    AppLogger.log("AUDIO", "Added Audio $nextNum lane")
                },
                onDeleteTrack = { track ->
                    deleteTrack(track)
                },
                onClipMoved = { clip, deltaMs ->
                    onClipMoved(clip, deltaMs)
                },
                onTrimClipStart = { clip, deltaMs ->
                    onTrimClipStart(clip, deltaMs)
                },
                onTrimClipEnd = { clip, deltaMs ->
                    onTrimClipEnd(clip, deltaMs)
                },
                onOpenTransition = { clipId ->
                    isCameraMode = false
                    showCameraTray = false
                    closeAllTrays()
                    selectedClipId = clipId
                    project.clips.find { it.id == clipId }?.let { c ->
                        selectedTrackId = c.trackId
                        AppLogger.log("TRANSITION", "Opened junction transition for '${c.title}'")
                    }
                    showTransitionTray = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.58f)
            )
        }

        // 4. Action Bar Docked at the Bottom Edge
        StudioActionBar(
            hasSelection = selectedClipId != null,
            selectedMediaType = selectedClip?.mediaType,
            canExtractAudio = canExtractAudio,
            canSplit = canSplit,
            isCameraMode = isCameraMode,
            isCameraTrayOpen = showCameraTray,
            onDeselect = {
                selectedClipId = null
                closeAllTrays()
            },
            onPickVideo = { videoPickerLauncher.launch("video/*") },
            onPickImage = { imagePickerLauncher.launch("image/*") },
            onAddText = { addTextClip() },
            onPickAudio = { audioPickerLauncher.launch("audio/*") },
            onEnterCamera = {
                selectedClipId = null
                closeAllTrays()
                isCameraMode = true
                showCameraTray = true
                AppLogger.log("CAMERA", "Entered 2D Virtual Camera mode")
            },
            onExitCamera = {
                isCameraMode = false
                showCameraTray = false
                AppLogger.log("CAMERA", "Exited 2D Virtual Camera mode")
            },
            onToggleCameraTray = { showCameraTray = !showCameraTray },
            onResetCamera = {
                pushUndoSnapshot()
                project = project.copy(
                    camera = VirtualCamera(),
                    cameraKeyframes = mutableListOf()
                )
                AppLogger.log("CAMERA", "Reset 2D Virtual Camera & cleared camera keyframes")
            },
            onSplit = { splitSelectedClip() },
            onTransform = {
                val next = !showTransformTray
                closeAllTrays()
                showTransformTray = next
            },
            onTransition = {
                val next = !showTransitionTray
                closeAllTrays()
                showTransitionTray = next
            },
            onEffects = {
                val next = !showEffectsTray
                closeAllTrays()
                showEffectsTray = next
            },
            onAudioSettings = {
                val next = !showAudioTray
                closeAllTrays()
                showAudioTray = next
            },
            onExtractAudio = { extractAudioFromSelectedVideo() },
            onReplace = {
                val selected = project.clips.find { it.id == selectedClipId }
                when (selected?.mediaType) {
                    MediaType.VIDEO -> replacePickerLauncher.launch("video/*")
                    MediaType.AUDIO -> replacePickerLauncher.launch("audio/*")
                    else -> replacePickerLauncher.launch("image/*")
                }
            },
            onMoveUp = { moveSelectedClipUp() },
            onMoveDown = { moveSelectedClipDown() },
            onDuplicate = { duplicateSelectedClip() },
            onDeleteClip = {
                deleteSelectedClip()
            },
            onViewLogs = { showLogsDialog = true }
        )
    }
}