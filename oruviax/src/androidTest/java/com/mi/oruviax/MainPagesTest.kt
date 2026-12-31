package com.mi.oruviax

import android.content.Context
import android.window.SplashScreenView
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.couiopen17.CouiOpen17AccentPreset
import com.mi.couiopen17.CouiOpen17Theme
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.AppearanceStore
import com.mi.oruviax.ui.DawnTone
import com.mi.oruviax.ui.HomeOtaCard
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.LocalCardHoliday
import com.mi.oruviax.ui.LocalUpdateAvailable
import com.mi.oruviax.ui.Mode
import com.mi.oruviax.ui.UiStyle
import com.mi.oruviax.ui.deviceMarketName
import com.mi.oruviax.ui.season.EffectChoices
import com.mi.oruviax.ui.season.Holiday
import com.mi.oruviax.ui.season.SeasonSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainPagesTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private lateinit var store: AppearanceStore
    private lateinit var saved: List<Appearance>
    private val holidays = SeasonSettings(holidays = EffectChoices(pinned = Holiday.Christmas))

    @Before fun freshAppearance() {
        store = AppearanceStore(rule.activity.getSharedPreferences("appearance", Context.MODE_PRIVATE))
        val active = store.read()
        saved = UiStyle.entries.filterNot { it == active.style }.map { store.read(it) } + active
        // Card attachment tests must exercise the decoration outside the holiday as well.
        UiStyle.entries.forEach { store.save(Appearance(style = it, seasons = holidays)) }
        rule.activityRule.scenario.recreate()
        rule.onNodeWithTag("homeHero").assertIsDisplayed()
    }

    @After fun restoreAppearance() {
        if (::saved.isInitialized) saved.forEach(store::save)
    }

    private fun back() = rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }

    private fun assertHomeOtaLayout(
        expectedModel: String = deviceMarketName(),
        dark: Boolean = rule.activity.resources.configuration.isNightModeActive,
    ) {
        val ink = if (dark) Color(0xFFFBFBFD) else Color(0xFF151929)
        fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode()
        rule.onNodeWithTag("homeHero").assertHasClickAction()
        val hero = node("homeHero")
        assertEquals(rule.activity.getString(R.string.home_card_show_classic),
            hero.config[SemanticsActions.OnLongClick].label)
        val density = hero.layoutInfo.density.density
        val card = hero.boundsInRoot
        val model = node("homeOtaModel").boundsInRoot
        val brand = node("homeOtaBrand").boundsInRoot
        val version = node("homeOtaVersion").boundsInRoot
        fun dp(expected: Int, actual: Float) = assertEquals(expected * density, actual, 2f)
        fun spacing(original: Int, actual: Float) = assertEquals(original * (234f / 280f) * density, actual, 2f)
        fun textLayout(text: SemanticsNodeInteraction): TextLayoutResult {
            val layouts = mutableListOf<TextLayoutResult>()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(layouts)) }
            return layouts.single()
        }
        fun fontPx(layout: TextLayoutResult) = with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() }
        dp(234, card.height)
        spacing(40, model.top - card.top)
        spacing(30, brand.top - model.bottom)
        spacing(8, version.top - brand.bottom)
        dp(165, brand.width)
        dp(34, brand.height)
        val name = textLayout(rule.onNodeWithTag("homeOtaModel", useUnmergedTree = true)
            .assertTextEquals(expectedModel))
        val build = textLayout(rule.onNodeWithTag("homeOtaVersion", useUnmergedTree = true)
            .assertTextEquals(BuildConfig.VERSION_NAME))
        assertEquals(2, name.layoutInput.maxLines)
        assertEquals(1, build.layoutInput.maxLines)
        check(name.lineCount in 1..2)
        assertEquals(1, build.lineCount)
        spacing(36, (card.width - name.layoutInput.constraints.maxWidth) / 2f)
        spacing(14, (card.width - build.layoutInput.constraints.maxWidth) / 2f)
        for (label in listOf(name, build)) {
            dp(16, fontPx(label))
            assertEquals(TextAlign.Center, label.layoutInput.style.textAlign)
            assertEquals(FontWeight.Medium, label.layoutInput.style.fontWeight)
            assertEquals(ink, label.layoutInput.style.color)
        }
        rule.onNodeWithTag("homeOtaBrand", useUnmergedTree = true).assertTextEquals("OruviaX")
        rule.onNodeWithTag("homeClassicLabels", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("homeOtaManufacturer", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("homeOtaArrow", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("长按查看软件更新", useUnmergedTree = true).assertDoesNotExist()
        for (element in listOf(model, brand, version)) {
            assertEquals("OTA content centered", card.center.x, element.center.x, 2f)
            check(element.bottom <= card.bottom + 1f)
        }
        val hat = node("homeChristmasHat").boundsInRoot
        assertEquals(card.top, hat.bottom, 1f)
    }

    @Test fun bothHomeCardsFollowThemeCornersAndKeepTheHatOnTheStraightEdge() {
        val selected = mutableStateOf(Appearance())
        val referenceSize = mutableStateOf<DpSize?>(null)
        var radius = 0.dp
        rule.runOnUiThread {
            rule.activity.setContent {
                val appearance = selected.value
                val kit = appearance.style.kit
                CompositionLocalProvider(
                    LocalAppearance provides appearance,
                    LocalCardHoliday provides Holiday.Christmas,
                    LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                ) {
                    kit.Theme(dark = true, accent = appearance.accent) {
                        val outline = kit.palette.shape
                        val corner = if (appearance.style == UiStyle.COUI) CouiOpen17Theme.corner else 16.dp
                        SideEffect { radius = corner }
                        // Isolate the card from the page, falling snow and navigation layers.
                        Box(Modifier.background(Color.Black).padding(horizontal = 16.dp, vertical = 60.dp)) {
                            HomeOtaCard(kit, dark = true, showClassic = appearance.homeClassicCard,
                                onToggle = {}, marketName = "一加 16") {}
                            referenceSize.value?.let { size ->
                                Box(Modifier.requiredSize(size).testTag("themeOutline")
                                    .background(Color.Black).clip(outline).background(Color.White))
                            }
                        }
                    }
                }
            }
        }
        rule.waitUntil(5000) {
            rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
        }
        val themes = listOf(Appearance(), Appearance(smoother = true),
            Appearance(style = UiStyle.MD3E))
        for (theme in themes) for (classic in listOf(false, true)) {
            rule.runOnIdle { selected.value = theme.copy(homeClassicCard = classic) }
            val card = rule.onNodeWithTag("homeHero").assertIsDisplayed()
            val hero = card.fetchSemanticsNode()
            val density = hero.layoutInfo.density
            val hat = rule.onNodeWithTag("homeChristmasHat", useUnmergedTree = true).fetchSemanticsNode()
            assertEquals(hero.boundsInRoot.top, hat.boundsInRoot.bottom, 1f)
            assertEquals(with(density) { (radius - 11.dp).toPx() },
                hero.boundsInRoot.right - hat.boundsInRoot.right, 1f)

            // OPlus clips the native contour differently from a software bitmap. Render a
            // plain theme mask in the same window and compare all four edges at card size.
            val actual = card.captureToImage().toPixelMap()
            rule.runOnIdle { referenceSize.value = with(density) { DpSize(actual.width.toDp(), actual.height.toDp()) } }
            val reference = rule.onNodeWithTag("themeOutline").captureToImage().toPixelMap()
            rule.runOnIdle { referenceSize.value = null }
            assertEquals(actual.width, reference.width)
            assertEquals(actual.height, reference.height)
            val corner = with(density) { radius.roundToPx() }
            val range = 0..(corner * 2)
            for (top in listOf(true, false)) for (left in listOf(true, false)) {
                fun x(dx: Int) = if (left) dx else actual.width - 1 - dx
                // Skip the nearly horizontal tangent, where edge antialiasing dominates.
                for (dy in with(density) { 2.dp.roundToPx() } until corner) {
                    val y = if (top) dy else actual.height - 1 - dy
                    val target = range.first { reference[x(it), y].red >= .5f }
                    // Measure half coverage against the local gradient on the black test surface.
                    val fill = actual[x(target + with(density) { 2.dp.roundToPx() }), y].red
                    check(fill > .1f)
                    val inset = range.first { actual[x(it), y].red >= fill * .5f }
                    assertEquals("${theme.style} classic=$classic radius=$radius left=$left y=$y",
                        target.toFloat(), inset.toFloat(), 2f)
                }
            }
        }
    }

    @Test fun homeOtaKeepsBrandAndEditionInTheMarketName() {
        val marketName = mutableStateOf("一加 16")
        val kit = UiStyle.COUI.kit
        rule.runOnUiThread {
            rule.activity.setContent {
                kit.Theme(dark = true, accent = Appearance().accent) {
                    CompositionLocalProvider(LocalCardHoliday provides Holiday.Christmas) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 60.dp)) {
                            HomeOtaCard(kit, dark = true, showClassic = false, onToggle = {},
                                marketName = marketName.value) {}
                        }
                    }
                }
            }
        }
        for (model in listOf("一加 16", "OPPO Find X9 Pro 卫星通信版", "realme GT 7 竞速版")) {
            rule.runOnIdle { marketName.value = model }
            assertHomeOtaLayout(model, dark = true)
        }
    }

    // A text-free horizontal strip keeps a passing snowflake from skewing a color sample.
    private fun PixelMap.strip(y: Float, x: Float = .5f): Color {
        val samples = (-8..8).map { this[(width * x).toInt() + it * (width / 180), (height * y).toInt()] }
        fun median(channel: (Color) -> Float) = samples.map(channel).sorted()[8]
        return Color(median { it.red }, median { it.green }, median { it.blue })
    }

    private fun SemanticsNodeInteraction.assertColors(top: Color, wash: Color, reflection: Color) {
        val pixels = captureToImage().toPixelMap()
        for ((y, expected) in listOf(.07f to top, .80f to wash, .93f to reflection)) {
            val actual = pixels.strip(y)
            assertEquals("red at y=$y", expected.red, actual.red, .025f)
            assertEquals("green at y=$y", expected.green, actual.green, .025f)
            assertEquals("blue at y=$y", expected.blue, actual.blue, .025f)
        }
    }

    private fun SemanticsNodeInteraction.assertClassicGradient(left: Color, right: Color) {
        val pixels = captureToImage().toPixelMap()
        for ((x, expected) in listOf(.09f to left, .91f to right)) {
            for (y in listOf(.12f, .91f)) {
                val strip = pixels.strip(y, x)
                assertEquals("red at $x,$y", expected.red, strip.red, .018f)
                assertEquals("green at $x,$y", expected.green, strip.green, .018f)
                assertEquals("blue at $x,$y", expected.blue, strip.blue, .018f)
            }
        }
    }

    @Test fun homeOtaUsesDawnRedAndClassicGradientInBothAppModes() {
        for (style in UiStyle.entries) for (mode in listOf(Mode.Light, Mode.Dark)) {
            store.save(Appearance(style = style, mode = mode, seasons = holidays))
            rule.activityRule.scenario.recreate()
            val card = rule.onNodeWithTag("homeHero").assertIsDisplayed()
            rule.waitUntil(5000) {
                rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
            }
            assertClassicCard()
            val dots = rule.onNodeWithTag("homeOtaDotRing", useUnmergedTree = true)
            if (style == UiStyle.ORUVIA) {
                dots.assertIsDisplayed()
                card.assertClassicGradient(Color(0xff272729), Color(0xff272729))
            } else {
                dots.assertDoesNotExist()
                card.assertClassicGradient(Color(0xFFC23E3A), Color(0xFFD5524D))
            }
            card.performSemanticsAction(SemanticsActions.OnLongClick)
            assertHomeOtaLayout(dark = mode == Mode.Dark)
            dots.assertDoesNotExist()
            // Final-frame medians from design/ota-03-dawn/still, independent of runtime shaders.
            if (mode == Mode.Dark) {
                card.assertColors(Color(0xFF2D3134), Color(0xFF7B4740), Color(0xFFB16B5F))
            } else {
                card.assertColors(Color(0xFFF3E6E3), Color(0xFFF08F83), Color(0xFFF8B2AB))
            }
        }
    }

    @Test fun classicUsesOfficialBlueAdaptsOtherColorsAndSharesTheUpdateTarget() {
        val tone = mutableStateOf(DawnTone.Dynamic)
        val accent = mutableStateOf(Accent.Default)
        val kit = UiStyle.COUI.kit
        var clicks = 0
        rule.runOnUiThread {
            rule.activity.setContent {
                CompositionLocalProvider(
                    LocalAppearance provides Appearance(couiAccent = CouiOpen17AccentPreset.Blue),
                    LocalUpdateAvailable provides true,
                ) {
                    kit.Theme(dark = false, accent = accent.value) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 60.dp)) {
                            HomeOtaCard(kit, dark = false, showClassic = true, onToggle = {},
                                marketName = "一加 16", tone = tone.value) { clicks++ }
                        }
                    }
                }
            }
        }
        val card = rule.onNodeWithTag("homeHero").assertIsDisplayed()
        rule.waitUntil(5000) {
            rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
        }
        assertClassicCard(offer = true)
        // Horizontal positions 9% and 91% within the original #0061E9 to #1878FF gradient.
        card.assertClassicGradient(Color(0xFF0263EB), Color(0xFF1676FD))
        rule.runOnIdle { accent.value = Accent.Mint }
        val mint = card.captureToImage().toPixelMap().strip(.12f)
        check(mint.green > mint.red && mint.green > mint.blue)
        rule.runOnIdle { tone.value = DawnTone.Grey }
        card.assertClassicGradient(Color(0xFF5D6D80), Color(0xFF708093))
        rule.onNodeWithTag("homeOtaUpdate", useUnmergedTree = true).performTouchInput { click() }
        rule.runOnIdle { assertEquals(1, clicks) }
    }

    @Test fun dawnFollowsThemeChangesOnlyForTheDynamicTone() {
        val tone = mutableStateOf(DawnTone.Dynamic)
        val accent = mutableStateOf(Accent.Violet)
        val kit = UiStyle.COUI.kit
        rule.runOnUiThread {
            rule.activity.setContent {
                kit.Theme(dark = true, accent = accent.value) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 60.dp)) {
                        HomeOtaCard(kit, dark = true, showClassic = false, onToggle = {},
                            marketName = "一加 16", tone = tone.value) {}
                    }
                }
            }
        }
        val card = rule.onNodeWithTag("homeHero").assertIsDisplayed()
        rule.waitUntil(5000) {
            rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
        }
        fun wash() = card.captureToImage().toPixelMap().strip(.80f)
        val violet = wash()
        check(violet.blue > violet.red && violet.blue > violet.green)
        rule.runOnIdle { accent.value = Accent.Mint }
        val mint = wash()
        check(mint.green > mint.red && mint.green > mint.blue)
        rule.runOnIdle { tone.value = DawnTone.Grey }
        card.assertColors(Color(0xFF2C3135), Color(0xFF595D62), Color(0xFF84888D))
        rule.runOnIdle { accent.value = Accent.Violet }
        card.assertColors(Color(0xFF2C3135), Color(0xFF595D62), Color(0xFF84888D))
    }

    @Test fun hatStaysOnCardThroughPressAndRebound() {
        fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val hero = rule.onNodeWithTag("homeHero")
        hero.performSemanticsAction(SemanticsActions.OnLongClick)
        assertHomeOtaLayout()
        val rest = bounds("homeOtaContent")
        val initialHat = bounds("homeChristmasHat")
        fun checkContact() {
            val card = bounds("homeOtaContent")
            val hat = bounds("homeChristmasHat")
            val scale = card.width / rest.width
            assertEquals("hat sits on the animated card", card.top, hat.bottom, 1f)
            assertEquals((rest.right - initialHat.right) * scale, card.right - hat.right, 1f)
            assertEquals(initialHat.width * scale, hat.width, 1f)
        }
        rule.mainClock.autoAdvance = false
        try {
            hero.performTouchInput { down(center) }
            rule.mainClock.advanceTimeBy(80)
            checkContact()
            check(bounds("homeOtaContent").width < rest.width - 1f) { "No feedback on a short tap" }
            // Cancel before the long press can change styles.
            hero.assertIsDisplayed().performTouchInput { cancel() }
            rule.mainClock.advanceTimeBy(64)
            checkContact()
            rule.mainClock.advanceTimeBy(450)
            checkContact()
            assertEquals(rest.width, bounds("homeOtaContent").width, 1f)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun classicPressScalesWholeCardAndReboundsOnCancel() {
        val hero = rule.onNodeWithTag("homeHero")
        assertClassicCard()
        fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val rest = bounds("homeOtaContent")
        rule.mainClock.autoAdvance = false
        try {
            hero.performTouchInput { down(center) }
            rule.mainClock.advanceTimeBy(240)
            val pressed = bounds("homeOtaContent")
            assertEquals(rest.width * .9f, pressed.width, 1f)
            assertEquals(pressed.top, bounds("homeChristmasHat").bottom, 1f)
            hero.performTouchInput { cancel() }
            rule.mainClock.advanceTimeBy(96)
            check(bounds("homeOtaContent").width in pressed.width + 1f..rest.width - 1f)
            rule.mainClock.advanceTimeBy(320)
            assertEquals(rest.width, bounds("homeOtaContent").width, 1f)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.onNodeWithContentDescription("更多选项").assertDoesNotExist()
    }

    @Test fun scrollingOnCardDoesNotOpenUpdate() {
        rule.onNodeWithTag("homeHero").performTouchInput { swipeUp() }
        rule.onNodeWithContentDescription("更多选项").assertDoesNotExist()
        rule.onNodeWithTag("homeHero").assertExists()
        check(store.read().homeClassicCard)
    }

    private fun assertClassicCard(offer: Boolean = false) {
        val hero = rule.onNodeWithTag("homeHero").assertIsDisplayed().assertHasClickAction()
            .assertTextContains(BuildConfig.VERSION_NAME)
            .assertTextContains(BuildConfig.VERSION_CHANNEL).fetchSemanticsNode()
        assertEquals(rule.activity.getString(R.string.home_card_show_hybrid),
            hero.config[SemanticsActions.OnLongClick].label)
        val density = hero.layoutInfo.density.density
        fun dp(expected: Int, actual: Float) = assertEquals(expected * density, actual, 2f)
        fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
        fun bounds(tag: String) = node(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val card = hero.boundsInRoot
        val brand = bounds("homeOtaBrand")
        val prefix = bounds("homeOtaPrefix")
        val version = bounds("homeOtaVersion")
        val channel = bounds("homeOtaChannel")
        dp(124, card.height)
        dp(154, brand.width)
        dp(32, brand.height)
        for (row in listOf(brand, prefix, channel)) dp(20, row.left - card.left)
        dp(24, brand.top - card.top)
        dp(8, version.top - brand.bottom)
        dp(3, version.left - prefix.right)
        dp(4, channel.top - version.bottom)
        node("homeOtaModel").assertDoesNotExist()
        val text = mutableListOf("homeOtaVersion", "homeOtaChannel")
        if (offer) {
            val pill = bounds("homeOtaUpdate")
            node("homeOtaUpdate").assertTextEquals("查看更新")
            dp(88, pill.width)
            dp(20, card.right - pill.right)
            dp(20, card.bottom - pill.bottom)
            check(channel.right < pill.left)
            text += "homeOtaUpdate"
        } else node("homeOtaUpdate").assertDoesNotExist()
        for (tag in text) {
            val layouts = mutableListOf<TextLayoutResult>()
            node(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(layouts)) }
            val layout = layouts.single()
            dp(12, with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() })
            check(!layout.isLineEllipsized(0))
            if (tag == "homeOtaUpdate") dp(8, bounds(tag).height - layout.size.height)
        }
        rule.onNodeWithTag("homeClassicLabels", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun longPressSwapsHomeCardWithoutOpeningUpdateInBothStyles() {
        for (style in UiStyle.entries) {
            store.save(Appearance(style = style, seasons = holidays))
            rule.activityRule.scenario.recreate()
            val hero = rule.onNodeWithTag("homeHero")
            assertClassicCard()
            hero.performTouchInput { longClick(center) }
            rule.onNodeWithContentDescription("更多选项").assertDoesNotExist()
            assertHomeOtaLayout()
            check(UiStyle.entries.none { store.read(it).homeClassicCard })
            rule.activityRule.scenario.recreate()
            assertHomeOtaLayout()
            hero.performTouchInput { click(center) }
            rule.onNodeWithContentDescription("更多选项").assertIsDisplayed()
            back()
            hero.performTouchInput { longClick(center) }
            rule.onNodeWithContentDescription("更多选项").assertDoesNotExist()
            assertClassicCard()
            check(UiStyle.entries.all { store.read(it).homeClassicCard })
        }
    }

    @Test fun homeCardLabelsMoveWithinTheCardInBothDirections() {
        val style = mutableStateOf(UiStyle.COUI)
        val model = mutableStateOf("一加 16")
        val classic = mutableStateOf(false)
        rule.runOnUiThread {
            rule.activity.setContent {
                val appearance = Appearance(style = style.value, homeClassicCard = classic.value)
                val kit = appearance.style.kit
                CompositionLocalProvider(
                    LocalAppearance provides appearance,
                    LocalDensity provides appearance.style.pageDensity(LocalDensity.current),
                ) {
                    kit.Theme(dark = true, accent = appearance.accent) {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 60.dp)) {
                            HomeOtaCard(kit, dark = true, showClassic = classic.value,
                                onToggle = { classic.value = !classic.value }, marketName = model.value) {}
                        }
                    }
                }
            }
        }
        val tags = listOf("homeOtaBrand", "homeOtaVersion")
        val matcher = (tags + listOf("homeOtaContent", "homeOtaModel", "homeOtaChannel", "homeOtaPrefix"))
            .map { hasTestTag(it) }.reduce { a, b -> a or b }
        data class Frame(
            val card: Rect, val labels: List<Rect>, val model: Rect?, val channel: Rect?, val prefix: Rect?,
        )
        fun frame(): Frame {
            val nodes = rule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
            fun visible(tag: String) = nodes.singleOrNull {
                it.config[SemanticsProperties.TestTag] == tag && it.layoutInfo.isPlaced
            }?.boundsInRoot?.takeUnless { it.isEmpty }
            val model = visible("homeOtaModel")
            val channel = visible("homeOtaChannel")
            val prefix = visible("homeOtaPrefix")
            check((prefix == null) == (channel == null))
            check(model == null || channel == null)
            return Frame(checkNotNull(visible("homeOtaContent")), tags.map { checkNotNull(visible(it)) },
                model, channel, prefix)
        }
        for (ui in UiStyle.entries) for (name in listOf("一加 16", "OPPO Find X9 Pro 卫星通信版")) {
            rule.runOnIdle {
                style.value = ui
                model.value = name
            }
            val rest = frame()
            rule.mainClock.autoAdvance = false
            try {
                for (toClassic in listOf(true, false)) {
                    val scenario = "$ui $name classic=$toClassic"
                    val frames = mutableListOf(frame())
                    rule.onNodeWithTag("homeHero").performSemanticsAction(SemanticsActions.OnLongClick)
                    // Include startup and settling frames around the 540 ms transition.
                    repeat(20) {
                        rule.mainClock.advanceTimeBy(32)
                        frames += frame()
                    }
                    for ((index, sample) in frames.withIndex()) {
                        val card = sample.card.inflate(2f)
                        for ((i, label) in sample.labels.withIndex()) {
                            check(!label.isEmpty && card.contains(label.topLeft) && card.contains(label.bottomRight)) {
                                "$scenario frame $index ${tags[i]} outside card: $label / $card"
                            }
                            for (other in sample.labels.take(i)) {
                                // Allow font padding to touch while the rows change order.
                                val overlap = label.intersect(other)
                                val smaller = minOf(label.width * label.height, other.width * other.height)
                                check(overlap.isEmpty || overlap.width * overlap.height < smaller * .25f) {
                                    "$scenario frame $index labels crossed: $label / $other"
                                }
                            }
                        }
                    }
                    for ((i, tag) in tags.withIndex()) {
                        val steps = frames.zipWithNext { a, b ->
                            (a.labels[i].center - b.labels[i].center).getDistance()
                        }
                        check(steps.count { it > .5f } >= 4 && steps.max() < steps.sum() * .45f) {
                            "$scenario $tag stalled or jumped: $steps"
                        }
                    }
                    val end = frames.last()
                    assertEquals(scenario, rest.card.width, end.card.width, 1f)
                    val startHeight = frames.first().card.height
                    fun progress(frame: Frame) = (frame.card.height - startHeight) / (end.card.height - startHeight)
                    check(progress(frames[3]) < .13f && progress(frames[15]) > .85f) { "$scenario linear morph" }
                    val hybrid = if (toClassic) frames.first() else end
                    val compact = if (toClassic) end else frames.first()
                    check(checkNotNull(hybrid.model).bottom < hybrid.labels.first().top)
                    check(checkNotNull(compact.channel).top > compact.labels.last().bottom)
                    val gap = checkNotNull(compact.channel).top - checkNotNull(compact.prefix).bottom
                    val positions = mutableListOf<Float>()
                    for (sample in frames) {
                        sample.model?.let { label ->
                            val expected = checkNotNull(hybrid.model)
                            assertEquals(scenario, expected.left - hybrid.card.center.x,
                                label.left - sample.card.center.x, 1f)
                            assertEquals(scenario, expected.top - hybrid.card.top, label.top - sample.card.top, 1f)
                            assertEquals(scenario, expected.size, label.size)
                        }
                        sample.channel?.let { label ->
                            val prefix = checkNotNull(sample.prefix)
                            assertEquals(scenario, prefix.left, label.left, 1f)
                            assertEquals(scenario, gap, label.top - prefix.bottom, 1f)
                            assertEquals(scenario, checkNotNull(compact.channel).size, label.size)
                            positions += label.left - sample.card.center.x
                        }
                        val label = sample.model ?: sample.channel ?: continue
                        for (moving in sample.labels) {
                            val overlap = moving.intersect(label)
                            check(overlap.isEmpty || overlap.height <= 3f) {
                                "$scenario label overlaps: $moving / $label"
                            }
                        }
                    }
                    check(positions.max() - positions.min() > 4f) { "$scenario channel did not follow prefix" }
                    check(frames.count { it.model != null } >= 4 && frames.count { it.channel != null } >= 4)
                    check(frames.any { it.model == null && it.channel == null })
                    check(end.labels.first().center.y < end.labels.last().center.y)
                }
            } finally {
                rule.mainClock.autoAdvance = true
            }
        }
    }

    @Test fun cardStretchesAndBlendsBothWaysWithHatAttached() {
        val hero = rule.onNodeWithTag("homeHero")
        hero.performSemanticsAction(SemanticsActions.OnLongClick)
        assertHomeOtaLayout()
        fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val night = rule.activity.resources.configuration.isNightModeActive
        fun sample() = hero.captureToImage().toPixelMap().strip(.07f).let { if (night) it.red else it.blue }
        fun reflection() = hero.captureToImage().toPixelMap().strip(.95f, .64f).green
        rule.waitUntil(5000) {
            rule.runOnUiThread { rule.activity.window.decorView.allViews.none { it is SplashScreenView } }
        }
        val rest = bounds("homeOtaContent")
        val hatInset = rest.right - bounds("homeChristmasHat").right
        val dawnChannel = if (night) 45f else 227f
        assertEquals(dawnChannel / 255f, sample(), .04f)
        rule.mainClock.autoAdvance = false
        try {
            for (target in listOf(if (night) 204f else 68f, dawnChannel)) {
                val start = sample()
                hero.performSemanticsAction(SemanticsActions.OnLongClick)
                rule.mainClock.advanceTimeBy(256)
                val middle = bounds("homeOtaContent")
                check(middle.width > rest.width + 1f)
                assertEquals(rest.center.x, middle.center.x, 1f)
                assertEquals(middle.top, bounds("homeChristmasHat").bottom, 1f)
                assertEquals(hatInset, middle.right - bounds("homeChristmasHat").right, 1f)
                val blended = sample()
                rule.mainClock.advanceTimeBy(320)
                val end = sample()
                assertEquals(target / 255f, end, .04f)
                check(blended > minOf(start, end) + .02f && blended < maxOf(start, end) - .02f) {
                    "Expected intermediate color channel between $start and $end, got $blended"
                }
                assertEquals(rest.width, bounds("homeOtaContent").width, 1f)
            }
            // At 576 ms the card has settled, but the one-second glint is still traveling.
            val entering = reflection()
            rule.mainClock.advanceTimeBy(544)
            val settled = reflection()
            check(settled > entering + .045f) { "Dawn reflection did not arrive: $entering -> $settled" }
            rule.mainClock.advanceTimeBy(1424)
            assertEquals("Dawn must hold its final frame", settled, reflection(), .025f)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        assertHomeOtaLayout()
    }

    @Test fun homeOpensUpdateAndDeviceDetailsAndReturnsToEntry() {
        assertClassicCard()
        rule.onNodeWithText("未授予 Root 权限").assertExists()
        rule.onNodeWithText("无法确认启用状态").assertExists()
        rule.onNodeWithText("国家 / 地区").assertExists()
        rule.onNodeWithText("电池、运行内存、闪存与屏幕").assertExists()
        rule.onNodeWithTag("homeHero").performTouchInput { click(center) }
        rule.onNodeWithContentDescription("更多选项").assertIsDisplayed()
        back()
        openDetails()
        openCategory("屏幕")
        rule.onNodeWithText("屏幕厂家").assertIsDisplayed()
        rule.onNodeWithText("当前电量").assertDoesNotExist()
        rule.onNodeWithTag("deviceData").performScrollToIndex(5)
        rule.onNodeWithText("当前显示模式").assertIsDisplayed()
        rule.onNodeWithTag("deviceRefresh").performClick()
        waitForReading()
        rule.onNodeWithText("当前显示模式").assertIsDisplayed()
        back()
        assertDirectory()
        back()
        rule.onNodeWithTag("homeDeviceDetails").assertIsDisplayed()
        rule.onNodeWithContentDescription("关于").performClick()
        rule.onNodeWithTag("main-About").assertIsDisplayed()
        back()
        rule.onNodeWithTag("homeDeviceDetails").assertIsDisplayed()
    }

    @Test fun batteryIsOneContinuousListWithItsOwnRefreshAndScrollPosition() {
        openDetails()
        openCategory("电池")
        rule.onNodeWithText("当前电量").assertIsDisplayed()
        rule.onNodeWithText("电池序列号").assertDoesNotExist()
        val list = rule.onNodeWithTag("deviceData")
        for (field in listOf("健康状态", "USB 供电在线", "电池部件状态（系统）")) {
            list.performScrollToNode(hasText(field))
            rule.onNodeWithText(field).assertIsDisplayed()
        }
        rule.onNodeWithTag("deviceRefresh").performClick()
        waitForReading(battery = true)
        rule.onNodeWithText("电池部件状态（系统）").assertIsDisplayed()
        rule.activityRule.scenario.recreate()
        waitForReading(battery = true)
        rule.onNodeWithText("电池部件状态（系统）").assertIsDisplayed()
        back()
        assertDirectory()
        openCategory("内存与存储")
        rule.onNodeWithText("运行内存（RAM）").assertIsDisplayed()
        rule.onNodeWithText("系统可见总量").assertIsDisplayed()
        rule.onNodeWithText("当前电量").assertDoesNotExist()
        rule.onNodeWithTag("deviceData").performScrollToIndex(5)
        val lastRam = rule.onNodeWithText("当前可用 / 已使用").assertIsDisplayed().fetchSemanticsNode()
        val flash = rule.onNodeWithText("闪存").assertIsDisplayed().fetchSemanticsNode()
        check(flash.boundsInRoot.top > lastRam.boundsInRoot.bottom)
        rule.onNodeWithTag("deviceData").performScrollToNode(hasText("数据分区总量 / 可用"))
        rule.onNodeWithTag("deviceRefresh").performClick()
        waitForReading()
        rule.onNodeWithText("数据分区总量 / 可用").assertIsDisplayed()
        back()
        assertDirectory()
    }

    @Test fun materialDetailsSurviveRecreation() {
        store.save(Appearance(style = UiStyle.MD3E, seasons = holidays))
        rule.activityRule.scenario.recreate()
        assertClassicCard()
        rule.onNodeWithTag("homeOtaBrand", useUnmergedTree = true).performTouchInput { click() }
        rule.onNodeWithContentDescription("更多选项").assertIsDisplayed()
        back()
        openDetails()
        openCategory("内存与存储")
        rule.activityRule.scenario.recreate()
        waitForReading()
        rule.onNodeWithText("运行内存（RAM）").assertIsDisplayed()
        rule.onNodeWithText("系统可见总量").assertIsDisplayed()
        rule.onNodeWithTag("deviceData").performScrollToNode(hasText("数据分区总量 / 可用"))
        rule.onNodeWithText("闪存").assertIsDisplayed()
        rule.onNodeWithText("数据分区总量 / 可用").assertIsDisplayed()
        rule.onNodeWithContentDescription("返回").performClick()
        assertDirectory()
        openCategory("电池")
        rule.onNodeWithText("当前电量").assertIsDisplayed()
        back()
        assertDirectory()
        openCategory("屏幕")
        rule.onNodeWithText("屏幕厂家").assertIsDisplayed()
        back()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithTag("homeDeviceDetails").assertIsDisplayed()
    }

    private fun waitForReading(battery: Boolean = false) {
        rule.waitUntil(8000) {
            val status = rule.onAllNodesWithTag("deviceRefresh").fetchSemanticsNodes().singleOrNull()
                ?.config?.getOrElse(SemanticsProperties.StateDescription) { "" }.orEmpty()
            status.startsWith("更新于 ") && status.contains("每 30 秒更新") == battery
        }
    }

    private fun openDetails() {
        rule.onNodeWithTag("homeDeviceDetails").scrollAboveBar(rule).performClick()
        assertDirectory()
    }

    private fun assertDirectory() {
        rule.onNodeWithTag("deviceDetails").assertIsDisplayed()
        rule.onNodeWithTag("deviceRefresh").assertDoesNotExist()
        rule.onNodeWithTag("deviceData").assertDoesNotExist()
        for (title in listOf("电池", "内存与存储", "屏幕")) {
            rule.onNodeWithText(title).assertIsDisplayed().assertHasClickAction()
        }
    }

    private fun openCategory(title: String) {
        rule.onNodeWithText(title).performClick()
        waitForReading(battery = title == "电池")
        rule.onNodeWithTag("deviceRefresh").assertHasClickAction().assertContentDescriptionEquals("刷新设备信息")
        rule.onNodeWithText("刷新设备信息").assertDoesNotExist()
        val bar = rule.onNodeWithTag("deviceRefresh").fetchSemanticsNode().boundsInRoot
        val list = rule.onNodeWithTag("deviceData").fetchSemanticsNode().boundsInRoot
        check(bar.left > list.left + list.width / 2 && bar.top < list.top + list.height / 4)
    }

    @Test fun settingsPreviewDoesNotOpenAppSettings() {
        rule.onNodeWithContentDescription("功能").performClick()
        // The Settings icon may have been filed away on the user's real desk.
        rule.onNode(hasSetTextAction() and hasContentDescription("搜索功能"), true)
            .performClick().performTextInput("设置")
        rule.onNodeWithTag("mainFeature-AppSettings").assertDoesNotExist()
        rule.onNodeWithTag("mainFeature-Settings").performClick()
        rule.onNodeWithTag("featurePreview-Settings").assertIsDisplayed()
        rule.onNodeWithText("显示与主题").assertDoesNotExist()
        back()
        rule.onNodeWithTag("mainFeature-Settings").assertIsDisplayed()
        back()
        rule.onNodeWithTag("deskStyleButton", true).assertIsDisplayed()
        back()
        rule.onNodeWithTag("homeHero").assertIsDisplayed()
    }

    @Test fun featureSearchStaysPinnedOnScrolledCatalogueAndReopensAtTop() {
        rule.onNodeWithContentDescription("功能").performClick()
        val page = rule.onNodeWithTag("main-Features", true)
        val editor = rule.onNodeWithTag("mainFeatureSearch", true)
        fun top() = editor.fetchSemanticsNode().positionInRoot.y
        val expanded = top()
        val distance = with(rule.density) { 116.dp.roundToPx() - 52.dp.roundToPx() }
        page.performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -distance * .3f), 50L)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -distance * .95f), 150L)
        }
        try {
            assertEquals(expanded - distance, top(), 1f)
            rule.onNodeWithTag("couiAppBarBlur", true).assertExists()
        } finally {
            page.performTouchInput { advanceEventTime(200L); up() }
        }
        assertEquals(expanded - distance, top(), 1f)
        page.performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(0f, distance * 1.6f), 200L)
            advanceEventTime(200L)
            up()
        }
        assertEquals(expanded, top(), 1f)
        rule.onNodeWithTag("couiAppBarBlur", true).assertDoesNotExist()
    }

    @Test fun restoredQueryDoesNotReplaceThePreEditHeaderPosition() {
        rule.onNodeWithContentDescription("功能").performClick()
        val host = rule.onNodeWithTag("mainFeatureSearch", true)
        fun top() = host.fetchSemanticsNode().positionInRoot.y
        val expanded = top()
        val pinned = expanded - with(rule.density) { 116.dp.roundToPx() }
        rule.onNode(hasSetTextAction() and hasContentDescription("搜索功能"), true)
            .performClick().performTextInput("相机")
        rule.activityRule.scenario.recreate()
        rule.onNodeWithTag("mainFeature-Camera").assertIsDisplayed()
        assertEquals(pinned, top(), 1f)
        rule.onNodeWithTag("mainFeature-Camera").performClick()
        rule.onNodeWithTag("featurePreview-Camera").assertIsDisplayed()
        back()
        assertEquals(pinned, top(), 1f)
        back()
        assertEquals(expanded, top(), 1f)
        rule.onNodeWithTag("deskStyleButton", true).assertIsDisplayed()
    }

    @Test fun featureSearchPinsOnFocusAndRestoresAfterClearCancelAndBack() {
        rule.onNodeWithContentDescription("功能").performClick()
        val host = rule.onNodeWithTag("mainFeatureSearch", true)
        val field = rule.onNode(hasSetTextAction() and hasContentDescription("搜索功能"), true)
        val editor = rule.activity.getString(android.R.string.cancel)
        val overlay = rule.onNodeWithTag("couiAppBarBlur", true)
        fun top() = host.fetchSemanticsNode().positionInRoot.y
        val expanded = top()
        val pinned = expanded - with(rule.density) { 116.dp.roundToPx() }
        field.performClick()
        assertEquals(pinned, top(), 1f)
        overlay.assertExists()
        field.performTextInput("相机")
        rule.onNodeWithTag("mainFeature-Desktop").assertDoesNotExist()
        field.performTextClearance()
        assertEquals(pinned, top(), 1f)
        rule.onNodeWithText(editor, useUnmergedTree = true).performClick()
        assertEquals(expanded, top(), 1f)
        overlay.assertDoesNotExist()
        rule.onNodeWithTag("deskStyleButton", true).assertIsDisplayed()
        field.performClick().performTextInput("设置")
        assertEquals(pinned, top(), 1f)
        back()
        assertEquals(expanded, top(), 1f)
        overlay.assertDoesNotExist()
        rule.onNodeWithTag("deskStyleButton", true).assertIsDisplayed()
    }

    @Test fun queryAndDestinationSurviveRecreationAndStyleSwitch() {
        rule.onNodeWithTag("mainPages").performTouchInput { swipeRight() }
        rule.onNode(hasSetTextAction() and hasContentDescription("搜索功能"), useUnmergedTree = true)
            .performClick().performTextInput("相机")
        rule.onNodeWithTag("mainFeature-Desktop").assertDoesNotExist()
        rule.onNodeWithTag("mainFeature-Camera").performClick()
        rule.onNodeWithTag("featurePreview-Camera").assertIsDisplayed()
        store.save(store.read(UiStyle.MD3E))
        rule.activityRule.scenario.recreate()
        rule.onNodeWithTag("featurePreview-Camera").assertIsDisplayed()
        back()
        rule.onNodeWithTag("mainFeature-Camera").assertIsDisplayed()
        rule.onNodeWithTag("mainFeature-Desktop").assertDoesNotExist()
        back()
        // The user's shared desk may have Desktop inside a folder.
        rule.onNodeWithTag("deskStyleButton", true).assertIsDisplayed()
        rule.onNodeWithTag("deskSurface", true).assertIsDisplayed()
        back()
        rule.onNodeWithTag("homeHero").assertIsDisplayed()
    }

    @Test fun aboutSettingsUsesTheSameDisplayPage() {
        rule.onNodeWithTag("mainPages").performTouchInput { swipeLeft() }
        rule.onNodeWithTag("main-About").assertIsDisplayed()
        rule.onNodeWithText("应用设置").scrollAboveBar(rule).performClick()
        rule.onNodeWithText("显示与主题").performClick()
        rule.onNodeWithText("界面样式").assertIsDisplayed()
        back()
        rule.onNodeWithText("显示与主题").assertIsDisplayed()
        back()
        rule.onNodeWithTag("main-About").assertIsDisplayed()
    }
}
