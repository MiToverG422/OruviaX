// Adapted from MiToverG422/ONextBox (ee2d691), ui/layout/LiquidGlassBottomNavigationBar.kt
package com.mi.oruviax.ui.coui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.couiopen17.CouiOpen17FloatingBarScope
import com.mi.couiopen17.LocalCouiOpen17Effects
import com.mi.couiopen17.LocalCouiOpen17ChromeForeground
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.UiStyle
import com.mi.uifoundation.LocalPreviewTextPlaceholders
import com.mi.uifoundation.PreviewTextLine
import com.mi.uifoundation.snowSurface
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch

private val LocalLiquidBottomTabScale = compositionLocalOf { { 1f } }

@Composable
internal fun LiquidGlassBottomNavigationBar(bar: CouiOpen17FloatingBarScope, backdrop: Backdrop) {
    val tabs = bar.items
    val selectedIndex = bar.selectedIndex
    val onTabSelected = bar.onItemSelected
    val hideLabels = bar.hideLabels
    val effects = LocalCouiOpen17Effects.current
    val background = CouiOpen17Theme.background
    val isLightTheme = background.red + background.green + background.blue > 1.5f
    val oruvia = LocalAppearance.current.style == UiStyle.ORUVIA
    val contentColor = if (oruvia) CouiOpen17Theme.onSurface else if (isLightTheme) Color.Black else Color.White
    val accentColor = if (oruvia) CouiOpen17Theme.accentText
        else if (isLightTheme) Color(0xFF0088FF) else Color(0xFF0091FF)
    val fill = if (oruvia) CouiOpen17Theme.card else if (isLightTheme) Color(0xFFFAFAFA) else Color(0xFF121212)
    val containerColor = fill.copy(alpha = if (effects.backgroundBlur) .4f else 1f)
    val iconColorFilter = ColorFilter.tint(contentColor)
    // A second layer lets the lens magnify and tint the same tab labels beneath the finger.
    val tabsBackdrop = rememberLayerBackdrop()
    val capsuleShape = remember { Capsule() }

    bar.Layout(Modifier.testTag("liquidBottomBarSurface")) { expandedWidth ->
        val density = LocalDensity.current
        val exactTitleSize = with(density) { 10.dp.toSp() }
        val barWidthPx = with(density) { expandedWidth.toPx() }
        val tabWidth = with(density) {
            ((barWidthPx - 8.dp.toPx()) / tabs.size).coerceAtLeast(1f)
        }
        val tabWidthDp = with(density) { tabWidth.toDp() }
        val horizontalPaddingPx = with(density) { 4.dp.toPx() }
        val innerWidthPx = (barWidthPx - horizontalPaddingPx * 2f).coerceAtLeast(0f)
        val animationScope = rememberCoroutineScope()
        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, barWidthPx) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / barWidthPx.coerceAtLeast(1f)).fastCoerceIn(-1f, 1f)
                with(density) {
                    4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }
        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val latestSelectedIndex by rememberUpdatedState(selectedIndex)
        val latestOnTabSelected by rememberUpdatedState(onTabSelected)
        val dampedDragAnimation = remember(animationScope, tabs.size, tabWidth, isLtr) {
            LiquidBarDrag(
                animationScope = animationScope,
                initialValue = selectedIndex.coerceIn(0, tabs.size - 1).toFloat(),
                valueRange = 0f..(tabs.size - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 78f / 56f,
                onDragStopped = { cancelled ->
                    val targetIndex = if (cancelled) latestSelectedIndex else targetValue.fastRoundToInt().coerceIn(tabs.indices)
                    if (targetIndex != latestSelectedIndex) latestOnTabSelected(targetIndex)
                    animateToValue(targetIndex.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (tabs.size - 1).toFloat()),
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                },
            )
        }

        LaunchedEffect(dampedDragAnimation, selectedIndex) {
            if (dampedDragAnimation.targetValue != selectedIndex.toFloat()) {
                dampedDragAnimation.animateToValue(selectedIndex.toFloat())
            }
        }

        val interactiveHighlight = remember(animationScope, dampedDragAnimation, tabWidth, isLtr) {
            LiquidBarHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        x = if (isLtr) {
                            (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset
                        } else {
                            size.width - (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset
                        },
                        y = size.height / 2f,
                    )
                },
            )
        }

        val content: @Composable RowScope.() -> Unit = {
            tabs.forEachIndexed { index, tab ->
                val scale = lerp(1f, 1.05f, dampedDragAnimation.pressProgress)
                val logicalCenter = horizontalPaddingPx + (index + 0.5f) * tabWidth
                val physicalCenter = if (isLtr) logicalCenter else barWidthPx - logicalCenter
                val startupCenterOffset = barWidthPx / 2f - physicalCenter
                Column(
                    Modifier
                        .graphicsLayer {
                            translationX = startupCenterOffset *
                                (1f - bar.revealProgress * (1f - bar.collapseProgress))
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(capsuleShape)
                        .then(if (bar.interactionReady) Modifier.clickable { latestOnTabSelected(index) } else Modifier)
                        .fillMaxHeight()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val contentScale = LocalLiquidBottomTabScale.current()
                    Image(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        modifier = Modifier
                            .size(bar.iconSize)
                            .testTag("liquidBottomBarIcon-$index")
                            .graphicsLayer {
                                scaleX = contentScale
                                scaleY = contentScale
                            },
                        colorFilter = iconColorFilter,
                    )
                    if (!hideLabels) {
                        if (LocalPreviewTextPlaceholders.current) {
                            PreviewTextLine(20.dp, 4.dp, contentColor.copy(alpha = .7f))
                        } else BasicText(
                            text = tab.label,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = contentScale
                                    scaleY = contentScale
                                },
                            style = TextStyle(
                                color = contentColor,
                                fontSize = exactTitleSize,
                                textAlign = TextAlign.Center,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        bar.Surface(folderTint = contentColor, background = {
            Box(
                Modifier
                    .height(bar.height)
                    .fillMaxWidth()
                    .then(bar.revealMaterial)
                    .graphicsLayer {
                        translationX = panelOffset
                    }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { capsuleShape },
                        highlight = if (effects.outline) { { Highlight.Default } } else null,
                        effects = {
                            if (effects.backgroundBlur) {
                                vibrancy()
                                blur(8.dp.toPx())
                                lens(24.dp.toPx(), 24.dp.toPx())
                            }
                        },
                        layerBlock = {
                            val progress = dampedDragAnimation.pressProgress
                            val scale = lerp(1f, 1f + 16.dp.toPx() / size.width, progress)
                            scaleX = scale
                            scaleY = scale
                        },
                        onDrawSurface = { drawRect(containerColor) },
                    )
                    .snowSurface(capsule = true)
                    .then(interactiveHighlight.modifier),
            )
        }) {

            Box(
                Modifier.fillMaxSize().then(bar.expandedContent).then(LocalCouiOpen17ChromeForeground.current),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    Modifier.height(bar.height).requiredWidth(expandedWidth)
                        .graphicsLayer {
                            translationX = panelOffset
                            val scale = lerp(1f, 1f + 16.dp.toPx() / size.width,
                                dampedDragAnimation.pressProgress)
                            scaleX = scale
                            scaleY = scale
                        }
                        .then(bar.revealContent)
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }

            // Keep the lens source at full opacity. The visible tabs and lens each apply
            // the shared route and collapse opacity once, after sampling.
            CompositionLocalProvider(
                LocalLiquidBottomTabScale provides { lerp(1f, 1.2f, dampedDragAnimation.pressProgress) },
            ) {
                Box(
                    Modifier
                        .clearAndSetSemantics {}
                        .alpha(0f)
                        .layerBackdrop(tabsBackdrop)
                        .height(bar.itemHeight)
                        .fillMaxWidth(),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(bar.revealMaterial)
                            .graphicsLayer { translationX = panelOffset }
                            .drawBackdrop(
                                backdrop = backdrop,
                                shape = { capsuleShape },
                                highlight = {
                                    if (effects.outline) Highlight.Default.copy(alpha = dampedDragAnimation.pressProgress) else null
                                },
                                effects = {
                                    val progress = dampedDragAnimation.pressProgress
                                    if (effects.backgroundBlur) {
                                        vibrancy()
                                        blur(8.dp.toPx())
                                        lens(24.dp.toPx() * progress, 24.dp.toPx() * progress)
                                    }
                                },
                                onDrawSurface = { drawRect(containerColor) },
                            )
                            .then(interactiveHighlight.modifier),
                    )
                    Row(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationX = panelOffset }
                            .then(bar.revealContent)
                            .then(LocalCouiOpen17ChromeForeground.current)
                            .padding(horizontal = 4.dp)
                            .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                        verticalAlignment = Alignment.CenterVertically,
                        content = content,
                    )
                }
            }

            Box(Modifier.fillMaxSize().graphicsLayer {
                clip = bar.collapseProgress > 0f
                shape = capsuleShape
            }, contentAlignment = Alignment.CenterStart) {
                Box(
                    Modifier
                        .graphicsLayer {
                            alpha = bar.expandedContentAlpha
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            val targetCenter = if (isLtr) {
                                (dampedDragAnimation.value + 0.5f) * tabWidth
                            } else {
                                innerWidthPx - (dampedDragAnimation.value + 0.5f) * tabWidth
                            }
                            val center = horizontalPaddingPx + lerp(innerWidthPx / 2f, targetCenter,
                                bar.revealProgress)
                            val collapse = bar.collapseProgress
                            val width = lerp(barWidthPx, with(density) { bar.height.toPx() }, collapse)
                            val liveCenter = width / 2f + (center - barWidthPx / 2f) * (1f - collapse)
                            translationX = liveCenter - tabWidth / 2f + panelOffset * (1f - collapse)
                        }
                        .then(if (bar.interactionReady) interactiveHighlight.gestureModifier else Modifier)
                        .then(if (bar.interactionReady) dampedDragAnimation.modifier else Modifier)
                        .height(bar.itemHeight)
                        .width(tabWidthDp)
                        .testTag("liquidBottomBarSelection")
                        .then(bar.revealMaterial)
                        .drawBackdrop(
                            backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                            shape = { capsuleShape },
                            highlight = {
                                if (effects.outline) Highlight.Default.copy(alpha = dampedDragAnimation.pressProgress) else null
                            },
                            shadow = {
                                Shadow(alpha = dampedDragAnimation.pressProgress)
                            },
                            innerShadow = {
                                val progress = dampedDragAnimation.pressProgress
                                if (effects.outline) InnerShadow(radius = 8.dp * progress, alpha = progress) else null
                            },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                if (effects.backgroundBlur) {
                                    lens(
                                        10.dp.toPx() * progress,
                                        14.dp.toPx() * progress,
                                        chromaticAberration = true,
                                    )
                                }
                            },
                            layerBlock = {
                                scaleX = dampedDragAnimation.scaleX
                                scaleY = dampedDragAnimation.scaleY
                                val velocity = dampedDragAnimation.velocity / 10f
                                scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                                scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                            },
                            onDrawSurface = {
                                val progress = dampedDragAnimation.pressProgress
                                drawRect(
                                    color = if (isLightTheme) Color.Black.copy(0.1f) else Color.White.copy(0.1f),
                                    alpha = 1f - progress,
                                )
                                drawRect(Color.Black.copy(alpha = 0.03f * progress))
                            },
                        ),
                )
            }
        }
    }
}
