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

    /** v31 pod Camera Vision: front/back choice + tap-to-focus. */
    @Volatile var frontFacing: Boolean = false
        private set
    private var activeArray: android.graphics.Rect? = null
    private var previewBuilder: CaptureRequest.Builder? = null

    /**
     * Open generation: close() during the async openCamera must win.
     * Without it, onOpened arrived after close and left the camera
     * running with no preview on screen — background camera, exactly
     * what Camera Vision promises never happens.
     */
    @Volatile private var generation: Long = 0L
    @Volatile private var starting: Boolean = false

    /** Open the back camera and preview into [textureView]. */
    fun start(textureView: TextureView, onError: (String) -> Unit) =
        start(textureView, front = false, onError = onError)

    /** Open the chosen camera (v31 pod flip) and preview into [textureView]. */
    @SuppressLint("MissingPermission") // permission gated by the screen flow
    fun start(textureView: TextureView, front: Boolean, onError: (String) -> Unit) {
        frontFacing = front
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
        val wanted = if (frontFacing) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val cameraId = runCatching {
            manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == wanted
            } ?: manager.cameraIdList.firstOrNull()
        }.getOrNull() ?: run { starting = false; onError("Is phone par camera nahi mila."); return }

        val characteristics = runCatching { manager.getCameraCharacteristics(cameraId) }
            .getOrElse { starting = false; onError("Camera ki jaankari nahi mili."); return }
        sensorOrientation =
            characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        activeArray = characteristics
            .get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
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
                        val builder = camera
                            .createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                            .apply {
                                addTarget(preview)
                                set(
                                    CaptureRequest.CONTROL_AF_MODE,
                                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                                )
                            }
                        previewBuilder = builder
                        s.setRepeatingRequest(builder.build(), null, handler)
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

    /**
     * Tap-to-focus (v31 pod): meter AF/AE on the tapped fraction of the
     * preview. Real Camera2 metering region + AF trigger; no-op when the
     * camera is not open or the sensor reports no active array.
     */
    fun focusAt(xFraction: Float, yFraction: Float) {
        val s = session ?: return
        val builder = previewBuilder ?: return
        val array = activeArray ?: return
        if (!isOpen) return
        runCatching {
            val cx = (array.left + xFraction.coerceIn(0f, 1f) * array.width()).toInt()
            val cy = (array.top + yFraction.coerceIn(0f, 1f) * array.height()).toInt()
            val half = (array.width() * 0.06f).toInt().coerceAtLeast(24)
            val rect = android.graphics.Rect(
                (cx - half).coerceAtLeast(array.left),
                (cy - half).coerceAtLeast(array.top),
                (cx + half).coerceAtMost(array.right),
                (cy + half).coerceAtMost(array.bottom),
            )
            val region = android.hardware.camera2.params.MeteringRectangle(
                rect, android.hardware.camera2.params.MeteringRectangle.METERING_WEIGHT_MAX,
            )
            builder.set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(region))
            builder.set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(region))
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_AUTO,
            )
            builder.set(
                CaptureRequest.CONTROL_AF_TRIGGER,
                CaptureRequest.CONTROL_AF_TRIGGER_START,
            )
            s.capture(builder.build(), null, handler)
            builder.set(
                CaptureRequest.CONTROL_AF_TRIGGER,
                CaptureRequest.CONTROL_AF_TRIGGER_IDLE,
            )
            s.setRepeatingRequest(builder.build(), null, handler)
        }
    }

    fun close() {
        generation++
        starting = false
        isOpen = false
        previewBuilder = null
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
        val degrees = if (frontFacing) {
            (sensorOrientation + deviceDegrees) % 360
        } else {
            (sensorOrientation - deviceDegrees + 360) % 360
        }
        if (degrees == 0 && !frontFacing) return bitmap
        val matrix = Matrix().apply {
            postRotate(degrees.toFloat())
            // Front capture mirrors to match the mirrored preview.
            if (frontFacing) postScale(-1f, 1f)
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun chooseSize(sizes: List<Size>, maxWidth: Int, maxHeight: Int): Size? =
        sizes.filter { it.width <= maxWidth && it.height <= maxHeight }
            .maxByOrNull { it.width.toLong() * it.height }
            ?: sizes.minByOrNull { it.width.toLong() * it.height }
}
