package com.mi.oruviax.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mi.oruviax.R
import com.mi.oruviax.ui.coui.CouiOpen17Kit
import com.mi.oruviax.ui.coui.OruviaKit
import com.mi.oruviax.ui.material.ExpressiveKit
import com.mi.uifoundation.SettingsListGroup

enum class UiStyle(val icon: Int, val kit: UiKit, private val pageScale: Float) {
    MD3E(R.drawable.ic_md3e, ExpressiveKit, .95f),
    COUI(R.drawable.ic_coui, CouiOpen17Kit, 1f),
    ORUVIA(R.drawable.ic_oruviax_logo, OruviaKit, 1f);

    val isCoui get() = this == COUI || this == ORUVIA

    // ONextBox 78f5058 scales dp and sp together, preserving Android's font preference.
    internal fun pageDensity(system: Density): Density =
        if (pageScale == 1f) system else Density(system.density * pageScale, system.fontScale)
}

/** Only complete renderers have a UiStyle and can be persisted. */
internal enum class InterfaceChoice(val label: Int, val style: UiStyle) {
    Oruvia(R.string.oruvia_ui, UiStyle.ORUVIA),
    Coui(R.string.coui_label, UiStyle.COUI),
    Material(R.string.md3e_label, UiStyle.MD3E),
}

enum class Mode(val label: Int) {
    System(R.string.system), Light(R.string.light), Dark(R.string.dark)
}

enum class Accent(val label: Int, val tone: Color) {
    Default(R.string.default_accent, Color.Unspecified),
    Mint(R.string.mint, Color(0xff008577)),
    Violet(R.string.violet, Color(0xff7850cf)),
    Orange(R.string.orange, Color(0xffc95129))
}

data class Palette(
    val primary: Color,
    val foreground: Color,
    val secondary: Color,
    val card: Color,
    val shape: Shape,
    val onPrimary: Color,
)

data class NavigationItem(val label: String, val icon: Int)

typealias Slot = @Composable () -> Unit

/** Shared pages provide content and events. Library-specific controls stay inside each kit. */
interface UiKit {
    @get:Composable val palette: Palette
    @get:Composable val bodyLarge: TextStyle
    @get:Composable val bodyMedium: TextStyle
    val maxPageWidth: Dp get() = 680.dp
    val clipPageCorners: Boolean get() = false

    @Composable fun Theme(dark: Boolean, accent: Accent, content: Slot)

    /** The decoration receives the themed top-right corner and sits outside the clip. */
    @Composable fun HeroSurface(
        modifier: Modifier, color: Color, source: InteractionSource,
        decoration: (@Composable BoxScope.(CornerSize) -> Unit)? = null, content: Slot,
    )
    @Composable fun HeroSubtitle(text: String, maxLines: Int = 1)
    @Composable fun NotesBody(text: String, modifier: Modifier)

    @Composable fun Frame(
        title: String,
        back: (() -> Unit)?,
        action: Slot,
        bottom: Slot,
        navigationBar: Boolean = back == null,
        content: @Composable (PaddingValues) -> Unit
    )

    @Composable fun TabBar(items: List<NavigationItem>, current: Int, select: (Int) -> Unit)
    @Composable fun StyleBar(current: UiStyle, select: (UiStyle) -> Unit) {
        TabBar(UiStyle.entries.map { NavigationItem(it.name, it.icon) }, current.ordinal) {
            select(UiStyle.entries[it])
        }
    }
    @Composable fun Tool(id: Int, name: String, click: () -> Unit)
    @Composable fun RefreshTool(reading: Boolean, label: String, modifier: Modifier, click: () -> Unit)
    @Composable fun ActionMenu(show: Boolean, dismiss: () -> Unit, labels: List<String>, select: (Int) -> Unit)
    @Composable fun Choice(label: String, selected: Boolean, click: () -> Unit)
    @Composable fun Chevron()
    @Composable fun ExpandArrow(expanded: Boolean) = RoundedExpandArrow(expanded, palette.secondary)
    @Composable fun Group(title: String?, items: List<Slot>, bottomPadding: Dp? = null)
    @Composable fun DataList(
        modifier: Modifier, padding: PaddingValues, groups: List<SettingsListGroup>,
        state: LazyListState = rememberLazyListState(), row: @Composable (Int, Int) -> Unit,
    )
    @Composable fun ContentCard(title: String? = null, bottomPadding: Dp? = null, content: Slot) {
        Group(title, listOf<Slot>({ GroupContent(content) }), bottomPadding)
    }
    /** A custom section within a group, using the same surface as a preference row. */
    @Composable fun GroupContent(content: Slot) = content()
    /** Rows inside one group slot. Each item owns its surface, including custom GroupContent. */
    @Composable fun JoinedRows(items: List<Slot>, modifier: Modifier = Modifier)
    @Composable fun ExpandableRow(expanded: Boolean, header: Slot, body: Slot, modifier: Modifier = Modifier)
    @Composable fun ExpandableRowGroup(
        header: Slot, body: Slot, expanded: Boolean, bottomPadding: Dp? = null, title: String? = null,
    ) {
        Group(title, listOf<Slot>({ ExpandableRow(expanded, header, body) }), bottomPadding)
    }

    /** A text or custom body needs one surface. Lists use ExpandableRowGroup instead. */
    @Composable fun ExpandableGroup(header: Slot, body: Slot, expanded: Boolean, bottomPadding: Dp? = null) {
        ExpandableRowGroup(header, { GroupContent(body) }, expanded, bottomPadding)
    }

    @Composable fun Item(
        title: String,
        modifier: Modifier = Modifier,
        summary: String? = null,
        onClick: (() -> Unit)? = null,
        enabled: Boolean = true,
        trailing: Slot = {},
        leading: Slot? = null,
        below: Slot? = null
    )

    @Composable fun DataItem(
        title: String, summary: String, modifier: Modifier = Modifier,
        onClick: (() -> Unit)? = null, trailing: Slot = {},
    ) = Item(title, modifier, summary, onClick, trailing = trailing)

    @Composable fun JumpItem(title: String, value: String, click: () -> Unit)

    @Composable fun SwitchItem(title: String, checked: Boolean, summary: String? = null,
                               enabled: Boolean = true, change: (Boolean) -> Unit) {
        DefaultSwitchItem(title, checked, summary, enabled, change)
    }

    @Composable fun Toggle(checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit)
    @Composable fun SliderRow(title: String, displayValue: String, enabled: Boolean,
                             resetLabel: String, reset: () -> Unit, isDefault: Boolean, slider: Slot)
    @Composable fun Slider(value: Float, enabled: Boolean, modifier: Modifier, change: (Float) -> Unit)
    @Composable fun Button(label: String, primary: Boolean, modifier: Modifier, click: () -> Unit)
    /** Null is actionable. While busy, read the filled fraction at draw time. */
    @Composable fun ProgressButton(
        label: String, modifier: Modifier, progress: (() -> Float)?,
        materialModifier: Modifier = Modifier, click: () -> Unit,
    )
    @Composable fun Dialog(dialog: DialogSpec?, onDismissFinished: (() -> Unit)? = null)
    @Composable fun Dropdown(title: String, items: List<String>, selected: Int, enabled: Boolean = true,
                             showSwatch: Boolean = false, summary: String? = null,
                             disabledItems: Set<Int> = emptySet(), select: (Int) -> Unit)

    @Composable fun ToggleAction(change: (Boolean) -> Unit): (Boolean) -> Unit = change
    @Composable fun Viewport(scroll: ScrollState, content: Slot) { content() }
}

/** The group owns the outer dividers. Only the switch/slider boundary expands with the slider. */
@Composable
internal fun UiKit.SwitchWithSlider(
    title: Int, checked: Boolean, enabled: Boolean, summary: String? = null,
    change: (Boolean) -> Unit, slider: Slot,
) {
    ExpandableRow(checked, header = {
        FeatureSwitch(title, checked, summary, enabled, change)
    }, body = slider)
}
