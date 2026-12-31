<div align="center">

<img src="oruviax/src/main/res/mipmap-xxxhdpi/ic_launcher.webp" width="128" height="128" alt="OruviaX" />

# OruviaX

**简体中文 · [繁體中文](README.zh-TW.md) · [English](README.en.md)**

### 🧩 让 ColorOS，多一点可能

OruviaX 是一款基于 Root 与 Modern Xposed 的 ColorOS 系统优化与扩展工具箱，让系统定制更自由，让日常体验更顺手

![Version](https://img.shields.io/badge/Version-17.0.0-877598?style=flat-square)
![ColorOS](https://img.shields.io/badge/ColorOS-17-AB9BBA?style=flat-square)
![Modern Xposed](https://img.shields.io/badge/Modern_Xposed-API_102-6B8EAD?style=flat-square)
[![Android](https://img.shields.io/badge/Android-15%2B-738B80?style=flat-square)](#compatibility)
[![License](https://img.shields.io/badge/License-AGPL--3.0-877598?style=flat-square)](oruviax/LICENSE)
[![Downloads](https://img.shields.io/github/downloads/MiToverG422/OruviaX/total?style=flat-square&label=Downloads&color=738B80)](https://github.com/MiToverG422/OruviaX/releases)

**[📥 下载](https://github.com/MiToverG422/OruviaX/releases) · [🐛 问题反馈](https://github.com/MiToverG422/OruviaX/issues) · [💬 交流群](https://t.me/ONextBox_Chat)**

**[🚀 发布与公告](https://t.me/ONextBox) · [🧪 测试频道](https://t.me/ONextBox_CI)**

[📱 兼容性](#compatibility) · [🔨 构建](#building) · [📚 引用与致谢](#credits)

</div>

---

> [!WARNING]
> 项目仍在持续开发与适配中，系统级修改可能影响稳定性，不同机型、系统版本和区域版本的表现也可能不同<br>
> 请先备份重要数据，再按需开启功能，不建议一次性打开所有选项

## 🌿 关于项目

OruviaX 是由 **MiToverG422** 主导开发与维护的个人项目，也是 **ONextBox 的重制版**

项目方向、功能取舍、界面设计、系统适配与实机验证均由作者负责<br>
ChatGPT / Codex 参与了部分代码编写、问题分析和迭代

欢迎根据使用体验和代码质量提出具体建议，也欢迎附有复现步骤的反馈、代码、翻译与设计贡献 💜

**官方版本免费、无广告，激活和更新均无需付费**<br>
请认准项目链接，警惕冒充官方的收费版本

<a id="compatibility"></a>

## 📱 兼容性与运行要求

| 项目 | 说明 |
| --- | --- |
| 🎯 支持系统 | **ColorOS 17** |
| 🌏 主要适配地区 | 中国大陆版（CN）🇨🇳 |
| 🌍 机型与地区差异 | 欢迎不同机型与地区版本的用户体验并反馈，具体支持情况以设备系统版本、App 内提示与实际测试为准 |
| 🔑 权限 | 首次激活需通过 Root 和 **Modern Xposed API 102** 连接检查，请在框架中勾选所需作用域 |
| 🧱 APK 内含架构 | `arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64` |
| 📦 安装下限 | Android 15 (`minSdk 35`) |

目前主要使用 **一加 16（PYB110）** 进行真机测试，提交兼容性反馈时请附上完整的系统版本与相关系统应用版本

> [!NOTE]
> OruviaX 是独立的第三方项目，与 OPPO、OnePlus、realme、Nothing 和 Google 均无隶属关系

## 🛡️ 使用边界与隐私

OruviaX 会读取设备和系统信息，以及 Root 与框架状态<br>
外观、布局、搜索记录和模块配置保存在本机<br>
电池详情可能包含电池及芯片序列号，分享截图前请先遮挡

- 🌐 检查或下载更新、加载贡献者头像和捐赠名单时，应用会访问 GitHub，服务方可收到 IP 地址等请求信息
- 🔄 启动时检查更新默认关闭，安装更新需经系统确认
- 🤝 仅管理自己拥有或已获得明确授权的设备、SIM / eSIM 与账户，请勿用于欺诈、身份冒用或其他违法行为

完整说明见应用内「关于 → 协议与引用内容」及仓库内的[协议与声明](oruviax/src/main/res/values-zh-rCN/agreement.xml)

## 🐛 反馈与参与

发现问题时，请在 [Issues](https://github.com/MiToverG422/OruviaX/issues) 中附上以下信息

- 📱 设备型号、完整系统版本与区域版本
- 📦 OruviaX 版本 / 构建号、使用的界面风格，以及框架版本
- 🧭 复现步骤、开启了哪些选项、预期结果和实际结果
- 🎬 必要的截图、录屏或经过脱敏的日志

**提交前请移除手机号、账户、二维码、激活码、EID / ICCID、令牌以及通知正文等敏感信息**

欢迎提交 Pull Request<br>
系统功能变更请说明适用版本、目标进程和验证方法<br>
界面修改请兼顾三套界面、浅色与深色模式和[多语言](oruviax/src/main/res/xml/locales_config.xml) 🌱

<a id="building"></a>

## 🔨 从源码构建

### 🧑‍💻 开发环境

| 环境 | 当前配置 |
| --- | --- |
| JDK | **21** |
| Android SDK | `compileSdk 37.2` · `targetSdk 37` · `minSdk 35` |
| Gradle Wrapper | **9.9.3** |
| Android Gradle Plugin | **9.5.3** |
| Kotlin | **2.5.0** |
| 界面 | Jetpack Compose · COUI-OPEN 17 · Material 3 Expressive |
| Hook 框架 | YukiHookAPI **1.5.2** + libxposed **102.0.0** |

以 [版本目录](gradle/libs.versions.toml)、[App 构建配置](oruviax/build.gradle.kts) 和 [Gradle Wrapper](gradle/wrapper/gradle-wrapper.properties) 为准

构建版本号的第四段取自 Git 提交数<br>
请完整克隆仓库，用 Android Studio 打开根目录，安装 Android SDK 37.2 并完成 Gradle 同步<br>
首次构建需要联网下载依赖

```bash
git clone https://github.com/MiToverG422/OruviaX.git
cd OruviaX
```

**Windows / PowerShell**

```powershell
# 日常调试
.\gradlew.bat :oruviax:assembleDebug

# 更接近日常使用性能的本地优化构建
.\gradlew.bat :oruviax:assembleDebugSlim

# 正式发布，需先配置签名
.\gradlew.bat :oruviax:assembleRelease
```

**Linux / macOS**

```bash
chmod +x gradlew
./gradlew :oruviax:assembleDebugSlim
```

| 构建类型 | 用途 | 默认 APK 输出 |
| --- | --- | --- |
| `debug` | 本地调试与排错 | `oruviax/build/outputs/apk/debug/oruviax-debug.apk` |
| `debugSlim` | 启用代码压缩、资源缩减，关闭可调试标记，用于本地实机体验测试 | `oruviax/build/outputs/apk/debugSlim/oruviax-debugSlim.apk` |
| `release` | 优化构建与发布验证 | `oruviax/build/outputs/apk/release/oruviax-release.apk` |

日常真机测试推荐使用 `debugSlim`<br>
正式构建使用以下四项签名配置，可通过 Gradle 属性、同名环境变量或 Git 忽略的根目录 `signing.properties` 提供

- `ORUVIAX_RELEASE_STORE_FILE`
- `ORUVIAX_RELEASE_STORE_PASSWORD`
- `ORUVIAX_RELEASE_KEY_ALIAS`
- `ORUVIAX_RELEASE_KEY_PASSWORD`

提交前运行 `.\gradlew.bat :oruviax:testDebugSlimUnitTest :oruviax:lintDebug`，Linux / macOS 使用 `./gradlew`

[COUI-OPEN 17](coui-open-17/README.md) 与 [ui-foundation](ui-foundation) 随源码提供，运行 `:oruviax:verifyCouiOpen17` 可检查组件依赖

GitHub Actions 的 [Build 和 Release 工作流](.github/workflows) 对应应用内的 CI、Pre-Release 与 Release 更新渠道<br>
CI 使用 `oruviax-ci-latest`，正式版和预发布版的标签分别为 `oruviax-v<版本号>` 与 `oruviax-pre-v<版本号>`

<a id="credits"></a>

## 📚 引用、来源与致谢

感谢以下 UI 框架、功能参考项目与基础库的作者及贡献者 💜

### 💜 启蒙与灵感

特别感谢 [LuckyTool](https://github.com/luckyzyx/LuckyTool) 与 [OShin](https://github.com/suqi8/OShin)，以及两者的作者和贡献者<br>
它们是我探索 ColorOS 系统定制与扩展的启蒙，也为 OruviaX 的功能构思与体验设计带来了许多灵感<br>
从最初的兴趣到动手实践，这些项目让我看见了系统体验的更多可能，也鼓励我逐步做出自己的工具箱<br>
感谢你们的分享与投入 🌱

### 🎨 UI 框架与交互框架

| 项目 | 作者 · 协议 |
| --- | --- |
| [COUI-OPEN 17](coui-open-17) | [MiToverG422](https://github.com/MiToverG422) · AGPL-3.0 |
| [Jetpack Compose / Material 3](https://developer.android.com/develop/ui/compose) | Google、AndroidX 贡献者 · Apache-2.0 |
| [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) | Kyant0 及贡献者 · Apache-2.0 |
| [Shapes](https://github.com/Kyant0/Shapes) | Kyant0 及贡献者 · Apache-2.0 |

### 🧩 功能与资源引用

| 项目 | 作者 · 协议 |
| --- | --- |
| [LuckyTool](https://github.com/luckyzyx/LuckyTool) | luckyzyx · GPL-3.0 |
| [Material Color Utilities](https://github.com/material-foundation/material-color-utilities) | Google · Apache-2.0 |
| [Tyme4j](https://github.com/6tail/tyme4j) | 6tail · MIT |
| [Twemoji](https://github.com/discord/twemoji) | © Twitter, Inc. · CC BY 4.0 |
| [Material Icons Rounded](https://developer.android.com/reference/kotlin/androidx/compose/material/icons/Icons.Rounded) | Google · Apache-2.0 |

### 📦 基础库与运行组件

| 项目 | 作者 · 协议 |
| --- | --- |
| [AndroidX](https://developer.android.com/jetpack/androidx) | Google 及贡献者 · Apache-2.0 |
| [Kotlin](https://github.com/JetBrains/kotlin) | JetBrains 及贡献者 · Apache-2.0 |
| [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) | JetBrains 及贡献者 · Apache-2.0 |
| [YukiHookAPI](https://github.com/HighCapable/YukiHook) | HighCapable · Apache-2.0 |
| [libxposed API](https://github.com/libxposed/api) | libxposed 贡献者 · Apache-2.0 |
| [libxposed service](https://github.com/libxposed/service) | libxposed 贡献者 · Apache-2.0 |
| [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | JetBrains · Apache-2.0 |
| [DexKit](https://github.com/LuckyPray/DexKit) | LuckyPray · LGPL-3.0 |
| [AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) | LSPosed 贡献者 · Apache-2.0 |

依赖版本见[版本目录](gradle/libs.versions.toml)，完整引用清单见[应用内引用页](oruviax/src/main/java/com/mi/oruviax/ui/ProjectReferences.kt)

## 📜 开源许可

OruviaX 的自有代码采用 **GNU AGPL v3**，完整条款见 [LICENSE](oruviax/LICENSE)

[COUI-OPEN 17](coui-open-17/README.md) 是 OruviaX 的独立界面组件库，其自有代码同样采用 **GNU AGPL v3**

共享配色引擎使用 Google 的 [Material Color Utilities](ui-foundation/src/main/assets/third_party/material-color-utilities/UPSTREAM.txt)，按 [Apache 2.0](ui-foundation/src/main/assets/third_party/material-color-utilities/LICENSE) 分发

第三方代码与素材保留各自的许可和版权声明

如发现项目中的代码、素材或其他内容涉嫌侵犯您的合法权益，请通过 [GitHub Issues](https://github.com/MiToverG422/OruviaX/issues) 或 [Telegram](https://t.me/ONextBox_Chat) 联系作者，并提供相关内容的位置及权属说明<br>
核实后，我们将及时删除、替换相关内容或作出必要修正<br>
感谢您的理解与提醒 🤝

再分发时，请遵循适用许可证，保留所需的署名、版权声明、许可文本及修改说明，并按许可证要求提供相应源码

项目按许可证提供，具体担保条款见许可全文

---

<div align="center">

**🧩 为系统留一点自由，为体验添一点细节**

如果 OruviaX 对你有帮助，欢迎留下一颗 ⭐，或用一份认真、清晰的反馈帮助它变得更好

### ⭐ Star 增长趋势

<a href="https://www.star-history.com/?repos=MiToverG422%2FOruviaX&amp;type=date&amp;legend=top-left">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;theme=dark&amp;legend=top-left" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;legend=top-left" />
    <img alt="OruviaX Star 增长趋势" src="https://api.star-history.com/chart?repos=MiToverG422/OruviaX&amp;type=date&amp;legend=top-left" width="720" />
  </picture>
</a>

</div>
