package com.example.autobacktest

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Android 14–16 compliant foreground MediaProjection screen capture service.
 *
 * Guarantees:
 * - Calls startForeground() with FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION BEFORE getMediaProjection()
 * - Registers MediaProjection.Callback BEFORE createVirtualDisplay()
 * - Persistent notification with Pause / Resume / Stop actions (no silent capture)
 * - Captures downscaled frames every ~2.5s and delegates visual diffing to AutoBacktestEngine
 * - Full deterministic cleanup on Stop, revocation callback, or destroy
 */
class AutoBacktestCaptureService : Service() {

    companion object {
        const val ACTION_START = "com.example.autobacktest.ACTION_START"
        const val ACTION_PAUSE = "com.example.autobacktest.ACTION_PAUSE"
        const val ACTION_RESUME = "com.example.autobacktest.ACTION_RESUME"
        const val ACTION_STOP = "com.example.autobacktest.ACTION_STOP"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private const val CHANNEL_ID = "gold_edge_auto_backtest"
        private const val NOTIFICATION_ID = 4108
        private const val CAPTURE_INTERVAL_MS = 2_500L

        fun buildStartIntent(context: Context, resultCode: Int, data: Intent): Intent =
            Intent(context, AutoBacktestCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, AutoBacktestCaptureService::class.java).apply {
                this.action = action
            }
            context.startService(intent)
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var isPaused: Boolean = false
    private var lastCaptureTimeMillis: Long = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            AutoBacktestEngine.onSessionStopped("Screen sharing ended by Android system")
            stopCaptureAndSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        AutoBacktestEngine.ensureInitialized(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode != Activity.RESULT_OK || data == null) {
                    AutoBacktestEngine.onPermissionDenied()
                    stopSelf()
                    return START_NOT_STICKY
                }
                // MUST call startForeground with mediaProjection type BEFORE getMediaProjection()
                startForegroundCompat(buildNotification(paused = false))
                startProjection(resultCode, data)
            }

            ACTION_PAUSE -> {
                isPaused = true
                AutoBacktestEngine.onSessionPaused()
                updateNotification(paused = true)
            }

            ACTION_RESUME -> {
                isPaused = false
                AutoBacktestEngine.onSessionResumed()
                updateNotification(paused = false)
            }

            ACTION_STOP -> {
                AutoBacktestEngine.onSessionStopped("Stopped by user")
                stopCaptureAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startProjection(resultCode: Int, data: Intent) {
        try {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(resultCode, data)
            if (projection == null) {
                AutoBacktestEngine.onCaptureError("MediaProjection unavailable")
                stopCaptureAndSelf()
                return
            }

            val thread = HandlerThread("GoldEdgeScreenCapture").apply { start() }
            val handler = Handler(thread.looper)
            handlerThread = thread
            captureHandler = handler

            // Required on Android 14+ BEFORE createVirtualDisplay
            projection.registerCallback(projectionCallback, handler)
            mediaProjection = projection

            val (captureWidth, captureHeight, densityDpi) = resolveScaledMetrics()
            val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
            imageReader = reader

            reader.setOnImageAvailableListener({ ir ->
                val image = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    if (isPaused) return@setOnImageAvailableListener
                    val now = System.currentTimeMillis()
                    if (now - lastCaptureTimeMillis < CAPTURE_INTERVAL_MS) return@setOnImageAvailableListener
                    lastCaptureTimeMillis = now

                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * captureWidth
                    val paddedWidth = captureWidth + rowPadding / pixelStride

                    val rawBitmap = Bitmap.createBitmap(paddedWidth, captureHeight, Bitmap.Config.ARGB_8888)
                    rawBitmap.copyPixelsFromBuffer(buffer)
                    val cropped = if (paddedWidth != captureWidth) {
                        val b = Bitmap.createBitmap(rawBitmap, 0, 0, captureWidth, captureHeight)
                        rawBitmap.recycle()
                        b
                    } else {
                        rawBitmap
                    }
                    AutoBacktestEngine.submitCapturedFrame(cropped)
                } catch (e: Exception) {
                    // Ignore transient surface buffer errors without crashing
                } finally {
                    image.close()
                }
            }, handler)

            virtualDisplay = projection.createVirtualDisplay(
                "GoldEdgeAutoBacktestDisplay",
                captureWidth,
                captureHeight,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler,
            )

            isPaused = false
            AutoBacktestEngine.onSessionStarted(applicationContext)
        } catch (e: SecurityException) {
            AutoBacktestEngine.onCaptureError("Screen capture permission revoked: ${e.message}")
            stopCaptureAndSelf()
        } catch (e: Exception) {
            AutoBacktestEngine.onCaptureError("Failed to start capture: ${e.message}")
            stopCaptureAndSelf()
        }
    }

    private fun resolveScaledMetrics(): Triple<Int, Int, Int> {
        val displayManager = getSystemService(DisplayManager::class.java)
        val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        if (display != null) {
            display.getRealMetrics(metrics)
        } else {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.defaultDisplay.getMetrics(metrics)
        }
        val maxSide = 960
        val scale = (maxSide.toFloat() / maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1)).coerceAtMost(1f)
        val width = (metrics.widthPixels * scale).toInt().coerceAtLeast(360)
        val height = (metrics.heightPixels * scale).toInt().coerceAtLeast(640)
        return Triple(width, height, metrics.densityDpi.coerceAtLeast(160))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AI Auto Backtesting Capture",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Persistent status while GOLD EDGE monitors trading screens"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(paused: Boolean): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            100,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val toggleIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, AutoBacktestCaptureService::class.java).apply {
                action = if (paused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, AutoBacktestCaptureService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val statusText = if (paused) {
            "Paused · Tap Resume to continue AI analysis"
        } else {
            val asset = AutoBacktestEngine.uiState.value.selectedAsset.shortLabel
            "Monitoring $asset screen · Tap Stop anytime"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("GOLD EDGE AI Auto Backtesting")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, if (paused) "Resume" else "Pause", toggleIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification(paused: Boolean) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(paused))
    }

    private fun stopCaptureAndSelf() {
        releaseResources()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseResources() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {}
        virtualDisplay = null

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {}
        imageReader = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null

        try {
            handlerThread?.quitSafely()
        } catch (_: Exception) {}
        handlerThread = null
        captureHandler = null
    }

    override fun onDestroy() {
        releaseResources()
        super.onDestroy()
    }
}
