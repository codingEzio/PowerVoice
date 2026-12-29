# PowerVoice

[English](README.md) · [简体中文](README.zh-CN.md)

PowerVoice 可設定 OnePlus Ace 5 的實體電源鍵長按動作，預設開啟 ChatGPT 語音。使用時請解鎖手機，長按約半秒再鬆開。
要使用 Live，請在 ChatGPT 的「設定 → 語音 → 模型」選擇 Live。

## Android 應用程式

用已授權的 USB ADB 連接一加 Ace 5，執行 `just redeploy` 建置並安裝 PowerVoice。
已有 APK 時可用 `just reinstall` 原位重裝。需要使用捷徑時，在 PowerVoice 裡開啟電源鍵捷徑。
在應用程式內可以切換及預覽動作、調整長按時間和停用捷徑。
外觀支援跟隨系統、淺色、深色，以及萊姆、藍色和琥珀主題。
開啟「邊緣光效」後，按到長按門檻時光會從電源鍵一側擴散，放開觸發動作。首次開啟需要允許顯示在其他應用程式上層。
長按時間可選 100、130、170、220 毫秒，也可手動輸入。時間過短可能誤觸。預覽光效會預設播放 1.42 秒的邊緣光，不會啟動動作。關閉系統動畫時僅短暫顯示靜態提示。

滑動快捷列可切換主要動作，點選不會啟動。快捷列包含已安裝的學習應用程式和最近四個應用程式。
「加入長按第二段」預設關閉。開啟後，第一次亮邊後放開執行主要動作。
第二次亮邊起至最長時限內放開只執行第二段。CLI 在序號後可用
`long`、`long 850 gemini` 和 `long off` 查看、設定或移除第二段。

點選極光、雙星或稜鏡即可預覽並儲存。三段速度分別為 0.92、1.42 和 1.98 秒，
強度獨立可調。僅在動畫期間優先請求 120 Hz，實際更新率由系統決定。
設定同時套用至跨應用程式光效。

應用程式和 CLI 共用手機上的設定與監聽服務。關閉應用程式後，監聽會繼續執行。[建置與架構](docs/android.md)
主題和動效各有獨立預覽應用程式。[設計交接](docs/android.md#develop-the-theme-and-motion-independently)

## 命令列工具

在 macOS 或 Linux 安裝 Android 平台工具和 NDK 29.0.14206865，並為這台手機授權 ADB。
透過 `adb devices` 查詢序號，再執行 `./bin/power-voice --serial 序號 install`。
使用同一入口的 `status` 查看狀態，或用 `stop` 停止並還原原廠喚醒設定。
啟用期間會關閉 ColorOS 的電源鍵語音喚醒。系統仍會收到短按與電源鍵加音量鍵的組合。

## 選擇動作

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

可切換到 ColorOS 語音助理，不會更改 Android 預設助理。可儲存一個主要動作和一個第二段動作，立即生效，不必重啟監聽程式。
應用程式功能須提供可從外部啟動的 Activity，不支援私有畫面或主畫面捷徑。Wi-Fi 預設只開啟設定，不修改 Wi-Fi。
`preview` 不必按電源鍵即可執行目前動作。它不驗證實體按鍵或助理回覆。

## 長按時間

預設 **280–2500 毫秒**，包含上下限。手機亮屏、解鎖且長按期間未使用音量鍵時，鬆開電源鍵會觸發。
上下限須為正整數毫秒，且下限不大於上限。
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

需要 Python 3.9 或更新版本。為已安裝 PowerVoice 的手機啟用 LaunchAgent 後，
登入時及 Mac 清醒期間每兩分鐘讀取本機 ADB 裝置列表。新連線在首次偵測時檢查，正常連線滿 15 分鐘後在下一次偵測時複查。未連線時不會向手機發指令。只恢復已啟用的監聽和之前配對過的控制服務，尊重手動停用與斷開。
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
