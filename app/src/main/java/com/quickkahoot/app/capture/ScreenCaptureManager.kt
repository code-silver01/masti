package com.quickkahoot.app.capture

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.view.WindowManager

class ScreenCaptureManager(
    private val context: Context,
    private val onProjectionStopped: () -> Unit
) {
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null

    private val imageLock = Any()
    private var latestImage: Image? = null

    private var captureWidth = 720
    private var captureHeight = 1600

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            release()
            onProjectionStopped()
        }
    }

    fun start(resultCode: Int, resultData: Intent) {
        release()

        val windowManager = context.getSystemService(WindowManager::class.java)
        val bounds = windowManager.currentWindowMetrics.bounds
        val screenWidth = bounds.width().coerceAtLeast(1)
        val screenHeight = bounds.height().coerceAtLeast(1)
        val densityDpi = context.resources.displayMetrics.densityDpi

        // Scale down to ~720px wide in hardware compositor for minimal OCR latency
        val targetWidth = minOf(screenWidth, 720)
        val scale = targetWidth.toFloat() / screenWidth.toFloat()
        captureWidth = targetWidth
        captureHeight = (screenHeight * scale).toInt().coerceAtLeast(1)

        handlerThread = HandlerThread("QuickKahootCapture").apply { start() }
        handler = Handler(handlerThread!!.looper)

        val projectionManager = context.getSystemService(MediaProjectionManager::class.java)
        val projection = projectionManager.getMediaProjection(resultCode, resultData)
            ?: throw IllegalStateException("MediaProjection unavailable")
        projection.registerCallback(projectionCallback, handler)
        mediaProjection = projection

        val reader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            3
        )
        reader.setOnImageAvailableListener({ r ->
            val next = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            synchronized(imageLock) {
                latestImage?.close()
                latestImage = next
            }
        }, handler)
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "QuickKahootDisplay",
            captureWidth,
            captureHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )
    }

    fun captureBitmap(): Bitmap? {
        synchronized(imageLock) {
            val fresh = runCatching { imageReader?.acquireLatestImage() }.getOrNull()
            if (fresh != null) {
                latestImage?.close()
                latestImage = fresh
            }
            val image = latestImage ?: return null
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            buffer.rewind()

            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * captureWidth
            val fullWidth = captureWidth + rowPadding / pixelStride

            val fullBitmap = Bitmap.createBitmap(
                fullWidth,
                captureHeight,
                Bitmap.Config.ARGB_8888
            )
            fullBitmap.copyPixelsFromBuffer(buffer)

            // Crop out status bar (top 4%) and navigation bar (bottom 5%)
            val cropTop = (captureHeight * 0.04f).toInt()
            val cropHeight = (captureHeight * 0.91f).toInt().coerceAtLeast(1)
            val cropped = Bitmap.createBitmap(
                fullBitmap,
                0,
                cropTop,
                captureWidth.coerceAtMost(fullBitmap.width),
                cropHeight.coerceAtMost(fullBitmap.height - cropTop)
            )
            if (cropped !== fullBitmap) {
                fullBitmap.recycle()
            }
            return cropped
        }
    }

    fun release() {
        synchronized(imageLock) {
            latestImage?.close()
            latestImage = null
        }
        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.close()
        imageReader = null

        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null

        handlerThread?.quitSafely()
        handlerThread = null
        handler = null
    }
}
