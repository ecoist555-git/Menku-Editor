package com.personal.menkueditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max

data class RenderLayerData(
    val clip: Clip,
    val transform: ClipTransform,
    val zIndex: Int,
    val isPrimaryVideo: Boolean
)

data class ActiveTransitionState(
    val spec: TransitionSpec,
    val progress: Float,
    val applyToLayersBelow: Boolean,
    val incomingClip: Clip?,
    val incomingTransform: ClipTransform?,
    val incomingTrackZ: Int,
    val incomingIsPrimaryVideo: Boolean,
    val outgoingClip: Clip?,
    val outgoingTransform: ClipTransform?,
    val outgoingIsPrimaryVideo: Boolean,
    val outgoingBelowLayers: List<RenderLayerData> = emptyList(),
    val incomingBelowLayers: List<RenderLayerData> = emptyList()
)

data class RenderSceneSnapshot(
    val layers: List<RenderLayerData> = emptyList(),
    val activeTransition: ActiveTransitionState? = null,
    val shouldSnapshotPrimaryVideo: Boolean = false,
    val camera: VirtualCamera = VirtualCamera(),
    val canvasWidthDp: Float = 360f,
    val canvasHeightDp: Float = 202.5f,
    val videoWidth: Int = 16,
    val videoHeight: Int = 9
)

class GlVideoRenderer(
    private val context: Context,
    private val onRequestRender: () -> Unit,
    private val onVideoSurfaceReady: (Surface) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile
    private var scene = RenderSceneSnapshot()

    @Volatile
    private var hasPendingVideoFrame = false

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val pendingDecodes = ConcurrentHashMap.newKeySet<String>()
    private val decodedBitmaps = ConcurrentHashMap<String, Bitmap>()
    private val glTextureCache = HashMap<String, CachedGlTexture>()
    private val transitionProgramCache = HashMap<String, Int>()

    private data class CachedGlTexture(
        val texId: Int,
        val width: Int,
        val height: Int
    )

    private class OffscreenFbo {
        var fboId = 0
        var texId = 0
        var width = 0
        var height = 0

        fun ensureSize(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            if (fboId != 0 && width == w && height == h) return
            release()

            val fbos = IntArray(1)
            val texs = IntArray(1)
            GLES20.glGenFramebuffers(1, fbos, 0)
            GLES20.glGenTextures(1, texs, 0)

            fboId = fbos[0]
            texId = texs[0]
            width = w
            height = h

            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboId)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, texId, 0)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        }

        fun release() {
            if (texId != 0) {
                GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
                texId = 0
            }
            if (fboId != 0) {
                GLES20.glDeleteFramebuffers(1, intArrayOf(fboId), 0)
                fboId = 0
            }
            width = 0
            height = 0
        }
    }

    private val fboA = OffscreenFbo()
    private val fboB = OffscreenFbo()
    private val videoSnapshotFbo = OffscreenFbo()
    private var snapshotVideoClipId: String? = null
    private var snapshotVideoWidth = 16
    private var snapshotVideoHeight = 9

    private var surfaceWidth = 0
    private var surfaceHeight = 0

    private var oesTextureId = 0
    private var videoSurfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null

    private var program2D = 0
    private var programOes = 0
    private var programShadow2D = 0
    private var programShadowOes = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
    private val videoTexMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    private val quadVertices: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f))
            position(0)
        }

    private val ndcQuadVertices: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    private val texCoords2D: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
            position(0)
        }

    private val texCoordsOes: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
            position(0)
        }

    fun updateScene(snapshot: RenderSceneSnapshot) {
        scene = snapshot
        snapshot.layers.forEach { layer ->
            queueImageDecodeIfNeeded(layer.clip)
        }
        snapshot.activeTransition?.let { trans ->
            trans.outgoingClip?.let { queueImageDecodeIfNeeded(it) }
            trans.incomingClip?.let { queueImageDecodeIfNeeded(it) }
            trans.outgoingBelowLayers.forEach { queueImageDecodeIfNeeded(it.clip) }
            trans.incomingBelowLayers.forEach { queueImageDecodeIfNeeded(it.clip) }
        }
    }

    private fun queueImageDecodeIfNeeded(clip: Clip) {
        if (clip.mediaType == MediaType.IMAGE && clip.sourceUri.isNotEmpty()) {
            val key = "img_${clip.sourceUri}"
            if (!glTextureCache.containsKey(key) &&
                !decodedBitmaps.containsKey(key) &&
                pendingDecodes.add(key)
            ) {
                ioExecutor.execute {
                    val bmp = decodeScaledBitmap(clip.sourceUri, 1280)
                    if (bmp != null) {
                        decodedBitmaps[key] = bmp
                        onRequestRender()
                    }
                    pendingDecodes.remove(key)
                }
            }
        }
    }

    fun release() {
        ioExecutor.shutdownNow()
        decodedBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        decodedBitmaps.clear()
        videoSurface?.release()
        videoSurface = null
        videoSurfaceTexture?.release()
        videoSurfaceTexture = null
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        glTextureCache.clear()
        transitionProgramCache.clear()
        fboA.release()
        fboB.release()
        videoSnapshotFbo.release()
        snapshotVideoClipId = null

        program2D = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER_2D)
        programOes = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER_OES)
        programShadow2D = buildProgram(SHADOW_VERTEX_SHADER, SHADOW_FRAGMENT_2D)
        programShadowOes = buildProgram(SHADOW_VERTEX_SHADER, SHADOW_FRAGMENT_OES)

        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        oesTextureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        videoSurface?.release()
        videoSurfaceTexture?.release()
        val st = SurfaceTexture(oesTextureId)
        st.setOnFrameAvailableListener {
            hasPendingVideoFrame = true
            onRequestRender()
        }
        val surface = Surface(st)
        videoSurfaceTexture = st
        videoSurface = surface
        onVideoSurfaceReady(surface)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width
        surfaceHeight = height
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (hasPendingVideoFrame) {
            hasPendingVideoFrame = false
            try {
                videoSurfaceTexture?.updateTexImage()
                videoSurfaceTexture?.getTransformMatrix(videoTexMatrix)
            } catch (_: Exception) {
            }
        }

        val s = scene
        val halfW = (s.canvasWidthDp / 2f).coerceAtLeast(1f)
        val halfH = (s.canvasHeightDp / 2f).coerceAtLeast(1f)

        Matrix.orthoM(projMatrix, 0, -halfW, halfW, -halfH, halfH, -1f, 1f)

        // 2D Virtual Camera View Matrix (matches Compose coordinates)
        Matrix.setIdentityM(viewMatrix, 0)
        Matrix.translateM(viewMatrix, 0, -s.camera.x, s.camera.y, 0f)
        Matrix.rotateM(viewMatrix, 0, s.camera.rotation, 0f, 0f, 1f)
        Matrix.scaleM(viewMatrix, 0, s.camera.zoom, s.camera.zoom, 1f)

        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Capture outgoing video frame right before handing off to next clip
        if (s.shouldSnapshotPrimaryVideo && surfaceWidth > 0 && surfaceHeight > 0) {
            val primaryLayer = s.layers.find { it.isPrimaryVideo }
            if (primaryLayer != null && oesTextureId != 0) {
                capturePrimaryVideoSnapshot(primaryLayer.clip.id, s.videoWidth, s.videoHeight)
            }
        }

        val trans = s.activeTransition
        if (trans == null || surfaceWidth <= 0 || surfaceHeight <= 0) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            for (layer in s.layers) {
                drawLayer(layer, s)
            }
            return
        }

        // --- TRANSITION PASS (Dual Offscreen FBOs A -> B) ---
        // Top-to-bottom timeline order: lower zIndex = behind on canvas, higher zIndex = in front on canvas
        fboA.ensureSize(surfaceWidth, surfaceHeight)
        fboB.ensureSize(surfaceWidth, surfaceHeight)

        val outId = trans.outgoingClip?.id
        val inId = trans.incomingClip?.id
        val otherLayers = s.layers.filter { it.clip.id != outId && it.clip.id != inId }
        val behindLayers = otherLayers.filter { it.zIndex < trans.incomingTrackZ }
        val frontLayers = otherLayers.filter { it.zIndex > trans.incomingTrackZ }

        if (trans.applyToLayersBelow) {
            // COMPOUND TRANSITION:
            // Tracks visually below in timeline (z > incomingTrackZ) draw in front of the transitioning clip inside FBO A & B
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboA.fboId)
            GLES20.glViewport(0, 0, fboA.width, fboA.height)
            GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            drawTransitionSide(trans.outgoingClip, trans.outgoingTransform, trans.incomingTrackZ, trans.outgoingIsPrimaryVideo, s)
            for (layer in trans.outgoingBelowLayers) drawLayer(layer, s)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboB.fboId)
            GLES20.glViewport(0, 0, fboB.width, fboB.height)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            drawTransitionSide(trans.incomingClip, trans.incomingTransform, trans.incomingTrackZ, trans.incomingIsPrimaryVideo, s)
            val fboBFront = if (trans.incomingBelowLayers.isNotEmpty() || trans.outgoingBelowLayers.isNotEmpty()) {
                trans.incomingBelowLayers
            } else {
                frontLayers
            }
            for (layer in fboBFront) drawLayer(layer, s)

            // Composite onto Screen: Behind tracks -> Transition Quad (with foreground overlays)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            for (layer in behindLayers) drawLayer(layer, s)

            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            drawTransitionQuad(trans.spec, fboA.texId, fboB.texId, trans.progress)
        } else {
            // SINGLE-LAYER TRANSITION: Behind & front tracks stay untouched
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboA.fboId)
            GLES20.glViewport(0, 0, fboA.width, fboA.height)
            GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA, GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            drawTransitionSide(trans.outgoingClip, trans.outgoingTransform, trans.incomingTrackZ, trans.outgoingIsPrimaryVideo, s)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboB.fboId)
            GLES20.glViewport(0, 0, fboB.width, fboB.height)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            drawTransitionSide(trans.incomingClip, trans.incomingTransform, trans.incomingTrackZ, trans.incomingIsPrimaryVideo, s)

            // Draw Screen: Behind tracks -> Transition Quad -> Front tracks
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            for (layer in behindLayers) drawLayer(layer, s)

            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            drawTransitionQuad(trans.spec, fboA.texId, fboB.texId, trans.progress)

            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            for (layer in frontLayers) drawLayer(layer, s)
        }
    }

    private fun capturePrimaryVideoSnapshot(clipId: String, vw: Int, vh: Int) {
        val snapW = surfaceWidth.coerceAtMost(720)
        val snapH = surfaceHeight.coerceAtMost(405)
        videoSnapshotFbo.ensureSize(snapW, snapH)

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, videoSnapshotFbo.fboId)
        GLES20.glViewport(0, 0, snapW, snapH)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        drawFullQuad(
            program = programOes,
            textureTarget = GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            texId = oesTextureId,
            texCoords = texCoordsOes,
            texMatrix = videoTexMatrix,
            mvp = identityMatrix,
            alpha = 1f,
            chromaKey = ChromaKey(isEnabled = false),
            vertices = ndcQuadVertices
        )

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        snapshotVideoClipId = clipId
        snapshotVideoWidth = vw
        snapshotVideoHeight = vh
    }

    private fun drawTransitionSide(
        clip: Clip?,
        transform: ClipTransform?,
        trackZ: Int,
        isPrimaryVideo: Boolean,
        s: RenderSceneSnapshot
    ) {
        if (clip == null) return
        val t = transform ?: clip.transform

        if (clip.mediaType == MediaType.VIDEO && clip.sourceUri.isNotEmpty() && !isPrimaryVideo) {
            if (snapshotVideoClipId == clip.id && videoSnapshotFbo.texId != 0) {
                val aspect = if (snapshotVideoHeight > 0 && snapshotVideoWidth > 0) {
                    snapshotVideoWidth.toFloat() / snapshotVideoHeight.toFloat()
                } else {
                    16f / 9f
                }
                val (qw, qh) = fitAspectInsideCanvas(aspect, s.canvasWidthDp, s.canvasHeightDp)
                if (clip.dropShadow.isEnabled) {
                    drawShadowQuad(
                        program = programShadow2D,
                        textureTarget = GLES20.GL_TEXTURE_2D,
                        texId = videoSnapshotFbo.texId,
                        texCoords = texCoordsOes,
                        texMatrix = identityMatrix,
                        transform = t,
                        quadW = qw,
                        quadH = qh,
                        shadow = clip.dropShadow,
                        chromaKey = clip.chromaKey
                    )
                }
                drawQuad(
                    program = program2D,
                    textureTarget = GLES20.GL_TEXTURE_2D,
                    texId = videoSnapshotFbo.texId,
                    texCoords = texCoordsOes,
                    texMatrix = identityMatrix,
                    transform = t,
                    chromaKey = clip.chromaKey,
                    quadW = qw,
                    quadH = qh
                )
            }
        } else {
            drawLayer(
                RenderLayerData(
                    clip = clip,
                    transform = t,
                    zIndex = trackZ,
                    isPrimaryVideo = isPrimaryVideo
                ),
                s
            )
        }
    }

    private fun drawLayer(layer: RenderLayerData, s: RenderSceneSnapshot) {
        val clip = layer.clip
        val t = layer.transform

        if (clip.mediaType == MediaType.VIDEO && clip.sourceUri.isNotEmpty() && layer.isPrimaryVideo) {
            val aspect = if (s.videoHeight > 0 && s.videoWidth > 0) {
                s.videoWidth.toFloat() / s.videoHeight.toFloat()
            } else {
                16f / 9f
            }
            val (qw, qh) = fitAspectInsideCanvas(aspect, s.canvasWidthDp, s.canvasHeightDp)

            if (clip.dropShadow.isEnabled) {
                drawShadowQuad(
                    program = programShadowOes,
                    textureTarget = GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    texId = oesTextureId,
                    texCoords = texCoordsOes,
                    texMatrix = videoTexMatrix,
                    transform = t,
                    quadW = qw,
                    quadH = qh,
                    shadow = clip.dropShadow,
                    chromaKey = clip.chromaKey
                )
            }

            drawQuad(
                program = programOes,
                textureTarget = GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                texId = oesTextureId,
                texCoords = texCoordsOes,
                texMatrix = videoTexMatrix,
                transform = t,
                chromaKey = clip.chromaKey,
                quadW = qw,
                quadH = qh
            )
        } else {
            val tex = resolve2DTexture(clip)
            if (tex != null) {
                val aspect = tex.width.toFloat() / tex.height.coerceAtLeast(1).toFloat()
                val (qw, qh) = if (clip.mediaType == MediaType.TEXT) {
                    val targetH = (s.canvasHeightDp * 0.24f * (clip.textSizeSp / 24f)).coerceIn(28f, s.canvasHeightDp * 0.85f)
                    val targetW = (targetH * aspect).coerceAtMost(s.canvasWidthDp * 0.92f)
                    Pair(targetW, targetW / aspect)
                } else if (clip.sourceUri.isEmpty()) {
                    Pair(160f, 90f)
                } else {
                    fitAspectInsideCanvas(aspect, s.canvasWidthDp, s.canvasHeightDp)
                }

                if (clip.dropShadow.isEnabled) {
                    drawShadowQuad(
                        program = programShadow2D,
                        textureTarget = GLES20.GL_TEXTURE_2D,
                        texId = tex.texId,
                        texCoords = texCoords2D,
                        texMatrix = identityMatrix,
                        transform = t,
                        quadW = qw,
                        quadH = qh,
                        shadow = clip.dropShadow,
                        chromaKey = clip.chromaKey
                    )
                }

                drawQuad(
                    program = program2D,
                    textureTarget = GLES20.GL_TEXTURE_2D,
                    texId = tex.texId,
                    texCoords = texCoords2D,
                    texMatrix = identityMatrix,
                    transform = t,
                    chromaKey = clip.chromaKey,
                    quadW = qw,
                    quadH = qh
                )
            }
        }
    }

    private fun drawShadowQuad(
        program: Int,
        textureTarget: Int,
        texId: Int,
        texCoords: FloatBuffer,
        texMatrix: FloatArray,
        transform: ClipTransform,
        quadW: Float,
        quadH: Float,
        shadow: DropShadow,
        chromaKey: ChromaKey
    ) {
        if (program == 0 || texId == 0) return

        val scaledW = (transform.scale * quadW).coerceAtLeast(2f)
        val scaledH = (transform.scale * quadH).coerceAtLeast(2f)
        val blurDp = shadow.blurRadius.coerceIn(0f, 30f)
        val padDp = blurDp + 2f
        val shadowW = scaledW + padDp * 2f
        val shadowH = scaledH + padDp * 2f

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, transform.x + shadow.offsetX, -(transform.y + shadow.offsetY), 0f)
        Matrix.rotateM(modelMatrix, 0, -transform.rotation, 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, shadowW, shadowH, 1f)

        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUseProgram(program)

        val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
        val texLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        val mvpLoc = GLES20.glGetUniformLocation(program, "uMvpMatrix")
        val texMatLoc = GLES20.glGetUniformLocation(program, "uTexMatrix")
        val expandLoc = GLES20.glGetUniformLocation(program, "uUvExpand")
        val blurLoc = GLES20.glGetUniformLocation(program, "uBlurUv")
        val shadowColLoc = GLES20.glGetUniformLocation(program, "uShadowColor")
        val alphaLoc = GLES20.glGetUniformLocation(program, "uAlpha")
        val samplerLoc = GLES20.glGetUniformLocation(program, "uTexture")

        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)

        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texCoords)

        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(texMatLoc, 1, false, texMatrix, 0)
        GLES20.glUniform2f(expandLoc, shadowW / scaledW, shadowH / scaledH)
        GLES20.glUniform2f(blurLoc, (blurDp / scaledW) * 0.65f, (blurDp / scaledH) * 0.65f)

        val sRgba = parseColorRgba(shadow.colorHex, 0f, 0f, 0f, 0.7f)
        GLES20.glUniform4f(shadowColLoc, sRgba[0], sRgba[1], sRgba[2], sRgba[3])
        GLES20.glUniform1f(alphaLoc, transform.opacity.coerceIn(0f, 1f))

        bindChromaUniforms(program, chromaKey)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(textureTarget, texId)
        GLES20.glUniform1i(samplerLoc, 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)
    }

    private fun drawTransitionQuad(spec: TransitionSpec, fromTexId: Int, toTexId: Int, progress: Float) {
        val program = getOrBuildTransitionProgram(spec)
        if (program == 0) return

        GLES20.glUseProgram(program)

        val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
        val texLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        val fromLoc = GLES20.glGetUniformLocation(program, "uFromTex")
        val toLoc = GLES20.glGetUniformLocation(program, "uToTex")
        val progLoc = GLES20.glGetUniformLocation(program, "uProgress")

        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, ndcQuadVertices)

        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordsOes)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fromTexId)
        GLES20.glUniform1i(fromLoc, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, toTexId)
        GLES20.glUniform1i(toLoc, 1)

        GLES20.glUniform1f(progLoc, progress.coerceIn(0f, 1f))

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
    }

    private fun getOrBuildTransitionProgram(spec: TransitionSpec): Int {
        return transitionProgramCache[spec.id] ?: run {
            val fragSrc = if (spec.isGlTransitionsFormat) {
                """
                    precision mediump float;
                    uniform sampler2D uFromTex;
                    uniform sampler2D uToTex;
                    uniform float uProgress;
                    varying vec2 vTexCoord;
                    #define progress clamp(uProgress, 0.0, 1.0)
                    const float ratio = 1.7777778;
                    vec4 getFromColor(vec2 uv) { return texture2D(uFromTex, uv); }
                    vec4 getToColor(vec2 uv) { return texture2D(uToTex, uv); }

                    ${spec.glslBody}

                    void main() {
                        gl_FragColor = transition(vTexCoord);
                    }
                """.trimIndent()
            } else {
                """
                    precision mediump float;
                    uniform sampler2D uFromTex;
                    uniform sampler2D uToTex;
                    uniform float uProgress;
                    varying vec2 vTexCoord;

                    ${spec.glslBody}

                    void main() {
                        gl_FragColor = transition(vTexCoord, clamp(uProgress, 0.0, 1.0));
                    }
                """.trimIndent()
            }
            val prog = buildProgram(TRANSITION_VERTEX_SHADER, fragSrc)
            transitionProgramCache[spec.id] = prog
            prog
        }
    }

    private fun fitAspectInsideCanvas(aspect: Float, canvasW: Float, canvasH: Float): Pair<Float, Float> {
        val canvasAspect = canvasW / canvasH.coerceAtLeast(1f)
        return if (aspect > canvasAspect) {
            Pair(canvasW, canvasW / aspect)
        } else {
            Pair(canvasH * aspect, canvasH)
        }
    }

    private fun drawQuad(
        program: Int,
        textureTarget: Int,
        texId: Int,
        texCoords: FloatBuffer,
        texMatrix: FloatArray,
        transform: ClipTransform,
        chromaKey: ChromaKey,
        quadW: Float,
        quadH: Float
    ) {
        if (program == 0 || texId == 0) return

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, transform.x, -transform.y, 0f)
        Matrix.rotateM(modelMatrix, 0, -transform.rotation, 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, transform.scale * quadW, transform.scale * quadH, 1f)

        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        drawFullQuad(
            program = program,
            textureTarget = textureTarget,
            texId = texId,
            texCoords = texCoords,
            texMatrix = texMatrix,
            mvp = mvpMatrix,
            alpha = transform.opacity.coerceIn(0f, 1f),
            chromaKey = chromaKey,
            vertices = quadVertices
        )
    }

    private fun drawFullQuad(
        program: Int,
        textureTarget: Int,
        texId: Int,
        texCoords: FloatBuffer,
        texMatrix: FloatArray,
        mvp: FloatArray,
        alpha: Float,
        chromaKey: ChromaKey,
        vertices: FloatBuffer
    ) {
        GLES20.glUseProgram(program)

        val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
        val texLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        val mvpLoc = GLES20.glGetUniformLocation(program, "uMvpMatrix")
        val texMatLoc = GLES20.glGetUniformLocation(program, "uTexMatrix")
        val alphaLoc = GLES20.glGetUniformLocation(program, "uAlpha")
        val samplerLoc = GLES20.glGetUniformLocation(program, "uTexture")

        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, vertices)

        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texCoords)

        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(texMatLoc, 1, false, texMatrix, 0)
        GLES20.glUniform1f(alphaLoc, alpha)

        bindChromaUniforms(program, chromaKey)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(textureTarget, texId)
        GLES20.glUniform1i(samplerLoc, 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)
    }

    private fun bindChromaUniforms(program: Int, chromaKey: ChromaKey) {
        val enabledLoc = GLES20.glGetUniformLocation(program, "uChromaEnabled")
        val colorLoc = GLES20.glGetUniformLocation(program, "uChromaColor")
        val simLoc = GLES20.glGetUniformLocation(program, "uChromaSim")
        val smoothLoc = GLES20.glGetUniformLocation(program, "uChromaSmooth")

        if (enabledLoc >= 0) GLES20.glUniform1f(enabledLoc, if (chromaKey.isEnabled) 1f else 0f)
        if (colorLoc >= 0) {
            val rgb = parseColorRgba(chromaKey.colorHex, 0f, 1f, 0f, 1f)
            GLES20.glUniform3f(colorLoc, rgb[0], rgb[1], rgb[2])
        }
        if (simLoc >= 0) GLES20.glUniform1f(simLoc, chromaKey.similarity.coerceIn(0.02f, 0.90f))
        if (smoothLoc >= 0) GLES20.glUniform1f(smoothLoc, chromaKey.smoothness.coerceIn(0.01f, 0.50f))
    }

    private fun parseColorRgba(hex: String, defR: Float, defG: Float, defB: Float, defA: Float): FloatArray {
        return try {
            val c = Color.parseColor(hex)
            floatArrayOf(
                Color.red(c) / 255f,
                Color.green(c) / 255f,
                Color.blue(c) / 255f,
                Color.alpha(c) / 255f
            )
        } catch (_: Exception) {
            floatArrayOf(defR, defG, defB, defA)
        }
    }

    private fun resolve2DTexture(clip: Clip): CachedGlTexture? {
        return when (clip.mediaType) {
            MediaType.TEXT -> {
                val displayStr = clip.textContent.ifEmpty { clip.title }
                val key = "txt_${clip.id}_${displayStr}_${clip.textColorHex}_${clip.textSizeSp}"
                glTextureCache[key] ?: run {
                    val bmp = renderTextBitmap(displayStr, clip.textColorHex)
                    uploadBitmapToGl(key, bmp, recycleAfter = true)
                }
            }
            MediaType.IMAGE -> {
                if (clip.sourceUri.isNotEmpty()) {
                    val key = "img_${clip.sourceUri}"
                    glTextureCache[key] ?: decodedBitmaps.remove(key)?.let { bmp ->
                        uploadBitmapToGl(key, bmp, recycleAfter = true)
                    }
                } else {
                    val key = "card_img_${clip.title}"
                    glTextureCache[key] ?: uploadBitmapToGl(
                        key,
                        renderDemoCardBitmap(clip.title, Color.parseColor("#2E7D32")),
                        recycleAfter = true
                    )
                }
            }
            MediaType.VIDEO -> {
                val key = "card_vid_${clip.title}"
                glTextureCache[key] ?: uploadBitmapToGl(
                    key,
                    renderDemoCardBitmap(clip.title, Color.parseColor("#1565C0")),
                    recycleAfter = true
                )
            }
            MediaType.AUDIO -> null
        }
    }

    private fun uploadBitmapToGl(key: String, bitmap: Bitmap, recycleAfter: Boolean): CachedGlTexture {
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        val texId = textures[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)

        val cached = CachedGlTexture(texId, bitmap.width, bitmap.height)
        glTextureCache[key] = cached
        if (recycleAfter && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        return cached
    }

    private fun decodeScaledBitmap(uriString: String, maxDim: Int): Bitmap? {
        return try {
            val uri = Uri.parse(uriString)
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }

            var sample = 1
            val longest = max(boundsOpts.outWidth, boundsOpts.outHeight)
            while (longest / sample > maxDim) {
                sample *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val exifRotation = try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val exif = ExifInterface(input)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }

            if (exifRotation != 0f) {
                val m = android.graphics.Matrix().apply { postRotate(exifRotation) }
                val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                if (rotated !== raw) raw.recycle()
                rotated
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun renderTextBitmap(text: String, colorHex: String): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 72f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = try {
                Color.parseColor(colorHex)
            } catch (_: Exception) {
                Color.WHITE
            }
        }
        val textWidth = paint.measureText(text).coerceAtLeast(40f)
        val fm = paint.fontMetrics
        val textHeight = (fm.descent - fm.ascent).coerceAtLeast(40f)
        val pad = 28f

        val bmp = Bitmap.createBitmap((textWidth + pad * 2).toInt(), (textHeight + pad * 2).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT)
        canvas.drawText(text, pad, pad - fm.ascent, paint)
        return bmp
    }

    private fun renderDemoCardBitmap(title: String, bgColor: Int): Bitmap {
        val bmp = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(140, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        val rect = RectF(4f, 4f, 476f, 266f)
        canvas.drawRoundRect(rect, 20f, 20f, fillPaint)
        canvas.drawRoundRect(rect, 20f, 20f, borderPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val y = 135f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(title, 240f, y, textPaint)
        return bmp
    }

    private fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        return program
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            AppLogger.log("GL_SHADER_ERR", GLES20.glGetShaderInfoLog(shader))
        }
        return shader
    }

    companion object {
        private const val CHROMA_KEY_GLSL = """
            vec2 rgbToCbCr(vec3 rgb) {
                float cb = -0.1687 * rgb.r - 0.3313 * rgb.g + 0.5000 * rgb.b;
                float cr =  0.5000 * rgb.r - 0.4187 * rgb.g - 0.0813 * rgb.b;
                return vec2(cb, cr);
            }
            vec4 applyChromaKey(vec4 col, vec3 keyRgb, float sim, float smoothAmt) {
                vec2 cbcr = rgbToCbCr(col.rgb);
                vec2 keyCbCr = rgbToCbCr(keyRgb);
                float lumaWeight = step(length(keyCbCr), 0.08);
                float lumaDiff = abs(dot(col.rgb - keyRgb, vec3(0.299, 0.587, 0.114)));
                float dist = distance(cbcr, keyCbCr) + 0.45 * lumaDiff * lumaWeight;
                float edge = max(smoothAmt, 0.01);
                float mask = smoothstep(sim * 0.6, sim * 0.6 + edge, dist);
                float spill = 1.0 - mask;
                float luma = dot(col.rgb, vec3(0.299, 0.587, 0.114));
                vec3 despilled = mix(col.rgb, vec3(luma), spill * 0.45);
                return vec4(despilled, col.a * mask);
            }
        """

        private const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uTexMatrix;
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
            }
        """

        private const val TRANSITION_VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = aTexCoord;
            }
        """

        private const val FRAGMENT_SHADER_2D = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform float uAlpha;
            uniform float uChromaEnabled;
            uniform vec3 uChromaColor;
            uniform float uChromaSim;
            uniform float uChromaSmooth;
            varying vec2 vTexCoord;
            $CHROMA_KEY_GLSL
            void main() {
                vec4 c = texture2D(uTexture, vTexCoord);
                if (uChromaEnabled > 0.5) {
                    c = applyChromaKey(c, uChromaColor, uChromaSim, uChromaSmooth);
                }
                gl_FragColor = vec4(c.rgb, c.a * uAlpha);
            }
        """

        private const val FRAGMENT_SHADER_OES = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTexture;
            uniform float uAlpha;
            uniform float uChromaEnabled;
            uniform vec3 uChromaColor;
            uniform float uChromaSim;
            uniform float uChromaSmooth;
            varying vec2 vTexCoord;
            $CHROMA_KEY_GLSL
            void main() {
                vec4 c = texture2D(uTexture, vTexCoord);
                if (uChromaEnabled > 0.5) {
                    c = applyChromaKey(c, uChromaColor, uChromaSim, uChromaSmooth);
                }
                gl_FragColor = vec4(c.rgb, c.a * uAlpha);
            }
        """

        private const val SHADOW_VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform vec2 uUvExpand;
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vRawUv;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vRawUv = (aTexCoord - 0.5) * uUvExpand + 0.5;
            }
        """

        private const val SHADOW_FRAGMENT_2D = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform mat4 uTexMatrix;
            uniform vec2 uBlurUv;
            uniform vec4 uShadowColor;
            uniform float uAlpha;
            uniform float uChromaEnabled;
            uniform vec3 uChromaColor;
            uniform float uChromaSim;
            uniform float uChromaSmooth;
            varying vec2 vRawUv;
            $CHROMA_KEY_GLSL
            float tapAlpha(vec2 uv) {
                if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) return 0.0;
                vec2 tUv = (uTexMatrix * vec4(uv, 0.0, 1.0)).xy;
                vec4 c = texture2D(uTexture, tUv);
                if (uChromaEnabled > 0.5) {
                    c = applyChromaKey(c, uChromaColor, uChromaSim, uChromaSmooth);
                }
                return c.a;
            }
            void main() {
                float a = tapAlpha(vRawUv) * 0.20;
                a += tapAlpha(vRawUv + vec2( uBlurUv.x, 0.0)) * 0.12;
                a += tapAlpha(vRawUv + vec2(-uBlurUv.x, 0.0)) * 0.12;
                a += tapAlpha(vRawUv + vec2(0.0,  uBlurUv.y)) * 0.12;
                a += tapAlpha(vRawUv + vec2(0.0, -uBlurUv.y)) * 0.12;
                a += tapAlpha(vRawUv + vec2( uBlurUv.x,  uBlurUv.y)) * 0.08;
                a += tapAlpha(vRawUv + vec2(-uBlurUv.x,  uBlurUv.y)) * 0.08;
                a += tapAlpha(vRawUv + vec2( uBlurUv.x, -uBlurUv.y)) * 0.08;
                a += tapAlpha(vRawUv + vec2(-uBlurUv.x, -uBlurUv.y)) * 0.08;
                gl_FragColor = vec4(uShadowColor.rgb, uShadowColor.a * a * uAlpha);
            }
        """

        private const val SHADOW_FRAGMENT_OES = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTexture;
            uniform mat4 uTexMatrix;
            uniform vec2 uBlurUv;
            uniform vec4 uShadowColor;
            uniform float uAlpha;
            uniform float uChromaEnabled;
            uniform vec3 uChromaColor;
            uniform float uChromaSim;
            uniform float uChromaSmooth;
            varying vec2 vRawUv;
            $CHROMA_KEY_GLSL
            float tapAlpha(vec2 uv) {
                if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) return 0.0;
                vec2 tUv = (uTexMatrix * vec4(uv, 0.0, 1.0)).xy;
                vec4 c = texture2D(uTexture, tUv);
                if (uChromaEnabled > 0.5) {
                    c = applyChromaKey(c, uChromaColor, uChromaSim, uChromaSmooth);
                }
                return c.a;
            }
            void main() {
                float a = tapAlpha(vRawUv) * 0.20;
                a += tapAlpha(vRawUv + vec2( uBlurUv.x, 0.0)) * 0.12;
                a += tapAlpha(vRawUv + vec2(-uBlurUv.x, 0.0)) * 0.12;
                a += tapAlpha(vRawUv + vec2(0.0,  uBlurUv.y)) * 0.12;
                a += tapAlpha(vRawUv + vec2(0.0, -uBlurUv.y)) * 0.12;
                a += tapAlpha(vRawUv + vec2( uBlurUv.x,  uBlurUv.y)) * 0.08;
                a += tapAlpha(vRawUv + vec2(-uBlurUv.x,  uBlurUv.y)) * 0.08;
                a += tapAlpha(vRawUv + vec2( uBlurUv.x, -uBlurUv.y)) * 0.08;
                a += tapAlpha(vRawUv + vec2(-uBlurUv.x, -uBlurUv.y)) * 0.08;
                gl_FragColor = vec4(uShadowColor.rgb, uShadowColor.a * a * uAlpha);
            }
        """
    }
}