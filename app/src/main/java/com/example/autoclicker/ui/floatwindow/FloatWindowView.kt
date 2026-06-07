package com.example.autoclicker.ui.floatwindow

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.PopupWindow
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.autoclicker.R
import com.example.autoclicker.data.repository.ScriptRepository
import com.example.autoclicker.model.Script
import com.example.autoclicker.util.AppLogger
import com.example.autoclicker.util.HumanEmulator

class FloatWindowView(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onRecord: () -> Unit,
    private val onPlay: () -> Unit,
    private val onStop: () -> Unit,
    private val onSettings: () -> Unit,
    private val onUndo: () -> Unit = {}
) {
    private var rootView: View? = null
    private val prefs: SharedPreferences = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun show() {
        val themedContext = ContextThemeWrapper(context, R.style.Theme_AutoClicker)
        val inflater = LayoutInflater.from(themedContext)
        rootView = inflater.inflate(R.layout.float_window, null)

        rootView?.findViewById<ImageButton>(R.id.btn_record)?.let { btn ->
            AppLogger.debug(TAG, "绑定录制按钮: enabled=${btn.isEnabled}, clickable=${btn.isClickable}")
            btn.setOnClickListener {
                AppLogger.info(TAG, ">>> 录制按钮被点击")
                onRecord()
            }
            btn.setOnLongClickListener {
                AppLogger.info(TAG, ">>> 录制按钮长按-撤销")
                onUndo()
                true
            }
        }
        rootView?.findViewById<ImageButton>(R.id.btn_play)?.let { btn ->
            AppLogger.debug(TAG, "绑定播放按钮: enabled=${btn.isEnabled}, clickable=${btn.isClickable}")
            btn.setOnClickListener {
                AppLogger.info(TAG, ">>> 播放按钮被点击")
                onPlay()
            }
        }
        rootView?.findViewById<ImageButton>(R.id.btn_stop)?.let { btn ->
            AppLogger.debug(TAG, "绑定停止按钮: enabled=${btn.isEnabled}, clickable=${btn.isClickable}")
            btn.setOnClickListener {
                AppLogger.info(TAG, ">>> 停止按钮被点击")
                onStop()
            }
        }
        rootView?.findViewById<ImageButton>(R.id.btn_settings)?.let { btn ->
            AppLogger.debug(TAG, "绑定设置按钮: enabled=${btn.isEnabled}, clickable=${btn.isClickable}")
            btn.setOnClickListener {
                AppLogger.info(TAG, ">>> 设置按钮被点击")
                onSettings()
            }
        }
        AppLogger.info(TAG, "悬浮窗按钮绑定完成")

        setupDrag(rootView!!)
        // 将拖拽监听也设置到所有按钮上，确保触摸按钮区域也能拖拽
        for (id in arrayOf(R.id.btn_record, R.id.btn_play, R.id.btn_stop, R.id.btn_settings)) {
            rootView?.findViewById<View>(id)?.let { setupDrag(it) }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.RGBA_8888
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(PREF_KEY_X, 100)
            y = prefs.getInt(PREF_KEY_Y, 300)
        }

        windowManager.addView(rootView, params)
    }

    fun bringToFront() {
        rootView?.let { view ->
            val params = view.layoutParams as WindowManager.LayoutParams
            windowManager.removeView(view)
            windowManager.addView(view, params)
        }
    }

    fun hide() {
        rootView?.let { windowManager.removeView(it) }
        rootView = null
    }

    fun isShowing(): Boolean = rootView != null

    private fun setupDrag(touchSource: View) {
        val root = rootView ?: return
        val screenWidth = context.resources.displayMetrics.widthPixels

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        val dragThreshold = 10f
        var isDragging = false

        touchSource.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    val params = root.layoutParams as WindowManager.LayoutParams
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    false  // 不消费 DOWN 事件，让按钮可以接收点击
                }
                MotionEvent.ACTION_MOVE -> {
                    val deltaX = event.rawX - initialTouchX
                    val deltaY = event.rawY - initialTouchY
                    if (Math.abs(deltaX) > dragThreshold || Math.abs(deltaY) > dragThreshold) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val params = root.layoutParams as WindowManager.LayoutParams
                        params.x = (initialX + deltaX).toInt().coerceIn(0, screenWidth - root.width)
                        params.y = (initialY + deltaY).toInt().coerceIn(0, Integer.MAX_VALUE)
                        windowManager.updateViewLayout(root, params)
                    }
                    isDragging  // 拖拽时返回 true 阻止按钮响应点击
                }
                MotionEvent.ACTION_UP -> {
                    if (isDragging) {
                        val params = root.layoutParams as WindowManager.LayoutParams
                        prefs.edit()
                            .putInt(PREF_KEY_X, params.x)
                            .putInt(PREF_KEY_Y, params.y)
                            .apply()
                        true  // 消费事件，阻止按钮点击
                    } else {
                        false  // 非拖拽，正常传递给按钮
                    }
                }
                else -> false
            }
        }
    }

    fun updateButtonStates(isRecording: Boolean, isPlaying: Boolean, isPaused: Boolean = false) {
        AppLogger.debug(TAG, "更新按钮状态: 录制中=$isRecording, 回放中=$isPlaying, 暂停中=$isPaused")
        rootView?.let {
            it.findViewById<ImageButton>(R.id.btn_record)?.isEnabled = !isPlaying && !isPaused
            it.findViewById<ImageButton>(R.id.btn_play)?.isEnabled = !isRecording && !isPlaying && !isPaused
            it.findViewById<ImageButton>(R.id.btn_stop)?.isEnabled = isRecording || isPlaying || isPaused
            // 暂停时停止按钮变色提示
            it.findViewById<ImageButton>(R.id.btn_stop)?.setColorFilter(
                if (isPaused) Color.parseColor("#FF9800") else Color.parseColor("#666666")
            )
        }
    }

    data class PlaybackConfig(
        val scriptId: Long,
        val loopCount: Int,
        val intervalMs: Long,
        val speedMultiplier: Float,
        val antiDetectLevel: HumanEmulator.Level = HumanEmulator.Level.MEDIUM
    )

    fun showPlaybackMenu(
        scripts: List<Script>,
        defaultLoopCount: Int,
        defaultIntervalMs: Long,
        defaultSpeed: Float,
        defaultAntiDetect: HumanEmulator.Level = HumanEmulator.Level.MEDIUM,
        onStart: (PlaybackConfig) -> Unit
    ) {
        val root = rootView ?: return
        if (scripts.isEmpty()) return

        val ctx = root.context
        val view = LayoutInflater.from(ctx).inflate(R.layout.popup_playback_menu, null)

        // 计算弹窗宽度：屏幕宽度的 90%，最大 400dp
        val displayMetrics = ctx.resources.displayMetrics
        val maxWidthPx = (400 * displayMetrics.density).toInt()
        val screenWidthPx = (displayMetrics.widthPixels * 0.9).toInt()
        val popupWidth = screenWidthPx.coerceAtMost(maxWidthPx)

        val popup = PopupWindow(
            view,
            popupWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            animationStyle = android.R.style.Animation_Dialog
        }

        // 脚本列表
        var selectedScriptId = scripts.first().id
        val rvScripts = view.findViewById<RecyclerView>(R.id.rv_script_list)
        rvScripts.layoutManager = LinearLayoutManager(ctx)
        rvScripts.adapter = object : RecyclerView.Adapter<ScriptItemHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ScriptItemHolder {
                val item = TextView(ctx).apply {
                    setPadding(20, 16, 20, 16)
                    textSize = 15f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setBackgroundResource(R.drawable.selectable_item_bg)
                }
                return ScriptItemHolder(item)
            }

            override fun onBindViewHolder(holder: ScriptItemHolder, position: Int) {
                val s = scripts[position]
                holder.bind(s, s.id == selectedScriptId) {
                    selectedScriptId = s.id
                    notifyDataSetChanged()
                }
            }

            override fun getItemCount(): Int = scripts.size
        }

        // 循环次数
        val etLoop = view.findViewById<EditText>(R.id.et_loop_count)
        val tvInfinite = view.findViewById<TextView>(R.id.tv_infinite_loop)
        var isInfiniteLoop = defaultLoopCount <= 0
        if (isInfiniteLoop) {
            etLoop.setText("无限")
            etLoop.isEnabled = false
            tvInfinite.setTextColor(Color.parseColor("#E53935"))
        } else {
            etLoop.setText(defaultLoopCount.toString())
        }
        tvInfinite.setOnClickListener {
            isInfiniteLoop = !isInfiniteLoop
            if (isInfiniteLoop) {
                etLoop.setText("无限")
                etLoop.isEnabled = false
                tvInfinite.setTextColor(Color.parseColor("#E53935"))
            } else {
                etLoop.setText("1")
                etLoop.isEnabled = true
                tvInfinite.setTextColor(Color.parseColor("#888888"))
            }
        }

        // 间隔
        val etInterval = view.findViewById<EditText>(R.id.et_interval)
        etInterval.setText(defaultIntervalMs.toString())

        // 速度选择
        val speeds = floatArrayOf(0.5f, 1.0f, 2.0f, 3.0f, 5.0f)
        var selectedSpeed = defaultSpeed
        val tvSpeed = view.findViewById<TextView>(R.id.tv_speed)
        tvSpeed.text = formatSpeed(selectedSpeed)
        tvSpeed.setOnClickListener {
            val idx = speeds.indexOfFirst { it == selectedSpeed }.coerceAtLeast(1)
            val nextIdx = (idx + 1) % speeds.size
            selectedSpeed = speeds[nextIdx]
            tvSpeed.text = formatSpeed(selectedSpeed)
        }

        // 反检测等级
        val antiDetectLevels = HumanEmulator.Level.values()
        var selectedAntiDetect = defaultAntiDetect
        val tvAntiDetect = view.findViewById<TextView>(R.id.tv_anti_detect)
        tvAntiDetect.text = selectedAntiDetect.label
        tvAntiDetect.setOnClickListener {
            val idx = antiDetectLevels.indexOf(selectedAntiDetect)
            val nextIdx = (idx + 1) % antiDetectLevels.size
            selectedAntiDetect = antiDetectLevels[nextIdx]
            tvAntiDetect.text = selectedAntiDetect.label
            tvAntiDetect.setTextColor(
                if (selectedAntiDetect == HumanEmulator.Level.OFF) Color.parseColor("#888888")
                else Color.parseColor("#E53935")
            )
        }

        // 按钮
        view.findViewById<Button>(R.id.btn_cancel).setOnClickListener { popup.dismiss() }
        view.findViewById<Button>(R.id.btn_start).setOnClickListener {
            val loops = if (isInfiniteLoop) {
                0
            } else {
                (etLoop.text.toString().toIntOrNull() ?: 1)
                    .coerceIn(1, ScriptRepository.MAX_LOOP_COUNT)
            }
            val interval = (etInterval.text.toString().toLongOrNull() ?: 1000L)
                .coerceIn(0L, ScriptRepository.MAX_INTERVAL_MS)
            popup.dismiss()
            onStart(PlaybackConfig(selectedScriptId, loops, interval, selectedSpeed, selectedAntiDetect))
        }

        root.post { popup.showAsDropDown(root, 0, 8) }
    }

    private fun formatSpeed(speed: Float): String = when (speed) {
        0.5f -> "0.5x"
        1.0f -> "1x"
        2.0f -> "2x"
        3.0f -> "3x"
        5.0f -> "5x"
        else -> "${speed}x"
    }

    private inner class ScriptItemHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        fun bind(script: Script, isSelected: Boolean, onClick: () -> Unit) {
            val tv = itemView as TextView
            tv.text = if (isSelected) "● ${script.name} (${script.events.size}步)" else "○ ${script.name} (${script.events.size}步)"
            tv.setTextColor(if (isSelected) Color.parseColor("#E53935") else Color.BLACK)
            tv.setOnClickListener { onClick() }
        }
    }

    companion object {
        private const val TAG = "FloatWindowView"
        private const val PREF_NAME = "float_window_prefs"
        private const val PREF_KEY_X = "float_window_x"
        private const val PREF_KEY_Y = "float_window_y"
    }
}
