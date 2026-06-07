package com.example.autoclicker.engine

import com.example.autoclicker.model.ActionType
import com.example.autoclicker.model.ScriptEvent
import com.example.autoclicker.service.connection.ServiceManager
import com.example.autoclicker.util.CoordinateConverter
import com.example.autoclicker.util.HumanEmulator

class GestureEngine {

    private var prevActionType: ActionType? = null

    fun execute(event: ScriptEvent, screenWidth: Int, screenHeight: Int): Boolean {
        val rawX = CoordinateConverter.toPixelX(event.xPercent, screenWidth)
        val rawY = CoordinateConverter.toPixelY(event.yPercent, screenHeight)

        // 坐标微调（反检测核心）
        val (x, y) = HumanEmulator.jitterPosition(rawX, rawY, screenWidth, screenHeight)

        val result = when (event.actionType) {
            ActionType.CLICK -> {
                val duration = HumanEmulator.getActionDuration(ActionType.CLICK, null)
                ServiceManager.click(x, y, duration)
            }
            ActionType.LONG_PRESS -> {
                val baseDuration = event.durationMs ?: 800L
                val duration = HumanEmulator.getActionDuration(ActionType.LONG_PRESS, baseDuration)
                ServiceManager.longPress(x, y, duration)
            }
            ActionType.SWIPE -> {
                val rawEndX = CoordinateConverter.toPixelX(event.endXPercent ?: event.xPercent, screenWidth)
                val rawEndY = CoordinateConverter.toPixelY(event.endYPercent ?: event.yPercent, screenHeight)
                val (endX, endY) = HumanEmulator.jitterPosition(rawEndX, rawEndY, screenWidth, screenHeight)

                val baseDuration = event.durationMs ?: 500L
                val duration = HumanEmulator.getActionDuration(ActionType.SWIPE, baseDuration)

                val path = HumanEmulator.generateCurvedPath(x, y, endX, endY)
                ServiceManager.curvedSwipe(path, duration)
            }
        }

        prevActionType = event.actionType
        return result
    }

    /** 重置动作类型上下文（新回放会话开始时调用） */
    fun reset() {
        prevActionType = null
    }
}
