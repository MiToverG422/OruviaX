package com.mi.oruviax.ui

import android.os.Build
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.mi.oruviax.ui.navigation.Page
import com.mi.oruviax.R
import com.mi.oruviax.access.AccessSnapshot
import com.mi.oruviax.access.FrameworkState
import com.mi.oruviax.access.RootState

internal val AccessSnapshot.tone: DawnTone get() = when {
    root == RootState.Checking || framework == FrameworkState.Checking -> DawnTone.Grey
    root == RootState.TimedOut || root == RootState.Unknown || framework == FrameworkState.Unknown -> DawnTone.Grey
    root == RootState.Granted && framework is FrameworkState.Connected -> DawnTone.Dynamic
    else -> DawnTone.Red
}

@Composable
internal fun ColumnScope.HomeContent(
    kit: UiKit, dark: Boolean, toggleHomeCard: () -> Unit, open: (Page) -> Unit,
) {
    val palette = kit.palette
    val access = accessControls(kit)
    val requestCopy = rememberFieldCopy(kit)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HomeSupportNotice(kit)
        HomeOtaCard(kit, dark, LocalAppearance.current.homeClassicCard, toggleHomeCard, tone = access.status.tone) {
            open(Page.Update)
        }
        HomeStatusCards(palette, access, requestCopy)
    }
    DeviceSummary(kit, requestCopy)
    kit.Group(null, listOf<Slot>({
        kit.DataItem(
            title = stringResource(R.string.feature_updates_device),
            modifier = Modifier.testTag("homeDeviceDetails"),
            summary = stringResource(R.string.device_details_summary),
            onClick = { open(Page.DeviceDetails) },
            trailing = { kit.Chevron() },
        )
    }), bottomPadding = 0.dp)
}

@Composable
private fun HomeStatusCards(palette: Palette, access: AccessControls, requestCopy: (String, String) -> Unit) {
    val root = access.status.root
    val rootDetail = if (root == RootState.Granted) access.status.rootVersion ?: access.rootLabel else access.rootLabel
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).testTag("homeVersions"),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        @Composable fun Card(label: Int, detail: String, tag: String, enabled: Boolean, click: () -> Unit) {
            val title = stringResource(label)
            Column(
                Modifier.weight(1f).heightIn(min = 90.dp).fillMaxHeight().clip(palette.shape).background(palette.card)
                    .testTag(tag).combinedClickable(
                        enabled = enabled, role = Role.Button, onClick = click,
                        onLongClickLabel = stringResource(R.string.home_copy_action),
                        onLongClick = { requestCopy(title, detail) },
                    ).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(palette.foreground, 16.sp, FontWeight.Medium))
                BasicText(detail, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(palette.secondary, 13.sp, lineBreak = LineBreak.Heading))
            }
        }
        Card(R.string.home_info_root, rootDetail, "homeRoot", root != RootState.Checking, access.showRoot)
        Card(R.string.home_status_lsp, access.frameworkDetail, "homeFramework", true, access.showFramework)
    }
}

@Composable
private fun DeviceSummary(kit: UiKit, requestCopy: (String, String) -> Unit) {
    val unknown = stringResource(R.string.home_info_unknown)
    val region = rememberHomeRegion()
    @Composable fun Field(label: Int, summary: String, trailing: Slot = {}) {
        val title = stringResource(label)
        val value = summary.ifBlank { unknown }
        if (value == unknown) kit.DataItem(title, value, trailing = trailing)
        else kit.CopyableDataItem(title, value, requestCopy, trailing = trailing)
    }
    // Artwork from ONextBox res/drawable/ic_android_easter_{15,16,17}.xml.
    val artwork = when (Build.VERSION.SDK_INT) {
        35 -> R.drawable.oruviax_home_android_15
        36 -> R.drawable.oruviax_home_android_16
        37 -> R.drawable.oruviax_home_android_17
        else -> null
    }
    val rows = listOf<Slot>(
        {
            Field(R.string.home_info_region, region.summary,
                trailing = { HomeRegionFlag(region) })
        },
        {
            Field(R.string.home_info_android_api,
                summary = stringResource(R.string.home_dash_android_api_format, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
                trailing = {
                    if (artwork != null) Image(painterResource(artwork),
                        stringResource(R.string.home_android_easter_egg, Build.VERSION.SDK_INT - 20),
                        Modifier.size(40.dp).testTag("homeAndroidEasterLogo"))
                })
        },
        { Field(R.string.info_device_model, Build.MODEL) },
        { Field(R.string.home_info_system_version, Build.DISPLAY.ifBlank { Build.VERSION.INCREMENTAL }) },
        {
            val abis = remember { Build.SUPPORTED_ABIS.joinToString(" / ") }
            Field(R.string.home_info_system_architecture, abis)
        },
        { Field(R.string.home_info_system_fingerprint, Build.FINGERPRINT) },
        {
            val kernel = remember { System.getProperty("os.version").orEmpty().lineSequence().first().trim() }
            Field(R.string.home_info_kernel_version, kernel)
        },
    )
    kit.Group(null, rows, bottomPadding = 12.dp)
}

@Composable
private fun HomeSupportNotice(kit: UiKit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("home_notices", Context.MODE_PRIVATE) }
    val key = "coloros_17_priority_dismissed"
    var dismissed by remember(prefs) { mutableStateOf(prefs.getBoolean(key, false)) }
    if (dismissed) return
    val colors = kit.palette
    val ink = colors.foreground.copy(alpha = .7f)
    Row(
        Modifier.fillMaxWidth().background(colors.card, colors.shape)
            .padding(start = 20.dp, top = 20.dp, end = 8.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicText(stringResource(R.string.home_support_notice_title),
                style = TextStyle(colors.foreground, 16.sp, FontWeight.Medium))
            BasicText(stringResource(R.string.home_support_notice_summary), style = TextStyle(ink, 14.sp))
        }
        Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) {
            prefs.edit { putBoolean(key, true) }
            dismissed = true
        }, contentAlignment = Alignment.Center) {
            Glyph(R.drawable.oruviax_features_clear, ink, Modifier.size(20.dp),
                stringResource(R.string.home_support_notice_dismiss))
        }
    }
}
