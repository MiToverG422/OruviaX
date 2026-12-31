package com.mi.oruviax.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.mi.oruviax.R
import com.mi.oruviax.launcher.motion.MotionAmount
import com.mi.oruviax.launcher.motion.MotionSettings
import com.mi.oruviax.launcher.motion.MotionSwitch

internal typealias UpdateMotion = ((MotionSettings) -> MotionSettings) -> Unit

internal val motionSearch = listOf(
    R.string.launcher_ios_motion_title, R.string.launcher_ios_motion_enable, R.string.launcher_ios_shape_group,
    R.string.launcher_ios_genie, R.string.launcher_ios_opening_apps, R.string.launcher_ios_closing_apps,
    R.string.launcher_ios_bend, R.string.launcher_ios_droplet_corners, R.string.launcher_ios_widgets,
    R.string.launcher_ios_static_wallpaper, R.string.launcher_ios_motion_apps,
    R.string.launcher_ios_open_speed, R.string.launcher_ios_close_speed, R.string.launcher_ios_bounce,
    R.string.launcher_ios_bounce_strength, R.string.launcher_ios_slow_motion
)

@Composable
internal fun DesktopMotion(kit: UiKit, prefs: MotionSettings, ready: Boolean, update: UpdateMotion) {
    val master = prefs.enabled
    val bend = master && prefs[MotionSwitch.Bend]

    @Composable
    fun option(flag: MotionSwitch, title: Int, summary: Int? = null) {
        kit.FeatureSwitch(title, prefs[flag], summary?.let { stringResource(it) },
            ready && (master || flag == MotionSwitch.Enabled)) { on -> update { it.with(flag, on) } }
    }

    @Composable
    fun amount(field: MotionAmount, label: Int) {
        LauncherSlider(kit, label, prefs[field], field.range, 100, enabled = ready && master, suffix = "%") { percent ->
            update { it.with(field, percent) }
        }
    }

    kit.Group(null, listOf<Slot>({
        kit.ExpandableRow(master, header = {
            option(MotionSwitch.Enabled, R.string.launcher_ios_motion_enable, R.string.launcher_ios_motion_summary)
        }, body = {
            option(MotionSwitch.Wallpaper, R.string.launcher_ios_static_wallpaper,
                R.string.launcher_ios_static_wallpaper_summary)
        })
    }))
    kit.Group(stringResource(R.string.launcher_ios_shape_group), listOf<Slot>({
        kit.ExpandableRow(master, header = {
            kit.ExpandableRow(bend, header = {
                option(MotionSwitch.Bend, R.string.launcher_ios_genie, R.string.launcher_ios_genie_summary)
            }, body = {
                kit.JoinedRows(listOf<Slot>({
                    option(MotionSwitch.Open, R.string.launcher_ios_opening_apps)
                }, {
                    kit.ExpandableRow(prefs[MotionSwitch.Open] || prefs[MotionSwitch.Close], header = {
                        option(MotionSwitch.Close, R.string.launcher_ios_closing_apps)
                    }, body = {
                        amount(MotionAmount.Bend, R.string.launcher_ios_bend)
                    })
                }))
            })
        }, body = {
            kit.JoinedRows(listOf<Slot>({
                option(MotionSwitch.Corners, R.string.launcher_ios_droplet_corners,
                    R.string.launcher_ios_droplet_corners_summary)
            }, {
                option(MotionSwitch.Widgets, R.string.launcher_ios_widgets,
                    R.string.launcher_ios_widgets_summary)
            }))
        })
    }))
    kit.Group(stringResource(R.string.launcher_ios_motion_apps), listOf<Slot>(
        { amount(MotionAmount.Open, R.string.launcher_ios_open_speed) },
        { amount(MotionAmount.Close, R.string.launcher_ios_close_speed) },
        {
            kit.ExpandableRow(master && prefs[MotionSwitch.Bounce], header = {
                option(MotionSwitch.Bounce, R.string.launcher_ios_bounce, R.string.launcher_ios_bounce_summary)
            }, body = {
                amount(MotionAmount.Bounce, R.string.launcher_ios_bounce_strength)
            })
        }
    ))
    kit.Group(stringResource(R.string.launcher_ios_timing_group), listOf<Slot>({
        amount(MotionAmount.Time, R.string.launcher_ios_slow_motion)
    }))
}
