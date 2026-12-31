package com.mi.oruviax

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityManager.TaskDescription
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.ComponentEnabledSetting
import android.content.pm.PackageManager.DONT_KILL_APP
import android.content.res.Resources
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StyleRes
import androidx.core.graphics.drawable.toBitmap
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.AppearanceStore

internal enum class AppIcons(
    @DrawableRes val launcher: Int,
    @DrawableRes val logo: Int,
    @DrawableRes val notification: Int,
    @StyleRes val splashTheme: Int,
) {
    Standard(R.mipmap.ic_launcher, R.drawable.ic_oruviax_logo,
        R.drawable.ic_update_notification, Resources.ID_NULL),
    Classic(R.mipmap.ic_launcher_classic, R.drawable.ic_onextbox_logo,
        R.drawable.ic_update_notification_classic, R.style.Theme_OruviaX_Classic),
}

internal val Appearance.icons get() = if (classicIcon) AppIcons.Classic else AppIcons.Standard

// The two explicit disabled overrides are the persistent hidden state. The selected
// artwork still lives in AppearanceStore and can change while both launchers are hidden.
private class LauncherEntries(context: Context) {
    private val pm = context.packageManager
    private val standard = ComponentName(context, Launcher::class.java)
    private val classic = ComponentName(context, ClassicLauncher::class.java)
    private val standardState = pm.getComponentEnabledSetting(standard)
    private val classicState = pm.getComponentEnabledSetting(classic)
    val isHidden = standardState == COMPONENT_ENABLED_STATE_DISABLED &&
        classicState == COMPONENT_ENABLED_STATE_DISABLED

    fun update(icons: AppIcons, hide: Boolean = isHidden): Boolean {
        val useClassic = icons == AppIcons.Classic
        val nextStandard = if (hide || useClassic) COMPONENT_ENABLED_STATE_DISABLED else COMPONENT_ENABLED_STATE_DEFAULT
        val nextClassic = when {
            hide -> COMPONENT_ENABLED_STATE_DISABLED
            useClassic -> COMPONENT_ENABLED_STATE_ENABLED
            else -> COMPONENT_ENABLED_STATE_DEFAULT
        }
        if (standardState == nextStandard && classicState == nextClassic) return false
        pm.setComponentEnabledSettings(listOf(
            ComponentEnabledSetting(standard, nextStandard, DONT_KILL_APP),
            ComponentEnabledSetting(classic, nextClassic, DONT_KILL_APP),
        ))
        return true
    }
}

// A visibility change on a worker thread must not race icon selection or cold-start repair.
private val launcherLock = Any()

private inline fun Context.withLaunchers(fallback: Boolean = false, block: LauncherEntries.() -> Boolean): Boolean =
    synchronized(launcherLock) {
        try {
            LauncherEntries(this).block()
        } catch (error: RuntimeException) {
            Log.w("AppIcons", "Could not access launcher entries", error)
            fallback
        }
    }

internal fun Context.moduleIconHidden(fallback: Boolean = false): Boolean = withLaunchers(fallback) { isHidden }

internal fun Context.setModuleIconHidden(hidden: Boolean): Boolean = withLaunchers {
    if (isHidden == hidden) return@withLaunchers true
    val saved = AppearanceStore(getSharedPreferences("appearance", Context.MODE_PRIVATE)).read()
    update(saved.icons, hide = hidden)
    // Check the result under the same lock as the change. A failed read is not "visible".
    LauncherEntries(this@setModuleIconHidden).isHidden == hidden
}

internal class AppIconSwitcher(private val activity: Activity) {
    fun restore(icons: AppIcons) {
        when {
            activity.withLaunchers { update(icons) } -> refreshTask(icons)
            icons == AppIcons.Classic -> updateTask(icons)
        }
    }

    fun switchTo(icons: AppIcons): Boolean {
        val success = activity.withLaunchers {
            update(icons)
            true
        }
        if (success) refreshTask(icons)
        return success
    }

    private fun refreshTask(icons: AppIcons) {
        // Also cover cold starts via Recents, which bypass the launcher.
        try {
            activity.splashScreen.setSplashScreenTheme(icons.splashTheme)
        } catch (error: RuntimeException) {
            // The two launcher activities still supply their own cold-start themes.
            Log.w("AppIcons", "Cannot override the Recents splash theme", error)
        }
        updateTask(icons)
    }

    @Suppress("DEPRECATION") // The bitmap overload also works on Android 15 and 16.
    private fun updateTask(icons: AppIcons) {
        val task = when (icons) {
            AppIcons.Standard -> TaskDescription.Builder().setIcon(icons.launcher).build()
            AppIcons.Classic -> {
                // Launcher3 falls back to the fixed application icon for resource-only task icons.
                val size = activity.getSystemService(ActivityManager::class.java)?.launcherLargeIconSize ?: return
                val bitmap = requireNotNull(activity.getDrawable(icons.launcher)).toBitmap(size, size)
                TaskDescription(activity.getString(R.string.app_name), bitmap)
            }
        }
        activity.setTaskDescription(task)
    }
}
