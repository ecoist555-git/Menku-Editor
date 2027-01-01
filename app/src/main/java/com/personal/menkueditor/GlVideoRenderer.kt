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
    val isPrimaryVideo: Boolean
)

data class RenderSceneSnapshot(
    val layers: List<RenderLayerData> = emptyList(),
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

    private data class CachedGlTexture(
        val texId: Int,
        val width: Int,
        val height: Int
    )

    private var oesTextureId = 0
    private var videoSurfaceTexture: SurfaceTexture? = null
    private var videoSurface: Surface? = null

    private var program2D = 0
    private var programOes = 0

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
        // Queue background image decoding sequentially if needed
        snapshot.layers.forEach { layer ->
            val clip = layer.clip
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

        program2D = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER_2D)
        programOes = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER_OES)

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
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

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

        for (layer in s.layers) {
            val clip = layer.clip
            val t = layer.transform

            if (clip.mediaType == MediaType.VIDEO && clip.sourceUri.isNotEmpty() && layer.isPrimaryVideo) {
                val aspect = if (s.videoHeight > 0 && s.videoWidth > 0) {
                    s.videoWidth.toFloat() / s.videoHeight.toFloat()
                } else {
                    16f / 9f
                }
                val (qw, qh) = fitAspectInsideCanvas(aspect, s.canvasWidthDp, s.canvasHeightDp)
                drawQuad(
                    program = programOes,
                    textureTarget = GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    texId = oesTextureId,
                    texCoords = texCoordsOes,
                    texMatrix = videoTexMatrix,
                    transform = t,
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

                    drawQuad(
                        program = program2D,
                        textureTarget = GLES20.GL_TEXTURE_2D,
                        texId = tex.texId,
                        texCoords = texCoords2D,
                        texMatrix = identityMatrix,
                        transform = t,
                        quadW = qw,
                        quadH = qh
                    )
                }
            }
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
        quadW: Float,
        quadH: Float
    ) {
        if (program == 0 || texId == 0) return

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, transform.x, -transform.y, 0f)
        Matrix.rotateM(modelMatrix, 0, -transform.rotation, 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, transform.scale * quadW, transform.scale * quadH, 1f)

        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUseProgram(program)

        val posLoc = GLES20.glGetAttribLocation(program, "aPosition")
        val texLoc = GLES20.glGetAttribLocation(program, "aTexCoord")
        val mvpLoc = GLES20.glGetUniformLocation(program, "uMvpMatrix")
        val texMatLoc = GLES20.glGetUniformLocation(program, "uTexMatrix")
        val alphaLoc = GLES20.glGetUniformLocation(program, "uAlpha")
        val samplerLoc = GLES20.glGetUniformLocation(program, "uTexture")

        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)

        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, texCoords)

        GLES20.glUniformMatrix4fv(mvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(texMatLoc, 1, false, texMatrix, 0)
        GLES20.glUniform1f(alphaLoc, transform.opacity.coerceIn(0f, 1f))

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(textureTarget, texId)
        GLES20.glUniform1i(samplerLoc, 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)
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
            setShadowLayer(6f, 2f, 2f, Color.argb(180, 0, 0, 0))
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
        return shader
    }

    companion object {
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

        private const val FRAGMENT_SHADER_2D = """
            precision mediump float;
            uniform sampler2D uTexture;
            uniform float uAlpha;
            varying vec2 vTexCoord;
            void main() {
                vec4 c = texture2D(uTexture, vTexCoord);
                gl_FragColor = vec4(c.rgb, c.a * uAlpha);
            }
        """

        private const val FRAGMENT_SHADER_OES = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTexture;
            uniform float uAlpha;
            varying vec2 vTexCoord;
            void main() {
                vec4 c = texture2D(uTexture, vTexCoord);
                gl_FragColor = vec4(c.rgb, c.a * uAlpha);
            }
        """
    }
}
