package com.example.autoclicker.model

sealed class AppState {
    data object Idle : AppState()
    data object Recording : AppState()
    data class Countdown(val remainingSeconds: Int, val scriptName: String) : AppState()
    data class Playing(
        val scriptId: Long,
        val scriptName: String,
        val currentEvent: Int,
        val totalEvents: Int,
        val currentLoop: Int,
        val totalLoops: Int,
        val speedMultiplier: Float = 1.0f,
        val isPaused: Boolean = false
    ) : AppState()
}
