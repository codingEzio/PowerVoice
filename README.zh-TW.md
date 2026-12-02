# PowerVoice

[English](README.md) · [简体中文](README.zh-CN.md)

在中國版一加 Ace 5 上，解鎖後長按電源鍵約一秒再鬆開，即可開啟 ChatGPT 語音。
要使用 Live，請在 ChatGPT 的「設定 → 語音 → 模型」選擇 Live。

在 macOS 或 Linux 安裝 Android 平台工具和 NDK 29.0.14206865，並為這台手機授權 ADB。
透過 `adb devices` 查詢序號，再執行 `./bin/power-voice --serial 序號 install`。
使用同一入口的 `status` 查看狀態，或用 `stop` 停止並還原原廠喚醒設定。

手機端的監護程序會在監聽器意外結束時重新啟動它，並在連續失敗後停止重試。
手機重新開機或系統關閉監護程序後，可用 `start` 恢復。已授權的 ADB 連線可用時，
電腦端的 `watch` 也能自動復原已啟用的服務。

[監測介面](docs/monitoring.md) · [GPL-3.0-only](LICENSE)
