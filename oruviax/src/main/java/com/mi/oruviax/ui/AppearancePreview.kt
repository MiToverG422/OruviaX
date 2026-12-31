package com.mi.oruviax.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.R
import com.mi.oruviax.ui.coui.*
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.CouiOpen17PreviewBackdrop
import com.mi.couiopen17.CouiOpen17PreviewHost
import com.mi.uifoundation.LocalBottomBarContentOpacity
import com.mi.uifoundation.LocalBottomBarRouteManaged
import com.mi.uifoundation.LocalPreviewTextPlaceholders
import com.mi.uifoundation.LocalSnowSurface
import com.mi.uifoundation.PreviewTextLine

private val Bezel = Color(0xff0b0d13)
internal val LocalThemePreview = staticCompositionLocalOf { false }

@Composable
internal fun AppearancePreview(style: UiStyle, dark: Boolean) {
    val kit = style.kit
    val palette = kit.palette
    val description = stringResource(R.string.appearance_preview)
    val density = LocalDensity.current
    val miniature = remember(density) { Density(density.density * .37f, density.fontScale) }

    kit.Group(null, listOf<Slot>({
        // Expressive groups provide the segment shape, but individual rows draw the fill.
        val fill = if (style == UiStyle.MD3E) palette.card else Color.Transparent
        Box(Modifier.fillMaxWidth().height(320.dp).background(fill, palette.shape), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(292.dp).background(
                Brush.radialGradient(listOf(palette.primary.copy(alpha = .22f), Color.Transparent)),
            ))
            PhoneFrame(style, Modifier.height(292.dp).aspectRatio(9f / 19.5f), description, miniature) {
                SettingsHomePreview(dark)
            }
        }
    }))
}

/** Sample each kit's real palette without fetching home data for the three thumbnails. */
@Composable
internal fun LiveThemePhone(sample: Appearance, dark: Boolean, modifier: Modifier = Modifier) {
    PhoneFrame(sample.style, modifier) {
        Crossfade(sample to dark, animationSpec = tween(280), label = "previewAppearance") { (snapshot, night) ->
            CompositionLocalProvider(LocalAppearance provides snapshot) {
                snapshot.style.kit.Theme(night, snapshot.accent) {
                    MiniHome(snapshot.style)
                }
            }
        }
    }
}

@Composable
private fun PhoneFrame(
    style: UiStyle, modifier: Modifier, description: String? = null, miniature: Density? = null, content: Slot,
) {
    val frame = RoundedCornerShape(17)
    BoxWithConstraints(
        modifier.clearAndSetSemantics { if (description != null) contentDescription = description }
            .focusProperties { canFocus = false }
            .border(1.dp, Color(0xff4c5361), frame).background(Bezel, frame)
            .padding(if (miniature == null) 3.dp else 4.dp).clip(RoundedCornerShape(15)),
    ) {
        val width = constraints.maxWidth.coerceAtLeast(1)
        val scale = miniature ?: remember(width, style) { style.pageDensity(Density(width / 360f)) }
        CompositionLocalProvider(
            LocalDensity provides scale,
            LocalThemePreview provides true,
            LocalAppAppearanceTransition provides null,
            LocalBottomBarRouteManaged provides false,
            LocalBottomBarContentOpacity provides { 1f },
            LocalSnowSurface provides null,
        ) {
            // Install the preview host before the nested theme. It supplies the isolated
            // backdrop and suppresses window probes, startup motion and scroll entrances.
            CouiOpen17PreviewHost(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.safeDrawing)) {
                content()
            }
        }
        // Exclude the live controls from the hit path without consuming the parent's
        // tap, scroll, or swipe-back gesture.
        Box(Modifier.matchParentSize().pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                waitForUpOrCancellation()
            }
        })
    }
}

// Share the setup thumbnails' content but keep the live background and navigation settings.
@Composable
private fun SettingsHomePreview(dark: Boolean) {
    val appearance = LocalAppearance.current
    val style = appearance.style
    val palette = style.kit.palette
    val surface = if (style.isCoui) CouiOpen17Theme.surface else MaterialTheme.colorScheme.surfaceContainer
    CompositionLocalProvider(LocalPalette provides palette, LocalPreviewTextPlaceholders provides true) {
        Box(Modifier.fillMaxSize()) {
            PreviewPage(appearance, dark, surface, MainTab.Home, {}) {
                Column(Modifier.fillMaxSize().padding(bottom = if (appearance.barVisible) 86.dp else 16.dp)) {
                    MiniHomeBody(style)
                }
            }
            Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(90.dp, 4.dp)
                .background(palette.foreground.copy(alpha = .62f), CircleShape))
        }
    }
}

@Composable
internal fun PreviewPage(
    appearance: Appearance, dark: Boolean, surface: Color, tab: MainTab, select: (Int) -> Unit,
    barModifier: Modifier = Modifier, interactiveBar: Boolean = false, content: Slot,
) {
    val style = appearance.style
    val coui = style.isCoui
    CouiOpen17BottomBarHost(enabled = coui) {
        CouiOpen17PreviewBackdrop(
            enabled = appearance.style == UiStyle.COUI &&
                (appearance.barMode == BarMode.Standard || appearance.barMode == BarMode.Coui),
            content = { backdrop ->
                Box(Modifier.fillMaxSize().couiOpen17BottomBarContent().then(backdrop).background(surface)) {
                    if (appearance.showsFeatureBackground) FlowBackground(style.kit.palette.primary, dark, animate = false)
                    content()
                }
            },
        ) {
            val bar: Slot = {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 10.dp).then(barModifier)) {
                    style.kit.MainTabBar(tab, select)
                }
            }
            if (interactiveBar && coui && appearance.barVisible) PreviewBarRouteLayer(bar) else bar()
        }
    }
}

@Composable
private fun ColumnScope.MiniHomeBody(style: UiStyle) {
    val material = style == UiStyle.MD3E
    val oruvia = style == UiStyle.ORUVIA
    val palette = style.kit.palette
    val ink = palette.foreground
    val line = ink.copy(alpha = .30f)
    val bold = ink.copy(alpha = .70f)
    val shape = palette.shape
    Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
        Spacer(Modifier.size(17.dp).background(Bezel, CircleShape))
    }
    Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BasicText(stringResource(R.string.tab_home),
            Modifier.padding(top = if (material) 15.dp else 30.dp, bottom = 10.dp),
            style = TextStyle(ink, if (material) 36.sp else 32.sp, FontWeight.SemiBold), maxLines = 1)
        val brand = if (oruvia) Modifier.background(OruviaCardSurface, shape)
            else Modifier.background(classicGradient(DawnTone.Red, ink), shape)
        Row(Modifier.fillMaxWidth().height(ClassicCardHeight).then(brand).padding(ClassicInset),
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OruviaXWordmark(Color.White, Modifier.size(145.dp, 40.dp))
                PreviewTextLine(88.dp, 8.dp, Color.White.copy(alpha = .6f))
            }
            if (oruvia) OruviaCardRing(Modifier.align(Alignment.CenterVertically).size(OruviaRingSize))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(2) {
                Column(Modifier.weight(1f).background(palette.card, shape).padding(16.dp)) {
                    PreviewTextLine(74.dp, 12.dp, bold)
                    Spacer(Modifier.height(14.dp))
                    PreviewTextLine(96.dp, 8.dp, line)
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(shape),
            verticalArrangement = Arrangement.spacedBy(if (material) 3.dp else 0.dp)) {
            repeat(4) { i ->
                Column(Modifier.fillMaxWidth().background(palette.card).padding(18.dp)) {
                    PreviewTextLine((96 + 22 * (i % 2)).dp, 11.dp, bold)
                    Spacer(Modifier.height(11.dp))
                    PreviewTextLine((180 - 30 * i).dp, 8.dp, line)
                }
            }
        }
    }
}

@Composable
private fun MiniHome(style: UiStyle) {
    val material = style == UiStyle.MD3E
    val palette = style.kit.palette
    val surface = if (material) MaterialTheme.colorScheme.surfaceContainer else CouiOpen17Theme.surface
    val ink = palette.foreground
    val line = ink.copy(alpha = .30f)
    Column(Modifier.fillMaxSize().background(surface)) {
        MiniHomeBody(style)
        if (style == UiStyle.ORUVIA) {
            Box(Modifier.fillMaxWidth()) {
                CompositionLocalProvider(LocalPreviewTextPlaceholders provides true) {
                    CouiOpen17BottomBarHost(enabled = false) { style.kit.MainTabBar(MainTab.Home) {} }
                }
                PreviewTextLine(86.dp, 5.dp, line, Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp))
            }
            return@Column
        }
        Row(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(if (material) 1f else .72f)
            .height(64.dp).background(palette.card, if (material) RoundedCornerShape(0.dp) else CircleShape),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            MainTab.entries.forEach { tab ->
                val home = tab == MainTab.Home
                val highlight = if (home && material) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                Box(Modifier.size(60.dp, 34.dp).background(highlight, CircleShape), contentAlignment = Alignment.Center) {
                    Glyph(if (home) tab.selectedIcon else tab.icon,
                        if (home) ink else ink.copy(alpha = .55f), Modifier.size(26.dp))
                }
            }
        }
        PreviewTextLine(86.dp, 5.dp, line, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 14.dp))
    }
}
