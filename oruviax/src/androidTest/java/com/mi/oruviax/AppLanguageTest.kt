package com.mi.oruviax

import android.app.LocaleManager
import android.content.res.Configuration
import android.os.LocaleList
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.*
import com.mi.oruviax.ui.navigation.Page
import com.mi.oruviax.ui.season.SeasonDivision
import com.mi.oruviax.ui.season.SeasonEffects
import com.mi.oruviax.ui.season.SolarSeason
import com.mi.oruviax.ui.update.UpdateProblem
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLanguageTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val manager get() = requireNotNull(rule.activity.getSystemService(LocaleManager::class.java))

    @Test fun resourceSelectionCoversAllSupportedLanguages() {
        assertEquals("com.mi.oruviax", rule.activity.packageName)
        assertEquals("OruviaX", rule.activity.applicationInfo.loadLabel(rule.activity.packageManager).toString())
        val labels = mapOf(
            "zh-CN" to "应用语言", "zh-TW" to "應用程式語言", "zh-HK" to "應用程式語言",
            "yue-Hans" to "应用语言", "yue-Hant" to "應用語言",
            "en" to "App language", "ja" to "アプリ言語",
            "ru" to "Язык приложения", "vi" to "Ngôn ngữ ứng dụng", "ko" to "앱 언어",
        )
        val previousFailure = UpdateProblem(R.string.update_http_failure, 429)
        for ((tag, title) in labels) {
            val config = Configuration(rule.activity.resources.configuration).apply {
                setLocales(LocaleList.forLanguageTags(if (tag == "zh-CN") tag else "$tag,zh-CN"))
            }
            val resources = rule.activity.createConfigurationContext(config).resources
            assertEquals(tag, title, resources.getString(R.string.setting_app_language))
            assertEquals("OruviaX", resources.getString(R.string.app_name))
            assertTrue(tag, resources.getString(R.string.about_repository_hint).contains("OruviaX"))
            assertFalse(tag, resources.getString(R.string.about_news_hint).contains("ONextBox"))
            assertFalse(tag, resources.getString(R.string.about_ci_hint).contains("ONextBox"))
            assertTrue(tag, resources.getString(R.string.notice_body).contains("OruviaX"))
            assertEquals(6, resources.getStringArray(R.array.theme_modes).size)
            assertTrue(resources.getQuantityString(R.plurals.device_cycles_count, 3, 3).contains('3'))
            assertTrue(resources.getString(R.string.download_percent, 52).contains("52"))
            assertTrue(previousFailure.text(resources).contains("429"))
            assertEquals(resources.getString(R.string.update_http_failure, 429), previousFailure.text(resources))
        }
    }

    @Test fun regionalResourcesMatchThePickerEvenWithAnotherChineseFallback() {
        val summaries = mapOf(
            AppLanguage.SimplifiedChinese to "面板、分辨率、刷新率与色彩",
            AppLanguage.TraditionalChinese to "面板、解析度、重新整理率與色彩",
            AppLanguage.HongKongChinese to "面板、解像度、刷新率及色彩",
            AppLanguage.SimplifiedCantonese to "面板、分辨率、刷新率同色彩",
            AppLanguage.Cantonese to "面板、解像度、刷新率同色彩",
        )
        val variants = listOf(
            "zh-Hant-HK", "zh-MO", "zh-Hant-MO", "zh-Hant-TW", "zh-Hans-HK",
            "yue-CN", "yue-Hans-CN", "yue-Hans-HK", "yue-HK", "yue-Hant-CN",
        )
        for (tag in summaries.keys.map { it.tag } + variants) {
            val config = Configuration(rule.activity.resources.configuration).apply {
                setLocales(LocaleList.forLanguageTags(if (tag == "zh-TW") "$tag,zh-HK" else "$tag,zh-TW"))
            }
            val resources = rule.activity.createConfigurationContext(config).resources
            val expected = summaries.getValue(AppLanguage.fromTag(tag))
            assertEquals(tag, expected, resources.getString(R.string.device_screen_summary))
        }
    }

    @Test fun startupRemovesRetiredLocalesAndKeepsOtherChoicesInOrder() {
        val original = manager.applicationLocales
        try {
            for ((before, after) in listOf(
                "ja-CN-pseudo" to "",
                "ja-CN-pseudo,ja,zh-TW" to "ja,zh-TW",
            )) {
                manager.applicationLocales = LocaleList.forLanguageTags(before)
                rule.waitUntil(5000) { manager.applicationLocales.toLanguageTags() == before }
                rule.activityRule.scenario.recreate()
                rule.waitUntil(5000) { manager.applicationLocales.toLanguageTags() == after }
            }
        } finally {
            restore(original)
        }
    }

    @Test fun realSettingsSwitchInPlacePersistAndFollowTheSystemAgain() {
        val original = manager.applicationLocales
        val initial = rule.activity
        val target = if (initial.getString(R.string.setting_app_language) == "App language") {
            AppLanguage.Japanese
        } else AppLanguage.English
        val translated = if (target == AppLanguage.English) "App language" else "アプリ言語"
        try {
            rule.onNodeWithTag("mainPages").performTouchInput { swipeLeft() }
            val entry = initial.getString(R.string.app_settings)
            rule.onNode(hasText(entry) and hasClickAction()).scrollAboveBar(rule).performClick()
            choose(target.nativeName)
            awaitLanguage(target, translated)
            assertSame(initial, rule.activity)
            rule.activityRule.scenario.recreate()
            awaitLanguage(target, translated)
            choose(rule.activity.getString(R.string.language_system))
            val system = rule.activity.createConfigurationContext(Configuration().apply {
                setLocales(manager.systemLocales)
            })
            awaitLanguage(AppLanguage.System, system.getString(R.string.setting_app_language))
        } finally {
            restore(original)
        }
    }

    @Test fun bothKitsTrackExternalChangesAndUseTheSamePicker() {
        val original = manager.applicationLocales
        try {
            for (style in UiStyle.entries) {
                rule.runOnUiThread {
                    rule.activity.setContent {
                        CompositionLocalProvider(LocalAppearance provides Appearance(style = style)) {
                            PageAppearance(
                                remember { AppAppearanceTransitionState() }, Page.AppSettings, dark = false,
                                effects = SeasonEffects(SeasonDivision.None, null, null, SolarSeason.Winter),
                                canGoBack = true,
                            ) {
                                AppSettingsPage(style.kit, {}, {})
                            }
                        }
                    }
                }
                manager.applicationLocales = LocaleList.forLanguageTags("ja")
                awaitLanguage(AppLanguage.Japanese, "アプリ言語")
                choose("繁體中文（台灣）")
                awaitLanguage(AppLanguage.TraditionalChinese, "應用程式語言")
                choose("繁體中文（香港）")
                awaitLanguage(AppLanguage.HongKongChinese, "應用程式語言")
                assertEquals("主頁", rule.activity.getString(R.string.tab_home))
                assertEquals("查看更新", rule.activity.getString(R.string.home_view_update))
                choose("粤语（简体）")
                awaitLanguage(AppLanguage.SimplifiedCantonese, "应用语言")
                assertEquals("睇更新", rule.activity.getString(R.string.home_view_update))
                assertEquals("搵唔到相符嘅功能", rule.activity.getString(R.string.feature_search_empty))
                choose("粵語（繁體）")
                awaitLanguage(AppLanguage.Cantonese, "應用語言")
            }
        } finally {
            restore(original)
        }
    }

    private fun choose(name: String) {
        rule.onNodeWithText(rule.activity.getString(R.string.setting_app_language)).performClick()
        rule.onNodeWithText(name).performClick()
        rule.waitForIdle()
    }

    private fun awaitLanguage(language: AppLanguage, title: String) {
        rule.waitUntil(5000) {
            manager.applicationLocales.toLanguageTags() == language.tag &&
                rule.activity.getString(R.string.setting_app_language) == title
        }
        rule.onNodeWithText(title).assertIsDisplayed()
        val selection = language.nativeName.ifEmpty { rule.activity.getString(R.string.language_system) }
        rule.onNodeWithText(selection).assertIsDisplayed()
    }

    private fun restore(original: LocaleList) {
        manager.applicationLocales = original
        rule.waitUntil(5000) { manager.applicationLocales == original }
        rule.waitForIdle()
    }
}
