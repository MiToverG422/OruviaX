package com.mi.oruviax

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.season.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SeasonPageTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun row(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun tapRow(id: Int) {
        // The expanded header overlays the scroll viewport. A reverse scroll can leave the
        // target under the toolbar even after Compose considers it visible.
        val target = row(id).performScrollTo()
        val viewport = target.onAncestors().filterToOne(
            hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        val center = viewport.fetchSemanticsNode().boundsInRoot.center.y
        val y = target.fetchSemanticsNode().boundsInRoot.center.y
        if (y < center / 2) {
            viewport.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
                check(scroll(0f, y - center)) { "Could not scroll season row $id below the toolbar" }
            }
        }
        target.assertIsDisplayed().performClick()
    }
    private fun pick(id: Int, option: Int) {
        tapRow(id)
        rule.onNode(hasText(rule.activity.getString(option)) and hasAnyAncestor(isPopup())).performClick()
        rule.waitForIdle()
    }

    private fun back() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
    private fun snow(enabled: Boolean) {
        val layer = rule.onNodeWithTag("winterSnowfall", useUnmergedTree = true)
        if (enabled) layer.assertIsDisplayed() else layer.assertDoesNotExist()
    }

    @Test fun preferencesDriveRealLayersAndSurviveRecreation() {
        val store = AppearanceStore(rule.activity.getSharedPreferences("appearance", Context.MODE_PRIVATE))
        val saved = store.read()
        try {
            rule.onNodeWithTag("mainPages").performTouchInput { swipeLeft() }
            rule.onNode(hasText(rule.activity.getString(R.string.app_settings)) and hasClickAction())
                .scrollAboveBar(rule).performClick()
            row(R.string.holidays_and_seasons).performClick()
            row(R.string.season_restore).performScrollTo().performClick()
            row(R.string.season_christmas_dates).assertExists()
            val today = LocalDate.now()
            val month = today.monthValue
            pick(R.string.season_division, R.string.season_south)
            row(R.string.season_south_dates).assertExists()
            snow(month in 6..8)
            pick(R.string.season_division, R.string.season_north)
            row(R.string.season_north_dates).assertExists()
            snow(month == 12 || month <= 2)
            pick(R.string.season_division, R.string.season_solar_terms)
            rule.onNodeWithText(rule.activity.getString(R.string.season_solar_hint), substring = true).assertExists()
            snow(SeasonSchedule.on(today, SeasonDivision.SolarTerms).current == SolarSeason.Winter)
            rule.activityRule.scenario.recreate()
            row(R.string.season_solar_terms).assertExists()
            UiStyle.entries.forEach { assertEquals(SeasonDivision.SolarTerms, store.read(it).seasons.division) }
            pick(R.string.season_division, R.string.season_none)
            snow(false)
            val layers = listOf(R.string.season_spring to "seasonSpring", R.string.season_summer to "seasonSummer",
                R.string.season_autumn to "seasonAutumn")
            for ((id, tag) in layers) {
                pick(id, R.string.season_always_on)
                if (id == R.string.season_spring) pick(R.string.season_effect_amount, R.string.season_effect_light)
                assertEquals(EffectAmount.Light, store.read().seasons.effectAmount)
                for ((_, name) in layers) {
                    val layer = rule.onNodeWithTag(name, useUnmergedTree = true)
                    if (name == tag) layer.assertIsDisplayed() else layer.assertDoesNotExist()
                }
                snow(false)
            }
            pick(R.string.season_winter, R.string.season_always_on)
            rule.onNodeWithTag("seasonAutumn", useUnmergedTree = true).assertDoesNotExist()
            snow(true)
            assertEquals(EffectAmount.Light, store.read().seasons.effectAmount)
            pick(R.string.season_effect_amount, R.string.season_effect_heavy)
            tapRow(R.string.season_effects_enabled)
            snow(false)
            row(R.string.season_effect_amount).assertIsNotEnabled()
            rule.activityRule.scenario.recreate()
            tapRow(R.string.season_effects_enabled)
            snow(true)
            val configured = SeasonSettings(division = SeasonDivision.None, ambient = EffectChoices(pinned = SolarSeason.Winter),
                effectAmount = EffectAmount.Heavy)
            UiStyle.entries.forEach { assertEquals(configured, store.read(it).seasons) }
            pick(R.string.season_winter, R.string.season_always_off)
            snow(false)
            row(R.string.season_effect_amount).assertIsEnabled()
            pick(R.string.season_summer, R.string.season_always_on)
            rule.onNodeWithTag("seasonSummer", useUnmergedTree = true).assertIsDisplayed()
            pick(R.string.season_effect_amount, R.string.season_effect_default)
            assertEquals(EffectAmount.Default, store.read().seasons.effectAmount)
            for ((id, _) in layers) pick(id, R.string.season_always_off)
            row(R.string.season_effect_amount).assertIsNotEnabled()
            pick(R.string.season_dragon_boat, R.string.season_always_on)
            assertEquals(Holiday.DragonBoat, store.read().seasons.holidays.pinned)
            pick(R.string.season_christmas, R.string.season_always_on)
            assertEquals(SeasonMode.Auto, store.read().seasons.holidays[Holiday.DragonBoat])
            back()
            back()
            rule.onNodeWithTag("mainPages").performTouchInput { swipeRight() }
            rule.onNodeWithTag("homeChristmasHat", useUnmergedTree = true).assertIsDisplayed()
            rule.onNodeWithTag("homeHolidayTrim", useUnmergedTree = true).assertIsDisplayed()
            snow(false)
        } finally {
            store.save(saved)
        }
    }

    @Test fun materialSupportsTheSameSettingsAndReset() {
        val appearance = mutableStateOf(Appearance(style = UiStyle.MD3E))
        val calendar = SeasonCalendar(LocalDate.of(2026, 12, 25), SeasonDivision.North)
        rule.runOnUiThread {
            rule.activity.setContent {
                val kit = UiStyle.MD3E.kit
                val state = appearance.value
                CompositionLocalProvider(LocalAppearance provides state) {
                    kit.Theme(dark = false, accent = Accent.Default) {
                        CompositionLocalProvider(LocalPalette provides kit.palette) {
                            HolidaysAndSeasonsPage(kit, state.seasons.resolve(calendar),
                                { appearance.value = it }, {})
                        }
                    }
                }
            }
        }
        row(R.string.season_north_dates).assertExists()
        pick(R.string.season_division, R.string.season_solar_terms)
        val winter = rule.activity.getString(R.string.season_winter)
        rule.onNodeWithText(rule.activity.getString(R.string.season_now, winter)).assertExists()
        if (rule.activity.resources.configuration.locales[0].toLanguageTag() == "zh-CN") {
            rule.onNodeWithText("11月7日至次年2月3日").assertExists()
        }
        pick(R.string.season_division, R.string.season_south)
        row(R.string.season_south_dates).assertExists()
        pick(R.string.season_christmas, R.string.season_always_off)
        pick(R.string.season_effect_amount, R.string.season_effect_heavy)
        assertEquals(SeasonSettings(holidays = EffectChoices(disabled = setOf(Holiday.Christmas)), division = SeasonDivision.South,
            effectAmount = EffectAmount.Heavy), appearance.value.seasons)
        pick(R.string.season_spring_festival, R.string.season_always_on)
        pick(R.string.season_autumn, R.string.season_always_on)
        val effects = appearance.value.seasons.resolve(calendar)
        assertEquals(Holiday.SpringFestival, effects.holiday)
        assertEquals(SolarSeason.Autumn, effects.activeSeason)
        row(R.string.season_restore).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(SeasonSettings(), appearance.value.seasons)
    }

    @Test fun everyCardDecorationFollowsThePressAndRelease() {
        val style = mutableStateOf(UiStyle.COUI)
        val holiday = mutableStateOf(Holiday.NewYear)
        val swapped = mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                val kit = style.value.kit
                val dark = style.value == UiStyle.COUI
                CompositionLocalProvider(LocalAppearance provides Appearance(style = style.value),
                    LocalDensity provides style.value.pageDensity(LocalDensity.current),
                    LocalCardHoliday provides holiday.value) {
                    kit.Theme(dark, Accent.Default) {
                        kit.Frame(stringResource(R.string.tab_home), null, action = {}, bottom = {}, navigationBar = false) { padding ->
                            Box(Modifier.padding(padding).testTag("belowTopBar")
                                .padding(horizontal = 16.dp).padding(top = 12.dp)) {
                                HomeOtaCard(kit, dark, showClassic = swapped.value == dark,
                                    onToggle = { swapped.value = !swapped.value }, marketName = "Test") {}
                            }
                        }
                    }
                }
            }
        }
        fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        for (ui in UiStyle.entries) for (item in Holiday.entries) {
            rule.runOnIdle { style.value = ui; holiday.value = item }
            val tag = if (item == Holiday.Christmas) "homeChristmasHat" else "home${item.name}"
            val rest = bounds(tag)
            val trim = bounds("homeHolidayTrim")
            val unit = rule.onNodeWithTag("homeHero").fetchSemanticsNode().layoutInfo.density.density
            assertEquals(52f * unit, rest.width, 1f)
            assertEquals(33.8f * unit, rest.height, 1f)
            fun checkEdge() {
                val card = bounds("homeOtaContent")
                val edge = bounds("homeHolidayTrim")
                val main = bounds(tag)
                check(main.top >= bounds("belowTopBar").top) { "$ui $item crosses the toolbar" }
                assertEquals(card.top, main.bottom, 1f)
                assertEquals(card.top, edge.bottom, 1f)
                check(card.left <= edge.left && edge.width > card.width / 2 && edge.right < main.left)
                check(main.right <= card.right)
            }
            checkEdge()
            rule.mainClock.autoAdvance = false
            try {
                val hero = rule.onNodeWithTag("homeHero")
                hero.performTouchInput { down(center) }
                rule.mainClock.advanceTimeBy(100)
                val pressed = bounds(tag)
                checkEdge()
                check(pressed.width < rest.width)
                assertEquals(trim.width * pressed.width / rest.width, bounds("homeHolidayTrim").width, 1f)
                hero.performTouchInput { cancel() }
                if (item == Holiday.Christmas) {
                    rule.mainClock.advanceTimeBy(500)
                    repeat(2) {
                        hero.performSemanticsAction(SemanticsActions.OnLongClick)
                        repeat(9) {
                            rule.mainClock.advanceTimeBy(80)
                            checkEdge()
                        }
                    }
                }
            } finally {
                rule.mainClock.autoAdvance = true
            }
            assertEquals(rest.width, bounds(tag).width, 1f)
            assertEquals(trim.width, bounds("homeHolidayTrim").width, 1f)
        }
    }
}
