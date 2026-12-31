package com.mi.oruviax.ui.intro

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.couiopen17.CouiOpen17GroupTitle
import com.mi.oruviax.R
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.InterfaceChoice
import com.mi.oruviax.ui.LiveThemePhone
import com.mi.oruviax.ui.Mode
import com.mi.oruviax.ui.Slot
import com.mi.oruviax.ui.LocalPalette
import com.mi.oruviax.ui.material.ExpressiveGroupTitle
import com.mi.oruviax.ui.UiStyle

@Composable
internal fun Appearance.previewDark(): Boolean = when (mode) {
    Mode.System -> isSystemInDarkTheme()
    Mode.Light -> false
    Mode.Dark -> true
}

@Composable
internal fun IntroAppearance(
    appearance: Appearance,
    preview: (UiStyle) -> Appearance, onChange: (Appearance) -> Unit,
) {
    val dark = appearance.previewDark()
    val kit = appearance.style.kit
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(horizontal = 8.dp).semantics { heading() }) {
            val label = stringResource(R.string.ui_style)
            if (appearance.style.isCoui) CouiOpen17GroupTitle(label) else ExpressiveGroupTitle(label)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            InterfaceChoice.entries.forEach { choice ->
                val sample = remember(choice, appearance) { preview(choice.style) }
                StyleOption(stringResource(choice.label), sample, appearance.style == choice.style,
                    dark, onChange)
            }
        }
        IntroReveal(appearance.style.isCoui) {
            Column(Modifier.padding(horizontal = 8.dp).padding(top = 10.dp)) {
                kit.Group(null, listOf({
                    kit.SwitchItem(stringResource(R.string.smoother_corners), appearance.smoother) {
                        onChange(appearance.copy(smoother = it))
                    }
                }), bottomPadding = 0.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        val options: List<Slot> = Mode.entries.map { mode ->
            @Composable {
                val checked = appearance.mode == mode
                kit.Item(
                    title = stringResource(mode.label),
                    modifier = Modifier.semantics {
                        role = Role.RadioButton
                        selected = checked
                    },
                    onClick = { if (!checked) onChange(appearance.copy(mode = mode)) },
                    trailing = { IntroRadio(checked) },
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).selectableGroup()) {
            kit.Group(stringResource(R.string.theme_mode), options, bottomPadding = 0.dp)
        }
    }
}

@Composable
private fun RowScope.StyleOption(
    label: String, sample: Appearance, checked: Boolean, dark: Boolean,
    onChange: (Appearance) -> Unit,
) {
    val selection by animateFloatAsState(if (checked) 1f else 0f, spring(.76f, 360f), label = "previewSelection")
    val frame = RoundedCornerShape(17.dp)
    val palette = LocalPalette.current
    Column(
        Modifier.weight(1f).clip(frame).selectable(checked, role = Role.RadioButton) {
            if (!checked) onChange(sample)
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.widthIn(max = 102.dp).fillMaxWidth().aspectRatio(9f / 19.5f)
            .clearAndSetSemantics { }
            .graphicsLayer {
                scaleX = .90f + .10f * selection
                scaleY = scaleX
                translationY = (1f - selection) * 3.dp.toPx()
                alpha = .78f + .22f * selection.coerceIn(0f, 1f)
            }
            .border(2.dp, lerp(Color.Transparent, palette.primary, selection.coerceIn(0f, 1f)), frame)
            .padding(3.dp), contentAlignment = Alignment.Center) {
            LiveThemePhone(sample, dark, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(6.dp))
        BasicText(label, style = TextStyle(palette.foreground, 12.sp, FontWeight.Medium, textAlign = TextAlign.Center))
        Spacer(Modifier.height(6.dp))
        IntroRadio(checked)
    }
}
