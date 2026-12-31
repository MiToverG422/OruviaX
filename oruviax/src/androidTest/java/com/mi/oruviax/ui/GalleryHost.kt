package com.mi.oruviax.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.rememberNavBackStack
import com.mi.couiopen17.CouiOpen17ButtonBackdrop
import com.mi.oruviax.R
import com.mi.oruviax.test.R as TestR
import com.mi.oruviax.ui.navigation.Page
import com.mi.oruviax.ui.navigation.Pages
import com.mi.oruviax.ui.season.rememberSeasonCalendar
import kotlinx.coroutines.launch

/** Test-only root. Use the real navigation and settings pages without publishing a gallery route. */
@Composable
internal fun GalleryHost(store: AppearanceStore, update: @Composable (UiKit, Boolean, () -> Unit) -> Unit) {
    var settings by remember(store) { mutableStateOf(store.read()) }
    val gallery = rememberGalleryState()
    val effects = settings.seasons.resolve(rememberSeasonCalendar())
    val scroll = rememberScrollState()
    val displayScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val transition = remember { AppAppearanceTransitionState() }
    // A change of design system replaces the theme subtree. Keep the current route above it.
    val pages = rememberNavBackStack(Page.Main)

    fun apply(next: Appearance) {
        if (transition.isChanging || settings == next) return
        val animate = next.needsTransitionFrom(settings)
        val commit = {
            store.save(next)
            settings = next
        }
        if (animate) scope.launch { transition.change(commit) } else commit()
    }

    fun select(style: UiStyle) {
        if (transition.isChanging) return
        if (style != settings.style) store.save(settings)
        apply(store.read(style))
    }

    val dark = when (settings.mode) {
        Mode.System -> isSystemInDarkTheme()
        Mode.Light -> false
        Mode.Dark -> true
    }
    val style = settings.style
    val kit = style.kit
    CompositionLocalProvider(LocalAppearance provides settings, LocalCardHoliday provides effects.holiday) {
        PageAppearance(transition, pages.last() as Page, dark, effects, canGoBack = pages.size > 1) {
            kit.Pages(Page.Main, stack = pages) { page, open, pop ->
                when (page) {
                    Page.Main -> GalleryPage(kit, settings, dark, gallery, scroll, open, pop, ::apply, ::select)
                    Page.Display -> DisplayThemePage(kit, dark, displayScroll, ::apply, ::select, pop)
                    Page.HolidaysAndSeasons -> HolidaysAndSeasonsPage(kit, effects, ::apply, pop)
                    Page.AppSettings -> AppSettingsPage(kit, open, pop)
                    Page.Update -> update(kit, dark, pop)
                    else -> error("Unexpected gallery destination $page")
                }
            }
        }
    }
}

@Composable
internal fun FeaturePageLayers(style: UiStyle, modifier: Modifier, background: Slot, content: Slot) {
    if (style == UiStyle.COUI) {
        CouiOpen17ButtonBackdrop(modifier, background, content)
    } else {
        Box(modifier) {
            background()
            content()
        }
    }
}

@Composable
private fun GalleryPage(
    kit: UiKit, settings: Appearance, dark: Boolean, gallery: GalleryState,
    scroll: androidx.compose.foundation.ScrollState, open: (Page) -> Unit, pop: () -> Unit,
    apply: (Appearance) -> Unit, select: (UiStyle) -> Unit,
) {
    val style = settings.style
    kit.Frame(
        title = galleryString(TestR.string.gallery), back = pop, navigationBar = true,
        action = {
            Row(horizontalArrangement = Arrangement.spacedBy(if (style == UiStyle.COUI) 10.dp else 0.dp)) {
                kit.Tool(R.drawable.ic_day_night, galleryString(TestR.string.appearance)) {
                    gallery.dialog = Panel.Mode
                }
                kit.Tool(R.drawable.ic_appearance, stringResource(R.string.display_theme)) {
                    open(Page.Display)
                }
            }
        },
        bottom = { kit.StyleBar(style) { select(it) } },
    ) { insets ->
        FeaturePageLayers(
            style, Modifier.fillMaxSize().styleSwipes(!settings.barVisible, style) { select(it) },
            background = {
                if (settings.showsFeatureBackground) {
                    FlowBackground(kit.palette.primary, dark, animate = gallery.animate)
                }
            },
        ) {
            val compact = style == UiStyle.COUI &&
                settings.barMode.visible && with(LocalDensity.current) {
                    val bars = WindowInsets.systemBars
                    LocalWindowInfo.current.containerSize.height -
                        bars.getTop(this) - bars.getBottom(this) < 744.dp.roundToPx()
                }
            kit.PageColumn(insets, scroll,
                drawBehindBottomBar = settings.floatingBar,
                compactHeader = compact) {
                Gallery(kit, style, settings.mode, settings.accent, gallery, insets, compact,
                    onMode = { apply(settings.copy(mode = it)) },
                    onAccent = { apply(settings.copy(accent = it)) },
                    onUpdate = { open(Page.Update) },
                )
                if (style == UiStyle.COUI) {
                    FeatureControls(kit, open) { gallery.dialog = Panel.Mode }
                }
            }
        }
    }
}
