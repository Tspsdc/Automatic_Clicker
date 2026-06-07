package com.example.autoclicker.engine

import com.example.autoclicker.model.ActionType
import com.example.autoclicker.model.ScriptEvent
import com.example.autoclicker.service.connection.ServiceManager
import com.example.autoclicker.util.CoordinateConverter
import com.example.autoclicker.util.HumanEmulator
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class GestureEngine {

    private var prevActionType: ActionType? = null

    suspend fun execute(event: ScriptEvent, screenWidth: Int, screenHeight: Int): Boolean {
        val rawX = CoordinateConverter.toPixelX(event.xPercent, screenWidth)
        val rawY = CoordinateConverter.toPixelY(event.yPercent, screenHeight)

        // 坐标微调（反检测核心）
        val (x, y) = HumanEmulator.jitterPosition(rawX, rawY, screenWidth, screenHeight)

        val result = when (event.actionType) {
            ActionType.CLICK -> {
                val duration = HumanEmulator.getActionDuration(ActionType.CLICK, null)
                dispatchAndAwait(duration) { callback ->
                    ServiceManager.click(x, y, duration, callback)
                }
            }
            ActionType.LONG_PRESS -> {
                val baseDuration = event.durationMs ?: 800L
                val duration = HumanEmulator.getActionDuration(ActionType.LONG_PRESS, baseDuration)
                dispatchAndAwait(duration) { callback ->
                    ServiceManager.longPress(x, y, duration, callback)
                }
            }
            ActionType.SWIPE -> {
                val rawEndX = CoordinateConverter.toPixelX(event.endXPercent ?: event.xPercent, screenWidth)
                val rawEndY = CoordinateConverter.toPixelY(event.endYPercent ?: event.yPercent, screenHeight)
                val (endX, endY) = HumanEmulator.jitterPosition(rawEndX, rawEndY, screenWidth, screenHeight)

                val baseDuration = event.durationMs ?: 500L
                val duration = HumanEmulator.getActionDuration(ActionType.SWIPE, baseDuration)

                val path = HumanEmulator.generateCurvedPath(x, y, endX, endY)
                dispatchAndAwait(duration) { callback ->
                    ServiceManager.curvedSwipe(path, duration, callback)
                }
            }
        }

        prevActionType = event.actionType
        return result
    }

    private suspend fun dispatchAndAwait(
        durationMs: Long,
        dispatch: (((Boolean) -> Unit) -> Boolean)
    ): Boolean {
        val timeoutMs = (durationMs + CALLBACK_GRACE_MS).coerceAtLeast(MIN_TIMEOUT_MS)
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                val accepted = dispatch { completed ->
                    if (continuation.isActive) {
                        continuation.resume(completed)
                    }
                }
                if (!accepted && continuation.isActive) {
                    continuation.resume(false)
                }
            }
        } ?: false
    }

    /** 重置动作类型上下文（新回放会话开始时调用） */
    fun reset() {
        prevActionType = null
    }

    companion object {
        private const val CALLBACK_GRACE_MS = 2_000L
        private const val MIN_TIMEOUT_MS = 3_000L
    }
}
