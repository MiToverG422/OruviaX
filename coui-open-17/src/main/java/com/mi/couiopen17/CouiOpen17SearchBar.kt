// Reworked from the inline FeatureSearchBar in MiToverG422/ONextBox.
package com.mi.couiopen17

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Inline instant search. The caller owns the query and filters its local results.
 * Clear keeps the editing session alive. Cancel also releases focus and dismisses IME.
 * The 52 dp host includes the responsive horizontal padding of COUISearchBar.
 * Disable [useOuterPadding] when the list already supplies the margins and row spacing.
 * Disable [animateMaterialOnScroll] to retain the resting glass and lift while pinned.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun CouiOpen17SearchBar(
    state: TextFieldState,
    hint: String,
    clearDescription: String,
    modifier: Modifier = Modifier,
    homeScroll: CouiOpen17PageScroll? = null,
    material: CouiOpen17ToolbarMaterial = CouiOpen17ToolbarMaterial.Default,
    animateMaterialOnScroll: Boolean = true,
    focusOnClear: Boolean = false,
    useOuterPadding: Boolean = true,
    onSearch: (String) -> Unit = {},
    onCancel: () -> Unit = {},
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val imeVisible = WindowInsets.isImeVisible
    var focused by remember { mutableStateOf(false) }
    val empty = state.text.isEmpty()
    val editing = focused || !empty
    val low = systemMenuContour == MaterialContour.ReducedMenu
    val target = if (editing) 1f else 0f
    val widthProgress = animateFloatAsState(target, searchStateSpring(low), label = "Search width")
    val buttonProgress = animateFloatAsState(
        target, searchStateSpring(low, closingButton = !editing), label = "Cancel reveal",
    )
    // Keep the pair mounted through a negative spring overshoot. Releasing
    // the link at the first zero crossing would rebind it on the next bounce.
    val showingButton by remember {
        derivedStateOf { buttonProgress.value != 0f || widthProgress.value != 0f }
    }
    val effects = LocalCouiOpen17Effects.current
    val flat = LocalFlatControls.current
    val shadowProgress = when {
        flat || !animateMaterialOnScroll -> rememberUpdatedState(0f)
        homeScroll == null -> rememberUpdatedState(1f)
        else -> rememberSearchShadow(homeScroll.bar, widthProgress)
    }
    val materialFade = !flat && effects.backgroundBlur
    // Only the explicit hybrid preset animates an extra blur. Settings
    // uses the toolbar tints over the live app-bar overlay at every position.
    val searchRadius = if (animateMaterialOnScroll && materialFade &&
        material == CouiOpen17ToolbarMaterial.BottomBar && homeScroll != null
    ) {
        remember(homeScroll) {
            derivedStateOf {
                val bar = homeScroll.bar
                // Match the pixel-rounded placement in CouiOpen17SearchAppBar.
                searchBlurRadiusPx(bar.heightOffset.roundToInt().toFloat(), bar.expansionPx)
            }
        }
    } else null
    val session = LocalCouiOpen17Render.current
    val native = materialFade && session.native
    val link = if (native && !low) {
        remember(session, session.generation, effects.outline) { SearchMaterialLink() }
    } else null
    val opaqueNative = native && Build.VERSION.SDK_INT == 35
    val dark = LocalCouiOpen17Dark.current
    val secondary = if (flat) CouiOpen17Theme.onSurfaceSecondary else if (dark) Color(0x8AFFFFFF) else Color(0x8A000000)
    val textStyle = TextStyle(
        color = if (flat) CouiOpen17Theme.onSurface else if (dark) Color(0xE6FFFFFF) else Color(0xE6000000),
        fontSize = 15.sp, lineHeight = 20.sp, platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    val window = LocalWindowInfo.current
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f

    Layout(
        modifier = modifier.fillMaxWidth().height(if (useOuterPadding) 52.dp else 40.dp),
        content = {
            SearchCapsule(Modifier.fillMaxSize(), empty, link?.field, shadowProgress, material, searchRadius, widthProgress) {
                Row(
                    Modifier.fillMaxSize().then(LocalCouiOpen17ChromeForeground.current).clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                    ) {
                        if (!focused) requester.requestFocus() else if (!imeVisible) keyboard?.show()
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        if (flat) FlatToolIcon(FlatToolSymbol.Search, null, Modifier.size(20.dp))
                        else Icon(
                            painterResource(R.drawable.coui_open_17_search),
                            contentDescription = null, modifier = Modifier.size(20.dp), tint = secondary,
                        )
                    }
                    BasicTextField(
                        state = state,
                        modifier = Modifier.weight(1f).focusRequester(requester)
                            .onFocusChanged { focused = it.isFocused }
                            .semantics { contentDescription = hint },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = textStyle,
                        cursorBrush = SolidColor(CouiOpen17Theme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        onKeyboardAction = {
                            keyboard?.hide()
                            onSearch(state.text.toString())
                        },
                        decorator = { editor ->
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                                if (empty) Text(
                                    hint, style = textStyle.copy(color = secondary),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                editor()
                            }
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                    if (!empty) {
                        SearchClearButton(clearDescription, dark) {
                            // A detail page may have taken focus. Restore it before clearing
                            // so the host never leaves edit mode between results and history.
                            if (focusOnClear && !focused) requester.requestFocus()
                            state.clearText()
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                }
            }
            if (editing || showingButton) {
                SearchCapsule(
                    modifier = Modifier.graphicsLayer {
                        val t = buttonProgress.value.coerceAtLeast(0f)
                        val fade = t.coerceAtMost(1f)
                        // COUISearchBar.handleStateChangedAnimation extends the editor by
                        // 20 physical pixels on the cancel side, including in RTL.
                        translationX = direction * 20f * (1f - t)
                        // A15 cannot sample behind a translucent native blur view.
                        scaleX = if (opaqueNative) t else .5f + .5f * t
                        scaleY = scaleX
                        alpha = when {
                            opaqueNative -> 1f
                            materialFade -> (fade / .2f).coerceAtMost(1f)
                            else -> fade
                        }
                        // A filtered or offscreen parent isolates Oplus glass from
                        // the window during reveal and again on the spring rebound.
                        if (native) compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                    editorEmpty = null, searchSlot = link?.cancel, shadowProgress = shadowProgress,
                    material = material, searchRadius = searchRadius,
                ) {
                    Text(
                        stringResource(android.R.string.cancel),
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                                role = Role.Button, enabled = editing,
                            ) {
                                state.clearText()
                                keyboard?.hide()
                                if (focused) focus.clearFocus(force = true)
                                onCancel()
                            }
                            .fillMaxHeight()
                            .graphicsLayer {
                                val fade = buttonProgress.value.coerceIn(0f, 1f)
                                if (materialFade) alpha = fade
                                val radius = 30f * (1f - fade)
                                renderEffect = if (effects.animationBlur && materialFade &&
                                    !opaqueNative && radius >= .1f
                                ) BlurEffect(radius, radius, TileMode.Decal) else null
                            }
                            .wrapContentHeight().padding(horizontal = 16.dp),
                        style = textStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            color = if (flat) CouiOpen17Theme.accentText else textStyle.color),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    ) { children, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else window.containerSize.width
        val inset = if (useOuterPadding) {
            searchInsetDp(width / density, window.containerSize.height / density).dp.roundToPx()
                .coerceAtMost(width / 2)
        } else 0
        val space = width - 2 * inset
        val height = minOf(40.dp.roundToPx(), constraints.maxHeight)
        val gap = 10.dp.roundToPx()
        val limit = minOf(152.dp.roundToPx(), (space - gap - 88.dp.roundToPx()).coerceAtLeast(0))
        val button = children.getOrNull(1)?.measure(Constraints(0, limit, height, height))
        val remaining = if (button == null || limit == 0) space else {
            val reserved = ((button.width + gap) * widthProgress.value).toInt()
            (space - reserved).coerceIn(0, space)
        }
        val field = children[0].measure(Constraints.fixed(remaining, height))
        val y = (constraints.maxHeight - height) / 2
        layout(width, constraints.maxHeight) {
            field.placeRelative(inset, y)
            button?.placeRelative(width - inset - button.width, y)
        }
    }
}

@Composable
private fun rememberSearchShadow(bar: OpenBarState, width: State<Float>): State<Float> {
    val travel = with(LocalDensity.current) { HomeMaterialTravel.roundToPx().coerceAtLeast(1) }
    val collapse by remember(bar, travel) {
        derivedStateOf {
            val motion = bar.searchMotion
            // The compact title stays visible on this page. Use its actual
            // measured travel, excluding the extra row hidden only in edit mode.
            val fraction = when {
                motion == null -> -bar.materialOffsetPx(travel) / travel.toFloat()
                motion.editing || motion.progress.value > 0f -> bar.collapsedFraction
                else -> -bar.heightOffset.roundToInt() / bar.expansionPx.coerceAtLeast(1).toFloat()
            }
            if (fraction > .5f) fraction else 0f
        }
    }
    // HomepageImpl updates the shadow *before* clearing noShadowInNormalState.
    // Remember the old flag for this distinct pixel, even across recomposition.
    var lifted by remember(bar) { mutableStateOf(false) }
    val firstLift = remember(bar, collapse) { !lifted }
    SideEffect { lifted = collapse > .5f }
    return remember(collapse, firstLift, width) {
        derivedStateOf { searchShadowProgress(collapse, width.value, firstLift) }
    }
}

@Composable
private fun SearchClearButton(description: String, dark: Boolean, clear: () -> Unit) {
    val input = Modifier.size(36.dp).semantics { contentDescription = description }.clickable(
        interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button,
        onClick = clear,
    )
    if (LocalFlatControls.current) Box(input, contentAlignment = Alignment.Center) {
        FlatToolIcon(FlatToolSymbol.Clear, null, Modifier.size(16.dp))
    } else Canvas(input) {
        drawCircle(if (dark) Color(0x4DFFFFFF) else Color(0x42000000), radius = 9.dp.toPx())
        val d = 3.535.dp.toPx()
        val stroke = 1.6.dp.toPx()
        drawLine(Color.White, center - Offset(d, d), center + Offset(d, d), stroke)
        drawLine(Color.White, center - Offset(d, -d), center + Offset(d, -d), stroke)
    }
}
