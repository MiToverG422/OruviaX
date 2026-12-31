<div align="center">

<img src="oruviax/src/main/res/mipmap-xxxhdpi/ic_launcher.webp" width="128" height="128" alt="OruviaX" />

# OruviaX

**[简体中文](README.md) · [繁體中文](README.zh-TW.md) · English**

### 🧩 More possibilities for ColorOS

OruviaX is a ColorOS optimization and extension toolbox powered by Root and Modern Xposed, giving you more freedom to customize your system and a smoother everyday experience

![Version](https://img.shields.io/badge/Version-17.0.0-877598?style=flat-square)
![ColorOS](https://img.shields.io/badge/ColorOS-17-AB9BBA?style=flat-square)
![Modern Xposed](https://img.shields.io/badge/Modern_Xposed-API_102-6B8EAD?style=flat-square)
[![Android](https://img.shields.io/badge/Android-15%2B-738B80?style=flat-square)](#compatibility)
[![License](https://img.shields.io/badge/License-AGPL--3.0-877598?style=flat-square)](oruviax/LICENSE)
[![Downloads](https://img.shields.io/github/downloads/MiToverG422/OruviaX/total?style=flat-square&label=Downloads&color=738B80)](https://github.com/MiToverG422/OruviaX/releases)

**[📥 Download](https://github.com/MiToverG422/OruviaX/releases) · [🐛 Report an issue](https://github.com/MiToverG422/OruviaX/issues) · [💬 Telegram chat](https://t.me/ONextBox_Chat)**

**[🚀 Release announcements](https://t.me/ONextBox) · [🧪 Test builds](https://t.me/ONextBox_CI)**

[📱 Compatibility](#compatibility) · [🔨 Building](#building) · [📚 References & credits](#credits)

</div>

---

> [!WARNING]
> Development and compatibility work are ongoing<br>
> System-level modifications may affect stability, and behavior may vary across devices, system versions, and regional builds<br>
> Back up important data first and enable only what you need instead of turning on every option at once

## 🌿 About the project

OruviaX is **a remake of ONextBox**, developed and maintained by **MiToverG422** as a personal project

The author decides which features to ship, designs the interface, adapts it to different system builds and tests it on real devices<br>
ChatGPT and Codex assist with coding, debugging and iteration

We welcome feedback on the experience and the code, especially reports with steps to reproduce an issue<br>
Contributions in code, translation and design are welcome too 💜

**OruviaX is ad-free, with free official downloads, activation and updates**<br>
Use the project links above and watch out for paid copies impersonating official builds

<a id="compatibility"></a>

## 📱 Compatibility & requirements

| Item | Details |
| --- | --- |
| 🎯 Supported system | **ColorOS 17** |
| 🌏 Primary region | Mainland China builds (CN) 🇨🇳 |
| 🌍 Device & regional differences | Users of different devices and regional builds are welcome to try the app and share feedback<br>Support depends on the device's system version, in-app guidance, and actual testing |
| 🔑 Permissions | First-time setup checks root access and the **Modern Xposed API 102** connection<br>Select the required scopes in your framework |
| 🧱 ABIs in the APK | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` |
| 📦 Minimum Android version | Android 15 (`minSdk 35`) |

We primarily test on the **OnePlus 16 (PYB110)**<br>
Please include the full system build and relevant system app versions when reporting compatibility issues

> [!NOTE]
> OruviaX is an independent third-party project with no affiliation to OPPO, OnePlus, realme, Nothing or Google

## 🛡️ Usage boundaries & privacy

OruviaX reads device and system information and checks root and framework status<br>
Appearance settings, layouts, search history and module preferences stay on the device<br>
Hide battery and chip serial numbers before sharing screenshots of the battery details page

- 🌐 OruviaX contacts GitHub to check for and download updates and load contributor avatars and the donor list<br>
  GitHub receives request metadata such as your IP address
- 🔄 Update checks at startup are off by default<br>
  Installing an update requires confirmation in the system installer
- 🤝 Only manage devices, SIMs / eSIMs, and accounts you own or are explicitly authorized to manage<br>
  Do not use the project for fraud, impersonation, or other unlawful activities

See **About → Agreements and references** in the app or read the [agreements and notices](oruviax/src/main/res/values/agreement.xml) in this repository

## 🐛 Feedback & contributions

Please include the following in your [issue report](https://github.com/MiToverG422/OruviaX/issues)

- 📱 Device model, full system version, and regional build
- 📦 OruviaX version / build number, interface style, and framework version
- 🧭 Reproduction steps, enabled options, expected behavior, and actual behavior
- 🎬 Relevant screenshots, screen recordings, or logs with sensitive information removed

**Before posting, remove phone numbers, accounts, QR codes, activation codes, EID / ICCID, tokens, notification content, and other sensitive information**

Pull requests are welcome<br>
For system changes, describe the affected versions and processes and how you tested them<br>
For UI changes, check all three styles, light and dark modes and [the supported languages](oruviax/src/main/res/xml/locales_config.xml) 🌱

<a id="building"></a>

## 🔨 Building from source

### 🧑‍💻 Development environment

| Environment | Current configuration |
| --- | --- |
| JDK | **21** |
| Android SDK | `compileSdk 37.2` · `targetSdk 37` · `minSdk 35` |
| Gradle Wrapper | **9.9.3** |
| Android Gradle Plugin | **9.5.3** |
| Kotlin | **2.5.0** |
| UI | Jetpack Compose · COUI-OPEN 17 · Material 3 Expressive |
| Hook framework | YukiHookAPI **1.5.2** + libxposed **102.0.0** |

Refer to the [version catalog](gradle/libs.versions.toml), [app build configuration](oruviax/build.gradle.kts), and [Gradle Wrapper](gradle/wrapper/gradle-wrapper.properties) for the authoritative configuration

The fourth part of the version number comes from the Git commit count<br>
Clone the repository with its complete history<br>
Open the root directory in Android Studio, install Android SDK 37.2 and sync Gradle<br>
The first build downloads dependencies

```bash
git clone https://github.com/MiToverG422/OruviaX.git
cd OruviaX
```

**Windows / PowerShell**

```powershell
# Everyday debugging
.\gradlew.bat :oruviax:assembleDebug

# Optimized local build for a more representative performance experience
.\gradlew.bat :oruviax:assembleDebugSlim

# Release build with signing configured
.\gradlew.bat :oruviax:assembleRelease
```

**Linux / macOS**

```bash
chmod +x gradlew
./gradlew :oruviax:assembleDebugSlim
```

| Build type | Purpose | Default APK output |
| --- | --- | --- |
| `debug` | Local debugging and troubleshooting | `oruviax/build/outputs/apk/debug/oruviax-debug.apk` |
| `debugSlim` | Optimized on-device testing with code and resource shrinking and debugging disabled | `oruviax/build/outputs/apk/debugSlim/oruviax-debugSlim.apk` |
| `release` | Optimized builds and release validation | `oruviax/build/outputs/apk/release/oruviax-release.apk` |

Use `debugSlim` for everyday device testing<br>
For a signed release, supply the following Gradle properties, environment variables with the same names, or entries in the Git-ignored `signing.properties` file at the repository root

- `ORUVIAX_RELEASE_STORE_FILE`
- `ORUVIAX_RELEASE_STORE_PASSWORD`
- `ORUVIAX_RELEASE_KEY_ALIAS`
- `ORUVIAX_RELEASE_KEY_PASSWORD`

Before submitting a change, run `.\gradlew.bat :oruviax:testDebugSlimUnitTest :oruviax:lintDebug`<br>
Use `./gradlew` on Linux and macOS

[COUI-OPEN 17](coui-open-17/README.md) and [ui-foundation](ui-foundation) ship with the source<br>
Run `:oruviax:verifyCouiOpen17` to check the UI dependencies

The [Build and Release workflows](.github/workflows) correspond to the CI, Pre-Release and Release channels in the app<br>
CI uses `oruviax-ci-latest`<br>
Stable releases use `oruviax-v<version>` and pre-releases use `oruviax-pre-v<version>`

<a id="credits"></a>

## 📚 References, sources & credits

Thank you to the authors and contributors of the following UI frameworks, feature reference projects, and libraries 💜

### 💜 Inspiration & beginnings

Special thanks to [LuckyTool](https://github.com/luckyzyx/LuckyTool) and [OShin](https://github.com/suqi8/OShin), and to their authors and contributors<br>
They sparked my exploration of ColorOS customization and extensions, and inspired many ideas for OruviaX's features and user experience<br>
From early curiosity to hands-on development, these projects showed me more possibilities for the system experience and encouraged me to gradually build a toolbox of my own<br>
Thank you for sharing your work and putting so much into it 🌱

### 🎨 UI & interaction frameworks

| Project | Author · License |
| --- | --- |
| [COUI-OPEN 17](coui-open-17) | [MiToverG422](https://github.com/MiToverG422) · AGPL-3.0 |
| [Jetpack Compose / Material 3](https://developer.android.com/develop/ui/compose) | Google and AndroidX contributors · Apache-2.0 |
| [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) | Kyant0 and contributors · Apache-2.0 |
| [Shapes](https://github.com/Kyant0/Shapes) | Kyant0 and contributors · Apache-2.0 |

### 🧩 Feature and resource credits

| Project | Author · License |
| --- | --- |
| [LuckyTool](https://github.com/luckyzyx/LuckyTool) | luckyzyx · GPL-3.0 |
| [Material Color Utilities](https://github.com/material-foundation/material-color-utilities) | Google · Apache-2.0 |
| [Tyme4j](https://github.com/6tail/tyme4j) | 6tail · MIT |
| [Twemoji](https://github.com/discord/twemoji) | © Twitter, Inc. · CC BY 4.0 |
| [Material Icons Rounded](https://developer.android.com/reference/kotlin/androidx/compose/material/icons/Icons.Rounded) | Google · Apache-2.0 |

### 📦 Libraries & runtime components

| Project | Author · License |
| --- | --- |
| [AndroidX](https://developer.android.com/jetpack/androidx) | Google and contributors · Apache-2.0 |
| [Kotlin](https://github.com/JetBrains/kotlin) | JetBrains and contributors · Apache-2.0 |
| [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) | JetBrains and contributors · Apache-2.0 |
| [YukiHookAPI](https://github.com/HighCapable/YukiHook) | HighCapable · Apache-2.0 |
| [libxposed API](https://github.com/libxposed/api) | libxposed contributors · Apache-2.0 |
| [libxposed service](https://github.com/libxposed/service) | libxposed contributors · Apache-2.0 |
| [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | JetBrains · Apache-2.0 |
| [DexKit](https://github.com/LuckyPray/DexKit) | LuckyPray · LGPL-3.0 |
| [AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) | LSPosed contributors · Apache-2.0 |

See the [version catalog](gradle/libs.versions.toml) for dependency versions and the [in-app references](oruviax/src/main/java/com/mi/oruviax/ui/ProjectReferences.kt) for the full list of credits

## 📜 Open-source license

OruviaX’s own code is licensed under the **GNU AGPL v3** with the full terms available in [LICENSE](oruviax/LICENSE)

[COUI-OPEN 17](coui-open-17/README.md) is OruviaX’s standalone UI component library, and its own code is also licensed under the **GNU AGPL v3**

The shared color engine uses Google’s [Material Color Utilities](ui-foundation/src/main/assets/third_party/material-color-utilities/UPSTREAM.txt), distributed under the [Apache License 2.0](ui-foundation/src/main/assets/third_party/material-color-utilities/LICENSE)

Third-party code and assets retain their own licenses and copyright notices

If you believe any code, assets, or other content in the project infringes your rights, please contact the author through [GitHub Issues](https://github.com/MiToverG422/OruviaX/issues) or [Telegram](https://t.me/ONextBox_Chat), identifying the content and providing information about your rights to it<br>
Once verified, we will promptly remove or replace the content, or make the necessary corrections<br>
Thank you for your understanding and for bringing it to our attention 🤝

When redistributing, retain the required attribution, copyright notices, license texts and modification notices, and provide corresponding source code as required by the applicable licenses

The warranty provisions in the license apply

---

<div align="center">

**🧩 A little more freedom for your system, a little more care for your experience**

If OruviaX helps you, consider leaving a ⭐ or sharing thoughtful, clear feedback to help it improve

### ⭐ Star History

<a href="https://www.star-history.com/?repos=MiToverG422%2FOruviaX&amp;type=date&amp;legend=top-left">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;theme=dark&amp;legend=top-left" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;legend=top-left" />
    <img alt="OruviaX Star History" src="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;legend=top-left" width="720" />
  </picture>
</a>

</div>
