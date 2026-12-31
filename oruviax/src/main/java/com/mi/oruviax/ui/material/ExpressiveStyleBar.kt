@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mi.oruviax.ui.material

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mi.oruviax.ui.LocalThemePreview
import com.mi.oruviax.ui.NavigationItem
import com.mi.oruviax.ui.appearanceChangeBottomBar
import com.mi.uifoundation.LocalBottomBarContentOpacity
import com.mi.uifoundation.LocalPreviewTextPlaceholders
import com.mi.uifoundation.PreviewTextLine
import com.mi.uifoundation.snowSurface

// ONextBox 78f5058 offers a short navigation bar and a compact floating variant.
@Composable
internal fun ExpressiveTabBar(items: List<NavigationItem>, current: Int, floating: Boolean, hideLabels: Boolean, select: (Int) -> Unit) {
    val preview = LocalThemePreview.current
    val modifier = if (preview) Modifier else Modifier.appearanceChangeBottomBar()
    val safe = if (preview) WindowInsets(0.dp) else WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val colors = MaterialTheme.colorScheme
    if (!floating) {
        ShortNavigationBar(
            modifier = modifier.snowSurface(capsule = false), containerColor = colors.surfaceContainer,
            windowInsets = safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        ) {
            items.forEachIndexed { index, item ->
                ShortNavigationBarItem(
                    selected = current == index, onClick = { select(index) },
                    icon = { Icon(painterResource(item.icon), item.label.takeIf { hideLabels }) },
                    label = if (hideLabels) null else ({
                        if (LocalPreviewTextPlaceholders.current) {
                            PreviewTextLine(20.dp, 4.dp, LocalContentColor.current.copy(alpha = .7f))
                        } else Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }),
                )
            }
        }
        return
    }

    val contentOpacity = LocalBottomBarContentOpacity.current
    val inset = if (preview) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(
        modifier.fillMaxWidth().windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
            .padding(bottom = if (inset > 0.dp) inset + 8.dp else 16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier.testTag("materialFloatingBarSurface").snowSurface(capsule = true),
            shape = CircleShape, color = colors.surfaceContainerHigh, tonalElevation = 3.dp, shadowElevation = 6.dp,
        ) {
            Row(
                Modifier.height(56.dp)
                    .graphicsLayer { alpha = contentOpacity().coerceIn(0f, 1f) }
                    .padding(horizontal = 6.dp, vertical = 5.dp).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items.forEachIndexed { index, item ->
                    val selected = current == index
                    val showTitle = selected && !hideLabels
                    val background by animateColorAsState(
                        if (selected) colors.primaryContainer else Color.Transparent,
                        tween(250, easing = FastOutSlowInEasing), label = "floatingTabBackground",
                    )
                    val ink by animateColorAsState(
                        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        tween(250, easing = FastOutSlowInEasing), label = "floatingTabInk",
                    )
                    Row(
                        Modifier.fillMaxHeight().defaultMinSize(minWidth = 48.dp)
                            .clip(CircleShape).background(background)
                            .selectable(selected, role = Role.Tab) { select(index) }
                            .padding(horizontal = if (showTitle) 14.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(painterResource(item.icon), item.label.takeUnless { showTitle }, tint = ink)
                        AnimatedVisibility(
                            visible = showTitle,
                            enter = expandHorizontally(tween(250), expandFrom = Alignment.Start) + fadeIn(tween(250)),
                            exit = shrinkHorizontally(tween(250), shrinkTowards = Alignment.Start) + fadeOut(tween(250)),
                        ) {
                            if (LocalPreviewTextPlaceholders.current) {
                                PreviewTextLine(20.dp, 4.dp, ink.copy(alpha = .7f), Modifier.padding(start = 8.dp))
                            } else Text(
                                item.label, Modifier.padding(start = 8.dp), color = ink,
                                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
                            )
                        }
                    }
                }
            }
        }
    }
}
