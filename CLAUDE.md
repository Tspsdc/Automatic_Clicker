# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概述

安卓自动点击器 (Kotlin, minSdk 24)。录制触摸操作（点击、长按、滑动），通过 AccessibilityService 回放。无需 ROOT。

## 架构

MVVM 三层架构，核心控制逻辑在 Service 层：

- **UI 层**: `MainActivity`（权限引导 + 脚本列表 + 设置弹窗 + SAF 导入导出）+ `FloatWindowView`（悬浮控制面板，4 按钮）
- **ViewModel 层**: `HomeViewModel` — 脚本列表管理 + Toast 事件，录制/回放/停止动作全部委托给 `FloatWindowService`
- **Service 层**: `FloatWindowService` — **核心控制器**，持有 `RecordEngine`、`PlaybackEngine`、`ScriptRepository`、全部 StateFlow 设置项；悬浮窗按钮直接回调到 Service 方法。`AutoClickService`（AccessibilityService）执行手势。

**关键：悬浮窗按钮 → FloatWindowService 直接方法调用，不经过 Broadcast。**

## AppState 结构

```kotlin
sealed class AppState {
    data object Idle : AppState()
    data object Recording : AppState()
    data class Countdown(val remainingSeconds: Int, val scriptName: String) : AppState()
    data class Playing(
        val scriptId: Long,
        val scriptName: String,
        val currentEvent: Int,
        val totalEvents: Int,
        val currentLoop: Int,
        val totalLoops: Int,
        val speedMultiplier: Float = 1.0f,
        val isPaused: Boolean = false
    ) : AppState()
}
```

## 悬浮窗按钮语义

| 按钮 | 行为 |
|------|------|
| **录制** (●) | 点击开始/停止录制；长按撤销上一步 |
| **播放** (▶) | 直接使用上次配置的脚本和参数开始回放（首次自动选第一个脚本） |
| **停止** (■) | 录制中→停止录制；回放中→首次暂停/二次停止；倒计时→取消 |
| **设置** (⚙) | 弹出回放配置菜单（脚本选择 + 循环次数/间隔/速度）→ 开始播放 |

设置弹窗内的"开始播放"按钮会保存配置（脚本ID、循环次数、间隔、速度、反检测等级），后续按播放按钮(▶)直接复用。

## 已实现的核心功能

### 反检测系统 (最高优先级)

**`HumanEmulator`** (`util/HumanEmulator.kt`) 是反外挂检测核心引擎，在回放时对操作进行人类化处理。

游戏反作弊系统主要检测以下特征 → 对应防护措施：

| 检测特征 | 防护措施 | 实现 |
|---------|---------|------|
| 完全相同的像素坐标 | **坐标微调**: 高斯分布偏移 ±4~12px | `jitterPosition()` |
| 机械化的固定时间间隔 | **高斯分布延迟**: 替代均匀分布，均值=baseDelay | `jitterDelay()` |
| 直线滑动路径 | **贝塞尔曲线路径**: 随机曲率的三次贝塞尔插值 | `generateCurvedPath()` |
| 固定点击时长 (50ms) | **时长随机化**: 点击 28-145ms, 长按 ±35%, 滑动 ±35% | `getActionDuration()` |
| 无停顿间隔 | **随机思考暂停**: 3%-12%概率插入 400-3500ms 暂停 | `thinkingPauseMs()` |
| 循环间隔一致 | **循环间隔抖动**: ±5%-22% 变异量 | `loopIntervalJitter()` |
| 跨动作类型无延迟 | **动作切换额外暂停**: 点击→滑动自动+6%暂停概率 | `thinkingPauseMs()` |

**防护等级** (可在悬浮窗设置弹窗和 MainActivity 设置中切换):
- **关闭**: 原始回放，无随机化
- **低**: 轻度随机化，适合低风险场景
- **中**: 中度随机化，平衡安全性和精准度（**默认推荐**）
- **高**: 高度随机化，最高安全性，可能略微降低点击精度

等级影响所有随机化幅度（偏移量、方差、暂停频率）。设置通过 `HumanEmulator.level` 全局生效。

**数据流**: 配置面板/MainActivity → `antiDetectLevel` StateFlow → `playScript()` 时写入 `HumanEmulator.level` → `GestureEngine` (坐标/路径) + `PlaybackEngine` (时序) 读取应用。

### 回放系统
- **倒计时**: 播放前 3→2→1 全屏 Overlay 显示（秒数可在 MainActivity 设置弹窗中配置，0-10）
- **循环控制**: 支持有限循环和无限循环（∞ 切换），0=无限
- **倍速播放**: 0.5x / 1x / 2x / 3x / 5x，影响 delayMs 计算
- **暂停/继续**: `suspendCancellableCoroutine` 挂起恢复模式。停止按钮首次点击暂停（橙色高亮），二次点击停止
- **回放指示器**: 默认开启，蓝色圆点标记所有事件位置，当前步骤深蓝高亮

### 录制系统
- **触摸穿透**: 录制时通过 `ServiceManager.click/longPress/swipe` 将手势同步分发到下层应用，录制覆盖层在分发期间临时 `FLAG_NOT_TOUCHABLE`，通过 `GestureResultCallback` 精确恢复
- **视觉区分**: 录制时全屏红色蒙层 + 红边框 + 顶部 "● REC" 徽章
- **触点指示器**: 红色圆点 + 400ms 波纹扩散动画（使用 View 本地坐标避免状态栏偏移）
- **撤销**: 长按录制按钮撤销上一步事件及对应触点
- **坐标存储**: 屏幕百分比 (0.0-1.0)，跨分辨率适配

### 脚本管理
- **重命名**: 长按脚本列表项弹出 MaterialAlertDialogBuilder 重命名
- **导入/导出**: SAF (Storage Access Framework)，JSON 格式
- **删除**: Room DAO delete

### 悬浮窗
- **位置记忆**: `SharedPreferences` 持久化最后拖拽位置
- **拖拽**: 所有按钮区域均可拖动，`ACTION_MOVE` 超过阈值才拦截
- **按钮状态**: 根据录制/回放/暂停状态自动启用/禁用/变色

### 反馈
- **Toast**: 所有按钮操作有文字提示
- **日志**: `AppLogger` 同时输出 logcat 和文件

## 关键设计决策

- 坐标以屏幕百分比存储 (0.0-1.0)，实现跨分辨率适配 — 见 `CoordinateConverter`
- 脚本事件以 JSON 字符串存入 Room `scripts` 表 — 单列存储，无 JOIN 开销
- 回放跑在 `Dispatchers.Main` — `dispatchGesture` 必须在主线程调用；`delay()` 不阻塞 UI
- 录制覆盖层捕获触摸用于记录，然后通过 `ServiceManager` → `AccessibilityService.dispatchGesture()` 独立分发手势到下层应用。分发期间覆盖层临时设为 `FLAG_NOT_TOUCHABLE`，通过 `GestureResultCallback` 在分发完成后精确恢复触摸捕获
- `ServiceManager` 持有 `WeakReference<AutoClickService>` — 通过它调用手势
- **FloatWindowService 是控制中枢**：持有引擎、状态流、仓库。所有 StateFlow 设置项（loopCount/intervalMs/countdownSeconds/speedMultiplier/showPlaybackIndicator/antiDetectLevel）集中在 Service 中，ViewModel 通过 `get()` 获取 Service 实例的引用
- `FloatWindowService.initialized` 标志防止未完全初始化时显示悬浮窗
- 悬浮窗在 `onCreate()` 成功后直接显示，`onStartCommand` 也兜底处理 null intent（系统重启 Service 后恢复）
- 回放配置通过 `PlaybackConfig` data class 传递，保存 `lastScriptId/Name/Events` 供播放按钮复用

## 常见坑

- **Service context 没有 Material 主题**: `FloatWindowView.show()` 从 Service context inflate 布局，必须用 `ContextThemeWrapper(context, R.style.Theme_AutoClicker)` 包裹。`showPlaybackMenu()` 中的 PopupWindow inflate 使用 `root.context`（已是 themed context）。
- **Overlay z-ordering**: `RecordEngine` 录制时添加的全屏 Overlay 会盖住悬浮窗（后添加者在上）。必须在录制开始后调用 `FloatWindowService.bringFloatToFront()` 重新置顶。
- **系统图标不可靠**: `@android:drawable/ic_*` 在部分 OEM ROM（小米、华为等）上不存在。全部使用项目自带矢量图标（`ic_play`, `ic_record`, `ic_stop`, `ic_settings`, `ic_delete`, `ic_export`）。
- **悬浮窗触摸拦截**: `setupDrag()` 中 `ACTION_MOVE` 返回 `isDragging` 而非 `true`。需将拖拽监听设置到所有子按钮上，否则按钮消费 `ACTION_DOWN` 后父 View 收不到 `ACTION_MOVE`。
- **暂停状态未同步**: `PlaybackEngine.pause()` 必须同步更新 `_playbackState.value` (Playing(isPaused=true))，否则 `FloatWindowService.allStop()` 无法区分暂停和播放中。
- **PopupWindow 从 Service 弹窗**: 不能用 AlertDialog，必须用 PopupWindow 锚定到 rootView。避免使用 `?attr/` 开头的 style 引用。
- **SharedPreferences**: 不要用 `android.preference.PreferenceManager`（已废弃），直接用 `context.getSharedPreferences(name, MODE_PRIVATE)`。
- **反检测等级同步**: `HumanEmulator.level` 必须在每次 `playScript()` 调用时从 `antiDetectLevel.value` 重新设置。只修改 StateFlow 不生效（HumanEmulator 是 object 单例，不从 StateFlow 自动同步）。
- **坐标微调边界**: `jitterPosition()` 确保偏移后坐标不超出屏幕范围，但对于屏幕边缘的按钮（如贴边技能键），HIGH 等级可能导致点击落空。边缘场景建议使用 MEDIUM 或 LOW。
- **录制触摸穿透竞态**: 不能使用 `postDelayed` 估算恢复触摸时机 — `dispatchGesture` 是异步的，可能晚于估算时间触发。必须使用 `GestureResultCallback`（`onCompleted`/`onCancelled`）在分发完成后精确恢复。恢复时通过 `recordingOverlay?.post {}` 确保 `updateViewLayout` 在主线程执行。

## 项目结构

```
app/src/main/java/com/example/autoclicker/
├── App.kt                        // Application 子类，Room 数据库懒初始化，AppLogger 初始化
├── MainActivity.kt               // 权限引导 + 脚本列表 + 回放设置(含反检测等级) + SAF导入导出 + 重命名
├── service/
│   ├── AutoClickService.kt       // AccessibilityService: dispatchGesture 封装
│   ├── FloatWindowService.kt     // 核心控制器: 引擎、所有StateFlow、按钮回调、暂停、撤销
│   └── connection/
│       └── ServiceManager.kt     // WeakReference<AutoClickService> 桥接
├── engine/
│   ├── GestureEngine.kt          // 手势执行: 坐标微调+贝塞尔曲线+时长随机化 → ServiceManager
│   ├── RecordEngine.kt           // 透明Overlay触摸捕获 + 红色触点指示器 + 录制状态视觉区分 + undo
│   ├── PlaybackEngine.kt         // 协程事件循环: 倒计时/循环/高斯延迟/思考暂停/倍速/暂停恢复/指示器
│   └── PlaybackIndicatorView.kt  // 回放触点指示器Overlay (蓝色圆点 + 当前步骤深蓝高亮)
├── ui/
│   ├── floatwindow/
│   │   ├── FloatWindowView.kt    // 悬浮面板: ContextThemeWrapper inflate, 拖拽, 按钮绑定, showPlaybackMenu
│   │   └── FloatWindowController.kt  // WindowManager 添加/移除/置顶, showPlaybackMenu 转发
│   └── home/
│       ├── HomeViewModel.kt      // 脚本列表, 委托动作给 Service, bindToService(), 导入导出/重命名
│       └── ScriptAdapter.kt      // RecyclerView ListAdapter + DiffUtil: 播放/导出/删除/重命名回调
├── data/
│   ├── db/
│   │   ├── ScriptEntity.kt       // Room @Entity: id, name, eventsJson, loopCount, intervalMs, createdAt
│   │   ├── ScriptDao.kt          // @Dao: getAll(Flow), insert, delete, getById, rename(id, name)
│   │   └── AppDatabase.kt        // Room 数据库单例, autogenerate=true
│   └── repository/
│       └── ScriptRepository.kt   // DAO封装 + JSON↔ScriptEvent转换 + importFromJson + exportToJson
├── model/
│   ├── ActionType.kt             // 枚举: CLICK, LONG_PRESS, SWIPE
│   ├── ScriptEvent.kt            // (xPercent, yPercent, delayMs, actionType, endX/Y, durationMs)
│   ├── Script.kt                 // 领域模型: (id, name, events, loopCount, intervalMs, createdAt)
│   └── AppState.kt               // 密封类: Idle / Recording / Countdown / Playing(isPaused, speedMultiplier)
└── util/
    ├── AppLogger.kt              // 文件日志系统，同时输出 logcat 和文件，5MB 自动轮转
    ├── CoordinateConverter.kt    // 像素 ↔ 百分比 互转
    ├── HumanEmulator.kt          // ★ 反检测核心: 坐标微调/高斯延迟/贝塞尔曲线/思考暂停/时长随机化
    ├── RandomDelay.kt            // (已被 HumanEmulator 取代，保留作为简单延迟工具)
    ├── PermissionHelper.kt       // 悬浮窗 + 无障碍 + 通知权限检查与跳转
    └── NotificationHelper.kt     // 前台服务通知构建器
```

### 资源文件

```
res/
├── layout/
│   ├── activity_main.xml         // 权限卡片 + 启动按钮 + 脚本列表 + 导入按钮
│   ├── float_window.xml          // 悬浮窗: 4个ImageButton (录制/播放/停止/设置)
│   ├── item_script.xml           // 脚本列表项: MaterialCardView + 名称/信息 + 播放/导出/删除按钮
│   ├── item_script_picker.xml    // (未使用, 已被 popup_playback_menu.xml 取代)
│   └── popup_playback_menu.xml   // 回放配置弹窗: 脚本RecyclerView + 循环/间隔/速度/反检测等级/∞按钮
├── drawable/
│   ├── float_window_bg.xml       // 悬浮窗背景圆角矩形
│   ├── popup_menu_bg.xml         // 弹窗背景白底圆角
│   ├── edit_text_bg.xml          // EditText 灰色背景
│   ├── selectable_item_bg.xml    // 列表项点击涟漪
│   ├── ic_play.xml / ic_record.xml / ic_stop.xml / ic_settings.xml / ic_delete.xml / ic_export.xml
│   └── ic_launcher.xml (及 _background/_foreground)
└── values/
    ├── themes.xml                // Theme.Material3.DayNight.NoActionBar
    ├── colors.xml                // primary/secondary/surface/background 色板
    └── strings.xml               // 中文字符串
```

## 数据流

```
悬浮窗按钮点击
  → FloatWindowView.onClick lambda
  → FloatWindowService 内联回调方法
  → RecordEngine/PlaybackEngine 执行
  → PlaybackEngine._playbackState / FloatWindowService._appState 更新
  → HomeViewModel._appState (通过 bindToService 同步)
  → MainActivity UI 更新 (按钮状态/脚本列表)
```

播放按钮(▶)数据流:
```
悬浮窗▶按钮 → FloatWindowService.onPlay lambda
  → 检查 lastScriptId 是否存在
  → 有: 直接用保存的配置 playScript()
  → 无: 查询第一个脚本作为默认
```

设置按钮(⚙)数据流:
```
悬浮窗⚙按钮 → FloatWindowService.onSettings lambda
  → scriptRepository.getAllScripts().first()
  → FloatWindowView.showPlaybackMenu(scripts, defaults) → PopupWindow 锚定悬浮窗
  → 用户配置后点"开始播放" → PlaybackConfig 回调
  → 保存 lastScriptId/Name/Events + 更新 StateFlow 设置项
  → playScript()
```

## 权限要求

1. `SYSTEM_ALERT_WINDOW` — 悬浮窗面板
2. 无障碍服务 — 系统设置手动开启
3. `POST_NOTIFICATIONS` (Android 13+) — 前台服务通知
4. `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` — 前台服务保活

## 构建

```bash
./gradlew assembleDebug          # 编译 debug APK
./gradlew assembleRelease        # 编译 release APK（需签名配置）
./gradlew lint                   # 运行静态分析
```

Android Studio 打开项目，Sync Gradle，真机运行（模拟器不支持 `dispatchGesture`）。

最低要求: Android Studio Hedgehog, AGP 8.2, Kotlin 1.9.20, compileSdk 34, Room 2.6.1 + KSP。

## 日志系统

所有模块统一使用 `AppLogger`（位于 `util/AppLogger.kt`），同时输出到 logcat 和文件：

- **日志文件**: `{filesDir}/logs/autoclicker.log`，超过 5MB 自动轮转
- **日志级别**: `AppLogger.debug/info/warn/error(tag, msg, throwable?)`
- **异常记录**: `AppLogger.error(tag, "描述", exception)` 自动捕获完整栈轨迹
- **获取日志**: `AppLogger.getLogContent()` 或 `AppLogger.getLogFilePath()`

`AppLogger.init(context)` 已在 `App.onCreate()` 中调用。
