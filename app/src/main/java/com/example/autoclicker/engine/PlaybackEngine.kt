package com.example.autoclicker.engine

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.example.autoclicker.model.AppState
import com.example.autoclicker.model.ScriptEvent
import com.example.autoclicker.util.AppLogger
import com.example.autoclicker.util.HumanEmulator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.resume

class PlaybackEngine(private val context: Context) {

    private val gestureEngine = GestureEngine()
    private var playbackJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var indicatorView: PlaybackIndicatorView? = null
    private var countdownView: TextView? = null
    private val windowManager: WindowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val _playbackState = MutableStateFlow<AppState>(AppState.Idle)
    val playbackState: StateFlow<AppState> = _playbackState

    @Volatile private var isPaused = false
    private var resumeAction: (() -> Unit)? = null

    fun play(
        scriptId: Long, scriptName: String, events: List<ScriptEvent>,
        loopCount: Int, intervalMs: Long, showIndicator: Boolean = false,
        countdownSeconds: Int = 3, speedMultiplier: Float = 1.0f
    ): Boolean {
        stop()

        if (events.isEmpty()) {
            AppLogger.warn(TAG, "拒绝播放空脚本: $scriptName")
            return false
        }
        if (speedMultiplier <= 0f || !speedMultiplier.isFinite()) {
            AppLogger.warn(TAG, "拒绝无效播放速度: $speedMultiplier")
            return false
        }

        val totalLoops = if (loopCount <= 0) Int.MAX_VALUE else loopCount
        var displayWidth = context.resources.displayMetrics.widthPixels
        var displayHeight = context.resources.displayMetrics.heightPixels

        playbackJob = scope.launch {
            AppLogger.info(TAG, "回放开始: 脚本=$scriptName, 事件数=${events.size}, 循环=$loopCount, 倒计时=${countdownSeconds}s, 速度=${speedMultiplier}x")

            try {
                // 倒计时阶段
                if (countdownSeconds > 0) {
                    showCountdownOverlay(countdownSeconds)
                    for (s in countdownSeconds downTo 1) {
                        _playbackState.value = AppState.Countdown(s, scriptName)
                        countdownView?.text = s.toString()
                        delay(1000)
                    }
                    hideCountdownOverlay()
                }

                // 显示回放指示器
                if (showIndicator) {
                    indicatorView = PlaybackIndicatorView(context)
                    indicatorView?.show(events, displayWidth, displayHeight)
                }

                gestureEngine.reset()

                for (loop in 1..totalLoops) {
                    _playbackState.value = AppState.Playing(
                        scriptId = scriptId,
                        scriptName = scriptName,
                        currentEvent = 0,
                        totalEvents = events.size,
                        currentLoop = loop,
                        totalLoops = totalLoops,
                        speedMultiplier = speedMultiplier
                    )

                    for ((index, event) in events.withIndex()) {
                        checkPaused()

                        _playbackState.value = AppState.Playing(
                            scriptId = scriptId,
                            scriptName = scriptName,
                            currentEvent = index + 1,
                            totalEvents = events.size,
                            currentLoop = loop,
                            totalLoops = totalLoops,
                            speedMultiplier = speedMultiplier
                        )

                        indicatorView?.updateCurrentIndex(index)

                        // 反检测：高斯分布延迟替代均匀分布
                        val baseDelay = (event.delayMs / speedMultiplier).toLong()
                        val adjustedDelay = HumanEmulator.jitterDelay(baseDelay.coerceAtLeast(10))
                        delay(adjustedDelay)

                        // 反检测：偶尔插入"思考"暂停
                        val thinkingPause = HumanEmulator.thinkingPauseMs(
                            if (index > 0) events[index - 1].actionType else null,
                            event.actionType
                        )
                        if (thinkingPause > 0) {
                            delay(thinkingPause)
                        }
                        checkPaused()

                        val metrics = context.resources.displayMetrics
                        displayWidth = metrics.widthPixels
                        displayHeight = metrics.heightPixels

                        val completed = gestureEngine.execute(event, displayWidth, displayHeight)
                        if (!completed) {
                            throw IllegalStateException("手势分发失败或被系统取消，事件=${index + 1}")
                        }
                    }

                    if (loop < totalLoops && intervalMs > 0) {
                        val jitteredInterval = intervalMs + HumanEmulator.loopIntervalJitter(intervalMs)
                        delay(jitteredInterval.coerceAtLeast(0))
                    }
                }

                _playbackState.value = AppState.Idle
                AppLogger.info(TAG, "回放完成")
            } catch (e: kotlinx.coroutines.CancellationException) {
                AppLogger.info(TAG, "回放被取消")
                throw e
            } catch (e: Exception) {
                AppLogger.error(TAG, "回放过程中异常", e)
                _playbackState.value = AppState.Idle
            } finally {
                hideCountdownOverlay()
                indicatorView?.hide()
                indicatorView = null
                isPaused = false
                resumeAction = null
            }
        }
        return true
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        isPaused = false
        resumeAction?.invoke()
        resumeAction = null
        _playbackState.value = AppState.Idle
        hideCountdownOverlay()
        indicatorView?.hide()
        indicatorView = null
        AppLogger.info(TAG, "回放已停止")
    }

    fun pause() {
        isPaused = true
        val current = _playbackState.value
        if (current is AppState.Playing) {
            _playbackState.value = current.copy(isPaused = true)
        }
    }

    fun resume() {
        isPaused = false
        val current = _playbackState.value
        if (current is AppState.Playing) {
            _playbackState.value = current.copy(isPaused = false)
        }
        resumeAction?.invoke()
        resumeAction = null
    }

    private suspend fun checkPaused() {
        if (isPaused) {
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                resumeAction = {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    val isPlaying: Boolean get() = playbackJob?.isActive == true

    private fun showCountdownOverlay(seconds: Int) {
        countdownView = TextView(context).apply {
            text = seconds.toString()
            textSize = 96f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#99000000"))
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            windowManager.addView(countdownView, params)
        } catch (e: Exception) {
            AppLogger.error(TAG, "倒计时浮层创建失败", e)
        }
    }

    private fun hideCountdownOverlay() {
        try {
            countdownView?.let { windowManager.removeView(it) }
        } catch (_: Exception) { }
        countdownView = null
    }

    companion object {
        private const val TAG = "PlaybackEngine"
    }
}
