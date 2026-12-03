# PowerVoice

[English](README.md) · [繁體中文](README.zh-TW.md)

PowerVoice 用实体电源键打开 ChatGPT 语音。使用默认设置时，解锁手机后长按约一秒再松开。
要使用 Live，请在 ChatGPT 的「设置 → 语音 → 模型」选择 Live。

在 macOS 或 Linux 装好 Android 平台工具和 NDK 29.0.14206865，并为这台手机授权 ADB。
用 `adb devices` 查序列号后，运行 `./bin/power-voice --serial 序列号 install`。
用同一入口的 `status` 查看状态，或用 `stop` 停止并恢复原厂唤醒设置。

## 长按时长

默认 **500–2500 毫秒**，包含上下限，松开时触发。上下限须为正整数毫秒，且下限不大于上限。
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
