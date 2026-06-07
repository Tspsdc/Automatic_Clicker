package com.example.autoclicker.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.example.autoclicker.model.ScriptEvent
import com.example.autoclicker.util.CoordinateConverter

class PlaybackIndicatorView(private val context: Context) {

    private val windowManager: WindowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var overlay: View? = null
    private var displayWidth = 0
    private var displayHeight = 0

    private var events: List<ScriptEvent> = emptyList()
    private var currentIndex = -1
    private var isShowing = false

    private val dotRadiusPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 5f, context.resources.displayMetrics
    )

    private val normalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1E88E5")
        alpha = 120
        style = Paint.Style.FILL
    }

    private val normalBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#90CAF9")
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }

    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0D47A1")
        alpha = 200
        style = Paint.Style.FILL
    }

    private val activeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#42A5F5")
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    fun show(events: List<ScriptEvent>, screenWidth: Int, screenHeight: Int) {
        if (isShowing) return
        isShowing = true
        this.events = events
        this.displayWidth = screenWidth
        this.displayHeight = screenHeight
        this.currentIndex = -1

        overlay = object : View(context) {
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                for ((i, event) in events.withIndex()) {
                    val px = CoordinateConverter.toPixelX(event.xPercent, displayWidth)
                    val py = CoordinateConverter.toPixelY(event.yPercent, displayHeight)
                    if (i == currentIndex) {
                        canvas.drawCircle(px, py, dotRadiusPx + 4f, activeBorderPaint)
                        canvas.drawCircle(px, py, dotRadiusPx + 2f, activePaint)
                    } else {
                        canvas.drawCircle(px, py, dotRadiusPx + 2f, normalBorderPaint)
                        canvas.drawCircle(px, py, dotRadiusPx, normalPaint)
                    }
                }
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.RGBA_8888
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        try {
            windowManager.addView(overlay, params)
        } catch (_: Exception) { }
    }

    fun updateCurrentIndex(index: Int) {
        currentIndex = index
        overlay?.invalidate()
    }

    fun hide() {
        isShowing = false
        try {
            overlay?.let { windowManager.removeView(it) }
        } catch (_: Exception) { }
        overlay = null
    }
}
