package com.example.autoclicker.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.autoclicker.App
import com.example.autoclicker.data.repository.ScriptRepository
import com.example.autoclicker.model.AppState
import com.example.autoclicker.model.Script
import com.example.autoclicker.service.FloatWindowService
import com.example.autoclicker.util.AppLogger
import com.example.autoclicker.util.HumanEmulator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ScriptRepository((application as App).database.scriptDao())

    private val _appState = MutableStateFlow<AppState>(AppState.Idle)
    val appState: StateFlow<AppState> = _appState.asStateFlow()

    private val _scripts = MutableStateFlow<List<Script>>(emptyList())
    val scripts: StateFlow<List<Script>> = _scripts.asStateFlow()

    private val _toastEvent = MutableSharedFlow<String>()
    val toastEvent: SharedFlow<String> = _toastEvent.asSharedFlow()

    // 设置项通过 Service 共享，未启动时回落本地
    val loopCount: MutableStateFlow<Int>
        get() = FloatWindowService.instance?.loopCount ?: _fallbackLoopCount
    val intervalMs: MutableStateFlow<Long>
        get() = FloatWindowService.instance?.intervalMs ?: _fallbackIntervalMs
    val countdownSeconds: MutableStateFlow<Int>
        get() = FloatWindowService.instance?.countdownSeconds ?: _fallbackCountdown
    val speedMultiplier: MutableStateFlow<Float>
        get() = FloatWindowService.instance?.speedMultiplier ?: _fallbackSpeed
    val showPlaybackIndicator: MutableStateFlow<Boolean>
        get() = FloatWindowService.instance?.showPlaybackIndicator ?: _fallbackIndicator
    val antiDetectLevel: MutableStateFlow<HumanEmulator.Level>
        get() = FloatWindowService.instance?.antiDetectLevel ?: _fallbackAntiDetect

    private val _fallbackLoopCount = MutableStateFlow(1)
    private val _fallbackIntervalMs = MutableStateFlow(1000L)
    private val _fallbackCountdown = MutableStateFlow(3)
    private val _fallbackSpeed = MutableStateFlow(1.0f)
    private val _fallbackIndicator = MutableStateFlow(true)
    private val _fallbackAntiDetect = MutableStateFlow(HumanEmulator.Level.MEDIUM)

    private var boundService: FloatWindowService? = null
    private var serviceStateJob: Job? = null

    init {
        viewModelScope.launch {
            repository.getAllScripts().collect { scriptList ->
                _scripts.value = scriptList
            }
        }
    }

    /** 绑定到 FloatWindowService 的状态流，确保在 Service 启动后调用 */
    fun bindToService() {
        val svc = FloatWindowService.instance
        if (svc == null) {
            serviceStateJob?.cancel()
            serviceStateJob = null
            boundService = null
            _appState.value = AppState.Idle
            return
        }
        if (boundService === svc && serviceStateJob?.isActive == true) return

        serviceStateJob?.cancel()
        boundService = svc
        serviceStateJob = viewModelScope.launch {
            svc.appState.collect { state ->
                _appState.value = state
            }
        }
        AppLogger.info(TAG, "已绑定 FloatWindowService 状态")
    }

    // ==== 录制 / 回放 / 停止 → 全部委托给 FloatWindowService ====

    fun toggleRecording() {
        val svc = FloatWindowService.instance
        if (svc != null) {
            svc.toggleRecording()
        } else {
            emitToast("服务未启动")
        }
    }

    fun togglePlayback() {
        val svc = FloatWindowService.instance
        if (svc != null) {
            svc.togglePlayback()
        } else {
            emitToast("服务未启动")
        }
    }

    fun stop() {
        FloatWindowService.instance?.allStop()
    }

    fun playScript(scriptId: Long) {
        val svc = FloatWindowService.instance ?: return
        val state = svc.appState.value
        if (state !is AppState.Idle) return

        viewModelScope.launch {
            val script = repository.getScript(scriptId) ?: return@launch
            svc.playScript(
                scriptId = script.id,
                scriptName = script.name,
                events = script.events,
                loopCount = script.loopCount,
                intervalMs = script.intervalMs
            )
            emitToast("开始回放: ${script.name}")
        }
    }

    fun deleteScript(scriptId: Long) {
        // 优先通过 Service 删除以同步数据
        val svc = FloatWindowService.instance
        if (svc != null) {
            svc.deleteScript(scriptId)
        } else {
            viewModelScope.launch {
                repository.deleteScript(scriptId)
            }
        }
        emitToast("脚本已删除")
    }

    fun renameScript(scriptId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameScript(scriptId, newName)
            emitToast("已重命名")
        }
    }

    fun updatePlaybackSettings(
        loopCount: Int, intervalMs: Long, countdownSeconds: Int = 3,
        speedMultiplier: Float = 1.0f,
        antiDetectLevel: HumanEmulator.Level = HumanEmulator.Level.MEDIUM
    ) {
        val safeLoopCount = loopCount.coerceIn(0, ScriptRepository.MAX_LOOP_COUNT)
        val safeIntervalMs = intervalMs.coerceIn(0L, ScriptRepository.MAX_INTERVAL_MS)
        val safeCountdown = countdownSeconds.coerceIn(0, 10)
        val safeSpeed = speedMultiplier.takeIf { it.isFinite() && it > 0f } ?: 1.0f

        _fallbackLoopCount.value = safeLoopCount
        _fallbackIntervalMs.value = safeIntervalMs
        _fallbackCountdown.value = safeCountdown
        _fallbackSpeed.value = safeSpeed
        _fallbackAntiDetect.value = antiDetectLevel

        FloatWindowService.instance?.let {
            it.loopCount.value = safeLoopCount
            it.intervalMs.value = safeIntervalMs
            it.countdownSeconds.value = safeCountdown
            it.speedMultiplier.value = safeSpeed
            it.antiDetectLevel.value = antiDetectLevel
            HumanEmulator.level = antiDetectLevel
        }
    }

    fun exportScript(script: Script): String {
        return repository.exportToJson(script)
    }

    fun importScript(jsonStr: String) {
        viewModelScope.launch {
            try {
                repository.importFromJson(jsonStr)
                emitToast("导入成功")
            } catch (e: Exception) {
                AppLogger.error(TAG, "导入失败", e)
                emitToast("导入失败: ${e.message}")
            }
        }
    }

    fun emitToast(message: String) {
        viewModelScope.launch {
            _toastEvent.emit(message)
        }
    }

    companion object {
        private const val TAG = "HomeViewModel"
    }
}
