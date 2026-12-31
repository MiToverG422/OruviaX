package com.mi.uifoundation

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

private val resetFade = tween<Float>(160, easing = CubicBezierEasing(.33f, 0f, .67f, 1f))

/** Keep both labels measured, with one accessible action that changes immediately.
 * A single progress value also lets a drag reverse the fade without a blank frame. */
@Composable
fun SettingsResetAction(
    defaultText: String,
    restoreText: String,
    primary: Color,
    secondary: Color,
    textStyle: TextStyle,
    label: String,
    onClick: () -> Unit,
    isDefault: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val canReset = enabled && !isDefault
    val current = if (isDefault) defaultText else restoreText
    val restoreAlpha = animateFloatAsState(if (isDefault) 0f else 1f, resetFade, label = "restoreLabel")
    val action = if (canReset) Modifier.clickable(
        interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick,
    ) else Modifier
    Box(
        modifier.widthIn(min = 48.dp, max = 160.dp).semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription = label
            text = AnnotatedString(current)
            if (!canReset) {
                disabled()
                stateDescription = current
            }
        }.then(action),
        contentAlignment = Alignment.CenterEnd,
    ) {
        val style = textStyle.copy(
            textAlign = TextAlign.End, fontWeight = FontWeight.Medium, lineHeight = 1.1.em,
        )
        BasicText(
            defaultText, Modifier.clearAndSetSemantics { }.graphicsLayer { alpha = 1f - restoreAlpha.value },
            style = style.copy(color = secondary),
        )
        BasicText(
            restoreText, Modifier.clearAndSetSemantics { }.graphicsLayer { alpha = restoreAlpha.value },
            style = style.copy(color = if (enabled) primary else primary.copy(alpha = primary.alpha * .3f)),
        )
    }
}

/** The value stays with the title, while the restore action keeps a stable trailing edge. */
@Composable
fun SettingsSliderLayout(
    modifier: Modifier = Modifier,
    heading: @Composable () -> Unit,
    action: @Composable (Modifier) -> Unit,
    content: (@Composable () -> Unit)?,
) {
    Column(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 17.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            FlowRow(
                Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) { heading() }
            // Long translations wrap without squeezing out the title.
            action(Modifier.layout { measurable, bounds ->
                val limit = if (bounds.hasBoundedWidth) bounds.maxWidth * 2 / 5 else bounds.maxWidth
                val button = measurable.measure(bounds.copy(maxWidth = limit))
                layout(button.width, button.height) { button.placeRelative(0, 0) }
            })
        }
        if (content != null) Box { content() }
    }
}
