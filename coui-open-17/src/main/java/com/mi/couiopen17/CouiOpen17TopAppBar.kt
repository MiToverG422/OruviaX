package com.mi.couiopen17

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.EaseOutQuad
import androidx.compose.animation.core.tween
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.roundToInt

@Stable
class CouiOpen17PageScroll internal constructor(
    val content: ScrollState,
    internal val bar: OpenBarState,
) {
    val searchContentAlpha: Float get() = bar.searchMotion?.contentAlpha ?: 1f

    // An edge drag can pin the header even if the list started at zero.
    // Save both coordinates before scrolling into temporary editing rows.
    class Position internal constructor(internal val pixels: Int, internal val collapsed: Float)

    fun capturePosition() = Position(content.value, bar.collapsedFraction)

    suspend fun restorePosition(position: Position) {
        content.animateScrollTo(position.pixels, tween(200))
        bar.restoreCollapse(position.collapsed)
    }
}

@Composable
fun rememberCouiOpen17PageScroll(): CouiOpen17PageScroll {
    val list = rememberScrollState()
    val header = rememberCouiOpen17BarState(true, list)
    return remember(list, header) { CouiOpen17PageScroll(list, header) }
}

@Composable
internal fun rememberCouiOpen17BarState(collapsible: Boolean, scroll: ScrollState? = null): OpenBarState {
    val physics = rememberSplineBasedDecay<Float>()
    val saver = remember(physics, collapsible, scroll) {
        // Keep the saved pair in signed scroll coordinates. Search springs are transient.
        listSaver<OpenBarState, Float>(
            save = { bar -> listOf(bar.restingOffset, bar.contentOffset) },
            restore = { (header, child) -> OpenBarState(physics, collapsible, header, child, scroll) },
        )
    }
    return rememberSaveable(collapsible, scroll, saver = saver) {
        OpenBarState(physics, collapsible, scroll = scroll)
    }
}

/**
 * A tab owns one budget of positive pixels consumed before its list can move.
 * The editor can temporarily drive the visible header independently of this budget.
 */
@Stable
internal class OpenBarState(
    private val decay: DecayAnimationSpec<Float>,
    private val collapsible: Boolean,
    height: Float = 0f,
    content: Float = 0f,
    private val scroll: ScrollState? = null,
) : NestedScrollConnection {
    var expansionPx by mutableIntStateOf(0)
        private set
    var contentOffset by mutableFloatStateOf(content)
        private set
    var searchMotion: SearchHeaderMotion? by mutableStateOf(null)

    private var spent by mutableFloatStateOf(if (collapsible) maxOf(0f, -height) else 0f)
    private val listMoved get() = scroll?.canScrollBackward == true
    private val budget get() = expansionPx.toFloat()
    private val pinned get() = listMoved || (expansionPx > 0 && spent >= budget)
    // A single folder still has a collapsible title, even without a scrollable list.
    private val titleAnchor get() = if (collapsedFraction > .5f) budget else 0f

    // The committed anchor may be saved before the first measurement after a restore.
    val restingOffset: Float get() = if (listMoved && expansionPx > 0) -budget else -spent
    val collapsedFraction: Float get() = when {
        pinned -> 1f
        expansionPx == 0 -> 0f
        else -> spent / budget
    }

    // The capsule, background overlay and heading must all sample the SAME spring.
    val heightOffset: Float get() {
        val animation = searchMotion ?: return restingOffset
        return -budget * animation.position.value.coerceIn(0f, 1f)
    }

    fun measure(expansion: Int) {
        val next = if (collapsible) expansion.coerceAtLeast(0) else 0
        val used = if (pinned) next.toFloat() else minOf(spent, next.toFloat())
        expansionPx = next
        spent = used
    }

    fun restoreCollapse(fraction: Float) {
        if (listMoved || searchMotion?.editing == true) return
        searchMotion?.response = if (fraction > collapsedFraction) .2f else .1f
        spent = fraction * budget
    }

    fun materialOffsetPx(travel: Int): Int {
        // A short home heading finishes first. The remaining blur travel belongs
        // to the list. Search already has a full-height animated heading.
        val extra = when {
            searchMotion != null || !pinned -> 0f
            scroll != null -> scroll.value.toFloat()
            else -> maxOf(0f, -contentOffset)
        }
        return (heightOffset - extra).roundToInt().coerceIn(-travel.coerceAtLeast(0), 0)
    }

    fun blurAlpha(revealPx: Float): Float {
        val pixels = when {
            searchMotion != null -> -heightOffset
            listMoved -> return 1f
            scroll == null && spent == 0f -> -contentOffset
            else -> spent
        }
        if (pixels <= 0f) return 0f
        return if (pixels >= revealPx) 1f else pixels / revealPx
    }

    fun setSearchEditing(editing: Boolean) {
        val editor = searchMotion ?: return
        if (editor.editing == editing) return
        // The editor can hide the compact title without spending any more
        // scroll. Preserve the original anchor across rapid cancel / re-entry.
        if (editing && editor.progress.value == 0f && expansionPx > 0) {
            spent = titleAnchor
        }
        editor.changeMode(editing)
    }

    fun searchEditOffset(row: Int) =
        -(row * (searchMotion?.progress?.value ?: 0f).coerceIn(0f, 1f)).roundToInt()

    private fun takeScroll(dy: Float): Offset {
        if (dy == 0f || !collapsible || searchMotion?.editing == true) return Offset.Zero
        if (listMoved) {
            spent = budget
            return Offset.Zero
        }
        val before = spent
        spent = (before - dy).coerceIn(0f, budget)
        if (before == spent) return Offset.Zero
        searchMotion?.response = if (spent > before) .2f else .1f
        return Offset(0f, before - spent)
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource) =
        takeScroll(minOf(available.y, 0f))

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (scroll == null) contentOffset += consumed.y
        return takeScroll(maxOf(available.y, 0f))
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val editor = searchMotion
        if (editor != null) {
            if (!editor.editing && !listMoved) {
                editor.response = SearchHeaderMotion.Attach
                spent = titleAnchor
            }
            return Velocity.Zero
        }
        if (available.y > 0f) contentOffset = 0f
        if (pinned || spent <= 0f || expansionPx == 0) return Velocity.Zero
        val range = budget
        val glide = Animatable(spent)
        glide.updateBounds(0f, range)
        // Compose hands any velocity left at a bound to the next nested parent.
        val update: Animatable<Float, *>.() -> Unit = {
            if (!listMoved && budget == range) spent = value
        }
        var used = 0f
        if (abs(available.y) > 1f) {
            val stop = glide.animateDecay(-available.y, decay, block = update)
            used = available.y + stop.endState.velocity
        }
        if (!listMoved && budget == range && spent > 0f && spent < range) {
            val anchor = if (spent * 2 >= range) range else 0f
            glide.animateTo(anchor, tween(180, easing = EaseOutQuad), initialVelocity = 0f, block = update)
        }
        return Velocity(0f, used)
    }
}

private val HeadingCurve = CubicBezierEasing(.33f, 0f, .67f, 1f)

/** Search and Settings keep their 116 dp expanded layouts. All three share
 * the title transition and reserve the trailing action in the compact row. */
@Composable
internal fun CouiOpen17TopAppBar(
    title: String,
    color: Color,
    settingsHeading: Boolean,
    state: OpenBarState,
    searchHeading: Boolean = false,
    actions: @Composable () -> Unit,
) {
    val compact = searchHeading && LocalConfiguration.current.screenHeightDp < 420
    val foreground = if (searchHeading) LocalCouiOpen17ChromeForeground.current else Modifier
    val contentFade = if (!searchHeading) Modifier else Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = state.searchMotion?.contentAlpha ?: 1f
    }
    val palette = CouiOpen17Theme.colorScheme
    // A bright app icon can scroll directly behind the compact title.
    // Use the same feathered text edge for both sizes during the handoff.
    val textStyle = CouiOpen17Theme.textStyles.main
    val titleStyle = if (searchHeading && !LocalFlatControls.current && LocalCouiOpen17Effects.current.backgroundBlur) {
        textStyle.copy(shadow = Shadow(palette.surface.copy(alpha = .65f),
            blurRadius = with(LocalDensity.current) { 1.5.dp.toPx() }))
    } else textStyle
    val ink by animateColorAsState(palette.onSurface, tween(50), label = "Heading ink")
    val expandedSize = if (settingsHeading) 40.sp else CouiOpen17Theme.textStyles.title1.fontSize
    val compactSize = if (settingsHeading) with(LocalDensity.current) { 18.dp.toSp() } else 18.sp
    val sides = WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)
    val safe = sides.union(WindowInsets.systemBars.only(WindowInsetsSides.Top))
    Layout(
        content = {
            Text(title, modifier = foreground, style = titleStyle, fontWeight = FontWeight.SemiBold, fontSize = expandedSize,
                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title, modifier = foreground, style = titleStyle, fontWeight = FontWeight.Medium, fontSize = compactSize,
                color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box { actions() }
        },
        modifier = Modifier.fillMaxWidth().background(color).windowInsetsPadding(safe)
            .clipToBounds().then(contentFade)
            .pointerInput(Unit) { detectTapGestures { } },
    ) { slots, limits ->
        val (headlineSlot, captionSlot, controlsSlot) = slots
        val width = limits.maxWidth
        val fixed = 52.dp.roundToPx()
        val start = if (settingsHeading) 24.dp.roundToPx() else 16.dp.roundToPx()
        val end = 16.dp.roundToPx()
        val space = limits.copy(minWidth = 0, minHeight = 0)
        val controls = controlsSlot.measure(space.copy(maxWidth = maxOf(0, width - end)))
        val controlsY = fixed / 2 - controls.height / 2
        val beforeControls = if (settingsHeading) 10.dp.roundToPx() else 8.dp.roundToPx()
        val reserved = if (controls.width == 0) start else end + controls.width + beforeControls
        val captionWidth = maxOf(0, width - start - reserved)
        val headlineWidth = if (settingsHeading || compact) captionWidth else maxOf(0, width - 2 * start)
        val headline = headlineSlot.measure(space.copy(maxWidth = headlineWidth))
        val caption = captionSlot.measure(space.copy(maxWidth = captionWidth))
        val room = when {
            settingsHeading -> maxOf(116.dp.roundToPx(), controlsY + controls.height + headline.height + 18.dp.roundToPx())
            compact -> maxOf(54.dp.roundToPx(), headline.height) + 10.dp.roundToPx()
            else -> maxOf((if (searchHeading) HomeMaterialTravel else 107.dp).roundToPx(),
                54.dp.roundToPx() + headline.height + 12.dp.roundToPx())
        }
        val startY = when {
            settingsHeading -> room - 18.dp.roundToPx() - headline.height
            compact -> ((fixed - headline.height) / 2).coerceAtLeast(0)
            else -> 54.dp.roundToPx()
        }
        val captionY = fixed / 2 - caption.height / 2
        val travel = room - fixed
        state.measure(travel)
        val displacement = state.heightOffset.roundToInt()
        val editOffset = if (searchHeading) state.searchEditOffset(fixed) else 0
        val fraction = (-displacement.toFloat() / travel.coerceAtLeast(1)).coerceIn(0f, 1f)
        val rtl = layoutDirection == LayoutDirection.Rtl
        val ratio = compactSize.toPx() / expandedSize.toPx()
        layout(width, limits.constrainHeight(room + displacement + editOffset)) {
            if (editOffset == -fixed) return@layout
            // Only one glyph run contributes pixels and accessibility semantics.
            if (fraction >= .9999f) {
                caption.placeRelative(start, captionY + editOffset)
            } else {
                val eased = HeadingCurve.transform(fraction)
                val y = lerp(startY, travel + captionY, eased) + displacement
                val zoom = lerp(1f, ratio, eased)
                headline.placeRelativeWithLayer(start, y + editOffset) {
                    transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0f)
                    scaleX = zoom
                    scaleY = zoom
                }
            }
            controls.placeRelative(width - end - controls.width, controlsY + editOffset)
        }
    }
}
