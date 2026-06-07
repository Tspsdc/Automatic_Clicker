package com.example.autoclicker.model

data class ScriptEvent(
    val xPercent: Float,
    val yPercent: Float,
    val delayMs: Long,
    val actionType: ActionType,
    val endXPercent: Float? = null,
    val endYPercent: Float? = null,
    val durationMs: Long? = null
)
