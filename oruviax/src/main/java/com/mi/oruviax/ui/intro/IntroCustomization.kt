package com.mi.oruviax.ui.intro

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.mi.couiopen17.CouiOpen17AccentPreset
import com.mi.couiopen17.CouiOpen17PreviewHost
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.oruviax.AppIcons
import com.mi.oruviax.R
import com.mi.oruviax.icons
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.BarSettings
import com.mi.oruviax.ui.FeatureBackgroundSetting
import com.mi.oruviax.ui.FlowBackground
import com.mi.oruviax.ui.GestureSettings
import com.mi.oruviax.ui.DawnTone
import com.mi.oruviax.ui.HomeOtaCard
import com.mi.oruviax.ui.LocalPalette
import com.mi.oruviax.ui.LocalThemePreview
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.NavigationPreview
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.UiStyle
import com.mi.oruviax.ui.addCouiMonetSettings
import com.mi.oruviax.ui.material.MaterialColorPicker
import com.mi.oruviax.ui.material.materialPaletteRows

@Composable
internal fun IntroColors(a: Appearance, change: (Appearance) -> Unit) {
    val dark = a.previewDark()
    val kit = a.style.kit
    val recolor: (Appearance) -> Unit = { change(it.copy(accent = Accent.Default)) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        if (a.style == UiStyle.ORUVIA) {
            OruviaColorSample(dark)
            return@Column
        }
        ColorSample(a, dark)
        Spacer(Modifier.height(18.dp))
        kit.Group(null, buildList<Slot> {
            if (a.style == UiStyle.COUI) {
                add {
                    kit.SwitchItem(stringResource(R.string.intro_monet), a.couiMonet) {
                        recolor(a.copy(couiMonet = it))
                    }
                }
                add {
                    AnimatedContent(a.couiMonet, transitionSpec = {
                        (fadeIn(tween(200, delayMillis = 80)) togetherWith fadeOut(tween(110)))
                            .using(SizeTransform { _, _ -> tween(340, easing = IntroEasing) })
                    }, label = "monetOptions") { monet ->
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (monet) {
                                val rows = buildList<Slot> { addCouiMonetSettings(kit, a, recolor) }
                                kit.JoinedRows(rows)
                            } else {
                                Spacer(Modifier.height(16.dp))
                                AccentRow(a, dark, recolor)
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }
                }
            } else {
                add {
                    kit.SwitchItem(stringResource(R.string.material_dynamic), a.materialDynamic) {
                        recolor(a.copy(materialDynamic = it))
                    }
                    IntroReveal(!a.materialDynamic) {
                        kit.GroupContent {
                            MaterialColorPicker(a.materialSeed, a.materialSpec, a.activeMaterialPalette,
                                labelColor = kit.palette.secondary) {
                                recolor(a.copy(materialSeed = it))
                            }
                        }
                    }
                }
                addAll(materialPaletteRows(kit, a, recolor))
            }
        }, bottomPadding = 0.dp)
    }
}

/** This style has a single accent. The demo controls are local to this page. */
@Composable
private fun OruviaColorSample(dark: Boolean) {
    val kit = UiStyle.ORUVIA.kit
    val preview = stringResource(R.string.appearance_preview)
    var level by remember { mutableFloatStateOf(.62f) }
    var on by remember { mutableStateOf(true) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clearAndSetSemantics { }) {
        CompositionLocalProvider(LocalThemePreview provides true) {
            HomeOtaCard(kit, dark, showClassic = true, onToggle = {}, marketName = "", tone = DawnTone.Dynamic) {}
        }
        PreviewTouchShield()
    }
    Spacer(Modifier.height(16.dp))
    kit.Group(null, listOf<Slot>({
        kit.Item(stringResource(R.string.coui_accent), trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.size(13.dp).background(kit.palette.primary, CircleShape))
                BasicText(stringArrayResource(R.array.coui_colors)[CouiOpen17AccentPreset.Red.ordinal],
                    style = kit.bodyMedium.copy(color = kit.palette.secondary))
            }
        })
    }, {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            kit.Slider(level, true, Modifier.weight(1f).testTag("introSignalSlider")
                .semantics { contentDescription = preview }) { level = it }
            Box(Modifier.semantics(mergeDescendants = true) { contentDescription = preview }) {
                kit.Toggle(on, true) { on = it }
            }
        }
    }), bottomPadding = 0.dp)
}

@Composable
private fun BoxScope.PreviewTouchShield() {
    // Keep the sampled controls out of the hit path but allow vertical scrolling.
    Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope {
        while (true) awaitPointerEvent()
    } })
}

// Show actual theme roles at a legible size. The preview owns no app navigation or settings.
@Composable
private fun ColorSample(a: Appearance, dark: Boolean) {
    val description = stringResource(R.string.appearance_preview)
    BoxWithConstraints(Modifier.padding(horizontal = 16.dp).widthIn(max = 460.dp).fillMaxWidth()
        .aspectRatio(1.5f).clip(RoundedCornerShape(26.dp))
        .clearAndSetSemantics { contentDescription = description }) {
        val density = Density(constraints.maxWidth.coerceAtLeast(1) / 360f)
        CompositionLocalProvider(LocalDensity provides density, LocalThemePreview provides true) {
            CouiOpen17PreviewHost(Modifier.fillMaxSize()) {
                Crossfade(a to dark, animationSpec = tween(280, easing = IntroEasing), label = "liveColors") { (sample, night) ->
                    val kit = sample.style.kit
                    CompositionLocalProvider(LocalAppearance provides sample) {
                        kit.Theme(night, sample.accent) {
                            val palette = kit.palette
                            val background = if (sample.style.isCoui) CouiOpen17Theme.surface
                                else MaterialTheme.colorScheme.surfaceContainer
                            CompositionLocalProvider(LocalPalette provides palette) {
                                Column(Modifier.fillMaxSize().background(background).padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.Center) {
                                    HomeOtaCard(kit, night, showClassic = true, onToggle = {},
                                        marketName = "", tone = DawnTone.Dynamic) {}
                                    Spacer(Modifier.height(10.dp))
                                    Row(Modifier.fillMaxWidth().height(64.dp).background(palette.card, palette.shape)
                                        .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                        Box(Modifier.weight(1f)) { kit.Slider(.62f, true, Modifier.fillMaxWidth()) {} }
                                        kit.Toggle(true, true) {}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        PreviewTouchShield()
    }
}

@Composable
private fun AccentRow(a: Appearance, dark: Boolean, change: (Appearance) -> Unit) {
    val names = stringArrayResource(R.array.coui_colors)
    val selected = a.couiAccent
    BasicText(stringResource(R.string.coui_accent) + " · " + names[selected.ordinal],
        style = TextStyle(LocalPalette.current.foreground, 14.sp, FontWeight.Medium))
    Spacer(Modifier.height(8.dp))
    Row(Modifier.widthIn(max = 390.dp).fillMaxWidth().padding(horizontal = 8.dp).selectableGroup()) {
        for (option in CouiOpen17AccentPreset.entries) {
            val checked = selected == option && a.accent == Accent.Default
            val ink = option.swatch(dark)
            val selection by animateFloatAsState(if (checked) 1f else 0f, spring(.75f, 430f), label = "swatch")
            Box(Modifier.weight(1f).height(48.dp).clip(CircleShape)
                .semantics { contentDescription = names[option.ordinal] }
                .selectable(checked, role = Role.RadioButton) { change(a.copy(couiAccent = option)) },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(38.dp).graphicsLayer { scaleX = .91f + selection * .09f; scaleY = scaleX }
                    .border(2.dp, LocalPalette.current.foreground.copy(alpha = selection.coerceIn(0f, 1f)), CircleShape)
                    .padding(5.dp).background(ink, CircleShape), contentAlignment = Alignment.Center) {
                    if (option == CouiOpen17AccentPreset.System) {
                        Box(Modifier.size(14.dp).background(Color.White.copy(alpha = .87f), CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
internal fun IntroIcons(a: Appearance, enabled: Boolean, change: (Appearance) -> Unit) {
    val dark = a.previewDark()
    val kit = a.style.kit
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        CouiOpen17PreviewHost(Modifier.padding(horizontal = 24.dp).fillMaxWidth().height(224.dp)
            .clip(RoundedCornerShape(26.dp))) {
            CompositionLocalProvider(LocalAppearance provides a, LocalThemePreview provides true) {
                a.style.kit.Theme(dark, a.accent) {
                    val palette = a.style.kit.palette
                    val surface = if (a.style.isCoui) CouiOpen17Theme.surface
                        else MaterialTheme.colorScheme.surfaceContainer
                    Box(Modifier.fillMaxSize().background(surface), contentAlignment = Alignment.Center) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = a.showsFeatureBackground, enter = fadeIn(tween(320)), exit = fadeOut(tween(250)),
                        ) { FlowBackground(palette.primary, dark, animate = enabled) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Crossfade(a.icons, animationSpec = tween(230), label = "launcher") { icons ->
                                LauncherArtwork(icons)
                            }
                            Spacer(Modifier.height(10.dp))
                            BasicText(stringResource(R.string.app_name),
                                style = TextStyle(palette.foreground, 16.sp, FontWeight.Medium))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Column(Modifier.padding(horizontal = 8.dp)) {
            kit.Group(null, buildList<Slot> {
                add {
                    kit.SwitchItem(stringResource(R.string.classic_icon_style), a.classicIcon) {
                        change(a.copy(classicIcon = it))
                    }
                }
                if (a.supportsFeatureBackground) add { kit.FeatureBackgroundSetting(a, change) }
                if (a.style == UiStyle.MD3E) add {
                    kit.SwitchItem(stringResource(R.string.material_switch_icons), a.materialSwitchIcons) {
                        change(a.copy(materialSwitchIcons = it))
                    }
                }
            }, bottomPadding = 0.dp)
        }
    }
}

@Composable
private fun LauncherArtwork(icons: AppIcons) {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val pixels = with(LocalDensity.current) { 96.dp.roundToPx().coerceAtLeast(1) }
    val image = remember(resources, context.theme, icons, pixels) {
        requireNotNull(resources.getDrawable(icons.launcher, context.theme)).toBitmap(pixels, pixels).asImageBitmap()
    }
    Image(image, null, Modifier.size(96.dp))
}

@Composable
internal fun IntroNavigation(a: Appearance, enabled: Boolean, change: (Appearance) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        NavigationPreview(a, a.previewDark(), Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(2.35f), active = enabled)
        Spacer(Modifier.height(16.dp))
        a.style.kit.BarSettings(a, change, setup = true)
        a.style.kit.GestureSettings(a, change)
    }
}
