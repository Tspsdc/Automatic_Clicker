# AGENTS.md

本文件用于指导 Codex 在本仓库中进行代码修改。描述以当前源码和构建配置为准。

## 项目概述

这是一个无需 ROOT 的 Android 自动点击器：

- Kotlin + Android Views
- `minSdk 24`，`targetSdk/compileSdk 34`
- 录制点击、长按和滑动，并通过 `AccessibilityService.dispatchGesture()` 回放
- 使用前台 Service 和系统 Overlay 提供悬浮控制面板
- Room 保存脚本，SAF 导入/导出 JSON

主要版本：

- Gradle Wrapper 8.4
- Android Gradle Plugin 8.2.0
- Kotlin 1.9.20
- Java/JVM 17
- Room 2.6.1 + KSP
- Material Components 1.11.0

## 架构与职责

项目采用 MVVM 风格，但运行时控制核心集中在 Service 层。

### UI 层

- `MainActivity`
  - 权限引导、前台服务启停、脚本列表
  - 回放设置、重命名、SAF 导入导出
- `FloatWindowView`
  - 四按钮悬浮面板、拖拽、回放配置 `PopupWindow`
- `ScriptAdapter`
  - 脚本列表渲染和操作回调

### ViewModel 层

- `HomeViewModel`
  - 收集脚本 Flow
  - 暴露 `AppState` 和 Toast 事件
  - 将录制、回放、停止委托给 `FloatWindowService`
  - Service 实例变化时必须取消旧状态收集并重新绑定

### Service 与 Engine 层

- `FloatWindowService`
  - 核心控制器和状态所有者
  - 持有 `RecordEngine`、`PlaybackEngine`、`ScriptRepository`
  - 持有循环、间隔、倒计时、速度、指示器和反检测等级 StateFlow
- `AutoClickService`
  - 唯一实际调用 `dispatchGesture()` 的 AccessibilityService
- `ServiceManager`
  - 通过 `WeakReference<AutoClickService>` 桥接手势调用
- `RecordEngine`
  - Overlay 捕获触摸、记录事件、绘制录制状态并向下层应用重放手势
- `PlaybackEngine`
  - 倒计时、循环、暂停、事件时序和指示器
- `GestureEngine`
  - 坐标转换和人类化处理
  - 通过 `GestureResultCallback` 挂起等待手势完成、取消或超时

关键调用链：

```text
悬浮窗按钮
  -> FloatWindowView 回调
  -> FloatWindowService 方法
  -> RecordEngine / PlaybackEngine
  -> ServiceManager
  -> AutoClickService.dispatchGesture()
```

悬浮窗按钮直接调用 Service 方法，不使用 Broadcast。

## 状态模型

`AppState` 是录制和回放 UI 的统一状态：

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

修改状态逻辑时需要同时检查：

- `PlaybackEngine._playbackState`
- `FloatWindowService._appState`
- `HomeViewModel.bindToService()`
- `FloatWindowView.updateButtonStates()`
- `MainActivity.updateServiceButtonStates()`

## 重要行为约定

### 悬浮窗按钮

| 按钮 | 行为 |
|------|------|
| 录制 | 点击开始/停止；录制中长按撤销上一步 |
| 播放 | 复用上次配置；首次自动选择第一个脚本 |
| 停止 | 录制中停止；倒计时取消；播放中首次暂停、暂停后再次点击停止 |
| 设置 | 打开脚本、循环、间隔、速度和反检测等级配置 |

### 录制

- Overlay 在录制期间必须消费完整触摸序列，尤其是 `ACTION_DOWN`。
- 捕获手势后临时添加 `FLAG_NOT_TOUCHABLE`，避免重放手势被自身再次捕获。
- 只能通过 `GestureResultCallback` 恢复可触摸状态；分发立即返回 `false` 时也必须恢复。
- 录制 Overlay 添加后需要调用 `bringFloatToFront()`，否则会覆盖悬浮控制面板。
- 触点绘制使用 View 本地坐标；脚本保存屏幕百分比坐标。

### 回放

- `dispatchGesture()` 是异步 API。事件必须串行等待完成，不能只根据录制延迟连续调用。
- 手势取消、拒绝或超时应终止当前回放，不能继续发送后续事件。
- `dispatchGesture()` 及 Overlay 更新运行在主线程；协程 `delay()` 不阻塞主线程。
- 空脚本不得播放，尤其不能进入无限循环。
- `HumanEmulator.level` 必须在每次 `playScript()` 前从 Service 设置重新同步。

### 数据

- Room 的 `scripts.eventsJson` 保存完整事件数组，不拆分关联表。
- 外部 JSON 必须通过 `ScriptRepository` 解析和校验，不要绕过校验直接入库。
- 当前限制定义在 `ScriptRepository`：
  - 导入文件最大 2 MB
  - 最多 10,000 个事件
  - 坐标必须为有限值且位于 `0.0..1.0`
  - 延迟、持续时间、循环次数和循环间隔必须在允许范围内
  - SWIPE 必须有合法终点

## 构建

仓库包含完整 Gradle Wrapper。优先使用 Wrapper，不依赖系统 Gradle。

Windows PowerShell：

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
.\gradlew.bat lintDebug
.\gradlew.bat testDebugUnitTest
```

macOS/Linux：

```bash
./gradlew assembleDebug
./gradlew assembleRelease
./gradlew lintDebug
./gradlew testDebugUnitTest
```

常用产物：

- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`
- Lint HTML：`app/build/reports/lint-results-debug.html`

`assembleRelease` 当前没有项目级签名配置。生成可分发 Release APK 前需要提供签名。

如果命令提示找不到 Java，配置 JDK 17 的 `JAVA_HOME`。不要把机器相关的 JDK 或 SDK 绝对路径写入仓库。

## 测试现状与验证要求

当前仓库没有：

- `app/src/test`
- `app/src/androidTest`
- 已配置的 JUnit 或 AndroidX Test 依赖

因此 `testDebugUnitTest` 当前结果是 `NO-SOURCE`，成功只表示没有可执行测试，不代表功能已覆盖。

每次代码修改至少运行：

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat lintDebug
.\gradlew.bat testDebugUnitTest
```

以下功能必须在真机验证，模拟器不能代表最终结果：

1. 无障碍服务连接和 `dispatchGesture()` 成功/取消回调
2. 录制 Overlay 的点击、长按、滑动和触摸穿透
3. 快速连续操作时 Overlay 是否正确恢复触摸
4. 暂停、继续、停止和倒计时取消
5. 屏幕旋转或分辨率变化后的百分比坐标
6. Android 13+ 通知权限和 Android 14+ `specialUse` 前台服务
7. OEM ROM 上的悬浮窗权限、层级和后台限制

新增测试时：

- 纯 Kotlin 逻辑放在 `app/src/test`
- 依赖 Android framework、Room 或 Service 生命周期的测试放在 `app/src/androidTest`
- 优先覆盖 `ScriptRepository` 校验、`HumanEmulator` 边界、状态转换和录制延迟计算
- 随机逻辑应允许注入或固定随机源，避免不稳定测试

## 代码风格

### Kotlin

- 遵循 `kotlin.code.style=official`，使用 4 空格缩进。
- 类型和文件使用 `PascalCase`，函数和属性使用 `camelCase`，常量使用 `UPPER_SNAKE_CASE`。
- 包名保持在 `com.example.autoclicker` 下，并按 `data/engine/model/service/ui/util` 职责归类。
- Android/AndroidX import 在前，项目 import 其次，Kotlin/Java import 最后；不要使用 `*` import。
- 优先使用 `val`、空安全、早返回和 `when`，避免多层嵌套。
- 简单数据结构使用 `data class`，有限状态使用 `sealed class`，进程内单例工具使用 `object`。
- 对外暴露状态时使用只读 `StateFlow`/`SharedFlow`；内部使用 `_state` 命名的 `MutableStateFlow`。
- Activity/ViewModel 使用 `lifecycleScope`/`viewModelScope`；Service/Engine 使用带 `SupervisorJob` 的明确作用域，并在销毁时取消。
- Room 和文件 I/O 使用 `Dispatchers.IO`；手势分发和 WindowManager 操作保持在主线程。
- 异步 Android callback 需要转成可取消的挂起调用时，必须处理拒绝、取消和超时。
- 复杂逻辑前可写简短中文注释；不要注释显而易见的赋值或 getter。
- 用户可见文本优先放入 `strings.xml`。现有代码仍有少量内联中文，修改相关区域时逐步迁移，不做无关的大规模重构。
- 日志统一使用 `AppLogger`，异常使用 `AppLogger.error(TAG, "说明", exception)`，不要直接散落 `Log.*`。

### XML 与资源

- 资源名使用小写下划线。
- 尺寸使用 `dp`，文字使用 `sp`，颜色和文案优先引用资源。
- AppCompat/Material 控件的 tint 使用 `app:tint`，不要使用 `android:tint`。
- 所有可点击图标提供 `contentDescription`。
- 不使用依赖 OEM 的 `@android:drawable/ic_*`，使用项目内矢量图标。
- Service context inflate Material 布局时使用 `ContextThemeWrapper`。
- Service 中需要交互弹窗时使用锚定悬浮窗的 `PopupWindow`，不要直接创建依赖 Activity Window 的 `AlertDialog`。

## 日志

统一使用 `util/AppLogger.kt`：

- 同时写入 logcat 和 `{filesDir}/logs/autoclicker.log`
- 单文件超过 5 MB 时轮转
- 支持 `debug/info/warn/error`

不要记录导入脚本的完整 JSON、用户隐私内容或大量逐帧数据。

## 权限与 Manifest

当前需要：

- `SYSTEM_ALERT_WINDOW`
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_SPECIAL_USE`
- `POST_NOTIFICATIONS`
- 用户手动启用的 AccessibilityService

新增权限时必须同时检查：

- `AndroidManifest.xml`
- `PermissionHelper`
- `MainActivity` 权限引导
- 对应 Android API 版本条件

## 修改完成标准

完成修改前：

1. 确认没有绕过 `FloatWindowService` 创建第二套控制路径。
2. 确认状态、按钮和 Overlay 生命周期一致。
3. 确认手势失败路径会恢复 Overlay 或结束回放。
4. 确认外部数据在进入 Room 或执行引擎前已校验。
5. 运行 debug 编译、lint 和单元测试任务。
6. 涉及录制/回放时明确说明仍需要真机验证。

不要提交或手工编辑 `.gradle/`、`app/build/` 等生成目录中的文件。
