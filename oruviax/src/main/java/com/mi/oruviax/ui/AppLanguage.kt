package com.mi.oruviax.ui

import android.app.LocaleManager
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mi.oruviax.R
import java.util.Locale
import kotlinx.coroutines.launch

// Earlier builds used these aliases. Locale parsing can shorten ja-Pseudo-CN to ja-Pseudo.
private fun String.isRetiredLanguageTag() = when (lowercase(Locale.ROOT)) {
    "ja-cn-pseudo", "ja-pseudo-cn", "ja-pseudo", "zh-cn-fakehan" -> true
    else -> false
}

/** Keep other explicit choices in order. An empty list follows the system. */
internal fun LocaleManager.removeRetiredAppLocales() {
    val current = applicationLocales
    if (current.isEmpty) return
    val kept = (0 until current.size()).mapNotNull { current[it] }
        .filterNot { it.toLanguageTag().isRetiredLanguageTag() }
    if (kept.size != current.size()) applicationLocales = LocaleList(*kept.toTypedArray())
}

/** Shared picker order and native language names for both UI styles. */
internal enum class AppLanguage(val tag: String, val nativeName: String) {
    System("", ""),
    SimplifiedChinese("zh-CN", "简体中文"),
    TraditionalChinese("zh-TW", "繁體中文（台灣）"),
    HongKongChinese("zh-HK", "繁體中文（香港）"),
    English("en", "English"),
    SimplifiedCantonese("yue-Hans", "粤语（简体）"),
    Cantonese("yue-Hant", "粵語（繁體）"),
    Russian("ru", "Русский"),
    Vietnamese("vi", "Tiếng Việt"),
    Japanese("ja", "日本語"),
    Korean("ko", "한국어");

    companion object {
        fun fromTag(tag: String): AppLanguage {
            if (tag.isEmpty() || tag.isRetiredLanguageTag()) return System
            val locale = Locale.forLanguageTag(tag)
            return when (locale.language) {
                "zh" -> when {
                    locale.script == "Hans" -> SimplifiedChinese
                    locale.country == "HK" || locale.country == "MO" -> HongKongChinese
                    locale.script == "Hant" || locale.country == "TW" -> TraditionalChinese
                    else -> SimplifiedChinese
                }
                "yue" -> when (locale.script) {
                    "Hans" -> SimplifiedCantonese
                    "Hant" -> Cantonese
                    else -> if (locale.country == "CN") SimplifiedCantonese else Cantonese
                }
                else -> entries.firstOrNull { it.tag == locale.language } ?: System
            }
        }
    }
}

// Setup can open before MainActivity removes retired tags.
internal fun LocaleManager.selection(): AppLanguage {
    val current = applicationLocales
    for (i in 0 until current.size()) {
        val tag = current[i]?.toLanguageTag() ?: continue
        if (!tag.isRetiredLanguageTag()) return AppLanguage.fromTag(tag)
    }
    return AppLanguage.System
}

internal fun LocaleManager.applyLanguage(language: AppLanguage) {
    if (language == AppLanguage.System) {
        if (!applicationLocales.isEmpty) applicationLocales = LocaleList.getEmptyLocaleList()
    } else if (selection() != language) {
        applicationLocales = LocaleList.forLanguageTags(language.tag)
    }
}

@Composable
internal fun UiKit.LanguagePreference() {
    val context = LocalContext.current
    val manager = remember(context) { requireNotNull(context.getSystemService(LocaleManager::class.java)) }
    var selected by remember(manager, LocalConfiguration.current) { mutableStateOf(manager.selection()) }
    // Choosing the current system language explicitly may not change the resolved resources.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { selected = manager.selection() }
    val transition = LocalAppAppearanceTransition.current
    val scope = rememberCoroutineScope()
    val system = stringResource(R.string.language_system)
    val labels = remember(system) { AppLanguage.entries.map { it.nativeName.ifEmpty { system } } }
    Dropdown(stringResource(R.string.setting_app_language), labels, selected.ordinal) { index ->
        val language = AppLanguage.entries[index]
        if (language != selected && transition?.isChanging != true) {
            val apply = {
                manager.applyLanguage(language)
                selected = manager.selection()
            }
            if (transition == null) apply() else scope.launch { transition.change(apply) }
        }
    }
}
