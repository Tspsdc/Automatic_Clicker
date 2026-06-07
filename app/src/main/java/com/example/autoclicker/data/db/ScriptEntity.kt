package com.example.autoclicker.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scripts")
data class ScriptEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val eventsJson: String,
    val loopCount: Int = 1,
    val intervalMs: Long = 1000L,
    val createdAt: Long = System.currentTimeMillis()
)
