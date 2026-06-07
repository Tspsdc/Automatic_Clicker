package com.example.autoclicker.service

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import com.example.autoclicker.App
import com.example.autoclicker.data.repository.ScriptRepository
import com.example.autoclicker.engine.PlaybackEngine
import com.example.autoclicker.engine.RecordEngine
import com.example.autoclicker.model.AppState
import com.example.autoclicker.model.ScriptEvent
import com.example.autoclicker.service.connection.ServiceManager
import com.example.autoclicker.ui.floatwindow.FloatWindowController
import com.example.autoclicker.util.AppLogger
import com.example.autoclicker.util.HumanEmulator
import com.example.autoclicker.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FloatWindowService : Service() {

    private var floatWindowController: FloatWindowController? = null

    // 引擎和状态
    private lateinit var recordEngine: RecordEngine
    private lateinit var playbackEngine: PlaybackEngine
    private lateinit var scriptRepository: ScriptRepository
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _appState = MutableStateFlow<AppState>(AppState.Idle)
    val appState: StateFlow<AppState> = _appState.asStateFlow()

    val loopCount = MutableStateFlow(1)
    val intervalMs = MutableStateFlow(1000L)
    val countdownSeconds = MutableStateFlow(3)
    val speedMultiplier = MutableStateFlow(1.0f)
    val showPlaybackIndicator = MutableStateFlow(true)
    val antiDetectLevel = MutableStateFlow(HumanEmulator.Level.MEDIUM)

    private var pendingRecordedEvents: List<ScriptEvent>? = null

    // 上次回放配置，用于回放按钮直接开始
    private var lastScriptId: Long? = null
    private var lastScriptName: String? = null
    private var lastScriptEvents: List<ScriptEvent>? = null

    // Activity 回调：设置弹窗需要 Activity 上下文
    var onSettingsRequested: (() -> Unit)? = null

    private var initialized = false

    override fun onCreate() {
        super.onCreate()
        AppLogger.info(TAG, "前台服务创建中...")
        instance = this

        try {
            val app = application as App
            recordEngine = RecordEngine(this)
            playbackEngine = PlaybackEngine(this)
            scriptRepository = ScriptRepository(app.database.scriptDao())

            // 监听回放引擎状态
            serviceScope.launch {
                playbackEngine.playbackState.collect { state ->
                    _appState.value = state
                    // 同步更新按钮状态
                    when (state) {
                        is AppState.Playing -> updateButtonStates(false, true, state.isPaused)
                        is AppState.Countdown -> updateButtonStates(false, true)
                        is AppState.Idle -> updateButtonStates(false, false)
                        is AppState.Recording -> updateButtonStates(true, false)
                    }
                }
            }

            NotificationHelper.createChannel(this)

            val stopSelfIntent = Intent(this, FloatWindowService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val stopPendingIntent = PendingIntent.getService(
                this, 0, stopSelfIntent, flags
            )

            val notification = NotificationHelper.buildServiceNotification(this, stopPendingIntent)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NotificationHelper.NOTIFICATION_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NotificationHelper.NOTIFICATION_ID, notification)
            }

            floatWindowController = FloatWindowController(this)
            initialized = true
            AppLogger.info(TAG, "前台服务启动成功, Android SDK: ${Build.VERSION.SDK_INT}")

            // 初始化成功后直接显示悬浮窗，确保 Service 存活时悬浮窗始终可见
            showFloatWindow()
        } catch (e: Exception) {
            AppLogger.error(TAG, "前台服务启动失败", e)
            Toast.makeText(this, "启动失败: ${e.message}", Toast.LENGTH_LONG).show()
            initialized = false
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            AppLogger.info(TAG, "收到停止服务指令")
            stopSelf()
            return START_NOT_STICKY
        }

        // 如果 Service 是重启的（intent 为 null 或 未初始化），确保悬浮窗显示
        if (intent == null || intent.action == ACTION_SHOW_FLOAT) {
            if (initialized) {
                showFloatWindow()
            } else {
                AppLogger.warn(TAG, "Service 未成功初始化，无法显示悬浮窗")
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        initialized = false
        instance = null
        if (::recordEngine.isInitialized && _appState.value is AppState.Recording) {
            recordEngine.stop()
        }
        if (::playbackEngine.isInitialized) {
            playbackEngine.stop()
        }
        _appState.value = AppState.Idle
        serviceScope.cancel()
        try {
            floatWindowController?.hide()
        } catch (e: Exception) {
            AppLogger.error(TAG, "隐藏悬浮窗时异常", e)
        }
        AppLogger.info(TAG, "前台服务已销毁")
    }

    // ==== 悬浮窗 ====

    private fun showFloatWindow() {
        try {
            floatWindowController?.show(
                onRecord = {
                    AppLogger.info(TAG, ">>> 录制按钮被点击")
                    toggleRecording()
                },
                onPlay = {
                    AppLogger.info(TAG, ">>> 播放按钮被点击")
                    // 直接使用上次配置的回放脚本和参数
                    val id = lastScriptId
                    val name = lastScriptName
                    val events = lastScriptEvents
                    if (id != null && name != null && events != null) {
                        playScript(id, name, events, loopCount.value, intervalMs.value)
                    } else {
                        // 无已保存配置，尝试播放第一个脚本
                        serviceScope.launch {
                            val scripts = scriptRepository.getAllScripts().first()
                            val s = scripts.firstOrNull()
                            if (s != null) {
                                lastScriptId = s.id
                                lastScriptName = s.name
                                lastScriptEvents = s.events
                                playScript(s.id, s.name, s.events, loopCount.value, intervalMs.value)
                            } else {
                                Toast.makeText(this@FloatWindowService, "没有可播放的脚本", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onStop = {
                    AppLogger.info(TAG, ">>> 停止按钮被点击")
                    allStop()
                },
                onSettings = {
                    AppLogger.info(TAG, ">>> 设置按钮被点击")
                    // 设置按钮弹出回放配置菜单（脚本选择 + 参数设置）
                    serviceScope.launch {
                        val scripts = scriptRepository.getAllScripts().first()
                        if (scripts.isEmpty()) {
                            AppLogger.warn(TAG, "没有可播放的脚本")
                            Toast.makeText(this@FloatWindowService, "没有可播放的脚本", Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        floatWindowController?.showPlaybackMenu(
                            scripts = scripts,
                            defaultLoopCount = loopCount.value,
                            defaultIntervalMs = intervalMs.value,
                            defaultSpeed = speedMultiplier.value,
                            defaultAntiDetect = antiDetectLevel.value
                        ) { config ->
                            val s = scripts.firstOrNull { it.id == config.scriptId } ?: return@showPlaybackMenu
                            // 保存配置供后续回放按钮使用
                            loopCount.value = config.loopCount
                            intervalMs.value = config.intervalMs
                            speedMultiplier.value = config.speedMultiplier
                            antiDetectLevel.value = config.antiDetectLevel
                            HumanEmulator.level = config.antiDetectLevel
                            lastScriptId = s.id
                            lastScriptName = s.name
                            lastScriptEvents = s.events
                            // 配置完成后直接开始回放
                            playScript(s.id, s.name, s.events, config.loopCount, config.intervalMs)
                        }
                    }
                },
                onUndo = {
                    AppLogger.info(TAG, ">>> 撤销录制操作")
                    undoRecording()
                }
            )
            AppLogger.info(TAG, "悬浮窗已显示")
        } catch (e: Exception) {
            AppLogger.error(TAG, "悬浮窗显示失败", e)
            Toast.makeText(this, "悬浮窗显示失败: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun bringFloatToFront() {
        floatWindowController?.bringToFront()
    }

    fun updateButtonStates(isRecording: Boolean, isPlaying: Boolean, isPaused: Boolean = false) {
        floatWindowController?.updateButtonStates(isRecording, isPlaying, isPaused)
    }

    // ==== 录制 ====

    fun toggleRecording() {
        when (_appState.value) {
            is AppState.Recording -> stopRecording()
            is AppState.Idle -> startRecording()
            else -> AppLogger.debug(TAG, "当前状态无法切换录制: ${_appState.value}")
        }
    }

    private fun startRecording() {
        if (!ServiceManager.isServiceAvailable) {
            Toast.makeText(this, "无障碍服务不可用", Toast.LENGTH_SHORT).show()
            AppLogger.warn(TAG, "无障碍服务不可用，拒绝开始录制")
            return
        }
        AppLogger.info(TAG, "开始录制")
        recordEngine.start()
        bringFloatToFront()
        _appState.value = AppState.Recording
        updateButtonStates(true, false)
        Toast.makeText(this, "开始录制", Toast.LENGTH_SHORT).show()
    }

    private fun stopRecording() {
        pendingRecordedEvents = recordEngine.stop()
        _appState.value = AppState.Idle
        AppLogger.info(TAG, "停止录制, 捕获事件: ${pendingRecordedEvents?.size ?: 0}")

        val events = pendingRecordedEvents
        if (events != null && events.isNotEmpty()) {
            val scriptName = "录制_${System.currentTimeMillis() % 100000}"
            serviceScope.launch {
                scriptRepository.saveScript(
                    name = scriptName,
                    events = events,
                    loopCount = loopCount.value,
                    intervalMs = intervalMs.value
                )
                pendingRecordedEvents = null
                AppLogger.info(TAG, "录制完成，已保存 ${events.size} 个操作")
                Toast.makeText(this@FloatWindowService, "录制完成，已保存 ${events.size} 个操作", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this@FloatWindowService, "录制已停止", Toast.LENGTH_SHORT).show()
        }
        updateButtonStates(false, false)
    }

    // ==== 回放 ====

    fun togglePlayback() {
        when (_appState.value) {
            is AppState.Playing -> stopPlayback()
            is AppState.Idle -> playFirstScript()
            else -> AppLogger.debug(TAG, "当前状态无法切换回放: ${_appState.value}")
        }
    }

    fun togglePause() {
        when (val state = _appState.value) {
            is AppState.Playing -> {
                if (state.isPaused) {
                    playbackEngine.resume()
                    Toast.makeText(this, "已继续", Toast.LENGTH_SHORT).show()
                    AppLogger.info(TAG, "继续回放")
                } else {
                    playbackEngine.pause()
                    Toast.makeText(this, "已暂停", Toast.LENGTH_SHORT).show()
                    AppLogger.info(TAG, "暂停回放")
                }
            }
            else -> AppLogger.debug(TAG, "当前状态无法暂停: ${_appState.value}")
        }
    }

    private fun playFirstScript() {
        serviceScope.launch {
            val scripts = scriptRepository.getAllScripts().first()
            val firstScript = scripts.firstOrNull()
            if (firstScript != null) {
                playScript(
                    scriptId = firstScript.id,
                    scriptName = firstScript.name,
                    events = firstScript.events,
                    loopCount = firstScript.loopCount,
                    intervalMs = firstScript.intervalMs
                )
            } else {
                AppLogger.warn(TAG, "没有可播放的脚本")
            }
        }
    }

    fun playScript(scriptId: Long, scriptName: String, events: List<ScriptEvent>, loopCount: Int, intervalMs: Long) {
        if (_appState.value !is AppState.Idle) {
            AppLogger.warn(TAG, "非空闲状态，无法开始回放")
            return
        }
        if (!ServiceManager.isServiceAvailable) {
            Toast.makeText(this, "无障碍服务不可用", Toast.LENGTH_SHORT).show()
            AppLogger.warn(TAG, "无障碍服务不可用，拒绝开始回放")
            return
        }
        if (events.isEmpty()) {
            Toast.makeText(this, "脚本没有可播放的操作", Toast.LENGTH_SHORT).show()
            AppLogger.warn(TAG, "拒绝播放空脚本: $scriptName")
            return
        }
        if (loopCount !in 0..MAX_LOOP_COUNT || intervalMs !in 0L..MAX_INTERVAL_MS) {
            Toast.makeText(this, "回放参数超出允许范围", Toast.LENGTH_SHORT).show()
            AppLogger.warn(TAG, "拒绝无效回放参数: loopCount=$loopCount, intervalMs=$intervalMs")
            return
        }
        HumanEmulator.level = antiDetectLevel.value
        val started = playbackEngine.play(
            scriptId = scriptId,
            scriptName = scriptName,
            events = events,
            loopCount = loopCount,
            intervalMs = intervalMs,
            showIndicator = showPlaybackIndicator.value,
            countdownSeconds = countdownSeconds.value,
            speedMultiplier = speedMultiplier.value
        )
        if (!started) {
            Toast.makeText(this, "无法开始回放", Toast.LENGTH_SHORT).show()
            return
        }
        updateButtonStates(false, true)
        Toast.makeText(this, "开始回放: $scriptName", Toast.LENGTH_SHORT).show()
        AppLogger.info(TAG, "开始回放: $scriptName")
    }

    private fun stopPlayback() {
        AppLogger.info(TAG, "停止回放")
        playbackEngine.stop()
        updateButtonStates(false, false)
        Toast.makeText(this, "回放已停止", Toast.LENGTH_SHORT).show()
    }

    fun undoRecording() {
        if (_appState.value is AppState.Recording) {
            val undone = recordEngine.undoLastEvent()
            if (undone) {
                Toast.makeText(this, "已撤销上一步", Toast.LENGTH_SHORT).show()
            }
            AppLogger.info(TAG, "撤销上一次录制操作")
        }
    }

    // ==== 通用停止 ====

    fun allStop() {
        when (_appState.value) {
            is AppState.Recording -> stopRecording()
            is AppState.Countdown -> {
                playbackEngine.stop()
                Toast.makeText(this, "已取消", Toast.LENGTH_SHORT).show()
            }
            is AppState.Playing -> {
                val playing = _appState.value as AppState.Playing
                if (playing.isPaused) {
                    stopPlayback()
                } else {
                    togglePause()  // 首次点击暂停而非停止
                }
            }
            else -> { }
        }
    }

    // ==== 脚本管理 ====

    fun deleteScript(scriptId: Long) {
        serviceScope.launch {
            scriptRepository.deleteScript(scriptId)
            if (lastScriptId == scriptId) {
                lastScriptId = null
                lastScriptName = null
                lastScriptEvents = null
            }
            AppLogger.info(TAG, "脚本已删除")
        }
    }

    companion object {
        private const val TAG = "FloatWindowService"

        var instance: FloatWindowService? = null
            private set

        const val ACTION_STOP_SERVICE = "com.example.autoclicker.STOP_SERVICE"
        const val ACTION_SHOW_FLOAT = "com.example.autoclicker.SHOW_FLOAT"

        private const val MAX_LOOP_COUNT = 1_000_000
        private const val MAX_INTERVAL_MS = 86_400_000L
    }
}
