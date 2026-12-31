# COUI-OPEN 17

OruviaX 的本地 Android 组件库，使用 Kotlin 和 Jetpack Compose，包名 `com.mi.couiopen17`，最低 Android 15。模块可单独构建，使用时通过 Gradle 项目依赖引入。库本身只依赖 `:ui-foundation` 与 AndroidX。宿主负责业务和偏好，接入时同时保留两个模块。

## 在宿主中使用

在宿主模块中添加 `implementation(project(":coui-open-17"))`。根节点挂一次 `CouiOpen17Theme`，弹窗由各组件按需创建。应用侧提供状态和回调。下面的例子可以在没有 OruviaX 页面、导航和偏好文件的情况下使用。

```kotlin
import androidx.compose.runtime.Composable
import com.mi.couiopen17.*

@Composable
fun DisplayOptions(
    dark: Boolean,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    selection: Int,
    onSelect: (Int) -> Unit,
) {
    CouiOpen17Theme(dark = dark) {
        CouiOpen17Group(
            title = null,
            items = listOf<CouiOpen17Slot>(
                { CouiOpen17SwitchPreference("显示星点", enabled, change = onEnabledChange) },
                {
                    CouiOpen17DropdownPreference(
                        title = "主题色",
                        items = listOf("默认", "松石绿", "鸢尾紫"),
                        selected = selection,
                        select = onSelect,
                    )
                },
            ),
        )
    }
}
```

在 OruviaX 内新增共享页面时，继续走 [UiKit](../oruviax/src/main/java/com/mi/oruviax/ui/UiKit.kt) 和 [CouiOpen17Kit](../oruviax/src/main/java/com/mi/oruviax/ui/coui/CouiOpen17Kit.kt)，沿用已有主题、页面密度和状态。选择菜单回传索引，动作菜单使用 `CouiOpen17ActionMenu`。开关设置行自带触觉，不要在回调里再次触发。

## 滚轮、日期、底部面板和异步开关

- `CouiOpen17NumberPicker` 由调用方持有整数和闭区间，默认显示三行。设 `wrap = false` 可关闭首尾循环，`formatter` 控制显示文案。
- `CouiOpen17DatePicker` 接收 `LocalDate`，默认公历范围为 1900 到 2100 年。按系统地区排列年月日。修改年或月时，日期会收敛到当月的有效范围。
- `CouiOpen17BottomSheet` 是可拖动的独立面板。由调用方更新 `show`，关闭时保留组合直到 `onDismissFinished` 回调，退出中途也能重新打开。长内容放入可滚动容器，滚动到顶后继续下拉会带动面板。
- `CouiOpen17LoadingSwitchPreference` 在 `onRequest` 中发起异步操作，由调用方设置 `loading`。操作成功时提交 `checked`，失败时保留旧值，结束时解除加载状态。普通开关点击立即提交，拖动在吸附完成后提交。

## 分档滑条与长按菜单

普通滑条用 `CouiOpen17SettingsSlider`。快速拖动后可能继续滑行，显示值在 `onValueChange` 里更新，持久化操作可放在 `onValueChangeFinished`。手指停稳再抬起时按落点结束。分档滑条保持原来的吸附方式。

`CouiOpen17SectionSlider` 适用于明确的整数档位。传入 `0..2` 显示三档，传入 `0..4` 显示五档。端点和中间档有固定圆点，滑块覆盖的圆点自动隐藏。控件已处理点按、滑动、吸附与过档触觉。连续调节仍可用 `CouiOpen17SettingsSlider`。

```kotlin
CouiOpen17SectionSlider(
    value = corner,
    onValueChange = { corner = it },
    valueRange = 0..2,
)
```

长按图标后，宿主用 `CouiOpen17ShortcutAnchor` 指定弹出方向、缩放中心、宽度及可用高度。`CouiOpen17ShortcutMenu` 与设置选择菜单共用弹窗、材质与滑动高亮，另提供行首图标和自定义顶栏。图标手势、取消和动作回调由宿主管理。实际调用见 [DeskMenu.kt](../oruviax/src/main/java/com/mi/oruviax/ui/DeskMenu.kt)。

## 模块边界

| 入口 | 负责的内容 |
| --- | --- |
| [CouiOpen17Theme](src/main/java/com/mi/couiopen17/CouiOpen17Theme.kt) | `CouiOpen17Options` 默认使用 COUI-OPEN 17，`legacy16 = true` 切换兼容样式。宿主传入明暗、配色、开关触感和 `CouiOpen17Effects` |
| [CouiOpen17Scaffold](src/main/java/com/mi/couiopen17/CouiOpen17Scaffold.kt) 与 [CouiOpen17BottomBar](src/main/java/com/mi/couiopen17/CouiOpen17BottomBar.kt) | 顶栏、滚动与背景采样、普通和悬浮底栏。LiquidGlass 通过插槽由宿主绘制 |
| [CouiOpen17Settings](src/main/java/com/mi/couiopen17/CouiOpen17Settings.kt) | 分组、设置行、开关、百分比滑条、选择菜单与动作菜单 |
| [CouiOpen17SectionSlider](src/main/java/com/mi/couiopen17/CouiOpen17SectionSlider.kt) | 固定圆点、分档吸附和触觉 |
| [CouiOpen17ShortcutMenu](src/main/java/com/mi/couiopen17/CouiOpen17DropdownPreference.kt) | 锚定在图标旁的快捷菜单，支持附加顶栏 |
| [CouiOpen17Dialog](src/main/java/com/mi/couiopen17/CouiOpen17Dialog.kt) | 确认弹窗、选项、按钮、进度与材质。更新页传入文本、进度及点击事件，组件不处理版本或下载 |
| [ui-foundation](../ui-foundation/src/main/java/com/mi/uifoundation) | 共享进度文字、预览占位、连续圆角和 2021、2025、2026 颜色算法。该模块不依赖任何一种界面风格 |

### 基础能力

- [主题与配色](src/main/java/com/mi/couiopen17/CouiOpen17Colors.kt) 保留九种调色板和 CMF 2026。新控件通过 `CouiOpen17Theme` 读取配色与文字样式。
- [基础控件](src/main/java/com/mi/couiopen17/CouiOpen17Primitives.kt) 与[按压反馈](src/main/java/com/mi/couiopen17/CouiOpen17PressFeedback.kt) 负责设置行、卡片、触点取消和按钮缩放。兼容开关由 [CouiOpen17Switch](src/main/java/com/mi/couiopen17/CouiOpen17Switch.kt) 绘制。
- [窗口](src/main/java/com/mi/couiopen17/CouiOpen17DialogWindow.kt) 负责对话框进退场、系统栏与返回手势。页面返回由宿主的 [RootNavDisplay](../oruviax/src/main/java/com/mi/oruviax/ui/navigation/RootNavDisplay.kt) 处理。
- [背景采样](src/main/java/com/mi/couiopen17/CouiOpen17Backdrop.kt) 和[模糊实现](src/main/java/com/mi/couiopen17/CouiOpen17BlurKernels.kt) 为顶栏、普通底栏和更新按钮提供材质。[渲染会话](src/main/java/com/mi/couiopen17/CouiOpen17RenderSession.kt) 统一选择 OPlus 或内置绘制。整套探测通过后自动使用 OPlus，缺项或失败时整体回退内置。

## 验证

```powershell
.\gradlew.bat :coui-open-17:verifyIndependentSources :coui-open-17:assembleRelease :ui-foundation:assembleRelease :coui-open-17:testDebugUnitTest :coui-open-17:lintDebug
.\gradlew.bat :oruviax:verifyCouiOpen17 :oruviax:testDebugUnitTest :oruviax:assembleDebug
.\gradlew.bat :coui-open-17:connectedDebugAndroidTest :oruviax:connectedDebugAndroidTest
```

设备测试覆盖共享设置、风格切换、菜单拖动和更新进度。请在真机上复查光斑、材质和圆角。

自有代码采用 [AGPL v3](../oruviax/LICENSE)。[共享颜色引擎的来源与许可](../ui-foundation/src/main/assets/third_party/material-color-utilities/)随 `:ui-foundation` 分发。
