package com.example.autoclicker.ui.floatwindow

import android.content.Context
import android.view.WindowManager
import com.example.autoclicker.model.Script
import com.example.autoclicker.util.HumanEmulator

class FloatWindowController(private val context: Context) {

    private val windowManager: WindowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var floatWindowView: FloatWindowView? = null

    fun show(
        onRecord: () -> Unit,
        onPlay: () -> Unit,
        onStop: () -> Unit,
        onSettings: () -> Unit,
        onUndo: () -> Unit = {}
    ) {
        if (floatWindowView?.isShowing() == true) return

        floatWindowView = FloatWindowView(
            context = context,
            windowManager = windowManager,
            onRecord = onRecord,
            onPlay = onPlay,
            onStop = onStop,
            onSettings = onSettings,
            onUndo = onUndo
        )
        floatWindowView?.show()
    }

    fun hide() {
        floatWindowView?.hide()
        floatWindowView = null
    }

    fun isShowing(): Boolean = floatWindowView?.isShowing() == true

    fun bringToFront() {
        floatWindowView?.bringToFront()
    }

    fun updateButtonStates(isRecording: Boolean, isPlaying: Boolean, isPaused: Boolean = false) {
        floatWindowView?.updateButtonStates(isRecording, isPlaying, isPaused)
    }

    fun showPlaybackMenu(
        scripts: List<Script>,
        defaultLoopCount: Int,
        defaultIntervalMs: Long,
        defaultSpeed: Float,
        defaultAntiDetect: HumanEmulator.Level = HumanEmulator.Level.MEDIUM,
        onStart: (FloatWindowView.PlaybackConfig) -> Unit
    ) {
        floatWindowView?.showPlaybackMenu(scripts, defaultLoopCount, defaultIntervalMs, defaultSpeed, defaultAntiDetect, onStart)
    }
}
