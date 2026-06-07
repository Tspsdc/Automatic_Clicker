package com.example.autoclicker.util

object CoordinateConverter {

    fun toPercentX(pixelX: Float, screenWidth: Int): Float {
        return (pixelX / screenWidth).coerceIn(0f, 1f)
    }

    fun toPercentY(pixelY: Float, screenHeight: Int): Float {
        return (pixelY / screenHeight).coerceIn(0f, 1f)
    }

    fun toPixelX(percentX: Float, screenWidth: Int): Float {
        return (percentX * screenWidth).coerceIn(0f, screenWidth.toFloat())
    }

    fun toPixelY(percentY: Float, screenHeight: Int): Float {
        return (percentY * screenHeight).coerceIn(0f, screenHeight.toFloat())
    }
}
