# PowerVoice

[English](README.md) · [繁體中文](README.zh-TW.md)

在国行一加 Ace 5 上，解锁后长按电源键约一秒再松开，即可打开 ChatGPT 语音。
要使用 Live，请在 ChatGPT 的「设置 → 语音 → 模型」选择 Live。

在 macOS 或 Linux 装好 Android 平台工具和 NDK 29.0.14206865，并为这台手机授权 ADB。
用 `adb devices` 查序列号后，运行 `./bin/power-voice --serial 序列号 install`。
用同一入口的 `status` 查看状态，或用 `stop` 停止并恢复原厂唤醒设置。

手机内的守护进程会在监听器意外退出时重启它，并在连续失败后停下。
手机重启或系统关闭守护进程后，可用 `start` 恢复。授权的 ADB 会话可用时，
电脑端 `watch` 也能自动恢复已启用的服务。

[监测接口](docs/monitoring.md) · [GPL-3.0-only](LICENSE)
