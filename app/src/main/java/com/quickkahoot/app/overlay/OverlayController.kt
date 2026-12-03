package com.quickkahoot.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.quickkahoot.app.R
import kotlin.math.abs

class OverlayController(
    private val context: Context,
    private val onCaptureTap: () -> Unit
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var captureButtonView: View? = null
    private var answerOverlayView: View? = null
    private var answerTextView: TextView? = null

    @SuppressLint("ClickableViewAccessibility")
    fun showCaptureButton() {
        if (captureButtonView != null) return

        val sizePx = dpToPx(54)
        val button = ImageView(context).apply {
            setImageResource(R.drawable.ic_capture_bolt)
            setPadding(dpToPx(14), dpToPx(14), dpToPx(14), dpToPx(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E646178F"))
                setStroke(dpToPx(2), Color.parseColor("#80FFFFFF"))
            }
            elevation = dpToPx(8).toFloat()
            contentDescription = "Capture question"
        }

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dpToPx(16)
            y = dpToPx(220)
        }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        isDragging = true
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        runCatching { windowManager.updateViewLayout(button, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        onCaptureTap()
                    }
                    true
                }
                else -> false
            }
        }

        captureButtonView = button
        windowManager.addView(button, params)
    }

    fun showAnswer(answer: String) {
        if (answerOverlayView == null) {
            createAnswerOverlay()
        }
        answerTextView?.text = answer
        answerOverlayView?.visibility = View.VISIBLE
    }

    fun hideAnswer() {
        answerOverlayView?.visibility = View.GONE
    }

    private fun createAnswerOverlay() {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dpToPx(24), dpToPx(16), dpToPx(24), dpToPx(18))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(16).toFloat()
                setColor(Color.parseColor("#EB121218"))
                setStroke(dpToPx(1), Color.parseColor("#33FFFFFF"))
            }
            elevation = dpToPx(10).toFloat()
            setOnClickListener { hideAnswer() }
        }

        val headerView = TextView(context).apply {
            text = "CORRECT ANSWER"
            setTextColor(Color.parseColor("#A78BFA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.1f
            gravity = Gravity.CENTER
        }

        val answerView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dpToPx(8), 0, 0)
            maxLines = 4
        }

        container.addView(headerView)
        container.addView(answerView)

        val maxWidth = (context.resources.displayMetrics.widthPixels * 0.88f).toInt()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dpToPx(64)
            width = WindowManager.LayoutParams.WRAP_CONTENT
        }
        container.minimumWidth = dpToPx(180)
        answerView.maxWidth = maxWidth - dpToPx(48)

        answerTextView = answerView
        answerOverlayView = container
        windowManager.addView(container, params)
    }

    fun destroy() {
        captureButtonView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        captureButtonView = null

        answerOverlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        answerOverlayView = null
        answerTextView = null
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
