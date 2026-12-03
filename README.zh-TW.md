# PowerVoice

[English](README.md) · [简体中文](README.zh-CN.md)

PowerVoice 用實體電源鍵開啟 ChatGPT 語音。使用預設設定時，解鎖手機後長按約一秒再鬆開。
要使用 Live，請在 ChatGPT 的「設定 → 語音 → 模型」選擇 Live。

在 macOS 或 Linux 安裝 Android 平台工具和 NDK 29.0.14206865，並為這台手機授權 ADB。
透過 `adb devices` 查詢序號，再執行 `./bin/power-voice --serial 序號 install`。
使用同一入口的 `status` 查看狀態，或用 `stop` 停止並還原原廠喚醒設定。

## 長按時間

預設 **500–2500 毫秒**，包含上下限，鬆開時觸發。上下限須為正整數毫秒，且下限不大於上限。
設定儲存在手機上，下次按鍵時生效。

```sh
./bin/power-voice --serial DEVICE_SERIAL hold
./bin/power-voice --serial DEVICE_SERIAL hold 700 2200
./bin/power-voice --serial DEVICE_SERIAL hold reset
```

## 實測相容性

已在 **OnePlus Ace 5**（ARM64）、**Android 17 · ColorOS 17.0.0.105** 和官方 ChatGPT Android 應用程式上驗證。

## 恢復

手機端的監護程序會在監聽器意外結束時重新啟動它，並在連續失敗後停止重試。
手機重新開機或系統關閉監護程序後，可用 `start` 恢復。已授權的 ADB 連線可用時，
電腦端的 `watch` 也能自動復原已啟用的服務。

### macOS 定時復原

需要 Python 3.9 或更新版本。為已安裝 PowerVoice 的手機啟用 LaunchAgent 後，Mac
會在登入時和本地時間每天 **00:00、12:00** 檢查一次。睡眠期間錯過的檢查會在喚醒時合併補跑。
復原需要當時有已授權的 ADB 連線。

```sh
./bin/power-voice agent install --serial DEVICE_SERIAL
./bin/power-voice agent status
./bin/power-voice agent status --live
./bin/power-voice agent check
./bin/power-voice agent remove
```

`status` 輸出 JSON，包括工作是否已載入、是否正在檢查。定時和手動檢查結果分別記錄在
`lastCheck` 和 `lastManualCheck`。
定時工作平時處於閒置狀態。加 `--live` 可讀取手機目前狀態 `phoneNow`，用 `check` 可立即檢查並等候結果。
主動 `stop` 後會保持停用。工作獨立執行。再次執行 `agent install` 更新已安裝的腳本，
`agent remove` 移除排程。

[監測介面](docs/monitoring.md) · [GPL-3.0-only](LICENSE)
