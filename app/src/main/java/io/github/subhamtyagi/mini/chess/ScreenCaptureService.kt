package io.github.subhamtyagi.mini.chess

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One-shot in-memory handoff of the captured screenshot to [ScreenCropActivity]. */
object ScreenCaptureHolder {
    private val pending = AtomicReference<Bitmap?>(null)

    fun put(bitmap: Bitmap) {
        pending.getAndSet(bitmap)?.recycle()
    }

    fun consume(): Bitmap? = pending.getAndSet(null)

    fun clear() {
        pending.getAndSet(null)?.recycle()
    }
}

class BlankCaptureException(message: String) : IllegalStateException(message)

/**
 * Short-lived foreground service that captures a single non-blank frame using [MediaProjection]
 * after [ScreenCapturePermissionActivity] has dismissed, saves it to app cache
 * (`ocr_images/screen_capture.jpg`), tears down immediately, and opens [ScreenCropActivity].
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isFinished = AtomicBoolean(false)

    private var displayWidth = 0
    private var displayHeight = 0
    private var displayDensityDpi = 0
    private var captureStartedAtMs = 0L
    private var sawAnyFrame = false
    private var blankFrameCount = 0
    private var didNudgeResize = false

    private val timeoutRunnable = Runnable {
        if (sawAnyFrame) {
            finishWithError(
                BlankCaptureException(
                    "Only blank frames received ($blankFrameCount blank)"
                )
            )
        } else {
            finishWithError(IllegalStateException("Screen capture timed out"))
        }
    }

    private val nudgeFrameRunnable = Runnable {
        if (isFinished.get() || didNudgeResize) return@Runnable
        val vd = virtualDisplay ?: return@Runnable
        if (displayWidth > 0 && displayHeight > 0 && displayDensityDpi > 0) {
            didNudgeResize = true
            try {
                // Force SurfaceFlinger to re-emit a frame if the initial frame was blank/uninitialized.
                vd.resize(displayWidth, displayHeight, displayDensityDpi)
            } catch (_: Exception) {
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isFinished.set(false)
        sawAnyFrame = false
        blankFrameCount = 0
        didNudgeResize = false
        startForegroundCompat()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            finishWithError(IllegalStateException("Screen capture permission denied"))
            return START_NOT_STICKY
        }

        val thread = HandlerThread("MiniChessScreenCapture").apply { start() }
        captureThread = thread
        val handler = Handler(thread.looper)
        captureHandler = handler

        // Give the consent dialog & transparent trampoline time to fully dismiss
        // so the real underlying app is completely visible before capturing.
        handler.postDelayed({
            if (!isFinished.get()) {
                beginCapture(resultCode, resultData, handler)
            }
        }, CAPTURE_DELAY_MS)

        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        createNotificationChannel()
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.screen_capture_notification_title))
            .setContentText(getString(R.string.screen_capture_notification_text))
            .setSmallIcon(R.drawable.ic_camera)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun beginCapture(resultCode: Int, resultData: Intent, handler: Handler) {
        try {
            val projectionManager =
                getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projectionManager.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                finishWithError(IllegalStateException("MediaProjection unavailable"))
                return
            }
            mediaProjection = projection

            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    if (!isFinished.get()) {
                        finishWithError(IllegalStateException("Screen capture stopped"))
                    }
                }
            }, handler)

            val (width, height, densityDpi) = getRealDisplaySize()
            if (width <= 0 || height <= 0) {
                finishWithError(IllegalStateException("Invalid display dimensions"))
                return
            }
            displayWidth = width
            displayHeight = height
            displayDensityDpi = densityDpi
            captureStartedAtMs = SystemClock.elapsedRealtime()

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
            imageReader = reader

            reader.setOnImageAvailableListener({ r ->
                if (isFinished.get()) return@setOnImageAvailableListener
                val image = try {
                    r.acquireLatestImage()
                } catch (_: Exception) {
                    null
                } ?: return@setOnImageAvailableListener

                handleImage(image, handler)
            }, handler)

            virtualDisplay = projection.createVirtualDisplay(
                "MiniChessBoardCapture",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )

            handler.postDelayed(nudgeFrameRunnable, NUDGE_DELAY_MS)
            handler.postDelayed(timeoutRunnable, CAPTURE_TIMEOUT_MS)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaProjection capture", e)
            finishWithError(e)
        }
    }

    private fun handleImage(image: Image, handler: Handler) {
        var bitmap: Bitmap? = null
        try {
            sawAnyFrame = true
            val converted = imageToOpaqueBitmap(image)
            bitmap = converted
            val nonBlack = countNonBlackSamples(converted)
            val elapsedMs = SystemClock.elapsedRealtime() - captureStartedAtMs
            Log.i(
                TAG,
                "Captured frame ${converted.width}x${converted.height} nonBlack=$nonBlack elapsed=${elapsedMs}ms"
            )

            if (nonBlack < MIN_NON_BLACK_SAMPLES) {
                blankFrameCount++
                converted.recycle()
                bitmap = null
                if (elapsedMs >= BLANK_WAIT_TIMEOUT_MS && blankFrameCount >= MAX_BLANK_FRAMES) {
                    finishWithError(
                        BlankCaptureException("Screen capture returned only blank frames")
                    )
                } else if (!didNudgeResize) {
                    handler.removeCallbacks(nudgeFrameRunnable)
                    handler.postDelayed(nudgeFrameRunnable, 200L)
                }
                return
            }

            ScreenCaptureHolder.put(converted)
            bitmap = null

            finishWithSuccess()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to process captured frame", e)
            bitmap?.recycle()
            finishWithError(e)
        } finally {
            try {
                image.close()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Copies an RGBA_8888 [Image] row-by-row into an opaque ARGB_8888 [Bitmap].
     * Row-by-row packing avoids last-row [java.nio.BufferUnderflowException] on GPUs
     * whose buffer omits trailing row padding, and forces alpha=0xFF so frames with
     * zeroed alpha bytes never render as transparent/black.
     */
    private fun imageToOpaqueBitmap(image: Image): Bitmap {
        val w = image.width
        val h = image.height
        val plane = image.planes[0]
        val buffer = plane.buffer
        buffer.rewind()
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val limit = buffer.limit()

        val pixels = IntArray(w * h)
        val rowSpanBytes = if (pixelStride == 4) w * 4 else (w - 1) * pixelStride + 4
        val rowBytes = ByteArray(rowSpanBytes)

        for (y in 0 until h) {
            val rowStart = y * rowStride
            val dstRow = y * w
            if (rowStart >= limit) break
            val readable = (limit - rowStart).coerceAtMost(rowSpanBytes)
            buffer.position(rowStart)
            buffer.get(rowBytes, 0, readable)

            if (pixelStride == 4) {
                var src = 0
                for (x in 0 until w) {
                    if (src + 2 >= readable) break
                    val r = rowBytes[src].toInt() and 0xFF
                    val g = rowBytes[src + 1].toInt() and 0xFF
                    val b = rowBytes[src + 2].toInt() and 0xFF
                    pixels[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    src += 4
                }
            } else {
                for (x in 0 until w) {
                    val src = x * pixelStride
                    if (src + 2 >= readable) break
                    val r = rowBytes[src].toInt() and 0xFF
                    val g = rowBytes[src + 1].toInt() and 0xFF
                    val b = rowBytes[src + 2].toInt() and 0xFF
                    pixels[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }

        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(false)
        }
    }

    private fun countNonBlackSamples(bitmap: Bitmap): Int {
        val w = bitmap.width
        val h = bitmap.height
        val steps = 24
        var count = 0
        for (sy in 0 until steps) {
            val y = ((sy + 0.5f) * h / steps).toInt().coerceIn(0, h - 1)
            for (sx in 0 until steps) {
                val x = ((sx + 0.5f) * w / steps).toInt().coerceIn(0, w - 1)
                val p = bitmap.getPixel(x, y)
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                if (r > 6 || g > 6 || b > 6) {
                    count++
                }
            }
        }
        return count
    }

    private fun getRealDisplaySize(): Triple<Int, Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), density)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            Triple(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        }
    }

    private fun finishWithSuccess() {
        if (!isFinished.compareAndSet(false, true)) return
        cleanup()
        mainHandler.post {
            try {
                startActivity(
                    Intent(applicationContext, ScreenCropActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION
                        )
                    }
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to open ScreenCropActivity", e)
                ScreenCaptureHolder.clear()
                Toast.makeText(
                    applicationContext,
                    getString(R.string.screen_capture_error),
                    Toast.LENGTH_SHORT
                ).show()
                reopenMain()
            }
        }
        stopSelfSafe()
    }

    private fun finishWithError(error: Throwable) {
        if (!isFinished.compareAndSet(false, true)) return
        Log.w(TAG, "Screen capture failed", error)
        cleanup()
        val msgRes = if (error is BlankCaptureException) {
            R.string.screen_capture_blank_error
        } else {
            R.string.screen_capture_error
        }
        mainHandler.post {
            Toast.makeText(applicationContext, getString(msgRes), Toast.LENGTH_LONG).show()
            reopenMain()
        }
        stopSelfSafe()
    }

    private fun reopenMain() {
        try {
            FloatingWindowService.show(applicationContext, animateFromOrigin = true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to reopen FloatingWindowService", e)
        }
    }

    private fun cleanup() {
        captureHandler?.removeCallbacks(timeoutRunnable)
        captureHandler?.removeCallbacks(nudgeFrameRunnable)
        try {
            imageReader?.setOnImageAvailableListener(null, null)
        } catch (_: Exception) {
        }
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    private fun stopSelfSafe() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.screen_capture_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        if (!isFinished.getAndSet(true)) {
            cleanup()
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ScreenCaptureService"
        private const val CHANNEL_ID = "screen_capture_channel"
        private const val NOTIFICATION_ID = 9588
        private const val EXTRA_RESULT_CODE = "EXTRA_RESULT_CODE"
        private const val EXTRA_RESULT_DATA = "EXTRA_RESULT_DATA"
        private const val CAPTURE_DELAY_MS = 250L
        private const val NUDGE_DELAY_MS = 700L
        private const val BLANK_WAIT_TIMEOUT_MS = 2600L
        private const val CAPTURE_TIMEOUT_MS = 6000L
        private const val MIN_NON_BLACK_SAMPLES = 2
        private const val MAX_BLANK_FRAMES = 5

        const val OCR_CACHE_DIR = "ocr_images"
        const val CROP_FILE_NAME = "screen_crop.jpg"

        fun start(context: Context, resultCode: Int, resultData: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
