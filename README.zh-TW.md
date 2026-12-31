<div align="center">

<img src="oruviax/src/main/res/mipmap-xxxhdpi/ic_launcher.webp" width="128" height="128" alt="OruviaX" />

# OruviaX

**[简体中文](README.md) · 繁體中文 · [English](README.en.md)**

### 🧩 讓 ColorOS，多一點可能

OruviaX 是一款基於 Root 與 Modern Xposed 的 ColorOS 系統最佳化與擴充工具箱，讓系統自訂更自由，讓日常體驗更順手

![Version](https://img.shields.io/badge/Version-17.0.0-877598?style=flat-square)
![ColorOS](https://img.shields.io/badge/ColorOS-17-AB9BBA?style=flat-square)
![Modern Xposed](https://img.shields.io/badge/Modern_Xposed-API_102-6B8EAD?style=flat-square)
[![Android](https://img.shields.io/badge/Android-15%2B-738B80?style=flat-square)](#compatibility)
[![License](https://img.shields.io/badge/License-AGPL--3.0-877598?style=flat-square)](oruviax/LICENSE)
[![Downloads](https://img.shields.io/github/downloads/MiToverG422/OruviaX/total?style=flat-square&label=Downloads&color=738B80)](https://github.com/MiToverG422/OruviaX/releases)

**[📥 下載](https://github.com/MiToverG422/OruviaX/releases) · [🐛 問題回報](https://github.com/MiToverG422/OruviaX/issues) · [💬 交流群組](https://t.me/ONextBox_Chat)**

**[🚀 發布與公告](https://t.me/ONextBox) · [🧪 測試頻道](https://t.me/ONextBox_CI)**

[📱 相容性](#compatibility) · [🔨 建置](#building) · [📚 引用與致謝](#credits)

</div>

---

> [!WARNING]
> 專案仍在持續開發與適配中，系統層級修改可能影響穩定性，不同機型、系統版本和地區版本的表現也可能不同<br>
> 請先備份重要資料，再依需求開啟功能，不建議一次開啟所有選項

## 🌿 關於專案

OruviaX 是由 **MiToverG422** 主導開發與維護的個人專案，也是 **ONextBox 的重製版**

專案方向、功能取捨、介面設計、系統適配與實機驗證均由作者負責<br>
ChatGPT / Codex 參與了部分程式碼撰寫、問題分析和迭代

歡迎根據使用體驗和程式碼品質提出具體建議，也歡迎附有重現步驟的回報、程式碼、翻譯與設計貢獻 💜

**官方版本免費、無廣告，啟用和更新均無需付費**<br>
請認明專案連結，提防冒充官方的收費版本

<a id="compatibility"></a>

## 📱 相容性與執行需求

| 項目 | 說明 |
| --- | --- |
| 🎯 支援系統 | **ColorOS 17** |
| 🌏 主要適配地區 | 中國大陸版（CN）🇨🇳 |
| 🌍 機型與地區差異 | 歡迎不同機型與地區版本的使用者體驗並回報，具體支援情況以裝置系統版本、App 內提示與實際測試為準 |
| 🔑 權限 | 首次啟用需通過 Root 和 **Modern Xposed API 102** 連線檢查，請在框架中勾選所需作用域 |
| 🧱 APK 內含架構 | `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64` |
| 📦 安裝下限 | Android 15 (`minSdk 35`) |

目前主要使用 **OnePlus 16（PYB110）** 進行實機測試，回報相容性問題時請附上完整的系統版本與相關系統應用程式版本

> [!NOTE]
> OruviaX 是獨立的第三方專案，與 OPPO、OnePlus、realme、Nothing 和 Google 均無隸屬關係

## 🛡️ 使用界線與隱私

OruviaX 會讀取裝置和系統資訊，以及 Root 與框架狀態<br>
外觀、佈局、搜尋記錄和模組設定儲存在本機<br>
電池詳細資料可能包含電池及晶片序號，分享螢幕截圖前請先遮蔽

- 🌐 檢查或下載更新、載入貢獻者頭像和捐贈名單時，應用程式會存取 GitHub，服務方可收到 IP 位址等請求資訊
- 🔄 啟動時檢查更新預設關閉，安裝更新需經系統確認
- 🤝 僅管理自己擁有或已獲明確授權的裝置、SIM / eSIM 與帳戶，請勿用於詐欺、身分冒用或其他違法行為

完整說明見應用程式內的「關於 → 協議與引用內容」及儲存庫內的[協議與聲明](oruviax/src/main/res/values-zh-rTW/agreement.xml)

## 🐛 回報與參與

遇到問題時，請在 [Issues](https://github.com/MiToverG422/OruviaX/issues) 中附上以下資訊

- 📱 裝置型號、完整系統版本與地區版本
- 📦 OruviaX 版本 / 建置編號、使用的介面風格，以及框架版本
- 🧭 重現步驟、開啟了哪些選項、預期結果和實際結果
- 🎬 必要的螢幕截圖、螢幕錄影或已移除敏感資訊的記錄

**提交前請移除電話號碼、帳戶、QR 碼、啟用碼、EID / ICCID、權杖以及通知內文等敏感資訊**

歡迎提交 Pull Request<br>
系統功能變更請說明適用版本、目標程序和驗證方法<br>
介面修改請兼顧三套介面、淺色與深色模式和[多語言](oruviax/src/main/res/xml/locales_config.xml) 🌱

<a id="building"></a>

## 🔨 從原始碼建置

### 🧑‍💻 開發環境

| 環境 | 目前設定 |
| --- | --- |
| JDK | **21** |
| Android SDK | `compileSdk 37.2` · `targetSdk 37` · `minSdk 35` |
| Gradle Wrapper | **9.9.3** |
| Android Gradle Plugin | **9.5.3** |
| Kotlin | **2.5.0** |
| 介面 | Jetpack Compose · COUI-OPEN 17 · Material 3 Expressive |
| Hook 框架 | YukiHookAPI **1.5.2** + libxposed **102.0.0** |

以 [版本目錄](gradle/libs.versions.toml)、[App 建置設定](oruviax/build.gradle.kts) 和 [Gradle Wrapper](gradle/wrapper/gradle-wrapper.properties) 為準

建置版本號的第四段取自 Git 提交數<br>
請完整複製儲存庫，用 Android Studio 開啟根目錄，安裝 Android SDK 37.2 並完成 Gradle 同步<br>
首次建置需要連線下載相依套件

```bash
git clone https://github.com/MiToverG422/OruviaX.git
cd OruviaX
```

**Windows / PowerShell**

```powershell
# 日常偵錯
.\gradlew.bat :oruviax:assembleDebug

# 更接近日常使用效能的本機最佳化建置
.\gradlew.bat :oruviax:assembleDebugSlim

# 正式發布，需先設定簽章
.\gradlew.bat :oruviax:assembleRelease
```

**Linux / macOS**

```bash
chmod +x gradlew
./gradlew :oruviax:assembleDebugSlim
```

| 建置類型 | 用途 | 預設 APK 輸出 |
| --- | --- | --- |
| `debug` | 本機偵錯與問題排查 | `oruviax/build/outputs/apk/debug/oruviax-debug.apk` |
| `debugSlim` | 啟用程式碼壓縮、資源縮減，關閉可偵錯旗標，用於本機實機體驗測試 | `oruviax/build/outputs/apk/debugSlim/oruviax-debugSlim.apk` |
| `release` | 最佳化建置與發布驗證 | `oruviax/build/outputs/apk/release/oruviax-release.apk` |

日常實機測試建議使用 `debugSlim`<br>
正式建置使用以下四項簽章設定，可透過 Gradle 屬性、同名環境變數或 Git 忽略的根目錄 `signing.properties` 提供

- `ORUVIAX_RELEASE_STORE_FILE`
- `ORUVIAX_RELEASE_STORE_PASSWORD`
- `ORUVIAX_RELEASE_KEY_ALIAS`
- `ORUVIAX_RELEASE_KEY_PASSWORD`

提交前執行 `.\gradlew.bat :oruviax:testDebugSlimUnitTest :oruviax:lintDebug`，Linux / macOS 使用 `./gradlew`

[COUI-OPEN 17](coui-open-17/README.md) 與 [ui-foundation](ui-foundation) 隨原始碼提供，執行 `:oruviax:verifyCouiOpen17` 可檢查元件相依性

GitHub Actions 的 [Build 和 Release 工作流程](.github/workflows) 對應應用程式內的 CI、Pre-Release 與 Release 更新渠道<br>
CI 使用 `oruviax-ci-latest`，正式版與預發行版的標籤分別為 `oruviax-v<版本號>` 與 `oruviax-pre-v<版本號>`

<a id="credits"></a>

## 📚 引用、來源與致謝

感謝以下 UI 框架、功能參考專案與基礎函式庫的作者及貢獻者 💜

### 💜 啟蒙與靈感

特別感謝 [LuckyTool](https://github.com/luckyzyx/LuckyTool) 與 [OShin](https://github.com/suqi8/OShin)，以及兩者的作者和貢獻者<br>
它們是我探索 ColorOS 系統自訂與擴充的啟蒙，也為 OruviaX 的功能構思與體驗設計帶來了許多靈感<br>
從最初的興趣到動手實踐，這些專案讓我看見了系統體驗的更多可能，也鼓勵我逐步做出自己的工具箱<br>
感謝你們的分享與投入 🌱

### 🎨 UI 框架與互動框架

| 專案 | 作者 · 授權條款 |
| --- | --- |
| [COUI-OPEN 17](coui-open-17) | [MiToverG422](https://github.com/MiToverG422) · AGPL-3.0 |
| [Jetpack Compose / Material 3](https://developer.android.com/develop/ui/compose) | Google、AndroidX 貢獻者 · Apache-2.0 |
| [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) | Kyant0 及貢獻者 · Apache-2.0 |
| [Shapes](https://github.com/Kyant0/Shapes) | Kyant0 及貢獻者 · Apache-2.0 |

### 🧩 功能與資源引用

| 專案 | 作者 · 授權條款 |
| --- | --- |
| [LuckyTool](https://github.com/luckyzyx/LuckyTool) | luckyzyx · GPL-3.0 |
| [Material Color Utilities](https://github.com/material-foundation/material-color-utilities) | Google · Apache-2.0 |
| [Tyme4j](https://github.com/6tail/tyme4j) | 6tail · MIT |
| [Twemoji](https://github.com/discord/twemoji) | © Twitter, Inc. · CC BY 4.0 |
| [Material Icons Rounded](https://developer.android.com/reference/kotlin/androidx/compose/material/icons/Icons.Rounded) | Google · Apache-2.0 |

### 📦 基礎函式庫與執行元件

| 專案 | 作者 · 授權條款 |
| --- | --- |
| [AndroidX](https://developer.android.com/jetpack/androidx) | Google 及貢獻者 · Apache-2.0 |
| [Kotlin](https://github.com/JetBrains/kotlin) | JetBrains 及貢獻者 · Apache-2.0 |
| [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) | JetBrains 及貢獻者 · Apache-2.0 |
| [YukiHookAPI](https://github.com/HighCapable/YukiHook) | HighCapable · Apache-2.0 |
| [libxposed API](https://github.com/libxposed/api) | libxposed 貢獻者 · Apache-2.0 |
| [libxposed service](https://github.com/libxposed/service) | libxposed 貢獻者 · Apache-2.0 |
| [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | JetBrains · Apache-2.0 |
| [DexKit](https://github.com/LuckyPray/DexKit) | LuckyPray · LGPL-3.0 |
| [AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) | LSPosed 貢獻者 · Apache-2.0 |

相依套件版本見[版本目錄](gradle/libs.versions.toml)，完整引用清單見[應用程式內的引用頁面](oruviax/src/main/java/com/mi/oruviax/ui/ProjectReferences.kt)

## 📜 開源授權

OruviaX 的自有程式碼採用 **GNU AGPL v3**，完整條款見 [LICENSE](oruviax/LICENSE)

[COUI-OPEN 17](coui-open-17/README.md) 是 OruviaX 的獨立介面元件庫，其自有程式碼同樣採用 **GNU AGPL v3**

共用配色引擎使用 Google 的 [Material Color Utilities](ui-foundation/src/main/assets/third_party/material-color-utilities/UPSTREAM.txt)，依 [Apache 2.0](ui-foundation/src/main/assets/third_party/material-color-utilities/LICENSE) 授權散布

第三方程式碼與素材保留各自的授權及著作權聲明

如發現專案中的程式碼、素材或其他內容涉嫌侵犯您的合法權益，請透過 [GitHub Issues](https://github.com/MiToverG422/OruviaX/issues) 或 [Telegram](https://t.me/ONextBox_Chat) 聯絡作者，並提供相關內容的位置及權利歸屬說明<br>
核實後，我們將及時刪除、替換相關內容或作出必要修正<br>
感謝您的理解與提醒 🤝

再次散布時，請遵循適用的授權條款，保留所需的署名、著作權聲明、授權文字及修改說明，並依授權條款要求提供對應原始碼

專案依授權條款提供，具體擔保條款見授權全文

---

<div align="center">

**🧩 為系統留一點自由，為體驗添一點細節**

如果 OruviaX 對你有幫助，歡迎留下一顆 ⭐，或用一份認真、清楚的回報幫助它變得更好

### ⭐ Star 成長趨勢

<a href="https://www.star-history.com/?repos=MiToverG422%2FOruviaX&amp;type=date&amp;legend=top-left">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;theme=dark&amp;legend=top-left" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;legend=top-left" />
    <img alt="OruviaX Star 成長趨勢" src="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;legend=top-left" width="720" />
  </picture>
</a>

</div>
