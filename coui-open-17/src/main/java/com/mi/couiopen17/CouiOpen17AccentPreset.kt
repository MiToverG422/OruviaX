// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/CouiAccentPreset.kt
package com.mi.couiopen17

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import com.mi.uifoundation.parseMonetSeed
import org.json.JSONObject

internal data class CouiOpen17Accent(val primary: Color, val text: Color = primary)

enum class CouiOpen17AccentPreset(
    private val light: CouiOpen17Accent,
    private val dark: CouiOpen17Accent,
) {
    System(CouiOpen17Accent(Color.Unspecified), CouiOpen17Accent(Color.Unspecified)),
    Blue(CouiOpen17Accent(Color(0xFF0080FF)), CouiOpen17Accent(Color(0xFF1A8CFF), Color(0xFF5C9DFF))),
    Green(CouiOpen17Accent(Color(0xFF00BD13), Color(0xFF00990F)), CouiOpen17Accent(Color(0xFF24B232))),
    Purple(CouiOpen17Accent(Color(0xFF952AF4)), CouiOpen17Accent(Color(0xFFA539FF))),
    Red(CouiOpen17Accent(Color(0xFFEB3B2F), Color(0xFFDB382C)), CouiOpen17Accent(Color(0xFFEB493D), Color(0xFFFF6C61))),
    Orange(CouiOpen17Accent(Color(0xFFFF7700), Color(0xFFEB6E00)), CouiOpen17Accent(Color(0xFFF08222))),
    Yellow(CouiOpen17Accent(Color(0xFFFFB200), Color(0xFFDB9A00)), CouiOpen17Accent(Color(0xFFE5A100)));

    @Composable
    fun swatch(darkTheme: Boolean): Color =
        if (this == System) rememberSystemCouiOpen17Accent(darkTheme).primary else accent(darkTheme).primary

    internal fun accent(darkTheme: Boolean): CouiOpen17Accent = if (darkTheme) dark else light

}

private const val ColorThemeSetting = "color_theme_setting"
private const val OverlaySetting = "theme_customization_overlay_packages"
private data class SystemAccentSettings(val colorTheme: Long?, val overlayAccent: Color?)

@Composable
internal fun rememberSystemCouiOpen17Accent(darkTheme: Boolean): CouiOpen17Accent {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val configuration = LocalConfiguration.current
    val fallback = colorResource(if (darkTheme) android.R.color.system_accent1_400 else android.R.color.system_accent1_600)

    fun read(): SystemAccentSettings {
        val colorTheme = runCatching { Settings.System.getString(resolver, ColorThemeSetting)?.toLongOrNull() }.getOrNull()
        val overlayAccent = runCatching {
            val raw = Settings.Secure.getString(resolver, OverlaySetting) ?: return@runCatching null
            val json = JSONObject(raw)
            if (colorTheme == null && !json.has("material_you_overlay_enable")) return@runCatching null
            if (json.optInt("material_you_overlay_enable", 1) == 0) return@runCatching null
            val value = parseMonetSeed(json.optString("android.theme.customization.accent_color"))
                ?: parseMonetSeed(json.optString("android.theme.customization.system_palette"))
            value?.let { Color(it) }
        }.getOrNull()
        return SystemAccentSettings(colorTheme, overlayAccent)
    }

    val settings = remember(resolver, configuration) { mutableStateOf(read()) }
    DisposableEffect(resolver, settings) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { settings.value = read() }
        }
        val registered = listOf(Settings.System.getUriFor(ColorThemeSetting), Settings.Secure.getUriFor(OverlaySetting))
            .map { uri -> runCatching { resolver.registerContentObserver(uri, false, observer) }.isSuccess }.any { it }
        settings.value = read()
        onDispose { if (registered) resolver.unregisterContentObserver(observer) }
    }
    val (colorTheme, overlayAccent) = settings.value
    return resolveSystemCouiOpen17Accent(colorTheme, overlayAccent, darkTheme, fallback)
}

private val singleColorPresets = listOf(
    Color(0xFFFF6436), Color(0xFFFFCB1B), Color(0xFF38D7D5), Color(0xFF66B92C), Color(0xFF4696B4),
    Color(0xFFCD2638), Color(0xFF007AFF), Color(0xFF7E70FF), Color(0xFFC35570), Color(0xFF63E5A7),
)

internal fun resolveSystemCouiOpen17Accent(colorTheme: Long?, overlayAccent: Color?, darkTheme: Boolean, androidAccent: Color): CouiOpen17Accent {
    if (colorTheme != null && (colorTheme and 0xFF0000L) == 0x10000L) {
        singleColorPresets.getOrNull((colorTheme and 0xFFFFL).toInt())?.let { return CouiOpen17Accent(it) }
    }
    if (overlayAccent != null) {
        val preset = CouiOpen17AccentPreset.entries.firstOrNull {
            it != CouiOpen17AccentPreset.System && (it.accent(false).primary == overlayAccent || it.accent(true).primary == overlayAccent)
        }
        return preset?.accent(darkTheme) ?: CouiOpen17Accent(overlayAccent)
    }
    return if (colorTheme == 0L) CouiOpen17AccentPreset.Blue.accent(darkTheme) else CouiOpen17Accent(androidAccent)
}

