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
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

object ScreenCaptureBridge {
    @Volatile
    var onCaptureResult: ((Result<File>) -> Unit)? = null
}

/**
 * Short-lived foreground service that captures a single frame using [MediaProjection],
 * writes it to app cache (`ocr_images/screen_capture.jpg`), tears down immediately,
 * and delivers the file to [ScreenCaptureBridge.onCaptureResult].
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isFinished = AtomicBoolean(false)

    private val timeoutRunnable = Runnable {
        finishWithError(IllegalStateException("Screen capture timed out"))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isFinished.set(false)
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

        // Give the system consent dialog a brief moment to finish dismissing so it isn't captured.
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

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader

            reader.setOnImageAvailableListener({ r ->
                if (isFinished.get()) return@setOnImageAvailableListener
                val image = try {
                    r.acquireLatestImage()
                } catch (_: Exception) {
                    null
                } ?: return@setOnImageAvailableListener

                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val paddedWidth = width + if (pixelStride > 0) rowPadding / pixelStride else 0

                    val rawBitmap = Bitmap.createBitmap(
                        paddedWidth.coerceAtLeast(width),
                        height,
                        Bitmap.Config.ARGB_8888
                    )
                    rawBitmap.copyPixelsFromBuffer(buffer)

                    val finalBitmap = if (rawBitmap.width != width || rawBitmap.height != height) {
                        Bitmap.createBitmap(rawBitmap, 0, 0, width, height).also {
                            rawBitmap.recycle()
                        }
                    } else {
                        rawBitmap
                    }

                    val outDir = File(cacheDir, OCR_CACHE_DIR).apply { mkdirs() }
                    val outFile = File(outDir, CAPTURE_FILE_NAME)
                    FileOutputStream(outFile).use { fos ->
                        finalBitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                    }
                    finalBitmap.recycle()

                    finishWithSuccess(outFile)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to process captured frame", e)
                    finishWithError(e)
                } finally {
                    try {
                        image.close()
                    } catch (_: Exception) {
                    }
                }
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

            handler.postDelayed(timeoutRunnable, CAPTURE_TIMEOUT_MS)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaProjection capture", e)
            finishWithError(e)
        }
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

    private fun finishWithSuccess(file: File) {
        if (!isFinished.compareAndSet(false, true)) return
        cleanup()
        val cb = ScreenCaptureBridge.onCaptureResult
        ScreenCaptureBridge.onCaptureResult = null
        mainHandler.post { cb?.invoke(Result.success(file)) }
        stopSelfSafe()
    }

    private fun finishWithError(error: Throwable) {
        if (!isFinished.compareAndSet(false, true)) return
        cleanup()
        val cb = ScreenCaptureBridge.onCaptureResult
        ScreenCaptureBridge.onCaptureResult = null
        mainHandler.post { cb?.invoke(Result.failure(error)) }
        stopSelfSafe()
    }

    private fun cleanup() {
        captureHandler?.removeCallbacks(timeoutRunnable)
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
            val cb = ScreenCaptureBridge.onCaptureResult
            ScreenCaptureBridge.onCaptureResult = null
            mainHandler.post {
                cb?.invoke(Result.failure(IllegalStateException("Capture service destroyed")))
            }
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ScreenCaptureService"
        private const val CHANNEL_ID = "screen_capture_channel"
        private const val NOTIFICATION_ID = 9588
        private const val EXTRA_RESULT_CODE = "EXTRA_RESULT_CODE"
        private const val EXTRA_RESULT_DATA = "EXTRA_RESULT_DATA"
        private const val CAPTURE_DELAY_MS = 350L
        private const val CAPTURE_TIMEOUT_MS = 5000L

        const val OCR_CACHE_DIR = "ocr_images"
        const val CAPTURE_FILE_NAME = "screen_capture.jpg"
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
