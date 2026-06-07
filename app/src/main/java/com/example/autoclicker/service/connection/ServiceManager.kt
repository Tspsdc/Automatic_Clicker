package com.example.autoclicker.service.connection

import com.example.autoclicker.service.AutoClickService
import java.lang.ref.WeakReference

object ServiceManager {

    private var serviceRef: WeakReference<AutoClickService>? = null

    fun register(service: AutoClickService) {
        serviceRef = WeakReference(service)
    }

    fun unregister() {
        serviceRef?.clear()
    }

    val isServiceAvailable: Boolean
        get() = serviceRef?.get() != null

    fun click(
        x: Float,
        y: Float,
        durationMs: Long = 50L,
        onComplete: ((Boolean) -> Unit)? = null
    ): Boolean {
        return serviceRef?.get()?.performClick(x, y, durationMs, onComplete) ?: false
    }

    fun longPress(
        x: Float,
        y: Float,
        durationMs: Long = 800L,
        onComplete: ((Boolean) -> Unit)? = null
    ): Boolean {
        return serviceRef?.get()?.performLongPress(x, y, durationMs, onComplete) ?: false
    }

    fun swipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 500L,
        onComplete: ((Boolean) -> Unit)? = null
    ): Boolean {
        return serviceRef?.get()?.performSwipe(startX, startY, endX, endY, durationMs, onComplete) ?: false
    }

    fun curvedSwipe(
        path: android.graphics.Path,
        durationMs: Long,
        onComplete: ((Boolean) -> Unit)? = null
    ): Boolean {
        return serviceRef?.get()?.dispatchCurvedSwipe(path, durationMs, onComplete) ?: false
    }
}
