package com.mi.oruviax.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.util.lerp
import com.mi.oruviax.BuildConfig
import com.mi.oruviax.R
import kotlin.math.roundToInt

// Fit ColorOS 16 spacing into the OxygenOS 15 height without resizing its type.
private val SpacingScale = Oxygen15CardHeight / 280.dp

private fun Float.smooth(start: Float, end: Float): Float {
    val t = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private class Labels(val version: Placeable, val detail: Placeable, val prefix: Placeable? = null)

/** Progress runs from classic to hybrid. Both directions use the same measured tracks. */
@Composable
internal fun HomeCardLabels(
    marketName: String, progress: Float, dark: Boolean, available: Boolean,
    frame: () -> Int, modifier: Modifier, showRing: Boolean, animateRing: Boolean,
) {
    val version = BuildConfig.VERSION_NAME
    val hybrid = progress >= .5f
    val ink = if (dark) Color(0xFFFBFBFD) else Color(0xFF151929)
    val blend = progress.smooth(.42f, .58f)
    // The classic labels move as one. Reveal the stationary model after the title clears it.
    val classicAlpha = 1f - progress.smooth(.04f, .48f)
    val modelAlpha = progress.smooth(.66f, .96f)
    val ringAlpha = if (showRing) 1f - progress.smooth(0f, .24f) else 0f
    fun node(tag: String, isHybrid: Boolean) = if (hybrid == isHybrid) Modifier.testTag(tag)
        else Modifier.clearAndSetSemantics { }

    Layout(modifier = if (hybrid) modifier else modifier.testTag("homeClassicLabels"), content = {
        OruviaXWordmark(lerpColor(Color.White, ink, blend), Modifier.testTag("homeOtaBrand"), frame)
        if (progress < 1f) {
            val label = classicLabelStyle()
            BasicText(stringResource(R.string.app_name),
                node("homeOtaPrefix", false).clearAndSetSemantics { }, style = label, maxLines = 1)
            BasicText(version, node("homeOtaVersion", false), style = label,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(BuildConfig.VERSION_CHANNEL, node("homeOtaChannel", false),
                style = label.copy(color = Color(0xE6FFFFFF)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (progress > 0f) {
            val label = TextStyle(
                color = ink, fontSize = with(LocalDensity.current) { 16.dp.toSp() },
                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = true),
            )
            BasicText(version, node("homeOtaVersion", true), style = label,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(marketName, node("homeOtaModel", true), style = label,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (ringAlpha > 0f) OruviaCardRing(Modifier.testTag("homeOtaDotRing"), animateRing)
    }) { children, constraints ->
        val width = constraints.maxWidth
        fun spacing(dp: Int) = (dp.dp * SpacingScale).roundToPx()
        fun limit(inset: Int) = Constraints(maxWidth = (width - inset).coerceAtLeast(0))
        val start = ClassicInset.roundToPx()
        val prefixGap = 3.dp.roundToPx()
        val classic = if (progress < 1f) {
            val prefix = children[1].measure(limit(2 * start))
            val reserve = if (available) (UpdatePillWidth + 8.dp).roundToPx() else 0
            val detailWidth = (width - 2 * start - reserve).coerceIn(0, 192.dp.roundToPx())
            Labels(children[2].measure(limit(2 * start + prefix.width + prefixGap)),
                children[3].measure(Constraints(maxWidth = detailWidth)), prefix)
        } else null
        val expanded = if (progress > 0f) {
            val offset = if (classic == null) 1 else 4
            Labels(children[offset].measure(limit(2 * spacing(14))),
                children[offset + 1].measure(limit(2 * spacing(36))))
        } else null
        val from = classic ?: checkNotNull(expanded)
        val to = expanded ?: from
        val drop = progress.smooth(.24f, .86f)
        val title = children[0].measure(Constraints.fixed(
            lerpDp(154.dp, 165.dp, drop).roundToPx().coerceAtMost((width - 2 * start).coerceAtLeast(0)),
            lerpDp(32.dp, 34.dp, drop).roundToPx(),
        ))
        val prefixWidth = from.prefix?.width ?: 0
        // Keep the light above an update offer. Measure against the actual build label so
        // long CI versions and split-screen windows cannot push it through the wordmark.
        val room = if (ringAlpha > 0f) {
            val occupied = maxOf(title.width, prefixWidth + prefixGap + from.version.width, from.detail.width)
            width - 2 * start - occupied - 12.dp.roundToPx()
        } else 0
        val ring = if (room >= 28.dp.roundToPx()) {
            val diameter = minOf(room, (if (available) 48.dp else OruviaRingSize).roundToPx())
            children.last().measure(Constraints.fixed(diameter, diameter))
        } else null
        // about_device_ota_item: y = 24 + 32 + 8, then the measured row height + 4.
        val classicTop = 24.dp.roundToPx()
        val versionTop = classicTop + 32.dp.roundToPx() + 8.dp.roundToPx()
        val channelOffset = maxOf(from.version.height, from.prefix?.height ?: 0) + 4.dp.roundToPx()
        val hybridTitleTop = spacing(40) + to.detail.height + spacing(30)
        val hybridVersionTop = hybridTitleTop + 34.dp.roundToPx() + spacing(8)
        val titleLeft = lerp(start.toFloat(), (width - title.width) / 2f, progress)
        val titleTop = lerp(classicTop.toFloat(), hybridTitleTop.toFloat(), drop)
        val buildX = lerp(start + prefixWidth + prefixGap + from.version.width / 2f, width / 2f, progress)
        val buildY = lerp(versionTop + from.version.height / 2f, hybridVersionTop + to.version.height / 2f, drop)
        val buildWidth = lerp(from.version.width.toFloat(), to.version.width.toFloat(), drop)

        layout(width, constraints.maxHeight) {
            ring?.let {
                val end = if (available) (minOf(room, UpdatePillWidth.roundToPx()) - it.width) / 2 else 0
                val top = if (available) 20.dp.roundToPx() else (ClassicCardHeight.roundToPx() - it.height) / 2
                it.placeRelativeWithLayer(width - start - end - it.width, top) {
                    alpha = ringAlpha
                    scaleX = .80f + .20f * ringAlpha
                    scaleY = scaleX
                }
            }
            title.placeRelative(titleLeft.roundToInt(), titleTop.roundToInt())
            classic?.let { labels ->
                drawLabel(labels.version, buildX, buildY, buildWidth, 1f - blend * blend)
                val prefix = checkNotNull(labels.prefix)
                val left = (buildX - buildWidth / 2f - prefixGap - prefix.width).roundToInt()
                val top = (buildY - prefix.height / 2f).roundToInt()
                fadeLabel(prefix, left, top, classicAlpha)
                fadeLabel(labels.detail, left, top + channelOffset, classicAlpha)
            }
            expanded?.let {
                drawLabel(it.version, buildX, buildY, buildWidth, blend * (2f - blend))
                fadeLabel(it.detail, (width - it.detail.width) / 2, spacing(40), modelAlpha)
            }
        }
    }
}

private fun Placeable.PlacementScope.fadeLabel(label: Placeable, x: Int, y: Int, opacity: Float) {
    if (opacity <= 0f) return
    if (opacity == 1f) label.placeRelative(x, y)
    else label.placeRelativeWithLayer(x, y) { alpha = opacity }
}

private fun Placeable.PlacementScope.drawLabel(
    label: Placeable, x: Float, y: Float, targetWidth: Float, opacity: Float,
) {
    if (opacity <= 0f || label.width == 0) return
    val left = (x - label.width / 2f).roundToInt()
    val top = (y - label.height / 2f).roundToInt()
    if (targetWidth == label.width.toFloat() && opacity == 1f) {
        label.placeRelative(left, top)
    } else {
        label.placeRelativeWithLayer(left, top) {
            scaleX = targetWidth / label.width
            scaleY = scaleX
            alpha = opacity
        }
    }
}
