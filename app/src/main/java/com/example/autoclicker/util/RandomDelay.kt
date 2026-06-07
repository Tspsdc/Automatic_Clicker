package com.example.autoclicker.util

import kotlin.random.Random

object RandomDelay {

    fun next(minMs: Long = 100L, maxMs: Long = 300L): Long {
        if (minMs >= maxMs) return minMs
        return Random.nextLong(minMs, maxMs + 1)
    }
}
