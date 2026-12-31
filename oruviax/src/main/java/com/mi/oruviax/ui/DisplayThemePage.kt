package com.mi.oruviax.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.mi.oruviax.R
import com.mi.oruviax.ui.coui.AppVisualEffect
import com.mi.couiopen17.CouiOpen17AccentPreset
import com.mi.oruviax.ui.coui.LocalVisualEffectSettings
import com.mi.oruviax.ui.coui.VisualEffectMode
import com.mi.oruviax.ui.material.MaterialAppearanceSettings
import com.mi.oruviax.ui.intro.IntroReveal
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.uifoundation.ThemePalette

private val seeds = listOf(null, 0xFF3482FF, 0xFF36D167, 0xFF7C4DFF, 0xFFFFB21D,
    0xFFFF5722, 0xFFE91E63, 0xFF00BCD4).map { it?.toInt() }

@Composable
internal fun DisplayThemePage(
    kit: UiKit, dark: Boolean, scroll: ScrollState, change: (Appearance) -> Unit,
    select: (UiStyle) -> Unit, back: () -> Unit,
) {
    val a = LocalAppearance.current
    val coui = a.style.isCoui
    val material = a.style == UiStyle.MD3E
    val couiColors = a.style == UiStyle.COUI
    // Respect saved custom colors until the user explicitly changes the palette.
    val colorChange: (Appearance) -> Unit = { change(it.copy(accent = Accent.Default)) }
    kit.Frame(stringResource(R.string.display_theme), back, action = {}, bottom = {}) { padding ->
        kit.PageColumn(padding, scroll) {
            AppearancePreview(a.style, dark)
            kit.Group(null, listOf<Slot>({
                kit.SwitchItem(stringResource(R.string.classic_icon_style), a.classicIcon) {
                    change(a.copy(classicIcon = it))
                }
            }))
            kit.Group(stringResource(R.string.theme_colors), buildList<Slot> {
                add {
                    val choices = InterfaceChoice.entries
                    kit.Dropdown(stringResource(R.string.ui_style), choices.map { stringResource(it.label) },
                        choices.indexOfFirst { it.style == a.style }) {
                        select(choices[it].style)
                    }
                }
                if (coui) add {
                    kit.SwitchItem(stringResource(R.string.smoother_corners), a.smoother) { change(a.copy(smoother = it)) }
                }
                add {
                    val modes = stringArrayResource(R.array.theme_modes).toList()
                    kit.Dropdown(stringResource(R.string.theme_mode), if (couiColors) modes else modes.take(Mode.entries.size),
                        a.mode.ordinal + if (couiColors && a.couiMonet) Mode.entries.size else 0) {
                        val next = a.withMode(it)
                        if (next.monet == a.monet) change(next) else colorChange(next)
                    }
                }
                if (couiColors && !a.couiMonet) add {
                    kit.Dropdown(stringResource(R.string.coui_accent), stringArrayResource(R.array.coui_colors).toList(),
                        a.couiAccent.ordinal) { colorChange(a.copy(couiAccent = CouiOpen17AccentPreset.entries[it])) }
                }
                if (couiColors && a.couiMonet) addCouiMonetSettings(kit, a, colorChange)
                if (a.style != UiStyle.ORUVIA && a.accent != Accent.Default) add {
                    val swatches = listOf(stringResource(R.string.use_theme)) +
                        Accent.entries.drop(1).map { stringResource(it.label) }
                    kit.Dropdown(stringResource(R.string.trial_color), swatches, a.accent.ordinal) {
                        change(a.copy(accent = Accent.entries[it]))
                    }
                }
            })
            if (material) MaterialAppearanceSettings(a) {
                if (it.materialDynamic != a.materialDynamic || it.materialSeed != a.materialSeed ||
                    it.materialSpec != a.materialSpec || it.activeMaterialPalette != a.activeMaterialPalette
                ) colorChange(it) else change(it)
            }
            if (a.supportsFeatureBackground) {
                kit.Group(stringResource(R.string.feature_page), listOf<Slot>({ kit.FeatureBackgroundSetting(a, change) }))
            }
            kit.BarSettings(a, change)
            kit.GestureSettings(a, change)
            if (a.style == UiStyle.COUI) kit.VisualSettings()
        }
    }
}

@Composable
internal fun UiKit.FeatureBackgroundSetting(a: Appearance, change: (Appearance) -> Unit) {
    Dropdown(stringResource(R.string.feature_background), stringArrayResource(R.array.feature_backgrounds).toList(),
        if (a.showsFeatureBackground) 1 else 0) { change(a.copy(flowBackground = it == 1)) }
}

internal fun MutableList<Slot>.addCouiMonetSettings(kit: UiKit, a: Appearance, change: (Appearance) -> Unit) {
    add {
        kit.Dropdown(stringResource(R.string.theme_seed), stringArrayResource(R.array.theme_seeds).toList(),
            seeds.indexOf(a.couiKeyColor).coerceAtLeast(0)) {
            change(a.copy(couiKeyColor = seeds[it]))
        }
    }
    add {
        val modern = a.couiSpec == 2
        val names = if (modern) CouiOpen17Theme.paletteNames2026 else CouiOpen17Theme.paletteNames
        kit.Dropdown(stringResource(R.string.palette_style), names, a.activeCouiPalette) {
            change(if (modern) a.copy(couiPalette2026 = ThemePalette.entries[it]) else a.copy(couiPalette = it))
        }
    }
    add {
        val specs = listOf("SPEC_2021", "SPEC_2025", "SPEC_2026")
        val choices = a.supportedCouiSpecs()
        kit.Dropdown(stringResource(R.string.color_spec), choices.map { specs[it] },
            choices.indexOf(a.couiSpec).coerceAtLeast(0)) {
            change(a.copy(couiSpec = choices[it]))
        }
    }
}

@Composable
internal fun UiKit.GestureSettings(a: Appearance, change: (Appearance) -> Unit) {
    Group(stringResource(R.string.gestures), listOf<Slot>(
        {
            SwitchItem(stringResource(R.string.main_swipe), a.canSwipe,
                summary = if (a.barVisible) null else stringResource(R.string.main_swipe_hint),
                enabled = a.barVisible) { change(a.copy(mainSwipe = it)) }
        },
        { SwitchItem(stringResource(R.string.sub_swipe), a.subSwipe) { change(a.copy(subSwipe = it)) } },
        {
            SwitchItem(stringResource(R.string.switch_haptics), a.switchHaptics,
                stringResource(R.string.switch_haptics_hint)) { change(a.copy(switchHaptics = it)) }
        },
        {
            SwitchItem(stringResource(R.string.predictive_back_gesture), a.predictiveBack,
                stringResource(R.string.predictive_back_gesture_desc)) { change(a.copy(predictiveBack = it)) }
        },
    ))
}

@Composable
internal fun UiKit.BarSettings(a: Appearance, change: (Appearance) -> Unit, setup: Boolean = false) {
    Group(if (setup) null else stringResource(R.string.bottom_bar), buildList<Slot> {
        if (setup && a.style == UiStyle.MD3E) add {
            SwitchItem(stringResource(R.string.material_floating_bar), a.materialFloating) {
                change(a.copy(materialFloating = it))
            }
        }
        if (a.style.isCoui) {
            if (a.style == UiStyle.COUI) add {
                Dropdown(stringResource(R.string.bottom_bar), stringArrayResource(R.array.bar_modes).toList(),
                    a.barMode.ordinal) { change(a.copy(barMode = BarMode.entries[it])) }
            }
            val collapse: Slot = {
                val labels = stringArrayResource(R.array.collapse_modes)
                val choices = a.collapseChoices
                Dropdown(stringResource(R.string.bottom_bar_collapse), choices.map { labels[it.ordinal] },
                    choices.indexOf(a.collapse)) { change(a.copy(preferredCollapse = choices[it])) }
            }
            if (setup) add { IntroReveal(a.barVisible, collapse) }
            else if (a.barVisible) add(collapse)
        }
        add {
            SwitchItem(stringResource(R.string.bar_hide_labels), a.hideLabels, enabled = a.barVisible) {
                change(a.copy(hideLabels = it))
            }
        }
    })
}

@Composable
private fun UiKit.VisualSettings() {
    val effects = LocalVisualEffectSettings.current ?: return
    val modes = stringArrayResource(R.array.visual_effect_modes).toList()
    Group(stringResource(R.string.visual_effects), AppVisualEffect.entries.map<AppVisualEffect, Slot> { effect ->
        {
            val label = when (effect) {
                AppVisualEffect.BackgroundBlur -> R.string.visual_blur
                AppVisualEffect.Outline -> R.string.visual_outline
                AppVisualEffect.AnimationBlur -> R.string.animation_blur
            }
            Dropdown(stringResource(label), modes, effects.mode(effect).ordinal) {
                effects.set(effect, VisualEffectMode.entries[it])
            }
        }
    })
}
