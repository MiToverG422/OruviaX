package com.mi.oruviax.ui

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.mi.couiopen17.couiOpen17AnimationLevel
import com.mi.oruviax.ui.coui.AppVisualEffect
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// SettingsProvider .301 initializes the two material flags before UXDesign can
// restore user choices. Use the launch API, not the running Android version.
internal fun deskFactoryProfile(
    brand: String, firstApi: Int?, project: String?, animationLevel: Int?,
): DeskStyle {
    val newOnePlusOrRealme = (firstApi ?: 0) >= 37 &&
        (brand.equals("oneplus", true) || brand.equals("realme", true))
    val material = when {
        newOnePlusOrRealme || project == "25602" -> false
        animationLevel != null -> animationLevel == 1
        else -> true // retain built-in effects on platforms without an Oplus classification
    }
    // UXDesign's default size 5600 is position 80. The grid maps it to 56 or 50 dp.
    return DeskStyle(folderBlur = material, folderLight = material)
}

internal val DeskFactoryStyle by lazy {
    deskFactoryProfile(
        brand = deviceSystemProperty("ro.oplus.image.system_ext.brand") ?: Build.BRAND.orEmpty(),
        firstApi = deviceSystemProperty("ro.product.first_api_level")?.toIntOrNull()
            ?: if (Build.MODEL == "PYB110") 37 else null,
        project = deviceSystemProperty("ro.separate.soft"),
        animationLevel = couiOpen17AnimationLevel,
    )
}

private const val Columns = "layout_cellcount_x"
private const val Layout = "launcher_layout_parameter"
private const val IconDp = "layout_icon_size"
private const val Font = "customize_uxicon_font"
private const val SimpleFont = "customize_uxicon_font_simple"
private const val CareMode = "system_layout_care_mode_states"
private val Blur = AppVisualEffect.BackgroundBlur.systemKey
private val Stroke = AppVisualEffect.Outline.systemKey

private fun layoutColumns(layout: String?) = layout?.let {
    runCatching { Json.parseToJsonElement(it).jsonObject[Columns]?.jsonPrimitive?.intOrNull }
        .getOrNull()?.takeIf { n -> n in 3..5 }
}

// C17 IconConfigParser.getCurrentIconSize. Material scales the foreground separately.
private fun uxProgress(config: Long?): Int? {
    if (config == null || config <= 0L) return null
    val size = (config ushr 16).toInt() and 0xffff
    val foreground = (config ushr 32).toInt() and 0xffff
    val material = (config ushr 4).toInt() and 15 == 1
    val ux = if (material && foreground != 0) size / 5600f * foreground else size.toFloat()
    return ux.takeIf { it in 4000f..6000f }?.let { ((it - 4000f) / 20f).roundToInt() }
}

private fun DeskStyle.launcherProgress(dp: Int?, config: Long?): Int {
    val progress = uxProgress(config) ?: iconSize
    // LayoutSettingsHelper publishes the actual dp after applying the active grid profile.
    // Keep the original slider value if it maps to the same whole dp. Otherwise invert
    // DeskStyle.iconDp with ceiling division so integer truncation never loses a dp.
    if (dp == null || dp !in minIcon..maxIcon || copy(iconSize = progress).iconDp.toInt() == dp) {
        return progress
    }
    fun steps(n: Int, range: Int, span: Int) = (n * span + range - 1) / range
    return if (dp <= defaultIcon) steps(dp - minIcon, defaultIcon - minIcon, 80)
        else 80 + steps(dp - defaultIcon, maxIcon - defaultIcon, 20)
}

internal fun deskSystemLayout(
    config: Long?, system: (String) -> String?, secure: (String) -> String?,
): DeskStyle {
    val fallback = DeskStyle()
    val columns = system(Columns)?.toIntOrNull()?.takeIf { it in 3..5 } ?: layoutColumns(secure(Layout))
    // UXDesign and WordlessDesktopHelper store "showTitle,fontIndex" as a pair.
    val simple = secure(CareMode) == "1"
    val font = system(if (simple) SimpleFont else Font)?.split(',')?.takeIf { it.size >= 2 }
    val dp = secure(IconDp)?.toFloatOrNull()?.takeIf { it.isFinite() }?.roundToInt()
    val blur = system(Blur)
    val stroke = system(Stroke)
    // MaterialBlurSettingHandler requires an explicit 1 for each setting. On other
    // systems with no Launcher or material settings, retain the built-in defaults.
    if (!simple && columns == null && config == null && font == null && dp == null && blur == null && stroke == null) {
        return fallback
    }
    val style = fallback.copy(
        columns = columns ?: fallback.columns,
        corner = deskSystemCorner(config),
        hideLabels = font?.first() == "0",
        fontIndex = font?.get(1)?.toIntOrNull()?.takeIf { it in 0..4 } ?: if (simple) 4 else 1,
        folderBlur = blur == "1",
        folderLight = stroke == "1",
    )
    return style.copy(iconSize = style.launcherProgress(dp, config))
}

internal fun readDeskSystemLayout(resolver: ContentResolver): DeskStyle = deskSystemLayout(
    config = readDeskUxConfig(resolver),
    system = { runCatching { Settings.System.getString(resolver, it) }.getOrNull() },
    secure = { runCatching { Settings.Secure.getString(resolver, it) }.getOrNull() },
)

@Composable
internal fun rememberDeskSystemLayout(): DeskStyle {
    val resolver = LocalContext.current.contentResolver
    val current = remember(resolver) { mutableStateOf(readDeskSystemLayout(resolver)) }
    LifecycleResumeEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { current.value = readDeskSystemLayout(resolver) }
        }
        val uris = listOf(Columns, UxIconConfig, Font, SimpleFont, Blur, Stroke).map { Settings.System.getUriFor(it) } +
            listOf(Layout, IconDp, CareMode).map { Settings.Secure.getUriFor(it) }
        for (uri in uris) {
            // A restricted Secure key must not prevent observing the other keys.
            try {
                resolver.registerContentObserver(uri, false, observer)
            } catch (_: SecurityException) {
                // Re-read on resume even if the provider disallows observing this key.
            }
        }
        current.value = readDeskSystemLayout(resolver)
        onPauseOrDispose { resolver.unregisterContentObserver(observer) }
    }
    return current.value
}
