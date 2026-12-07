package site.shoyabsiddique.wristplanner.hrv

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread

/** One camera frame reduced to its average colour; [seconds] is the sensor's own clock. */
data class Frame(val seconds: Double, val red: Double, val green: Double, val blue: Double) {
    /** A fingertip over a lit lens fills the picture with red. */
    val finger get() = red > 60 && red > 1.8 * green && red > 1.8 * blue
}

/** The back camera with the flash held on, with no preview. */
class PulseCamera(
    context: Context,
    private val onFrame: (Frame) -> Unit,
    private val onFailure: (String) -> Unit,
) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val thread = HandlerThread("pulse").apply { start() }
    private val handler = Handler(thread.looper)
    private var device: CameraDevice? = null
    private var reader: ImageReader? = null
    private var closed = false

    /** The caller must already hold the camera permission. */
    @SuppressLint("MissingPermission")
    fun open() = handler.post {
        try {
            val id = manager.cameraIdList.first {
                val info = manager.getCameraCharacteristics(it)
                info.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK &&
                    info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            val info = manager.getCameraCharacteristics(id)
            val size = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!
                .getOutputSizes(ImageFormat.YUV_420_888)
                .minBy { it.width * it.height }
            val rate = info.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.filter { it.upper == 30 }?.maxByOrNull { it.lower }
            val images = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 4)
            reader = images
            images.setOnImageAvailableListener({ source ->
                source.acquireLatestImage()?.use { onFrame(average(it)) }
            }, handler)

            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (closed) return camera.close()
                    device = camera
                    val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(images.surface)
                        set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                        if (rate != null) set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, rate)
                        // Focus hunting over a fingertip would look like a pulse.
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                        // One stop brighter, because a lit finger otherwise comes out dim.
                        val range = info.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
                        val step = info.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toDouble() ?: 0.0
                        if (range != null && step > 0) {
                            set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, range.clamp((1 / step).toInt()))
                        }
                    }.build()
                    camera.createCaptureSession(
                        SessionConfiguration(
                            SessionConfiguration.SESSION_REGULAR,
                            listOf(OutputConfiguration(images.surface)),
                            { handler.post(it) },
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    if (!closed) session.setRepeatingRequest(request, null, handler)
                                }

                                override fun onConfigureFailed(session: CameraCaptureSession) =
                                    onFailure("The camera could not start.")
                            },
                        ),
                    )
                }

                override fun onDisconnected(camera: CameraDevice) = onFailure("Another app took the camera.")

                override fun onError(camera: CameraDevice, error: Int) = onFailure("The camera could not start.")
            }, handler)
        } catch (e: Exception) {
            onFailure("The camera could not start.")
        }
    }

    fun close() {
        handler.post {
            closed = true
            device?.close()
            reader?.close()
            thread.quitSafely()
        }
    }

    private fun average(image: Image): Frame {
        fun mean(plane: Image.Plane, width: Int, height: Int): Double {
            val data = plane.buffer
            var sum = 0L
            var count = 0
            for (row in 0 until height step 2) {
                for (column in 0 until width step 2) {
                    sum += data.get(row * plane.rowStride + column * plane.pixelStride).toInt() and 0xFF
                    count++
                }
            }
            return sum.toDouble() / count
        }
        val y = mean(image.planes[0], image.width, image.height)
        val u = mean(image.planes[1], image.width / 2, image.height / 2) - 128
        val v = mean(image.planes[2], image.width / 2, image.height / 2) - 128
        return Frame(
            seconds = image.timestamp / 1e9,
            red = (y + 1.402 * v).coerceIn(0.0, 255.0),
            green = (y - 0.344 * u - 0.714 * v).coerceIn(0.0, 255.0),
            blue = (y + 1.772 * u).coerceIn(0.0, 255.0),
        )
    }
}
