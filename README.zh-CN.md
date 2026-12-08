# PowerVoice

[English](README.md) · [繁體中文](README.zh-TW.md)

PowerVoice 可设置一加 Ace 5 的实体电源键长按动作，默认打开 ChatGPT 语音。使用时请解锁手机，长按约半秒再松开。
要使用 Live，请在 ChatGPT 的「设置 → 语音 → 模型」选择 Live。

## Android 应用

在一加 Ace 5 安装本机构建的 PowerVoice APK。用已授权的 USB ADB 连接手机后，
运行 `./bin/power-voice --serial DEVICE_SERIAL app-connect`。打开 PowerVoice，点「安装并启用」。
在应用里可以切换和预览动作、调整长按时长和停用快捷动作。
外观支持跟随系统、浅色、深色，以及青柠、蓝色主题。
开启「边缘光效」后，按到长按门槛时光会从电源键一侧扩散，松手触发动作。首次开启需要允许显示在其他应用上层。
在「外观 → 预览边缘光效」可以单独查看效果。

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
./bin/power-voice --serial DEVICE_SERIAL action system-assistant
./bin/power-voice --serial DEVICE_SERIAL action app com.android.settings
./bin/power-voice --serial DEVICE_SERIAL action activity PACKAGE/.EXPORTED_ACTIVITY
./bin/power-voice --serial DEVICE_SERIAL action wifi-settings
./bin/power-voice --serial DEVICE_SERIAL preview
```

可切到 ColorOS 语音助手，不会更改 Android 默认助手。一次保存一个动作，立即生效，无需重启监听器。
应用功能须提供可从外部启动的 Activity，不支持私有页面或桌面快捷方式。Wi-Fi 预设只打开设置，不修改 Wi-Fi。
`preview` 不按电源键即可运行当前动作。它不验证物理按键或助手回答。

## 长按时长

默认 **350–2500 毫秒**，包含上下限。手机亮屏、解锁且长按期间未使用音量键时，松开电源键会触发。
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

需要 Python 3.9 或更新版本。给已安装 PowerVoice 的手机启用 LaunchAgent 后，Mac
会在登录时和本地时间每天 **00:00、12:00** 检查一次。睡眠期间错过的检查会在唤醒时合并补跑。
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
