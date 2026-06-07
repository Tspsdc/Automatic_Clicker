package com.example.autoclicker.model

data class Script(
    val id: Long = 0,
    val name: String,
    val events: List<ScriptEvent>,
    val loopCount: Int = 1,
    val intervalMs: Long = 1000L,
    val createdAt: Long = System.currentTimeMillis()
)
