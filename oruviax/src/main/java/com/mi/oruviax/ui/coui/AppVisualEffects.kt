// Adapted from MiToverG422/ONextBox (ee2d691), ui/common/AppVisualEffects.kt
package com.mi.oruviax.ui.coui

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.booleanResource
import androidx.core.content.edit
import androidx.core.net.toUri
import com.mi.couiopen17.CouiOpen17Effects
import com.mi.couiopen17.couiOpen17AnimationLevel
import com.mi.oruviax.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class AppVisualEffect(val systemKey: String, val preferenceKey: String) {
    BackgroundBlur("system_material_blur_enable", "app_visual_blur_mode"),
    Outline("system_material_stroke_enable", "app_visual_outline_mode"),
    AnimationBlur("animationBlurrySwitch", "app_animation_blur_mode"),
}

internal enum class VisualEffectMode {
    FollowSystem, Off, On;

    fun resolve(systemEnabled: Boolean): Boolean = when (this) {
        FollowSystem -> systemEnabled
        Off -> false
        On -> true
    }
}

internal val LocalVisualEffectSettings = compositionLocalOf<VisualEffectSettings?> { null }

private const val LegacyTopBarBlur = "blur_effect_enabled"
private const val LowPower = "low_power"
private const val SuperPowerSave = "super_powersave_mode_state"
private const val FeatureUri = "content://com.oplus.customize.coreapp.configmanager.configprovider.AppFeatureProvider/app_feature"
private const val TextureFeature = "com.oplus.appcompat.texture_effect.Enable"

internal fun readVisualEffectMode(effect: AppVisualEffect, value: String?, legacyBlur: Boolean): VisualEffectMode =
    VisualEffectMode.entries.firstOrNull { it.name == value } ?: when {
        value == null && effect == AppVisualEffect.BackgroundBlur && !legacyBlur -> VisualEffectMode.Off
        else -> VisualEffectMode.FollowSystem
    }

/** Follow-system materials require an explicitly enabled system switch. */
internal data class SystemVisualEffects(
    val backgroundBlur: Boolean?,
    val outline: Boolean?,
    val animationBlur: Boolean,
    val powerSave: Boolean,
) {
    fun resolve(
        modes: Map<AppVisualEffect, VisualEffectMode>,
        themeAllowed: Boolean,
        animationLevel: Int?,
        textureAllowed: Boolean,
    ): CouiOpen17Effects {
        // Only the native backend checks the vendor SDK. An unreadable property
        // must not disqualify an older device from the built-in material.
        val regularLevel = animationLevel == null || animationLevel < 0 || animationLevel in 1..2
        val materialAllowed = !powerSave && themeAllowed && regularLevel
        fun enabled(effect: AppVisualEffect, system: Boolean?) =
            materialAllowed && modes.getValue(effect).resolve(system == true)
        val blur = enabled(AppVisualEffect.BackgroundBlur, backgroundBlur)
        val stroke = enabled(AppVisualEffect.Outline, outline)
        return CouiOpen17Effects(
            backgroundBlur = blur,
            outline = stroke,
            animationBlur = modes.getValue(AppVisualEffect.AnimationBlur).resolve(animationBlur),
            caustic = stroke && textureAllowed,
            spotlight = blur && textureAllowed,
        )
    }
}

internal fun textureFeatureValue(parameters: String?): Boolean? = parameters
    ?.split(';')
    ?.firstOrNull { it.substringBefore(':').trim() == "boolean" }
    ?.substringAfter(':', "")?.trim()?.lowercase()?.toBooleanStrictOrNull()

// Settings 17.0.2.301 queries the static component in AppFeatureProviderUtils.
// A third-party caller can only honor an explicit answer from this provider.
private fun readAppFeature(resolver: ContentResolver, name: String): Boolean? = try {
    resolver.query(
        FeatureUri.toUri(), arrayOf("parameters"), "featurename=?", arrayOf(name), null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) textureFeatureValue(cursor.getString(cursor.getColumnIndexOrThrow("parameters")))
        else null
    }
} catch (_: RuntimeException) {
    null
}

@Composable
internal fun lightSearchMotion(): Boolean {
    val context = LocalContext.current
    return produceState(false, context) {
        value = withContext(Dispatchers.IO) {
            context.packageManager.hasSystemFeature("oppo.sys.light.func") ||
                readAppFeature(context.contentResolver, "com.android.settings.light_func") == true ||
                readAppFeature(context.contentResolver, "com.android.settings.high_light_func") == true
        }
    }.value
}

internal class VisualEffectSettings(private val prefs: SharedPreferences, private val resolver: ContentResolver) {
    private var modes by mutableStateOf(readModes())
    private var system by mutableStateOf(readSystem())

    fun mode(effect: AppVisualEffect) = modes.getValue(effect)

    fun set(effect: AppVisualEffect, selected: VisualEffectMode) {
        if (selected == mode(effect)) return
        prefs.edit { putString(effect.preferenceKey, selected.name) }
    }

    @Composable
    fun effects(): CouiOpen17Effects {
        val themeAllowed = booleanResource(R.bool.coui_blur_enable) && !booleanResource(R.bool.is_immersive_theme)
        // Avoid flashing an unauthorized caustic on the first frame. Query once
        // off the UI thread, independently of theme, power and switch changes.
        val textureAllowed = produceState(false, resolver) {
            value = withContext(Dispatchers.IO) { readAppFeature(resolver, TextureFeature) != false }
        }.value
        return system.resolve(
            modes, themeAllowed,
            animationLevel = couiOpen17AnimationLevel,
            textureAllowed = textureAllowed,
        )
    }

    fun register(): () -> Unit {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { system = readSystem() }
        }
        val uris = AppVisualEffect.entries.map { Settings.System.getUriFor(it.systemKey) } +
            listOf(Settings.Global.getUriFor(LowPower), Settings.System.getUriFor(SuperPowerSave))
        uris.forEach { uri ->
            try { resolver.registerContentObserver(uri, false, observer) } catch (_: SecurityException) {}
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == LegacyTopBarBlur || AppVisualEffect.entries.any { it.preferenceKey == key }) {
                modes = readModes()
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        modes = readModes()
        system = readSystem()
        return {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            resolver.unregisterContentObserver(observer)
        }
    }

    private fun readModes(): Map<AppVisualEffect, VisualEffectMode> {
        val snapshot = prefs.all
        val legacyBlur = snapshot[LegacyTopBarBlur] as? Boolean ?: true
        return AppVisualEffect.entries.associateWith { effect ->
            readVisualEffectMode(effect, snapshot[effect.preferenceKey] as? String, legacyBlur)
        }
    }

    private fun readSystem(): SystemVisualEffects {
        val powerSave = runCatching { Settings.Global.getInt(resolver, LowPower, 0) == 1 }.getOrDefault(false) ||
            systemFlag(SuperPowerSave) == true
        return SystemVisualEffects(
            backgroundBlur = systemFlag(AppVisualEffect.BackgroundBlur.systemKey),
            outline = systemFlag(AppVisualEffect.Outline.systemKey),
            animationBlur = systemFlag(AppVisualEffect.AnimationBlur.systemKey) ?: true,
            powerSave = powerSave,
        )
    }

    private fun systemFlag(key: String): Boolean? =
        runCatching { Settings.System.getString(resolver, key)?.toIntOrNull()?.let { it == 1 } }.getOrNull()
}

@Composable
internal fun rememberVisualEffectSettings(): VisualEffectSettings {
    val context = LocalContext.current.applicationContext
    val settings = remember(context) {
        VisualEffectSettings(context.getSharedPreferences("appearance", Context.MODE_PRIVATE), context.contentResolver)
    }
    DisposableEffect(settings) { onDispose(settings.register()) }
    return settings
}

@Composable
internal fun AppVisualEffectsHost(content: @Composable (CouiOpen17Effects) -> Unit) {
    val settings = rememberVisualEffectSettings()
    CompositionLocalProvider(LocalVisualEffectSettings provides settings) {
        content(settings.effects())
    }
}

internal object SwitchHaptics {
    const val Key = "app_switch_haptics"
    fun preferences(context: Context) = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    fun enabled(context: Context) = preferences(context).getBoolean(Key, true)
}
