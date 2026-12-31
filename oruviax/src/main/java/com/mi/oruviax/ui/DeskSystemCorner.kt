package com.mi.oruviax.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

internal const val UxIconConfig = "key_ux_icon_config"

// UXDesign IconConfig.getRadiusType. Designed masks and third-party themes
// do not participate in the three-position custom-square slider.
internal fun deskSystemCorner(config: Long?): Int {
    if (config == null || config <= 0L) return 0
    val theme = (config ushr 4).toInt() and 15
    val shape = (config ushr 12).toInt() and 15
    if (shape != 0 || theme !in 2..3 && theme !in 6..9) return 0
    val radius = (config ushr 48).toInt() and 0xfff
    return when {
        radius and 0xf00 == 0x100 -> 1 // 292, hyperellipse
        radius and 0xff >= 75 -> 2
        else -> 0
    }
}

internal fun readDeskUxConfig(resolver: android.content.ContentResolver): Long? = runCatching {
    Settings.System.getString(resolver, UxIconConfig)?.toLongOrNull()
}.getOrNull()

@Composable
internal fun rememberDeskUxConfig(): Long? {
    val resolver = LocalContext.current.contentResolver
    val current = remember(resolver) { mutableStateOf(readDeskUxConfig(resolver)) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { current.value = readDeskUxConfig(resolver) }
        }
        val registered = runCatching {
            resolver.registerContentObserver(Settings.System.getUriFor(UxIconConfig), false, observer)
        }.isSuccess
        onDispose { if (registered) resolver.unregisterContentObserver(observer) }
    }
    return current.value
}
