package com.quickkahoot.app.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.quickkahoot.app.MainActivity
import com.quickkahoot.app.QuickKahootApp
import com.quickkahoot.app.R
import com.quickkahoot.app.capture.ScreenCaptureManager
import com.quickkahoot.app.overlay.OverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuickKahootService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null

    private lateinit var captureManager: ScreenCaptureManager
    private lateinit var overlayController: OverlayController

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val app = application as QuickKahootApp
        app.ocrProcessor.warmUp()
        app.aiAnswerClient.warmUpConnection(app.configRepository.config.value)

        captureManager = ScreenCaptureManager(this) {
            stopSelf()
        }
        overlayController = OverlayController(this) {
            handleCaptureTap()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        )

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData = intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        runCatching {
            captureManager.start(resultCode, resultData)
            overlayController.showCaptureButton()
            _isRunning.value = true
        }.onFailure { err ->
            showToast(err.message ?: "Failed to start screen capture")
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun handleCaptureTap() {
        captureJob?.cancel()
        overlayController.hideAnswer()

        val app = application as QuickKahootApp
        val config = app.configRepository.config.value

        if (config.apiKey.isBlank()) {
            showToast("Set API key in QuickKahoot first")
            return
        }

        captureJob = serviceScope.launch {
            val bitmap = captureManager.captureBitmap()
            if (bitmap == null) {
                showToast("No screen frame available")
                return@launch
            }

            try {
                val ocrText = app.ocrProcessor.extractText(bitmap)
                if (ocrText.isBlank()) {
                    showToast("No question text detected")
                    return@launch
                }

                val cached = app.questionCache.get(ocrText)
                if (cached != null) {
                    withContext(Dispatchers.Main) {
                        overlayController.showAnswer(cached)
                    }
                    return@launch
                }

                val result = app.aiAnswerClient.resolveAnswer(ocrText, config)
                result.onSuccess { answer ->
                    app.questionCache.put(ocrText, answer)
                    withContext(Dispatchers.Main) {
                        overlayController.showAnswer(answer)
                    }
                }.onFailure { error ->
                    showToast(error.message ?: "Failed to get answer")
                }
            } catch (e: Exception) {
                showToast(e.message ?: "Capture failed")
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun showToast(message: String) {
        serviceScope.launch(Dispatchers.Main) {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "QuickKahoot Capture",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, QuickKahootService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_capture_bolt)
            .setContentTitle("QuickKahoot Active")
            .setContentText("Tap the floating button to capture")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    override fun onDestroy() {
        _isRunning.value = false
        captureJob?.cancel()
        serviceScope.cancel()
        if (::overlayController.isInitialized) {
            overlayController.destroy()
        }
        if (::captureManager.isInitialized) {
            captureManager.release()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "quickkahoot_capture_channel"
        private const val NOTIFICATION_ID = 1001
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val ACTION_STOP = "com.quickkahoot.app.ACTION_STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context, resultCode: Int, resultData: Intent) {
            val intent = Intent(context, QuickKahootService::class.java).apply {
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, QuickKahootService::class.java))
        }
    }
}
