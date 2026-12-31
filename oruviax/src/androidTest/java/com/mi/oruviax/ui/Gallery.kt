package com.mi.oruviax.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.mi.oruviax.BuildConfig
import com.mi.oruviax.R
import com.mi.oruviax.test.R as TestR
import kotlin.math.roundToInt

private const val DefaultSpeed = .6f

internal enum class Panel { Mode, Reset, Details }

@Stable
internal class GalleryState(animate: Boolean = true, stars: Boolean = true, speed: Float = DefaultSpeed, panel: Panel? = null) {
    var animate by mutableStateOf(animate)
    var stars by mutableStateOf(stars)
    var speed by mutableFloatStateOf(speed)
    var dialog by mutableStateOf(panel)

    fun reset() {
        animate = true
        stars = true
        speed = DefaultSpeed
    }
}

@Composable
internal fun rememberGalleryState() = rememberSaveable(
    saver = listSaver<GalleryState, Any>(
        save = { listOf(it.animate, it.stars, it.speed, it.dialog?.name.orEmpty()) },
        restore = { saved ->
            GalleryState(saved[0] as Boolean, saved[1] as Boolean, saved[2] as Float,
                Panel.entries.firstOrNull { it.name == saved[3] })
        }
    )
) { GalleryState() }

@Composable
internal fun Gallery(
    kit: UiKit, style: UiStyle, mode: Mode, accent: Accent, state: GalleryState, insets: PaddingValues, compact: Boolean,
    onMode: (Mode) -> Unit, onAccent: (Accent) -> Unit, onUpdate: () -> Unit,
) {
    val controls: Slot = { GalleryControls(kit, style, accent, state, onAccent, onUpdate, compact) }
    if (!style.isCoui) {
        HeroCard(style, state)
        controls()
    } else {
        // Keep buttons above the floating bar when the page almost fits. Only the
        // decorative card can shrink. Long pages and larger fonts still scroll.
        val window = LocalWindowInfo.current
        val status = WindowInsets.systemBars
        Layout(
            content = {
                HeroCard(style, state, compact)
                Column { controls() }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { children, constraints ->
            val body = children[1].measure(constraints.copy(minHeight = 0))
            // Reserve the expanded title even during nested scroll so the orbit
            // does not grow as the title collapses. The compact header skips the extra gaps.
            val top = maxOf(insets.calculateTopPadding().roundToPx(), status.getTop(this) + 116.dp.roundToPx())
            val room = window.containerSize.height - top - insets.calculateBottomPadding().roundToPx() -
                (if (compact) 0 else 12.dp.roundToPx()) - body.height
            val minimum = (96f * fontScale.coerceAtLeast(1f) + (if (compact) 0f else 10f)).dp.roundToPx()
            val hero = children[0].measure(constraints.copy(minHeight = 0, maxHeight = maxOf(room, minimum)))
            layout(constraints.maxWidth, hero.height + body.height) {
                hero.placeRelative(0, 0)
                body.placeRelative(0, hero.height)
            }
        }
    }
    val dismiss = { state.dialog = null }
    val dialog = when (state.dialog) {
        Panel.Mode -> kit.ChoiceDialog(galleryString(TestR.string.appearance),
            Mode.entries.map { stringResource(it.label) }, mode.ordinal, dismiss) {
            onMode(Mode.entries[it])
        }
        Panel.Reset -> DialogSpec(
            title = galleryString(TestR.string.reset_title),
            summary = galleryString(TestR.string.reset_body),
            cancel = stringResource(R.string.cancel),
            accept = stringResource(R.string.confirm), dismiss = dismiss,
            confirm = {
                state.reset()
                onAccent(Accent.Default)
                dismiss()
            }
        )
        Panel.Details -> DialogSpec(
            title = galleryString(TestR.string.details),
            summary = when (style) {
                UiStyle.ORUVIA -> stringResource(R.string.oruvia_ui)
                UiStyle.COUI -> galleryString(TestR.string.coui_details, stringResource(R.string.coui_label))
                UiStyle.MD3E -> galleryString(TestR.string.md3_details, BuildConfig.MATERIAL3)
            },
            accept = stringResource(R.string.close), dismiss = dismiss
        )
        null -> null
    }
    // Keep the dialog host present for the COUI exit and predictive back animations.
    kit.Dialog(dialog)
}

@Composable
private fun GalleryControls(
    kit: UiKit, style: UiStyle, accent: Accent, state: GalleryState,
    onAccent: (Accent) -> Unit, onUpdate: () -> Unit, compact: Boolean,
) {
    kit.Group(galleryString(TestR.string.controls), listOf<Slot>(
        {
            kit.Dropdown(galleryString(TestR.string.accent), Accent.entries.map { stringResource(it.label) },
                accent.ordinal, showSwatch = true) { onAccent(Accent.entries[it]) }
        },
        {
            kit.SwitchItem(galleryString(TestR.string.animation), state.animate,
                summary = galleryString(TestR.string.animation_summary)) { state.animate = it }
        },
        {
            val label = galleryString(TestR.string.speed)
            kit.SliderRow(
                title = label, displayValue = galleryString(TestR.string.percent, (state.speed * 100).roundToInt()),
                enabled = state.animate, resetLabel = galleryString(TestR.string.speed_reset),
                reset = { state.speed = DefaultSpeed }, isDefault = state.speed == DefaultSpeed,
            ) {
                kit.Slider(state.speed, state.animate,
                    Modifier.testTag("speed").semantics { contentDescription = label }
                ) { state.speed = it }
            }
        },
        { kit.SwitchItem(galleryString(TestR.string.stars), state.stars) { state.stars = it } }
    ))
    kit.Group(null, listOf<Slot>({
        kit.JumpItem(stringResource(R.string.update), BuildConfig.VERSION_NAME, onUpdate)
    }), bottomPadding = if (compact) 8.dp else null)
    Row(Modifier.padding(horizontal = 24.dp, vertical = if (style == UiStyle.MD3E || compact) 0.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        kit.Button(galleryString(TestR.string.reset), false, Modifier.weight(1f)) { state.dialog = Panel.Reset }
        kit.Button(galleryString(TestR.string.details), true, Modifier.weight(1f)) { state.dialog = Panel.Details }
    }
}
