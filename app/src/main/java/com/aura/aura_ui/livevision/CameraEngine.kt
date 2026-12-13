package com.aura.aura_ui.livevision

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import com.aura.aura_ui.utils.AgentLogger

/**
 * Minimal Camera2 engine for Camera Vision (Iris v18): back-camera
 * preview into a [TextureView] the user can see, one still capture on
 * the user's tap, nothing recorded or streamed. The preview being on
 * screen IS the camera-on indicator (the screen adds a red LIVE dot);
 * [close] runs when the screen leaves composition.
 *
 * Caller must hold the CAMERA permission before [start] — the screen's
 * permission flow ([CameraVisionPolicy]) guarantees that order.
 */
class CameraEngine(private val context: Context) {

    @Volatile var isOpen: Boolean = false
        private set

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var sensorOrientation: Int = 90
    private var captureCallback: ((Bitmap?) -> Unit)? = null

    /**
     * Open generation: close() during the async openCamera must win.
     * Without it, onOpened arrived after close and left the camera
     * running with no preview on screen — background camera, exactly
     * what Camera Vision promises never happens.
     */
    @Volatile private var generation: Long = 0L
    @Volatile private var starting: Boolean = false

    /** Open the back camera and preview into [textureView]. */
    @SuppressLint("MissingPermission") // permission gated by the screen flow
    fun start(textureView: TextureView, onError: (String) -> Unit) {
        // isOpen only flips in onConfigured; a second start() during the
        // async open leaked a thread/reader pair per call.
        synchronized(this) {
            if (isOpen || starting) return
            starting = true
        }
        val gen = ++generation
        try {
            startLocked(textureView, onError, gen)
        } catch (e: Exception) {
            starting = false
            onError("Camera khul nahi paya: ${e.message}")
            close()
        }
    }

    private fun startLocked(textureView: TextureView, onError: (String) -> Unit, gen: Long) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: run { starting = false; onError("Camera service is phone par nahi mili."); return }
        val cameraId = runCatching {
            manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()
        }.getOrNull() ?: run { starting = false; onError("Is phone par camera nahi mila."); return }

        val characteristics = runCatching { manager.getCameraCharacteristics(cameraId) }
            .getOrElse { starting = false; onError("Camera ki jaankari nahi mili."); return }
        sensorOrientation =
            characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val previewSize = chooseSize(
            map?.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty(),
            maxWidth = 1280, maxHeight = 720,
        ) ?: Size(1280, 720)
        val stillSize = chooseSize(
            map?.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty(),
            maxWidth = 1920, maxHeight = 1440,
        ) ?: Size(1600, 1200)

        val bgThread = HandlerThread("iris-camera").apply { start() }
        thread = bgThread
        val bgHandler = Handler(bgThread.looper)
        handler = bgHandler

        val imageReader = ImageReader.newInstance(
            stillSize.width, stillSize.height, ImageFormat.JPEG, 2,
        )
        reader = imageReader
        imageReader.setOnImageAvailableListener({ r ->
            val bitmap = runCatching {
                val image = r.acquireLatestImage() ?: return@runCatching null
                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                } finally {
                    image.close()
                }
            }.getOrNull()
            val rotated = bitmap?.let { rotateToUpright(it) }
            val callback = captureCallback
            captureCallback = null
            callback?.invoke(rotated)
        }, bgHandler)

        val texture = textureView.surfaceTexture
        if (texture == null) {
            onError("Camera preview taiyaar nahi hua — dobara try karo.")
            close()
            return
        }
        texture.setDefaultBufferSize(previewSize.width, previewSize.height)
        val surface = Surface(texture)
        previewSurface = surface

        runCatching {
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (gen != generation) {
                        // close() won the race: never keep this camera.
                        camera.close()
                        return
                    }
                    device = camera
                    createSession(camera, surface, imageReader.surface, onError, gen)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (gen == generation) {
                        close()
                        onError("Camera disconnect ho gaya — dobara kholo.")
                    }
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (gen == generation) {
                        close()
                        onError("Camera khul nahi paya (error $error). Koi aur app " +
                            "camera use kar raha ho to use band karke try karo.")
                    }
                }
            }, bgHandler)
        }.onFailure {
            AgentLogger.Screen.w("Camera open failed: ${it.message}")
            onError("Camera khul nahi paya: ${it.message}")
            close()
        }
    }

    private fun createSession(
        camera: CameraDevice,
        preview: Surface,
        still: Surface,
        onError: (String) -> Unit,
        gen: Long,
    ) {
        @Suppress("DEPRECATION")
        camera.createCaptureSession(
            listOf(preview, still),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    if (gen != generation) {
                        s.close()
                        return
                    }
                    session = s
                    isOpen = true
                    starting = false
                    runCatching {
                        val request = camera
                            .createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                            .apply {
                                addTarget(preview)
                                set(
                                    CaptureRequest.CONTROL_AF_MODE,
                                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                                )
                            }.build()
                        s.setRepeatingRequest(request, null, handler)
                    }.onFailure {
                        onError("Camera preview shuru nahi hua: ${it.message}")
                    }
                }

                override fun onConfigureFailed(s: CameraCaptureSession) {
                    if (gen == generation) {
                        close()
                        onError("Camera preview configure nahi hua — dobara try karo.")
                    }
                }
            },
            handler,
        )
    }

    /** One still photo; [callback] gets the upright bitmap or null. */
    fun capture(callback: (Bitmap?) -> Unit) {
        val camera = device
        val s = session
        val still = reader?.surface
        if (!isOpen || camera == null || s == null || still == null) {
            callback(null)
            return
        }
        synchronized(this) {
            if (captureCallback != null) {
                // One capture at a time: overwriting the callback orphaned
                // the first caller forever.
                callback(null)
                return
            }
            captureCallback = callback
        }
        runCatching {
            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                .apply {
                    addTarget(still)
                    set(
                        CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                    )
                    set(CaptureRequest.JPEG_QUALITY, 90.toByte())
                }.build()
            s.capture(request, null, handler)
        }.onFailure {
            captureCallback = null
            callback(null)
        }
    }

    fun close() {
        generation++
        starting = false
        isOpen = false
        val pending = captureCallback
        captureCallback = null
        pending?.invoke(null)
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
        runCatching { reader?.close() }
        reader = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        runCatching { thread?.quitSafely() }
        thread = null
        handler = null
    }

    private fun rotateToUpright(bitmap: Bitmap): Bitmap {
        @Suppress("DEPRECATION")
        val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?.defaultDisplay?.rotation ?: Surface.ROTATION_0
        val deviceDegrees = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        val degrees = (sensorOrientation - deviceDegrees + 360) % 360
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun chooseSize(sizes: List<Size>, maxWidth: Int, maxHeight: Int): Size? =
        sizes.filter { it.width <= maxWidth && it.height <= maxHeight }
            .maxByOrNull { it.width.toLong() * it.height }
            ?: sizes.minByOrNull { it.width.toLong() * it.height }
}
