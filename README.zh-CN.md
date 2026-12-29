# PowerVoice

[English](README.md) · [繁體中文](README.zh-TW.md)

PowerVoice 可设置一加 Ace 5 的实体电源键长按动作，默认打开 ChatGPT 语音。使用时请解锁手机，长按约半秒再松开。
要使用 Live，请在 ChatGPT 的「设置 → 语音 → 模型」选择 Live。

## Android 应用

用已授权的 USB ADB 连接一加 Ace 5，运行 `just redeploy` 构建并安装 PowerVoice。
已有 APK 时可用 `just reinstall` 原位重装。需要使用快捷动作时，在 PowerVoice 里开启电源键快捷动作。
在应用里可以切换和预览动作、调整长按时长和停用快捷动作。
外观支持跟随系统、浅色、深色，以及青柠、蓝色和琥珀主题。
开启「边缘光效」后，按到长按门槛时光会从电源键一侧扩散，松手触发动作。首次开启需要允许显示在其他应用上层。
长按时间可选 100、130、170、220 毫秒，也可手动输入。时间过短可能误触。预览光效会默认播放 1.42 秒的边缘光，不会启动动作。关闭系统动画时仅短暂显示静态提示。

滑动快捷栏可切换主操作，点选不会启动。快捷栏包含已安装的学习应用和最近四个应用。
「添加长按第二档」默认关闭。打开后，第一次亮边后松手执行主操作。
第二次亮边起至最长时限内松手只执行第二档。CLI 在序列号后可用
`long`、`long 850 gemini` 和 `long off` 查看、设置或移除第二档。

点极光、双星或棱镜即可预览并保存。三档速度分别为 0.92、1.42 和 1.98 秒，
强度独立可调。仅在动画期间优先请求 120 Hz，实际刷新率由系统决定。
设置同时应用于跨应用光效。

应用和 CLI 共用手机上的设置与监听服务。关闭应用后，监听继续运行。[构建与架构](docs/android.md)
主题和动效各有独立预览应用。[设计交接](docs/android.md#develop-the-theme-and-motion-independently)

## 命令行工具

在 macOS 或 Linux 装好 Android 平台工具和 NDK 29.0.14206865，并为这台手机授权 ADB。
用 `adb devices` 查序列号后，运行 `./bin/power-voice --serial 序列号 install`。
用同一入口的 `status` 查看状态，或用 `stop` 停止并恢复原厂唤醒设置。
启用期间会关闭 ColorOS 的电源键语音唤醒。系统仍会收到短按和电源键与音量键的组合。

## 选择动作

```sh
./bin/power-voice --serial DEVICE_SERIAL action
./bin/power-voice --serial DEVICE_SERIAL action chatgpt
./bin/power-voice --serial DEVICE_SERIAL action gemini
./bin/power-voice --serial DEVICE_SERIAL action google-voice
./bin/power-voice --serial DEVICE_SERIAL action camera
./bin/power-voice --serial DEVICE_SERIAL action media-toggle
./bin/power-voice --serial DEVICE_SERIAL action system-assistant
./bin/power-voice --serial DEVICE_SERIAL action app com.android.settings
./bin/power-voice --serial DEVICE_SERIAL action activity PACKAGE/.EXPORTED_ACTIVITY
./bin/power-voice --serial DEVICE_SERIAL action wifi-settings
./bin/power-voice --serial DEVICE_SERIAL preview
```

可切到 ColorOS 语音助手，不会更改 Android 默认助手。可保存一个主操作和一个第二档操作，立即生效，无需重启监听器。
应用功能须提供可从外部启动的 Activity，不支持私有页面或桌面快捷方式。Wi-Fi 预设只打开设置，不修改 Wi-Fi。
`preview` 不按电源键即可运行当前动作。它不验证物理按键或助手回答。

## 长按时长

默认 **280–2500 毫秒**，包含上下限。手机亮屏、解锁且长按期间未使用音量键时，松开电源键会触发。
上下限须为正整数毫秒，且下限不大于上限。
设置保存在手机上，下次按键时生效。

```sh
./bin/power-voice --serial DEVICE_SERIAL hold
./bin/power-voice --serial DEVICE_SERIAL hold 700 2200
./bin/power-voice --serial DEVICE_SERIAL hold reset
```

## 实测兼容性

已在 **OnePlus Ace 5**（ARM64）、**Android 17 · ColorOS 17.0.0.105** 和官方 ChatGPT Android 应用上验证。

## 恢复

手机内的守护进程会在监听器意外退出时重启它，并在连续失败后停下。
手机重启或系统关闭守护进程后，可用 `start` 恢复。授权的 ADB 会话可用时，
电脑端 `watch` 也能自动恢复已启用的服务。

### macOS 定时恢复

需要 Python 3.9 或更新版本。给已安装 PowerVoice 的手机启用 LaunchAgent 后，
登录时及 Mac 唤醒期间每两分钟读取本机 ADB 设备列表。新连接在首次检测时检查，正常连接满 15 分钟后在下一次检测时复查。未连接时不会向手机发命令。仅恢复已启用的监听和之前配对过的控制服务，尊重手动停用与断开。
恢复需要当时有已授权的 ADB 连接。

```sh
./bin/power-voice agent install --serial DEVICE_SERIAL
./bin/power-voice agent status
./bin/power-voice agent status --live
./bin/power-voice agent check
./bin/power-voice agent remove
```

`status` 输出 JSON，包括任务是否已加载、是否正在检查。定时和手动检查结果分别记录在
`lastCheck` 和 `lastManualCheck`。
定时任务平时处于空闲状态。加 `--live` 可读手机当前状态 `phoneNow`，用 `check` 可立即检查并等待结果。
主动 `stop` 后会保持停用。任务独立运行。再次执行 `agent install` 更新已安装的脚本，
`agent remove` 移除调度。

[监测接口](docs/monitoring.md) · [GPL-3.0-only](LICENSE)
