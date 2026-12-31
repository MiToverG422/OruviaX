package com.mi.oruviax.ui.coui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mi.couiopen17.CouiOpen17BottomBar
import com.mi.couiopen17.CouiOpen17BottomBarItem
import com.mi.couiopen17.CouiOpen17FloatingBarScope
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.oruviax.ui.LocalAppAppearanceTransition
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.MainTab
import com.mi.oruviax.ui.NavigationItem
import com.mi.oruviax.ui.appearanceChangeBottomBar
import com.mi.uifoundation.LocalBottomBarContentOpacity
import com.mi.uifoundation.LocalPreviewTextPlaceholders
import com.mi.uifoundation.PreviewTextLine
import com.mi.uifoundation.snowSurface
import kotlin.math.abs

/** The floating host owns insets, haptics, startup and scroll gestures. All pixels here are flat. */
@Composable
internal fun OruviaBottomBar(items: List<NavigationItem>, current: Int, select: (Int) -> Unit) {
    CouiOpen17BottomBar(
        items = items.map { CouiOpen17BottomBarItem(it.label, ImageVector.vectorResource(it.icon)) },
        selectedIndex = current,
        onItemSelected = select,
        modifier = Modifier.appearanceChangeBottomBar(),
        floating = true,
        hideLabels = LocalAppearance.current.hideLabels,
        animateStartup = LocalAppAppearanceTransition.current?.isChanging != true,
    ) { bar ->
        val ink = CouiOpen17Theme.onSurface
        val fill = if (CouiOpen17Theme.isDark) Color(0xff151516) else CouiOpen17Theme.card
        bar.Layout(Modifier.testTag("oruviaBottomBarSurface").clip(CircleShape)) { width ->
            // Keep the expand action and its localized description on the compact button.
            bar.Surface(folderTint = Color.Transparent, background = {
                Spacer(Modifier.fillMaxSize().then(bar.revealMaterial)
                    .background(fill, CircleShape).border(1.dp, ink.copy(alpha = .14f), CircleShape)
                    .snowSurface(capsule = true))
            }) {
                Box(Modifier.fillMaxSize().then(bar.expandedContent), contentAlignment = Alignment.Center) {
                    OruviaTabs(bar, items, ink, Modifier.requiredWidth(width).height(bar.height)
                        .then(bar.revealContent).padding(4.dp))
                }
                CompactDots(bar, ink, Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun OruviaTabs(
    bar: CouiOpen17FloatingBarScope, items: List<NavigationItem>, ink: Color, modifier: Modifier,
) {
    val preview = LocalPreviewTextPlaceholders.current
    val target = bar.selectedIndex.coerceIn(items.indices).toFloat()
    // The leading edge travels faster. On reversal each spring continues from its current velocity.
    val head by animateFloatAsState(target, spring(.82f, 640f, .001f), label = "oruviaTabHead")
    val tail by animateFloatAsState(target, spring(.9f, 350f, .001f), label = "oruviaTabTail")
    val last = items.lastIndex.toFloat()
    Row(
        modifier.selectableGroup().drawBehind {
            val pitch = size.width / items.size
            val start = minOf(head, tail).coerceIn(0f, last) * pitch
            val end = (maxOf(head, tail).coerceIn(0f, last) + 1f) * pitch
            val x = if (layoutDirection == LayoutDirection.Ltr) start else size.width - end
            drawRoundRect(OruviaSignal, Offset(x, 0f), Size(end - start, size.height),
                CornerRadius(size.height / 2f))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val source = remember { MutableInteractionSource() }
            val down by source.collectIsPressedAsState()
            val focused by source.collectIsFocusedAsState()
            val scale by animateFloatAsState(if (down) .88f else 1f, spring(.68f, 720f), label = "oruviaTabPress")
            val glyph = when (item.icon) {
                MainTab.Features.icon, MainTab.Features.selectedIcon -> grid
                MainTab.Home.icon, MainTab.Home.selectedIcon -> house
                MainTab.About.icon, MainTab.About.selectedIcon -> info
                else -> null
            }
            val selected = bar.selectedIndex == index
            // A disabled selectable can still consume the compact button's tap.
            val input = if (preview || !bar.interactionReady) Modifier else Modifier
                .selectable(selected, source, indication = null, role = Role.Tab,
                    onClick = { bar.onItemSelected(index) })
                .then(if (bar.hideLabels) Modifier.semantics { contentDescription = item.label } else Modifier)
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                    .then(if (focused) Modifier.border(2.dp, ink, CircleShape) else Modifier)
                    .then(input)
                    .graphicsLayer {
                        val distance = abs(index - (head + tail) * .5f) - abs(head - tail) * .5f
                        val lit = ((.65f - distance) / .3f).coerceIn(0f, 1f)
                        colorFilter = ColorFilter.tint(lerp(ink.copy(alpha = .78f), Color.White, lit))
                        scaleX = scale
                        scaleY = scale
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                val icon = Modifier.size(if (bar.hideLabels) 25.dp else 21.dp)
                if (glyph == null) Image(bar.items[index].icon, null, icon)
                else Canvas(icon) {
                    val pitch = size.minDimension / glyph.size
                    for (y in glyph.indices) for (x in glyph[y].indices) {
                        if (glyph[y][x] == '#') drawCircle(Color.White, pitch * .415f,
                            Offset((x + .5f) * pitch, (y + .5f) * pitch))
                    }
                }
                if (!bar.hideLabels) {
                    if (preview) PreviewTextLine(20.dp, 4.dp, Color.White)
                    else BasicText(
                        item.label, Modifier.padding(horizontal = 4.dp),
                        style = TextStyle(color = Color.White, fontWeight = FontWeight.SemiBold,
                            fontSize = with(LocalDensity.current) { 11.dp.toSp() }),
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactDots(bar: CouiOpen17FloatingBarScope, ink: Color, modifier: Modifier) {
    val opacity = LocalBottomBarContentOpacity.current
    Canvas(modifier.size(28.dp)) {
        val t = ((bar.collapseProgress - .28f) / .72f).coerceIn(0f, 1f)
        if (t <= 0f) return@Canvas
        val pitch = (6f + 3f * t).dp.toPx()
        for (y in -1..1) for (x in -1..1) {
            val active = x == 0 && y == 0
            drawCircle(if (active) OruviaSignal else ink, if (active) 3.5.dp.toPx() else 2.5.dp.toPx(),
                center + Offset(x * pitch, y * pitch), alpha = t * opacity().coerceIn(0f, 1f))
        }
    }
}

// Each glyph has its own dot pitch to keep edges crisp at both full and thumbnail sizes.
private val grid = arrayOf(
    "###..###",
    "###..###",
    "###..###",
    "........",
    "........",
    "###..###",
    "###..###",
    "###..###",
)
private val house = arrayOf(
    "....#....",
    "...#.#...",
    "..#...#..",
    ".#.....#.",
    "##.....##",
    ".#.....#.",
    ".#.###.#.",
    ".#.#.#.#.",
    ".###.###.",
)
private val info = arrayOf(
    "...###...",
    ".##...##.",
    ".#..#..#.",
    "#.......#",
    "#...#...#",
    "#...#...#",
    ".#..#..#.",
    ".##...##.",
    "...###...",
)
