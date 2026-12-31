package com.mi.oruviax.ui.update

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.R
import com.mi.oruviax.ui.*

/** SettingsMainPage / FeatureExpansionMotion, ONextBox ee2d691. */
@Composable
internal fun ReleaseNotes(
    kit: UiKit, version: String, notes: String, isOffer: Boolean, openNotes: (() -> Unit)? = null,
) {
    var expanded by rememberSaveable(version) { mutableStateOf(true) }
    val details = openNotes == null
    val text = if (notes.isBlank()) stringResource(R.string.no_release_notes) else notes
    val colors = kit.palette
    kit.Group(null, listOf<Slot>({
        kit.Item(stringResource(if (isOffer) R.string.new_version else R.string.version_label), summary = version,
            onClick = openNotes, trailing = { if (openNotes != null) kit.Chevron() })
    }), bottomPadding = if (details) null else 10.dp)
    if (details) Spacer(Modifier.height(8.dp))
    kit.ExpandableGroup(header = {
        val stateLabel = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
        kit.Item(stringResource(R.string.log_title),
            modifier = Modifier.testTag("releaseNotesToggle").semantics { stateDescription = stateLabel },
            onClick = { expanded = !expanded }, trailing = { kit.ExpandArrow(expanded) })
    }, body = {
        kit.NotesBody(text, Modifier.testTag("releaseNotesBody"))
    }, expanded = expanded, bottomPadding = if (details) null else 8.dp)

    if (details && isOffer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 18.dp)) {
            BasicText(stringResource(R.string.notices), style = TextStyle(colors.foreground, 16.sp, FontWeight.Medium))
            stringResource(R.string.notice_body).lines().forEach { line ->
                Spacer(Modifier.height(14.dp))
                BasicText(line, style = TextStyle(colors.secondary, 13.sp, lineHeight = 22.sp))
            }
        }
    }
}

// Original 350 ms arrow morph from ONextBox SettingsComponents.
@Composable
internal fun SettingsExpandArrow(
    expanded: Boolean,
    tint: Color,
) {
    val verticalScale by animateFloatAsState(
        targetValue = if (expanded) -1f else 1f,
        animationSpec = tween(
            durationMillis = 350,
            easing = CubicBezierEasing(0.3f, 0f, 0.1f, 1f),
        ),
        label = "settingsExpandArrowMorph",
    )
    Canvas(modifier = Modifier.size(24.dp)) {
        val intrinsicOffsetX = 4.dp.toPx()
        val scaleX = 1.dp.toPx()
        val scaleY = verticalScale * 1.dp.toPx()
        val centreY = size.height / 2f
        val path = Path().apply {
            fun y(value: Float): Float = centreY + (value - 12f) * scaleY
            moveTo(intrinsicOffsetX + 8.595f * scaleX, y(13.743f))
            cubicTo(
                intrinsicOffsetX + 8.751f * scaleX, y(13.901f),
                intrinsicOffsetX + 8.829f * scaleX, y(13.981f),
                intrinsicOffsetX + 8.921f * scaleX, y(14.003f),
            )
            cubicTo(
                intrinsicOffsetX + 8.973f * scaleX, y(14.016f),
                intrinsicOffsetX + 9.027f * scaleX, y(14.016f),
                intrinsicOffsetX + 9.079f * scaleX, y(14.003f),
            )
            cubicTo(
                intrinsicOffsetX + 9.171f * scaleX, y(13.981f),
                intrinsicOffsetX + 9.249f * scaleX, y(13.901f),
                intrinsicOffsetX + 9.405f * scaleX, y(13.743f),
            )
            lineTo(intrinsicOffsetX + 15.035f * scaleX, y(8f))
            lineTo(intrinsicOffsetX + 16f * scaleX, y(8.975f))
            lineTo(intrinsicOffsetX + 9.795f * scaleX, y(15.202f))
            cubicTo(
                intrinsicOffsetX + 9.489f * scaleX, y(15.509f),
                intrinsicOffsetX + 9.336f * scaleX, y(15.663f),
                intrinsicOffsetX + 9.154f * scaleX, y(15.707f),
            )
            cubicTo(
                intrinsicOffsetX + 9.053f * scaleX, y(15.731f),
                intrinsicOffsetX + 8.947f * scaleX, y(15.731f),
                intrinsicOffsetX + 8.846f * scaleX, y(15.707f),
            )
            cubicTo(
                intrinsicOffsetX + 8.664f * scaleX, y(15.663f),
                intrinsicOffsetX + 8.511f * scaleX, y(15.509f),
                intrinsicOffsetX + 8.205f * scaleX, y(15.202f),
            )
            lineTo(intrinsicOffsetX + 2f * scaleX, y(8.975f))
            lineTo(intrinsicOffsetX + 2.966f * scaleX, y(8f))
            close()
        }
        drawPath(path = path, color = tint)
    }
}
