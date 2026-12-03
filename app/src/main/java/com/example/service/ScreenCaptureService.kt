package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.UltronApplication
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var imageReader: ImageReader? = null
    private var pendingMediaUri: Uri? = null
    private var fallbackFile: File? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_RECORDING -> {
                stopRecordingAndFinish()
                return START_NOT_STICKY
            }
            ACTION_SCREENSHOT -> {
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data = extractResultIntent(intent)
                if (code == Activity.RESULT_OK && data != null) {
                    startAsForeground("Capturing screen…", isRecording = false)
                    takeOneShotScreenshot(code, data)
                } else {
                    stopSelf()
                }
            }
            ACTION_START_RECORDING -> {
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data = extractResultIntent(intent)
                if (code == Activity.RESULT_OK && data != null) {
                    startAsForeground("Recording screen…", isRecording = true)
                    startScreenRecording(code, data)
                } else {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground(contentText: String, isRecording: Boolean) {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("ULTRON Screen Capture")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openIntent)

        if (isRecording) {
            val stopIntent = PendingIntent.getService(
                this,
                3,
                Intent(this, ScreenCaptureService::class.java).apply { action = ACTION_STOP_RECORDING },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, getString(R.string.notif_action_stop_recording), stopIntent)
        }

        val notification: Notification = builder.build()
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

    private fun takeOneShotScreenshot(resultCode: Int, data: Intent) {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, data) ?: run {
            stopSelf()
            return
        }
        mediaProjection = projection
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                cleanupCaptureResources()
            }
        }, mainHandler)

        val (width, height, density) = getScaledDisplayMetrics(maxEdge = 1280)
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "UltronScreenshot",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler
        )

        // Short delay so the VirtualDisplay renders a clean frame
        mainHandler.postDelayed({
            val captureManager = (application as UltronApplication).container.screenCaptureManager
            val image = runCatching { reader.acquireLatestImage() }.getOrNull()
            if (image != null) {
                try {
                    val planes = image.planes
                    val buffer = planes[0].buffer
                    val pixelStride = planes[0].pixelStride
                    val rowStride = planes[0].rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val fullBmp = Bitmap.createBitmap(
                        width + rowPadding / pixelStride,
                        height,
                        Bitmap.Config.ARGB_8888
                    )
                    fullBmp.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(fullBmp, 0, 0, width, height)
                    if (fullBmp !== cropped) fullBmp.recycle()

                    val savedPath = saveBitmapToMediaStore(cropped)
                    cropped.recycle()
                    captureManager.onRecordingStateChanged(
                        active = false,
                        statusMessage = savedPath ?: "Screenshot saved."
                    )
                } catch (e: Exception) {
                    captureManager.onRecordingStateChanged(
                        active = false,
                        statusMessage = "Screenshot failed: ${e.localizedMessage ?: "unknown error"}"
                    )
                } finally {
                    image.close()
                }
            } else {
                captureManager.onRecordingStateChanged(false, "Screenshot frame unavailable.")
            }
            cleanupCaptureResources()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }, 350L)
    }

    private fun startScreenRecording(resultCode: Int, data: Intent) {
        val captureManager = (application as UltronApplication).container.screenCaptureManager
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, data) ?: run {
            captureManager.onRecordingStateChanged(false, "Could not start MediaProjection.")
            stopSelf()
            return
        }
        mediaProjection = projection
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopRecordingAndFinish()
            }
        }, mainHandler)

        val (width, height, density) = getScaledDisplayMetrics(maxEdge = 720)
        // Ensure dimensions are even for MediaCodec encoders on Realme C11
        val encW = width - (width % 2)
        val encH = height - (height % 2)

        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        try {
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            recorder.setVideoSize(encW, encH)
            recorder.setVideoEncodingBitRate(2_500_000)
            recorder.setVideoFrameRate(24)

            val fileName = "ULTRON_${timestamp()}.mp4"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Ultron")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore failed to allocate video file.")
                pendingMediaUri = uri
                val pfd = contentResolver.openFileDescriptor(uri, "w")
                    ?: throw IllegalStateException("Could not open video output descriptor.")
                recorder.setOutputFile(pfd.fileDescriptor)
                pfd.close()
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "Ultron").apply { mkdirs() }
                val outFile = File(dir, fileName)
                fallbackFile = outFile
                recorder.setOutputFile(outFile.absolutePath)
            }

            recorder.prepare()
            mediaRecorder = recorder

            virtualDisplay = projection.createVirtualDisplay(
                "UltronScreenRecord",
                encW,
                encH,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                mainHandler
            )
            recorder.start()
            captureManager.onRecordingStateChanged(
                active = true,
                statusMessage = "Screen recording started. Tap Stop Recording when finished."
            )
        } catch (e: Exception) {
            captureManager.onRecordingStateChanged(
                active = false,
                statusMessage = "Screen recording failed: ${e.localizedMessage ?: "encoder error"}"
            )
            cleanupCaptureResources()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopRecordingAndFinish() {
        val captureManager = (application as UltronApplication).container
            .screenCaptureManager

        runCatching { mediaRecorder?.stop() }
        cleanupCaptureResources()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            pendingMediaUri?.let { uri ->
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                runCatching { contentResolver.update(uri, done, null, null) }
            }
        }
        val statusMsg = when {
            pendingMediaUri != null -> "Screen recording saved to Movies/Ultron."
            fallbackFile != null -> "Screen recording saved: ${fallbackFile?.name}"
            else -> "Screen recording stopped."
        }
        pendingMediaUri = null
        fallbackFile = null
        captureManager.onRecordingStateChanged(active = false, statusMessage = statusMsg)

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun saveBitmapToMediaStore(bitmap: Bitmap): String? {
        val fileName = "ULTRON_${timestamp()}.png"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Ultron")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            "Screenshot saved to Pictures/Ultron/$fileName"
        } else {
            val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Ultron").apply { mkdirs() }
            val outFile = File(dir, fileName)
            outFile.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            "Screenshot saved: ${outFile.name}"
        }
    }

    private fun cleanupCaptureResources() {
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null

        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        runCatching { imageReader?.close() }
        imageReader = null

        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    private fun getScaledDisplayMetrics(maxEdge: Int): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val rawW = dm.widthPixels.coerceAtLeast(360)
        val rawH = dm.heightPixels.coerceAtLeast(640)
        val maxDim = maxOf(rawW, rawH)
        val scale = if (maxDim > maxEdge) maxEdge.toFloat() / maxDim.toFloat() else 1f
        val w = (rawW * scale).toInt().coerceAtLeast(240)
        val h = (rawH * scale).toInt().coerceAtLeast(320)
        return Triple(w, h, dm.densityDpi)
    }

    @Suppress("DEPRECATION")
    private fun extractResultIntent(intent: Intent): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
    }

    private fun timestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    override fun onDestroy() {
        cleanupCaptureResources()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "ultron_capture_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_SCREENSHOT = "com.ultron.assistant.ACTION_SCREENSHOT"
        const val ACTION_START_RECORDING = "com.ultron.assistant.ACTION_START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.ultron.assistant.ACTION_STOP_RECORDING"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
    }
}
