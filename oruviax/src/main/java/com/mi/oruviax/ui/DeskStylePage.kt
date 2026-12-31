package com.mi.oruviax.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.mi.couiopen17.CouiOpen17ResetRow
import com.mi.couiopen17.CouiOpen17SegmentedControl
import com.mi.couiopen17.CouiOpen17SectionSlider
import com.mi.couiopen17.CouiOpen17SettingsSlider
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.oruviax.R
import com.mi.oruviax.ui.navigation.LocalFeatureOwner
import kotlin.math.roundToInt

@Composable
internal fun DeskStylePage(kit: UiKit, dark: Boolean, back: () -> Unit) {
    val storage = checkNotNull(LocalDeskStorage.current)
    val reset = stringResource(R.string.season_restore)
    kit.Frame(stringResource(R.string.desk_customise), back, action = {}, bottom = {}) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Resolve against the viewport before entering the unbounded scrolling column.
            val available = (maxHeight - insets.calculateTopPadding()).coerceAtLeast(0.dp)
            val previewHeight = (available * .34f).coerceAtMost(198.dp)
            kit.PageColumn(insets) {
                DeskPreview(kit, dark, Modifier.height(previewHeight))
                Spacer(Modifier.height(16.dp))
                kit.ExpandableRowGroup(
                    header = {
                        Box(Modifier.testTag("deskFollowSystem")) {
                            kit.SwitchItem(stringResource(R.string.system), storage.followSystem) {
                                storage.changeFollowSystem(it)
                            }
                        }
                    },
                    body = { DeskManualSettings(kit, storage, reset) },
                    expanded = !storage.followSystem,
                )
                kit.Group(stringResource(R.string.desk_effects), listOf<Slot>({
                    Box(Modifier.testTag("deskIconGlow")) {
                        kit.SwitchItem(stringResource(R.string.desk_icon_glow), storage.style.iconGlow) {
                            storage.changeGlow(it)
                        }
                    }
                }))
                kit.Button(reset, primary = false,
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("deskReset")) {
                    storage.resetStyle()
                }
            }
        }
    }
}

@Composable
private fun DeskManualSettings(kit: UiKit, storage: DeskStorage, reset: String) {
    val defaults = DeskFactoryStyle
    val style = storage.style
    val haptics = LocalHapticFeedback.current
    fun change(next: DeskStyle, haptic: Boolean = true) {
        // An outgoing row can still receive input during the collapse animation.
        if (storage.followSystem || next == storage.style) return
        if (haptic) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        storage.changeStyle(next)
    }
    val flat = LocalAppearance.current.style == UiStyle.ORUVIA
    kit.JoinedRows(buildList<Slot> {
        add {
            kit.Item(stringResource(R.string.desk_width), below = {
                CouiOpen17SegmentedControl(
                    labels = (3..5).map { stringResource(R.string.desk_columns, it) },
                    selectedIndex = style.columns - 3,
                    onSelect = { change(storage.style.copy(columns = it + 3)) },
                    modifier = Modifier.testTag("deskColumns").padding(bottom = 8.dp),
                )
            })
        }
        add {
            DeskSlider(R.string.desk_icon_size, "deskSize", style.iconSize, defaults.iconSize, 0..100,
                "${style.iconDp.toInt()} dp", reset,
            ) { value, haptic -> change(storage.style.copy(iconSize = value), haptic) }
        }
        add {
            val shape = when (style.corner) {
                2 -> R.string.desk_circle
                1 -> R.string.desk_superellipse
                else -> R.string.desk_rect
            }
            DeskSlider(R.string.desk_radius, "deskRadius", style.corner, defaults.corner, 0..2,
                stringResource(shape), reset, sectioned = true,
            ) { value, haptic -> change(storage.style.copy(corner = value), haptic) }
        }
        add {
            DeskSlider(R.string.desk_label_size, "deskFont", style.fontIndex, defaults.fontIndex, 0..4,
                "${style.nameDp} dp", reset, enabled = !style.hideLabels, sectioned = true,
            ) { value, haptic -> change(storage.style.copy(fontIndex = value), haptic) }
        }
        add {
            Box(Modifier.testTag("deskHideLabels")) {
                kit.SwitchItem(stringResource(R.string.desk_hide_labels), style.hideLabels) {
                    change(storage.style.copy(hideLabels = it), haptic = false)
                }
            }
        }
        if (flat) return@buildList
        add {
            Box(Modifier.testTag("deskFolderBlur")) {
                kit.SwitchItem(stringResource(R.string.desk_folder_blur), style.folderBlur) {
                    change(storage.style.copy(folderBlur = it), haptic = false)
                }
            }
        }
        add {
            Box(Modifier.testTag("deskFolderLight")) {
                kit.SwitchItem(stringResource(R.string.desk_folder_light), style.folderLight) {
                    change(storage.style.copy(folderLight = it), haptic = false)
                }
            }
        }
    })
}

@Composable
private fun DeskSlider(
    label: Int, tag: String, value: Int, default: Int, range: IntRange, display: String, reset: String,
    enabled: Boolean = true, sectioned: Boolean = false, change: (Int, Boolean) -> Unit,
) {
    val title = stringResource(label)
    CouiOpen17ResetRow(
        title = title, value = display, resetLabel = "$reset · $title",
        onReset = { change(default, true) }, isDefault = value == default, enabled = enabled,
    ) {
        val modifier = Modifier.fillMaxWidth().testTag(tag)
        if (sectioned) CouiOpen17SectionSlider(value, { change(it, false) }, modifier, enabled, range)
        else CouiOpen17SettingsSlider(value.toFloat(), { change(it.roundToInt(), true) },
            modifier = modifier, enabled = enabled,
            valueRange = range.first.toFloat()..range.last.toFloat(), steps = range.last - range.first - 1)
    }
}

@Composable
private fun DeskPreview(kit: UiKit, dark: Boolean, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()
        .testTag("deskPreview")) {
        val pageWidth = maxWidth
        val flow = LocalAppearance.current.showsFeatureBackground
        val depth = remember { DeskDepth() }
        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp).clip(kit.palette.shape)
            .background(kit.palette.card).testTag("deskPreviewBackground"),
            contentAlignment = androidx.compose.ui.Alignment.Center) {
            CompositionLocalProvider(LocalFeatureOwner provides null, LocalDeskDepth provides depth) {
                Box(Modifier.matchParentSize()) {
                    DeskWallpaper(kit.palette.primary, dark, active = false,
                        background = if (flow) CouiOpen17Theme.surface else kit.palette.card)
                }
                DeskDemo(Modifier.requiredWidth(pageWidth))
            }
        }
    }
}
