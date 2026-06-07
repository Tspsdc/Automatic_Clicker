# AutoClicker

AutoClicker 是一个 Android 自动点击器。它可以录制点击、长按和滑动脚本，并通过系统无障碍服务回放触摸手势。应用不需要 ROOT。

> 注意：请只在你有权操作的设备、应用和场景中使用本项目。不同应用、游戏或平台可能禁止自动化操作。本项目的人类化回放能力不能保证规避任何第三方检测系统。

## 功能特性

- 录制点击、长按、滑动
- 通过悬浮窗控制录制、播放、停止和回放设置
- 无障碍服务执行真实系统手势，无需 ROOT
- 录制时触摸穿透，下层应用仍会收到操作
- 录制状态可视化：红色蒙层、红色边框、`REC` 徽章和触点波纹
- 长按录制按钮撤销上一步录制事件
- 脚本按屏幕百分比保存，适配不同分辨率
- 脚本列表支持播放、删除、重命名、导入和导出
- JSON 格式脚本导入/导出，使用 Android SAF 文件选择器
- 回放前倒计时 Overlay
- 有限循环和无限循环
- 回放间隔、速度和倒计时可配置
- 播放中支持暂停、继续和停止
- 回放触点指示器，显示所有事件位置和当前步骤
- 前台服务通知，降低后台运行被系统回收的概率
- 文件日志和 logcat 日志

## 人类化回放

`HumanEmulator` 会在回放阶段对操作进行随机化处理，让脚本行为不完全机械重复：

- 坐标微调
- 高斯分布延迟
- 点击、长按、滑动时长随机化
- 滑动路径使用贝塞尔曲线
- 随机思考暂停
- 循环间隔抖动

支持四个等级：

- 关闭：原始回放
- 低：轻度随机化
- 中：默认推荐，兼顾稳定性和随机性
- 高：更强随机化，可能降低边缘按钮或小目标的命中精度

## 悬浮窗按钮

| 按钮 | 行为 |
|------|------|
| 录制 | 点击开始/停止录制；录制中长按撤销上一步 |
| 播放 | 使用上次配置直接播放；首次自动选择第一个脚本 |
| 停止 | 录制中停止；倒计时取消；播放中首次暂停、暂停后再次点击停止 |
| 设置 | 选择脚本并配置循环、间隔、速度和人类化等级 |

## 权限要求

应用需要以下权限或系统开关：

1. 悬浮窗权限：显示悬浮控制面板和录制/回放 Overlay
2. 无障碍服务：执行点击、长按和滑动手势
3. 通知权限：Android 13+ 前台服务通知
4. 前台服务权限：保持悬浮服务运行

首次运行时，主界面会引导你进入对应系统设置。

## 使用流程

1. 安装并打开 AutoClicker。
2. 授予悬浮窗权限。
3. 在系统设置中启用 AutoClicker 无障碍服务。
4. Android 13+ 设备授予通知权限。
5. 点击“启动服务”，屏幕上会出现悬浮窗。
6. 点击录制按钮开始录制操作。
7. 操作目标应用，录制完成后再次点击录制或停止按钮。
8. 在脚本列表或悬浮窗播放按钮中回放脚本。
9. 使用设置按钮调整循环、间隔、速度和人类化等级。

## 脚本管理

- 录制完成后脚本会保存到本地 Room 数据库。
- 长按脚本列表项可以重命名。
- 点击导出按钮可以保存 JSON 文件。
- 点击导入按钮可以从文件选择器导入 JSON 脚本。

导入脚本会进行基础校验：

- 文件最大 2 MB
- 最多 10,000 个事件
- 坐标必须在 `0.0..1.0`
- 延迟、持续时间、循环次数和间隔必须在允许范围内
- 滑动事件必须包含合法终点

## 技术架构

项目采用 Kotlin + Android Views + MVVM 风格，核心控制逻辑在 Service 层。

```text
MainActivity / FloatWindowView
  -> HomeViewModel
  -> FloatWindowService
  -> RecordEngine / PlaybackEngine
  -> GestureEngine / ServiceManager
  -> AutoClickService.dispatchGesture()
```

主要模块：

- `MainActivity`：权限引导、脚本列表、导入导出和设置
- `FloatWindowService`：核心控制器，管理状态、引擎和悬浮窗
- `AutoClickService`：无障碍服务，执行系统手势
- `RecordEngine`：录制 Overlay、触摸捕获和触摸穿透
- `PlaybackEngine`：倒计时、循环、暂停、回放时序和指示器
- `GestureEngine`：坐标转换、人类化处理和手势串行等待
- `ScriptRepository`：Room 数据访问和 JSON 导入导出
- `HumanEmulator`：人类化回放参数和算法

## 环境要求

- Android Studio Hedgehog 或更新版本
- JDK 17
- Android SDK 34
- 真机 Android 7.0+，最低 API 24

模拟器可能无法完整代表 `dispatchGesture()`、悬浮窗权限和 OEM 后台限制，建议使用真机验证。

## 构建

Windows PowerShell：

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat lintDebug
.\gradlew.bat testDebugUnitTest
```

macOS/Linux：

```bash
./gradlew assembleDebug
./gradlew lintDebug
./gradlew testDebugUnitTest
```

Debug APK 输出位置：

```text
app/build/outputs/apk/debug/app-debug.apk
```

Release 构建：

```powershell
.\gradlew.bat assembleRelease
```

当前项目没有配置发布签名。生成可分发 Release APK 前需要自行配置签名。

## 测试状态

当前仓库尚未包含 `app/src/test` 或 `app/src/androidTest` 测试源码。

`testDebugUnitTest` 当前会显示 `NO-SOURCE`，表示没有可执行单元测试，不代表功能已经自动化覆盖。

建议后续优先补充：

- `ScriptRepository` JSON 解析和边界校验测试
- `HumanEmulator` 坐标、延迟和时长边界测试
- `PlaybackEngine` 状态转换测试
- `RecordEngine` 录制延迟和撤销逻辑测试

## 真机验证清单

修改录制、回放、权限或悬浮窗相关代码后，建议至少验证：

1. 悬浮窗能正常显示、拖动和记忆位置。
2. 录制点击、长按、滑动后脚本能保存。
3. 录制时下层应用实际收到操作。
4. 连续快速点击后录制 Overlay 能恢复触摸。
5. 回放期间长按和滑动不会被后续手势打断。
6. 倒计时可取消。
7. 播放中停止按钮首次暂停、再次停止。
8. 回放指示器位置与实际事件基本一致。
9. 导入非法 JSON 会被拒绝且不会写入数据库。
10. Android 13+ 通知权限和 Android 14+ 前台服务行为正常。

## 日志

日志通过 `AppLogger` 输出到 logcat 和文件。

文件路径：

```text
{filesDir}/logs/autoclicker.log
```

日志文件超过 5 MB 会自动轮转。

## 项目结构

```text
app/src/main/java/com/example/autoclicker/
├── App.kt
├── MainActivity.kt
├── data/
│   ├── db/
│   └── repository/
├── engine/
├── model/
├── service/
│   └── connection/
├── ui/
│   ├── floatwindow/
│   └── home/
└── util/
```

## 许可证

当前仓库未包含许可证文件。分发、商用或二次开发前请先补充明确的 License。
