# 项目立项书：安卓端智能自动点击程序 (AutoClicker)

> **文档版本**：V1.0  
> **制定日期**：2026-05-24  
> **技术选型**：Android Native (Kotlin) + AccessibilityService  

---

## 1. 项目背景与目标

| 项目要素 | 详细描述 |
| :--- | :--- |
| **背景** | 在移动应用自动化测试、游戏挂机、重复性表单填写等场景中，人工操作效率低下且易疲劳。 |
| **目标** | 开发一款无需ROOT权限的安卓应用，能够录制用户的触摸操作（点击、滑动、长按）并按设定逻辑精准回放。 |
| **核心价值** | 降本增效，释放人力，实现7x24小时无人值守操作。 |

---

## 2. 技术方案选型

经过对安卓生态的调研，使用 **方案一（无障碍服务）**，兼顾兼容性与开发成本。

| 方案 | 技术原理 | 优点 | 缺点 | 推荐指数 |
| :--- | :--- | :--- | :--- | :--- |
| **方案一：无障碍服务** | 利用系统 `AccessibilityService` API 模拟手势。 | **无需ROOT**，兼容性好，官方支持。 | 需用户手动开启权限。 | ⭐⭐⭐⭐⭐ |

**最终架构：** `AccessibilityService` (核心执行) + `Foreground Service` (保活) + `Overlay Window` (悬浮控制)。

---

## 3. 资源与环境准备清单

### 3.1 开发环境
- **IDE**：Android Studio (最新版，建议 Hedgehog 或更高)
- **语言**：Kotlin (首选，代码简洁安全)
- **最低 SDK**：API 24 (Android 7.0)，以确保 `dispatchGesture` 可用。
- **测试设备**：安卓真机（模拟器通常不支持复杂的无障碍手势模拟）。

### 3.2 依赖库 (Gradle)
```gradle
dependencies {
    implementation "androidx.core:core-ktx:1.12.0"
    implementation "androidx.appcompat:appcompat:1.6.1"
    implementation "com.google.android.material:material:1.11.0"
    implementation "androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0"
    // 如需存储脚本
    implementation "androidx.room:room-runtime:2.6.1"
    kapt "androidx.room:room-compiler:2.6.1"
}
```

---

## 4. 核心代码逻辑与架构设计

### 4.1 系统架构图
采用 **MVVM** 架构，解耦 UI 与业务逻辑。

```text
+----------------------+
|   UI Layer            |
|  (MainActivity,      |
|   FloatWindow UI)     |
+----------+-----------+
           |
+----------v-----------+
|   ViewModel Layer     |
|  (RecordViewModel)   |
|  (PlayViewModel)      |
+----------+-----------+
           |
+----------v-----------+
|   System Service     |
|  (AccessibilitySvc)  |
|  (Foreground Svc)    |
+----------------------+
```

### 4.2 核心模块详解

#### A. 无障碍服务 (AutoClickService)
这是程序的“手”，负责执行具体的点击动作。

**原理**：重写 `onAccessibilityEvent`，利用 `dispatchGesture` 向系统注入触摸事件。

**示例代码 (Kotlin)**：
```kotlin
class AutoClickService : AccessibilityService() {

    companion object {
        var instance: AutoClickService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this // 提供全局实例供 ViewModel 调用
    }

    /**
     * 执行点击操作
     * @param x 横坐标
     * @param y 纵坐标
     */
    fun click(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        dispatchGesture(gesture, null, null)
    }

    /**
     * 执行滑动操作
     */
    fun swipe(startX: Float, startY: Float, endX: Float, endY: Float) {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 500)) // 500ms滑动
            .build()
        dispatchGesture(gesture, null, null)
    }
}
```

#### B. 悬浮窗控制 (FloatWindowService)
这是程序的“控制面板”。

**逻辑**：
1. 申请 `SYSTEM_ALERT_WINDOW` 权限。
2. 使用 `WindowManager` 添加 View。
3. 通过 `LocalBroadcastManager` 或接口回调控制录制与回放。

#### C. 录制与回放逻辑
- **录制**：监听 `MotionEvent`，将 `(x, y, timeStamp, actionType)` 存入 List。
- **回放**：遍历 List，计算时间间隔，调用 `AutoClickService.instance?.click(x, y)`。

---

## 5. 实施计划 (Roadmap)

| 阶段 | 任务内容 | 预估耗时 |
| :--- | :--- | :--- |
| **Phase 1** | 环境搭建，创建项目，配置 `AccessibilityService` 基础框架。 | 1 天 |
| **Phase 2** | 开发悬浮窗 UI，实现按钮悬浮及权限申请流程。 | 2 天 |
| **Phase 3** | **核心攻坚**：实现点击、长按、滑动的底层代码。 | 3 天 |
| **Phase 4** | 开发录制功能，将操作序列化为 JSON 或存入 Room 数据库。 | 2 天 |
| **Phase 5** | 开发回放引擎，支持循环次数、间隔时间配置。 | 2 天 |
| **Phase 6** | 测试适配（不同分辨率）、Bug修复、打包签名。 | 2 天 |

---

## 6. 风险与应对策略

| 风险点 | 应对策略 |
| :--- | :--- |
| **系统杀后台** | 使用 **前台服务 (Foreground Service)** 绑定通知栏，提高进程优先级。 |
| **应用检测** | 在点击间隔中加入随机数（如 100ms-300ms），模拟人类操作的随机性。 |
| **分辨率适配** | 存储坐标时转换为屏幕百分比 (`x / screenWidth`)，回放时再换算回实际像素。 |
| **安卓版本限制** | 针对 Android 12+ 处理精确的闹钟权限和后台启动限制。 |

---

## 7. 交付物清单

1.  **APK 文件**：可安装的正式版应用。
2.  **源代码**：托管于 GitHub/GitLab，包含详细注释。
3.  **使用文档**：面向用户的操作手册。

---