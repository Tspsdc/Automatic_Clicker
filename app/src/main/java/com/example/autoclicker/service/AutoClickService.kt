package com.example.autoclicker.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import com.example.autoclicker.service.connection.ServiceManager
import com.example.autoclicker.util.AppLogger

class AutoClickService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        ServiceManager.register(this)
        AppLogger.info(TAG, "无障碍服务已连接")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Event listening handled by RecordEngine when recording
    }

    override fun onInterrupt() {
        AppLogger.warn(TAG, "无障碍服务被中断")
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        ServiceManager.unregister()
        AppLogger.info(TAG, "无障碍服务已销毁")
    }

    fun performClick(
        x: Float,
        y: Float,
        durationMs: Long = 50L,
        onComplete: ((Boolean) -> Unit)? = null
    ): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        val callback = makeCallback(onComplete)
        return dispatchGesture(gesture, callback, null)
    }

    fun performLongPress(
        x: Float,
        y: Float,
        durationMs: Long = 800L,
        onComplete: ((Boolean) -> Unit)? = null
    ): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        val callback = makeCallback(onComplete)
        return dispatchGesture(gesture, callback, null)
    }

    fun performSwipe(
        startX: Float, startY: Float,
        endX: Float, endY: Float,
        durationMs: Long = 500L,
        onComplete: ((Boolean) -> Unit)? = null
    ): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        return dispatchCurvedSwipe(path, durationMs, onComplete)
    }

    /** 使用预构建 Path（含贝塞尔曲线）执行滑动手势 */
    fun dispatchCurvedSwipe(
        path: Path,
        durationMs: Long,
        onComplete: ((Boolean) -> Unit)? = null
    ): Boolean {
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        val callback = makeCallback(onComplete)
        return dispatchGesture(gesture, callback, null)
    }

    private fun makeCallback(onComplete: ((Boolean) -> Unit)?): GestureResultCallback? {
        if (onComplete == null) return null
        return object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                onComplete(true)
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                onComplete(false)
            }
        }
    }

    companion object {
        private const val TAG = "AutoClickService"

        var instance: AutoClickService? = null
            private set
    }
}
