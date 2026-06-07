package com.example.autoclicker

import android.content.Intent
import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.autoclicker.model.AppState
import com.example.autoclicker.model.Script
import com.example.autoclicker.data.repository.ScriptRepository
import com.example.autoclicker.service.FloatWindowService
import com.example.autoclicker.ui.home.HomeViewModel
import com.example.autoclicker.ui.home.ScriptAdapter
import com.example.autoclicker.util.AppLogger
import com.example.autoclicker.util.HumanEmulator
import com.example.autoclicker.util.PermissionHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import android.widget.CheckBox
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.Toast
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var viewModel: HomeViewModel
    private lateinit var scriptAdapter: ScriptAdapter

    private lateinit var cardOverlay: MaterialCardView
    private lateinit var cardAccessibility: MaterialCardView
    private lateinit var btnOverlayPermission: MaterialButton
    private lateinit var btnAccessibilityPermission: MaterialButton
    private lateinit var btnStartService: MaterialButton
    private lateinit var tvStatusHint: TextView

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { updatePermissionUI() }

    private val accessibilityPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { updatePermissionUI() }

    private var pendingStartService = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            pendingStartService = true
        }
        updatePermissionUI()
    }

    private var pendingExportScript: Script? = null
    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { exportScriptToUri(it) }
    }

    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { importScriptFromUri(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        AppLogger.info(TAG, "MainActivity 创建, SDK: ${Build.VERSION.SDK_INT}")

        viewModel = ViewModelProvider(this)[HomeViewModel::class.java]

        bindViews()
        bindListeners()
        setupRecyclerView()
        observeState()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionUI()
        viewModel.bindToService()
        FloatWindowService.instance?.onSettingsRequested = { showPlaybackSettingsDialog() }
    }

    override fun onPause() {
        super.onPause()
        FloatWindowService.instance?.onSettingsRequested = null
    }

    private fun bindViews() {
        cardOverlay = findViewById(R.id.card_overlay)
        cardAccessibility = findViewById(R.id.card_accessibility)
        btnOverlayPermission = findViewById(R.id.btn_overlay_permission)
        btnAccessibilityPermission = findViewById(R.id.btn_accessibility_permission)
        btnStartService = findViewById(R.id.btn_start_service)
        tvStatusHint = findViewById(R.id.tv_status_hint)
    }

    private fun bindListeners() {
        btnOverlayPermission.setOnClickListener {
            overlayPermissionLauncher.launch(
                PermissionHelper.createOverlaySettingsIntent(packageName)
            )
        }

        btnAccessibilityPermission.setOnClickListener {
            accessibilityPermissionLauncher.launch(
                PermissionHelper.createAccessibilitySettingsIntent()
            )
        }

        btnStartService.setOnClickListener {
            if (isFloatServiceRunning()) {
                stopFloatService()
            } else {
                requestNotificationPermissionIfNeeded {
                    startFloatService()
                }
            }
        }
    }

    private fun setupRecyclerView() {
        val recyclerView = findViewById<RecyclerView>(R.id.recycler_scripts)
        val btnImport = findViewById<MaterialButton>(R.id.btn_import)
        btnImport.setOnClickListener {
            importLauncher.launch(arrayOf("application/json", "*/*"))
        }

        scriptAdapter = ScriptAdapter(
            onPlayClick = { script -> viewModel.playScript(script.id) },
            onDeleteClick = { script -> viewModel.deleteScript(script.id) },
            onRenameClick = { script -> showRenameDialog(script) },
            onExportClick = { script ->
                pendingExportScript = script
                exportLauncher.launch("${script.name}.json")
            }
        )
        recyclerView.adapter = scriptAdapter
        recyclerView.layoutManager = LinearLayoutManager(this)
    }

    private fun observeState() {
        lifecycleScope.launch {
            viewModel.appState.collectLatest { state ->
                updateServiceButtonStates(state)
            }
        }

        lifecycleScope.launch {
            viewModel.scripts.collectLatest { scripts ->
                scriptAdapter.submitList(scripts)
            }
        }

        lifecycleScope.launch {
            viewModel.toastEvent.collectLatest { message ->
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateServiceButtonStates(state: AppState) {
        FloatWindowService.instance?.updateButtonStates(
            state is AppState.Recording,
            state is AppState.Playing || state is AppState.Countdown,
            (state as? AppState.Playing)?.isPaused == true
        )
        btnStartService.text = if (isFloatServiceRunning()) "停止服务" else getString(R.string.btn_start_service)
    }

    private fun updatePermissionUI() {
        // Handle pending service start after permission grants
        if (pendingStartService) {
            pendingStartService = false
            val overlayGranted = PermissionHelper.canDrawOverlays(this)
            val accessibilityGranted = PermissionHelper.isAccessibilityServiceEnabled(this)
            val hasNotification = PermissionHelper.hasNotificationPermission(this)
            if (overlayGranted && accessibilityGranted && hasNotification) {
                startFloatService()
                return
            }
        }

        val overlayGranted = PermissionHelper.canDrawOverlays(this)
        val accessibilityGranted = PermissionHelper.isAccessibilityServiceEnabled(this)

        cardOverlay.alpha = if (overlayGranted) 0.6f else 1f
        btnOverlayPermission.isEnabled = !overlayGranted
        btnOverlayPermission.text = if (overlayGranted) "已授权" else getString(R.string.btn_grant_permission)

        cardAccessibility.alpha = if (accessibilityGranted) 0.6f else 1f
        btnAccessibilityPermission.isEnabled = !accessibilityGranted
        btnAccessibilityPermission.text = if (accessibilityGranted) "已授权" else getString(R.string.btn_grant_permission)

        val allGranted = overlayGranted && accessibilityGranted
        AppLogger.debug(TAG, "权限状态: 悬浮窗=$overlayGranted, 无障碍=$accessibilityGranted")
        val isServiceRunning = isFloatServiceRunning()

        btnStartService.isEnabled = allGranted || isServiceRunning
        btnStartService.text = if (isServiceRunning) "停止服务" else getString(R.string.btn_start_service)
        tvStatusHint.text = when {
            isServiceRunning -> "服务运行中"
            allGranted -> "所有权限已就绪"
            else -> getString(R.string.permission_required)
        }
    }

    private fun isFloatServiceRunning(): Boolean {
        return FloatWindowService.instance != null
    }

    private fun requestNotificationPermissionIfNeeded(onGranted: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        onGranted()
    }

    private fun stopFloatService() {
        AppLogger.info(TAG, "停止前台服务...")
        val intent = Intent(this, FloatWindowService::class.java).apply {
            action = FloatWindowService.ACTION_STOP_SERVICE
        }
        try {
            startService(intent)  // 发送停止指令
            // 同时调用 stopService 确保清理
            stopService(Intent(this, FloatWindowService::class.java))
        } catch (e: Exception) {
            AppLogger.error(TAG, "停止前台服务失败", e)
        }
        updatePermissionUI()
    }

    private fun startFloatService() {
        AppLogger.info(TAG, "启动前台服务...")
        val intent = Intent(this, FloatWindowService::class.java).apply {
            action = FloatWindowService.ACTION_SHOW_FLOAT
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            AppLogger.info(TAG, "前台服务已发起启动")
            // Service 启动后绑定状态流
            window?.decorView?.postDelayed({ viewModel.bindToService() }, 300)
        } catch (e: Exception) {
            AppLogger.error(TAG, "启动前台服务失败", e)
            Toast.makeText(this, "启动失败: ${e.message}", Toast.LENGTH_LONG).show()
        }
        updatePermissionUI()
    }

    private fun showRenameDialog(script: Script) {
        val input = TextInputEditText(this).apply {
            setText(script.name)
            setSelection(script.name.length)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("重命名脚本")
            .setView(input)
            .setPositiveButton("确定") { _, _ ->
                val newName = input.text?.toString()?.trim()
                if (!newName.isNullOrEmpty()) {
                    viewModel.renameScript(script.id, newName)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun exportScriptToUri(uri: Uri) {
        val script = pendingExportScript ?: return
        pendingExportScript = null
        try {
            val json = viewModel.exportScript(script)
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, "已导出: ${script.name}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            AppLogger.error(TAG, "导出脚本失败", e)
            Toast.makeText(this, "导出失败: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun importScriptFromUri(uri: Uri) {
        try {
            val jsonStr = contentResolver.openInputStream(uri)?.use(::readLimitedUtf8)
                ?: throw IllegalArgumentException("无法读取所选文件")

            viewModel.importScript(jsonStr)
        } catch (e: Exception) {
            AppLogger.error(TAG, "导入脚本失败", e)
            Toast.makeText(this, "导入失败: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun readLimitedUtf8(input: java.io.InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= ScriptRepository.MAX_IMPORT_BYTES) {
                "导入文件不能超过 ${ScriptRepository.MAX_IMPORT_BYTES / 1024 / 1024}MB"
            }
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val TAG = "MainActivity"
    }

    private fun showPlaybackSettingsDialog() {
        val inputLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }

        val countdownInput = TextInputEditText(this).apply {
            hint = "倒计时秒数 (0-10, 默认3)"
            setText(viewModel.countdownSeconds.value.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        val loopInput = TextInputEditText(this).apply {
            hint = "循环次数 (0=无限)"
            setText(viewModel.loopCount.value.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        val intervalInput = TextInputEditText(this).apply {
            hint = "回放间隔 (毫秒)"
            setText(viewModel.intervalMs.value.toString())
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }

        val speedLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 12, 0, 0)
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val speedLabel = TextView(this).apply {
            text = "回放速度: "
            textSize = 14f
        }
        val speedText = TextView(this).apply {
            text = formatSpeed(viewModel.speedMultiplier.value)
            textSize = 14f
            setTextColor(getColor(com.example.autoclicker.R.color.primary))
            setPadding(16, 0, 0, 0)
        }
        speedLayout.addView(speedLabel)
        speedLayout.addView(speedText)

        // 反检测等级
        val antiDetectLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 12, 0, 0)
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val antiDetectLabel = TextView(this).apply {
            text = "反检测等级: "
            textSize = 14f
        }
        val antiDetectLevels = HumanEmulator.Level.values()
        var selectedAntiDetect = viewModel.antiDetectLevel.value
        val antiDetectText = TextView(this).apply {
            text = selectedAntiDetect.label
            textSize = 14f
            setTextColor(getColor(com.example.autoclicker.R.color.primary))
            setPadding(16, 0, 0, 0)
        }
        antiDetectLayout.addView(antiDetectLabel)
        antiDetectLayout.addView(antiDetectText)

        val antiDetectNames = antiDetectLevels.map { "${it.label}防护" }.toTypedArray()
        var antiDetectIndex = antiDetectLevels.indexOf(selectedAntiDetect)

        antiDetectLayout.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("选择反检测等级")
                .setSingleChoiceItems(antiDetectNames, antiDetectIndex) { _, which ->
                    antiDetectIndex = which
                    selectedAntiDetect = antiDetectLevels[which]
                    antiDetectText.text = selectedAntiDetect.label
                }
                .setPositiveButton("确定") { _, _ -> }
                .show()
        }

        val indicatorCheck = CheckBox(this).apply {
            text = "显示回放触控指示器"
            isChecked = viewModel.showPlaybackIndicator.value
            setPadding(0, 12, 0, 0)
        }

        val speeds = floatArrayOf(0.5f, 1.0f, 2.0f, 3.0f, 5.0f)
        var selectedSpeed = viewModel.speedMultiplier.value
        val speedNames = speeds.map { formatSpeed(it) }.toTypedArray()
        val speedIndex = speeds.indexOfFirst { it == selectedSpeed }.coerceAtLeast(1)

        speedLayout.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("选择回放速度")
                .setSingleChoiceItems(speedNames, speedIndex) { _, which ->
                    selectedSpeed = speeds[which]
                    speedText.text = formatSpeed(selectedSpeed)
                }
                .setPositiveButton("确定") { _, _ -> }
                .show()
        }

        inputLayout.addView(countdownInput)
        inputLayout.addView(loopInput)
        inputLayout.addView(intervalInput)
        inputLayout.addView(speedLayout)
        inputLayout.addView(antiDetectLayout)
        inputLayout.addView(indicatorCheck)

        MaterialAlertDialogBuilder(this)
            .setTitle("回放设置")
            .setView(inputLayout)
            .setPositiveButton("确定") { _, _ ->
                val countdown = countdownInput.text?.toString()?.toIntOrNull() ?: 3
                val loops = (loopInput.text?.toString()?.toIntOrNull() ?: 1)
                    .coerceIn(0, ScriptRepository.MAX_LOOP_COUNT)
                val interval = (intervalInput.text?.toString()?.toLongOrNull() ?: 1000L)
                    .coerceIn(0L, ScriptRepository.MAX_INTERVAL_MS)
                viewModel.updatePlaybackSettings(loops, interval, countdown.coerceIn(0, 10), selectedSpeed, selectedAntiDetect)
                viewModel.showPlaybackIndicator.value = indicatorCheck.isChecked
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun formatSpeed(speed: Float): String = when (speed) {
        0.5f -> "0.5x (慢速)"
        1.0f -> "1x (正常)"
        2.0f -> "2x (快速)"
        3.0f -> "3x (高速)"
        5.0f -> "5x (极速)"
        else -> "${speed}x"
    }
}
