package com.mi.oruviax.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.mi.oruviax.LocalLaunchIconVisible
import com.mi.oruviax.R

internal val Oxygen15CardHeight = 234.dp

@Composable
internal fun HomeOtaCard(
    kit: UiKit, dark: Boolean, showClassic: Boolean, onToggle: () -> Unit,
    marketName: String = remember { deviceMarketName() },
    tone: DawnTone = DawnTone.Red,
    onUpdate: () -> Unit,
) {
    val hybridSource = remember { MutableInteractionSource() }
    val classicSource = remember { MutableInteractionSource() }
    val available = LocalUpdateAvailable.current
    val oruvia = LocalAppearance.current.style == UiStyle.ORUVIA
    val active = LocalActiveMainTab.current == MainTab.Home && showClassic
    val frame = rememberClassicLogoFrame(active, available)
    val accent = if (tone == DawnTone.Dynamic) kit.palette.primary else Color.Unspecified
    val morph by animateFloatAsState(
        if (showClassic) 0f else 1f, tween(540, easing = EaseInOut), label = "homeCardStyle",
    )
    val holiday = LocalCardHoliday.current
    // Both the page inset and the gap after a support notice supply 12 dp. Keep the rest
    // below the toolbar, including when its background is opaque or blur is turned off.
    val headroom = if (holiday == null) 0.dp else HolidayMainHeight - 12.dp
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = headroom + lerp(4.dp, 11.dp, morph), bottom = 4.dp),
        contentAlignment = Alignment.TopCenter) {
        val width = maxWidth
        // Both styles rest at the same width. Borrow up to 10 dp from each 16 dp gutter
        // during the swap, keeping the text measured at its final width throughout.
        val stretch = 4f * morph * (1f - morph)
        val cardWidth = width + 20.dp * stretch
        val cardHeight = lerp(ClassicCardHeight, Oxygen15CardHeight, morph)
        kit.HeroSurface(
            modifier = Modifier.requiredWidth(cardWidth).height(cardHeight).testTag("homeHero")
                .observeHeroPress(if (showClassic) classicSource else hybridSource)
                .classicPress(classicSource)
                .combinedClickable(
                    interactionSource = null, indication = null, role = Role.Button,
                    onClickLabel = stringResource(R.string.update), onClick = onUpdate,
                    onLongClickLabel = stringResource(if (showClassic) R.string.home_card_show_hybrid
                        else R.string.home_card_show_classic),
                    onLongClick = onToggle,
                ),
            color = Color.Transparent, source = hybridSource,
            decoration = { topRight ->
                if (holiday == null) return@HeroSurface
                val inset = with(LocalDensity.current) {
                    val size = Size(cardWidth.toPx(), cardHeight.toPx())
                    (topRight.toPx(size, this).toDp() - 11.dp).coerceAtLeast(0.dp)
                }
                HolidayDecoration(holiday, dark, inset)
            },
        ) {
            Box(Modifier.fillMaxSize().testTag("homeOtaContent"), contentAlignment = Alignment.Center) {
                if (oruvia && morph < 1f) {
                    Spacer(Modifier.matchParentSize().background(OruviaCardSurface))
                } else if (morph < 1f) {
                    val wash = remember(tone, accent) { classicGradient(tone, accent) }
                    Spacer(Modifier.matchParentSize().background(wash))
                }
                if (morph > 0f) {
                    DawnBackground(dark, tone, accent, Modifier.matchParentSize().graphicsLayer { alpha = morph })
                }
                HomeCardLabels(marketName, morph, dark, available, frame, Modifier.width(width).fillMaxHeight(),
                    showRing = oruvia, animateRing = active || LocalThemePreview.current)
                if (available && morph < .22f) ClassicUpdatePill(1f - morph / .22f)
            }
        }
    }
}

@Composable
private fun DawnBackground(dark: Boolean, tone: DawnTone, accent: Color, modifier: Modifier) {
    val renderer = remember(dark, tone, accent) { DawnRenderer(dark, tone, accent) }
    // The pager and navigation stack can dispose the card. Keep its settled frame on
    // return, but allow a fresh entrance after a deliberate switch to classic and back.
    var entered by rememberSaveable { mutableStateOf(false) }
    val clock = remember { Animatable(if (entered) 1f else 0f) }
    val covered = LocalLaunchIconVisible.current
    LaunchedEffect(covered) {
        if (!entered) {
            if (covered) clock.snapTo(0f) else {
                clock.animateTo(1f, tween(1000, easing = LinearEasing))
                entered = true
            }
        }
    }
    // Reading the clock here invalidates just the drawing layer, never the labels or pager.
    Canvas(modifier) {
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width, size.height, clock.value) }
    }
}
