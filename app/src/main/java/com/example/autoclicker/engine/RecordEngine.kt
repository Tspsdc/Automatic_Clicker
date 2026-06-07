package com.example.autoclicker.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.example.autoclicker.model.ActionType
import com.example.autoclicker.model.ScriptEvent
import com.example.autoclicker.service.connection.ServiceManager
import com.example.autoclicker.util.AppLogger
import com.example.autoclicker.util.CoordinateConverter

class RecordEngine(private val context: Context) {

    private val windowManager: WindowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var recordingOverlay: View? = null
    private var isRecording = false

    private val events = mutableListOf<ScriptEvent>()
    private var recordingStartTime = 0L

    private var swipeStartX = 0f
    private var swipeStartY = 0f
    // View 本地坐标（用于在 Overlay 上绘制触点，修正状态栏偏移）
    private var swipeStartLocalX = 0f
    private var swipeStartLocalY = 0f
    private var downTime = 0L
    private var lastEventCompletedAt = 0L

    private var displayWidth = 0
    private var displayHeight = 0

    // 触点指示器绘制
    private val touchPoints = mutableListOf<TouchPoint>()
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E53935")
        alpha = 180
        style = Paint.Style.FILL
    }
    private val dotBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFCDD2")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E53935")
        alpha = 80
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val dotRadiusPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 6f, context.resources.displayMetrics
    )

    // 录制状态边框和文字
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E53935")
        style = Paint.Style.STROKE
        strokeWidth = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 4f, context.resources.displayMetrics
        )
    }
    private val recBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCE53935")
        style = Paint.Style.FILL
    }
    private val recTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, 14f, context.resources.displayMetrics
        )
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val tintPaint = Paint().apply {
        color = Color.parseColor("#10E53935")  // 极淡红色蒙层
        style = Paint.Style.FILL
    }

    val recordedEvents: List<ScriptEvent> get() = events.toList()

    fun undoLastEvent(): Boolean {
        if (!isRecording || events.isEmpty()) return false
        val removedEvent = events.removeLastOrNull() ?: return false
        touchPoints.removeLastOrNull()
        if (removedEvent.actionType == ActionType.SWIPE) {
            touchPoints.removeLastOrNull()
        }
        recordingOverlay?.invalidate()
        AppLogger.info(TAG, "撤销上一个操作, 剩余: ${events.size}")
        return true
    }

    fun start() {
        if (isRecording) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            displayWidth = bounds.width()
            displayHeight = bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val metrics = DisplayMetrics().also {
                windowManager.defaultDisplay.getRealMetrics(it)
            }
            displayWidth = metrics.widthPixels
            displayHeight = metrics.heightPixels
        }

        events.clear()
        touchPoints.clear()
        recordingStartTime = System.currentTimeMillis()
        lastEventCompletedAt = recordingStartTime
        isRecording = true

        createOverlay()
        AppLogger.info(TAG, "录制开始, 屏幕分辨率: ${displayWidth}x${displayHeight}")
    }

    fun stop(): List<ScriptEvent> {
        isRecording = false
        destroyOverlay()
        AppLogger.info(TAG, "录制停止, 共捕获 ${events.size} 个事件")
        return events.toList()
    }

    private fun createOverlay() {
        recordingOverlay = object : View(context) {
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)

                // 极淡红色蒙层，覆盖整个屏幕
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), tintPaint)

                // 红色边框
                val bw = borderPaint.strokeWidth / 2
                canvas.drawRect(bw, bw, width - bw, height - bw, borderPaint)

                // 顶部 REC 标识
                val recText = "● REC"
                val textHeight = recTextPaint.descent() - recTextPaint.ascent()
                val badgeWidth = recTextPaint.measureText(recText) + 32
                val badgeHeight = textHeight + 20
                val badgeLeft = (width - badgeWidth) / 2f
                val badgeTop = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, 30f, context.resources.displayMetrics
                )
                canvas.drawRoundRect(badgeLeft, badgeTop, badgeLeft + badgeWidth, badgeTop + badgeHeight, 20f, 20f, recBgPaint)
                canvas.drawText(recText, width / 2f, badgeTop + badgeHeight / 2f + textHeight / 3f, recTextPaint)

                // 触点指示器
                val now = System.currentTimeMillis()
                for (point in touchPoints) {
                    val age = now - point.timestamp
                    // 最近 400ms 内的触点画波纹扩散动画
                    if (age < 400) {
                        val progress = age / 400f
                        ripplePaint.alpha = (80 * (1f - progress)).toInt().coerceIn(0, 255)
                        val rippleRadius = dotRadiusPx + (dotRadiusPx * 3 * progress)
                        canvas.drawCircle(point.x, point.y, rippleRadius, ripplePaint)
                    }
                    // 基础圆点
                    canvas.drawCircle(point.x, point.y, dotRadiusPx + 2f, dotBorderPaint)
                    canvas.drawCircle(point.x, point.y, dotRadiusPx, dotPaint)
                }
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (!isRecording) return false

                try {
                    val now = System.currentTimeMillis()
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            swipeStartX = event.rawX
                            swipeStartY = event.rawY
                            // 本地坐标用于在 Overlay 上精确绘制落点标记
                            swipeStartLocalX = event.x
                            swipeStartLocalY = event.y
                            downTime = now
                        }

                        MotionEvent.ACTION_MOVE -> {
                            // Track movement
                        }

                        MotionEvent.ACTION_UP -> {
                            val dx = event.rawX - swipeStartX
                            val dy = event.rawY - swipeStartY
                            val distance = Math.sqrt((dx * dx + dy * dy).toDouble())

                            val actionType: ActionType
                            val durationMs = now - downTime
                            val endXPercent: Float?
                            val endYPercent: Float?

                            if (distance > 50f) {
                                actionType = ActionType.SWIPE
                                endXPercent = CoordinateConverter.toPercentX(event.rawX, displayWidth)
                                endYPercent = CoordinateConverter.toPercentY(event.rawY, displayHeight)
                            } else if (durationMs > 500) {
                                actionType = ActionType.LONG_PRESS
                                endXPercent = null
                                endYPercent = null
                            } else {
                                actionType = ActionType.CLICK
                                endXPercent = null
                                endYPercent = null
                            }

                            events.add(
                                ScriptEvent(
                                    xPercent = CoordinateConverter.toPercentX(swipeStartX, displayWidth),
                                    yPercent = CoordinateConverter.toPercentY(swipeStartY, displayHeight),
                                    delayMs = (downTime - lastEventCompletedAt).coerceAtLeast(0L),
                                    actionType = actionType,
                                    endXPercent = endXPercent,
                                    endYPercent = endYPercent,
                                    durationMs = if (actionType != ActionType.CLICK) durationMs else null
                                )
                            )
                            lastEventCompletedAt = now

                            // 添加触点标识（使用 View 本地坐标以正确定位）
                            addTouchPoint(swipeStartLocalX, swipeStartLocalY)
                            if (actionType == ActionType.SWIPE) {
                                addTouchPoint(event.x, event.y)
                            }
                            postInvalidateDelayed(500)  // 延长绘制以显示动画

                            // 将手势实际作用于下层应用（录制同时产生真实点击效果）
                            // 临时禁用覆盖层触摸以避免分发的动作被重复捕获
                            setOverlayTouchable(false)
                            // 使用手势完成回调精确恢复触摸，避免 postDelayed 估算导致的
                            // 竞态条件：覆盖层过早恢复会重复捕获、过晚恢复会丢失快速连点
                            val restoreTouchable: (Boolean) -> Unit = {
                                recordingOverlay?.post {
                                    if (isRecording) setOverlayTouchable(true)
                                }
                            }
                            val dispatched = when (actionType) {
                                ActionType.CLICK -> ServiceManager.click(swipeStartX, swipeStartY, onComplete = restoreTouchable)
                                ActionType.LONG_PRESS -> ServiceManager.longPress(swipeStartX, swipeStartY, durationMs, onComplete = restoreTouchable)
                                ActionType.SWIPE -> ServiceManager.swipe(
                                    swipeStartX, swipeStartY, event.rawX, event.rawY, durationMs, onComplete = restoreTouchable
                                )
                            }
                            if (!dispatched) {
                                AppLogger.warn(TAG, "手势分发被拒绝，立即恢复录制层触摸")
                                restoreTouchable(false)
                            }
                        }

                        MotionEvent.ACTION_CANCEL -> {
                            downTime = 0L
                        }
                    }
                } catch (e: Exception) {
                    AppLogger.error(TAG, "录制触摸事件处理异常", e)
                }
                return true
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.RGBA_8888
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        try {
            windowManager.addView(recordingOverlay, params)
        } catch (e: Exception) {
            AppLogger.error(TAG, "录制悬浮层创建失败", e)
        }
    }

    private fun destroyOverlay() {
        try {
            recordingOverlay?.let { windowManager.removeView(it) }
        } catch (e: Exception) {
            AppLogger.error(TAG, "录制悬浮层销毁失败", e)
        }
        recordingOverlay = null
    }

    /** 切换覆盖层的触摸开关，避免分发的操作被自身捕获 */
    private fun setOverlayTouchable(touchable: Boolean) {
        val view = recordingOverlay ?: return
        try {
            val params = view.layoutParams as WindowManager.LayoutParams
            if (touchable) {
                params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            } else {
                params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
            windowManager.updateViewLayout(view, params)
        } catch (e: Exception) {
            AppLogger.error(TAG, "切换覆盖层触摸状态失败", e)
        }
    }

    private fun addTouchPoint(x: Float, y: Float) {
        touchPoints.add(TouchPoint(x, y, System.currentTimeMillis()))
        recordingOverlay?.invalidate()
    }

    private data class TouchPoint(val x: Float, val y: Float, val timestamp: Long)

    companion object {
        private const val TAG = "RecordEngine"
    }
}
