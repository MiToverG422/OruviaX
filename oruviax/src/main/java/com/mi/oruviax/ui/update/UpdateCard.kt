package com.mi.oruviax.ui.update

import com.mi.oruviax.ui.deviceMarketName
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mi.oruviax.R
import com.mi.oruviax.ui.BrandText
import com.mi.oruviax.ui.OruviaXWordmark
import com.mi.oruviax.ui.LocalPalette

/** Port of ONextBox ee2d691 SettingsMainPage: original artwork, type, offsets and compact motion. */
@Composable
internal fun UpdateCard(dark: Boolean, stage: UpdateStage, compact: Boolean) {
    val p by animateFloatAsState(if (compact) 1f else 0f,
        tween(600, easing = FastOutSlowInEasing), label = "softwareUpdateCardCompactProgress")
    val ink = if (dark) Color(0xffececec) else LocalPalette.current.foreground
    val shape = RoundedCornerShape((28f - 4f * p).dp)
    val ratio = .65f + (1.08f - .65f) * p
    val start = (26f - 4f * p).dp
    val end = (36f - 6f * p).dp
    val status = stringResource(when (stage) {
        UpdateStage.Idle -> R.string.version_label
        UpdateStage.Checking -> R.string.check
        UpdateStage.Unpublished -> R.string.no_matching_release
        UpdateStage.Current -> R.string.no_updates
        UpdateStage.Available -> R.string.version_available
        UpdateStage.CheckFailed -> R.string.check_failed
        UpdateStage.Downloading -> R.string.downloading
        UpdateStage.Downloaded -> R.string.downloaded
        UpdateStage.DownloadFailed -> R.string.download_failed
    })
    val device = remember { deviceMarketName() }

    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        // The original aspect ratio is a minimum height. A narrow window or larger
        // fonts can push the two groups apart without shrinking the user's text.
        val minCardHeight = maxWidth / ratio
        val border = ink.copy(alpha = .08f)
        val outline = Modifier.clip(shape).then(if (dark) Modifier else Modifier.border(.5.dp, border, shape))
        Box(Modifier.fillMaxWidth().then(outline)) {
            Image(painterResource(R.drawable.software_update_wave_bg), null, Modifier.matchParentSize(),
                contentScale = ContentScale.Crop)
            Column(
                Modifier.fillMaxWidth().heightIn(min = minCardHeight)
                    .padding(start = start, end = end, top = (28f - 8f * p).dp, bottom = (40f - 8f * p).dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(Modifier.padding(bottom = 12.dp)) {
                    val size = (125f - 33f * p).sp
                    BrandText("1", Color(0xffff625d), size, FontWeight.Bold, size, 5.dp)
                    BrandText("7", if (dark) Color(0xffe8e8e8) else Color(0xff202020),
                        size, FontWeight.Bold, size, 5.dp)
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(status, style = TextStyle(ink, (20f - 4f * p).sp,
                            FontWeight.Medium, lineHeight = (28f - 5f * p).sp))
                        if (stage == UpdateStage.Checking) {
                            Spacer(Modifier.width(6.dp))
                            LoadingIndicator(ink)
                        }
                    }
                    // With the original line heights, these gaps place the status and
                    // logo 114/58 dp above the bottom (95/46 dp when compact).
                    Spacer(Modifier.height(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy((-2).dp)) {
                        OruviaXWordmark(ink, Modifier.size((134f - 25f * p).dp, (38f - 7f * p).dp))
                        BasicText(device, style = TextStyle(ink, (12f - p).sp, FontWeight.Medium,
                            lineHeight = (20f - 4f * p).sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height((24f - 12f * p).dp))
}

@Composable
private fun LoadingIndicator(color: Color) {
    val loop = rememberInfiniteTransition(label = "softwareUpdateLoading")
    val rotation by loop.animateFloat(0f, 360f,
        infiniteRepeatable(tween(800, easing = LinearEasing)), label = "softwareUpdateLoadingRotation")
    Canvas(Modifier.size(16.dp).graphicsLayer { rotationZ = rotation }) {
        val stroke = .5.dp.toPx()
        val diameter = size.minDimension - stroke
        drawArc(color, -90f, 270f, false, Offset(stroke / 2, stroke / 2),
            Size(diameter, diameter), style = Stroke(stroke, cap = StrokeCap.Round))
    }
}
