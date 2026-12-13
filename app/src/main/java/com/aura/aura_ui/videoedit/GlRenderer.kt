package com.aura.aura_ui.videoedit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * OpenGL ES 2.0 surface pipeline for the export transcode (Iris v19):
 * decoder frames arrive on an external-OES [SurfaceTexture], are drawn
 * with the 9:16 crop (and container rotation) applied in texture
 * coordinates, the current caption is drawn over the bottom band, and
 * the result goes to the encoder's input surface. This is the platform
 * way to crop/burn captions without ffmpeg or media3 — neither is on
 * this app's classpath, and no new native library is added for it.
 *
 * All calls must happen on the exporter thread that called [init].
 */
class GlRenderer(
    private val outputWidth: Int,
    private val outputHeight: Int,
) {
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var videoProgram = 0
    private var captionProgram = 0
    private var videoTextureId = 0
    private var captionTextureId = 0
    private var captionBitmap: Bitmap? = null
    private var captionText: String? = null

    lateinit var decoderSurfaceTexture: SurfaceTexture
        private set
    lateinit var decoderSurface: Surface
        private set

    private val stMatrix = FloatArray(16)

    // Clip-space quad (triangle strip): BL, BR, TL, TR.
    private val quadPositions = floatBuffer(
        floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f),
    )
    private var videoTexCoords = floatBuffer(FloatArray(8))
    private val captionPositions = floatBuffer(FloatArray(8))
    private val captionTexCoords = floatBuffer(
        // Bitmap top row sits at v=0 after GLUtils upload.
        floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f),
    )

    fun init(encoderInputSurface: Surface) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "EGL display nahi mila" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "EGL init fail" }

        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        check(
            EGL14.eglChooseConfig(
                eglDisplay, attribs, 0, configs, 0, 1, numConfigs, 0,
            ) && numConfigs[0] > 0,
        ) { "EGL config nahi mila (recordable surface unsupported)" }
        val config = configs[0]

        val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        eglContext = EGL14.eglCreateContext(
            eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0,
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "EGL context fail" }

        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(
            eglDisplay, config, encoderInputSurface, surfaceAttribs, 0,
        )
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "EGL surface fail" }
        check(
            EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext),
        ) { "EGL makeCurrent fail" }

        videoProgram = buildProgram(VIDEO_VERTEX, VIDEO_FRAGMENT)
        captionProgram = buildProgram(CAPTION_VERTEX, CAPTION_FRAGMENT)
        videoTextureId = createTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
        captionTextureId = createTexture(GLES20.GL_TEXTURE_2D)

        decoderSurfaceTexture = SurfaceTexture(videoTextureId)
        decoderSurface = Surface(decoderSurfaceTexture)
    }

    /**
     * Fix the crop/rotation mapping. [crop] is in display-oriented
     * pixels of a [displayWidth]x[displayHeight] frame; [rotationDegrees]
     * is the container rotation the coded frame needs for display.
     */
    fun setCrop(
        crop: CropMath.CropRect,
        displayWidth: Int,
        displayHeight: Int,
        rotationDegrees: Int,
    ) {
        val left = crop.left.toFloat() / displayWidth
        val right = (crop.left + crop.width).toFloat() / displayWidth
        val top = crop.top.toFloat() / displayHeight
        val bottom = (crop.top + crop.height).toFloat() / displayHeight
        // Display-normalized points (x right, y down) for BL, BR, TL, TR.
        val displayPoints = arrayOf(
            left to bottom, right to bottom, left to top, right to top,
        )
        val coords = FloatArray(8)
        displayPoints.forEachIndexed { i, (dx, dy) ->
            val (cx, cy) = displayToCoded(dx, dy, rotationDegrees)
            coords[2 * i] = cx
            coords[2 * i + 1] = 1f - cy // GL v origin is bottom
        }
        videoTexCoords = floatBuffer(coords)
    }

    private fun displayToCoded(dx: Float, dy: Float, rotation: Int): Pair<Float, Float> =
        when (((rotation % 360) + 360) % 360) {
            90 -> dy to (1f - dx)
            180 -> (1f - dx) to (1f - dy)
            270 -> (1f - dy) to dx
            else -> dx to dy
        }

    /** Set (or clear, with null) the caption burned into following frames. */
    fun setCaption(text: String?) {
        if (text == captionText) return
        captionText = text
        captionBitmap?.recycle()
        captionBitmap = null
        if (text.isNullOrBlank()) return
        val bandHeight = (outputHeight * CAPTION_BAND_FRACTION).toInt().coerceAtLeast(48)
        val bitmap = Bitmap.createBitmap(outputWidth, bandHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val margin = outputWidth * 0.04f
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB3000000.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(
            RectF(margin, bandHeight * 0.08f, outputWidth - margin, bandHeight * 0.92f),
            bandHeight * 0.16f, bandHeight * 0.16f, bgPaint,
        )
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD,
            )
        }
        val maxWidth = outputWidth - margin * 3
        val lines = wrapCaption(text, textPaint, maxWidth, bandHeight)
        val lineHeight = bandHeight * 0.92f / maxOf(1, lines.size)
        textPaint.textSize = minOf(lineHeight * 0.62f, outputWidth * 0.052f)
        // Re-wrap at the final size so nothing overflows the band.
        val finalLines = wrapCaption(text, textPaint, maxWidth, bandHeight)
        val startY = bandHeight / 2f -
            (finalLines.size - 1) * lineHeight / 2f + textPaint.textSize * 0.35f
        finalLines.forEachIndexed { i, line ->
            canvas.drawText(line, outputWidth / 2f, startY + i * lineHeight, textPaint)
        }
        captionBitmap = bitmap

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, captionTextureId)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        // Caption quad: bottom band of the frame.
        val bandTopClip = -1f + 2f * CAPTION_BAND_FRACTION
        val positions = floatArrayOf(
            -1f, -1f, 1f, -1f, -1f, bandTopClip, 1f, bandTopClip,
        )
        captionPositions.clear()
        captionPositions.put(positions).position(0)
    }

    private fun wrapCaption(
        text: String,
        paint: Paint,
        maxWidth: Float,
        bandHeight: Int,
    ): List<String> {
        if (paint.textSize == 0f) paint.textSize = bandHeight * 0.30f
        val words = text.split(' ')
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val trial = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(trial) > maxWidth && current.isNotEmpty()) {
                lines += current.toString()
                current = StringBuilder(word)
            } else {
                current = StringBuilder(trial)
            }
            if (lines.size >= 3) break
        }
        if (current.isNotEmpty() && lines.size < 3) lines += current.toString()
        return lines.ifEmpty { listOf(text) }
    }

    /** Draw the latest decoder frame (+ caption) into the encoder surface. */
    fun drawFrame() {
        decoderSurfaceTexture.updateTexImage()
        decoderSurfaceTexture.getTransformMatrix(stMatrix)

        GLES20.glViewport(0, 0, outputWidth, outputHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glDisable(GLES20.GL_BLEND)

        GLES20.glUseProgram(videoProgram)
        val posLoc = GLES20.glGetAttribLocation(videoProgram, "aPosition")
        val texLoc = GLES20.glGetAttribLocation(videoProgram, "aTexCoord")
        val matrixLoc = GLES20.glGetUniformLocation(videoProgram, "uStMatrix")
        GLES20.glUniformMatrix4fv(matrixLoc, 1, false, stMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, videoTextureId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(videoProgram, "uTexture"), 0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quadPositions)
        GLES20.glEnableVertexAttribArray(texLoc)
        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 0, videoTexCoords)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glDisableVertexAttribArray(texLoc)

        if (captionBitmap != null) {
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glUseProgram(captionProgram)
            val cPos = GLES20.glGetAttribLocation(captionProgram, "aPosition")
            val cTex = GLES20.glGetAttribLocation(captionProgram, "aTexCoord")
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, captionTextureId)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(captionProgram, "uTexture"), 0)
            GLES20.glEnableVertexAttribArray(cPos)
            GLES20.glVertexAttribPointer(cPos, 2, GLES20.GL_FLOAT, false, 0, captionPositions)
            GLES20.glEnableVertexAttribArray(cTex)
            GLES20.glVertexAttribPointer(cTex, 2, GLES20.GL_FLOAT, false, 0, captionTexCoords)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(cPos)
            GLES20.glDisableVertexAttribArray(cTex)
            GLES20.glDisable(GLES20.GL_BLEND)
        }
    }

    /** Stamp the encoder frame time and present. [ptsUs] is output-timeline. */
    fun swapBuffers(ptsUs: Long) {
        android.opengl.EGLExt.eglPresentationTimeANDROID(
            eglDisplay, eglSurface, ptsUs * 1000L,
        )
        EGL14.eglSwapBuffers(eglDisplay, eglSurface)
    }

    fun release() {
        runCatching { decoderSurface.release() }
        runCatching { decoderSurfaceTexture.release() }
        captionBitmap?.recycle()
        captionBitmap = null
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT,
            )
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
            }
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        eglSurface = EGL14.EGL_NO_SURFACE
    }

    private fun createTexture(target: Int): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(target, ids[0])
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun buildProgram(vertexSource: String, fragmentSource: String): Int {
        val vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vertex)
        GLES20.glAttachShader(program, fragment)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) {
            "GL program link fail: ${GLES20.glGetProgramInfoLog(program)}"
        }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) {
            "GL shader fail: ${GLES20.glGetShaderInfoLog(shader)}"
        }
        return shader
    }

    private fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
            .apply { put(values).position(0) }

    companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142
        private const val CAPTION_BAND_FRACTION = 0.20f

        private const val VIDEO_VERTEX = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uStMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uStMatrix * aTexCoord).xy;
            }
        """

        private const val VIDEO_FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES uTexture;
            void main() {
                gl_FragColor = texture2D(uTexture, vTexCoord);
            }
        """

        private const val CAPTION_VERTEX = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = aTexCoord.xy;
            }
        """

        private const val CAPTION_FRAGMENT = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D uTexture;
            void main() {
                gl_FragColor = texture2D(uTexture, vTexCoord);
            }
        """
    }
}
