package com.mi.oruviax.scopes

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.content.SharedPreferences
import android.content.res.XmlResourceParser
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import com.mi.oruviax.R
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import org.xmlpull.v1.XmlPullParser

private const val ENV = "com.oplus.games_environment_switch"
private const val XML = "http://schemas.android.com/apk/res/android"
private const val SETTINGS = "business.gamespace.service.impl.setting.SettingAssistantImpl"
private const val JUMP = "jumpDeveloperMode"

// Show only reviewed local preferences. New vendor actions and unrelated settings
// in the same XML must never become writable just because they are switches.
private val localControls = setOf(
    "magic_voice_env_key", "interesting_pronunciation_env_key", "sound_enhancement_key",
    "bluetooth_low_latency_key", "equalizer_key", "sound_effect_3_panel_key", "voice_bubble_key",
    "game_volume_ui_force_enable_key", "fast_start_env_key", "screen_rotate_lock_env_key",
    "high_light_screen_shot_env_key", "exciting_screen_record_key", "skin_switch_dev_key",
    "extends_page_dev_switch_key", "signal_wizard_switch_key", "shoulder_key", "lx_key_env_key",
    "bluetooth_gamepad_env_key", "gun_gamepad_env_key", "gyroscope_chirality_antishake_key",
    "gyroscope_sensitivity_key", "feel_adjust_v1_touch_adjuster_feature_key",
    "feel_adjust_v2_joystick_customize_feature_key", "feel_adjust_v2_idle_fade_delay_sec_key",
    "roulette_joystick_force_enable_key", "roulette_vertical_movement_force_enable_key",
    "king_of_glory_fourd_vibration", "game_shock_yuanshen_force_enable_key",
    "quick_start_touch_key", "prevent_touch_edge_corner_dev_key", "debug_info_toast_key",
    "systrace_view_layout_step_trace_key", "theme_key", "card_check_tool_key", "test_card_type_key",
    "assistant_tool_style_mock_key", "game_hqv_env_key", "game_hqv_edr_env_key", "color_mode_20_env_key",
    "color_mode_10_env_key", "game_filter_2_0", "oaf_force_enable_key", "death_replay_force_enable_key",
    "smart_highlight_force_enable_key", "dev_game_setting_game_pkg", "dev_game_setting_launch_from",
    "background_hang_up", "gpa_env_key", "frame_insert_env_key", "sync_frame_insert_switch_env_key",
    "optimise_power_env_key", "increase_fps_env_key", "frame_insert_144_key", "frame_stable_2_0",
    "perf_panel_redesign_dev_key", "hide_game_3_chip_force_key", "frame_insert_mfrc_env_key",
    "super_resolution_env_key", "super_high_resolution_env_key", "gt_perf_mode_env_key",
    "auto_perf_mode_env_key", "adfr_key", "hyper_boost_switch_key", "new_super_frame_super_picture_key",
    "support_x_mode_full_key", "nezha_high_brush_and_frame_key", "screen_animation_20_key",
    "finger_light_effect_dev_key", "show_swiftly_touch_rate_ui_key",
)

private val categories = listOf("perf", "display", "audio", "control", "business", "desktop", "debug", "game_setting")

internal fun gameIntegerChoice(key: String) =
    key == "feel_adjust_v2_idle_fade_delay_sec_key" || key == "assistant_tool_style_mock_key"

private data class Control(
    val key: String, val title: String, val initial: String,
    val entries: Array<String>? = null, val values: Array<String>? = null,
)

private data class Category(val title: String, val controls: List<Control>)

private fun Activity.readCategory(name: String): Category? {
    val id = resources.getIdentifier("game_develop_options_$name", "xml", packageName)
    if (id == 0) return null
    fun XmlResourceParser.title() = getAttributeResourceValue(XML, "title", 0)
        .takeIf { it != 0 }?.let { getString(it) }
    fun XmlResourceParser.array(name: String) = getAttributeResourceValue(XML, name, 0)
        .takeIf { it != 0 }?.let { resources.getStringArray(it) }
    val controls = mutableListOf<Control>()
    resources.getXml(id).use { xml ->
        while (xml.eventType != XmlPullParser.START_TAG && xml.eventType != XmlPullParser.END_DOCUMENT) xml.next()
        if (xml.eventType != XmlPullParser.START_TAG) return null
        val title = xml.title() ?: name
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG) continue
            val key = xml.getAttributeValue(XML, "key")?.takeIf { it in localControls } ?: continue
            val label = xml.title() ?: continue
            val defaultId = xml.getAttributeResourceValue(XML, "defaultValue", 0)
            val initial = if (defaultId == 0) xml.getAttributeValue(XML, "defaultValue").orEmpty()
            else TypedValue().also { resources.getValue(defaultId, it, true) }.coerceToString()?.toString().orEmpty()
            if (xml.name.endsWith("SwitchPreference")) controls += Control(key, label, initial)
            else {
                val entries = xml.array("entries") ?: continue
                val values = xml.array("entryValues") ?: continue
                if (entries.size == values.size && values.isNotEmpty())
                    controls += Control(key, label, initial, entries, values)
            }
        }
        return if (controls.isEmpty()) null else Category(title, controls)
    }
}

private fun AppHost.preferenceReader(): (Activity) -> SharedPreferences {
    // 11.3 caches each named store in a static dispatcher. Reading through it keeps
    // in-process updates coherent even when the storage backend changes.
    val dispatcher = runCatching {
        symbols.find(ENV, "game_dock_prefs").singleOrNull {
            it.returnTypeName == SharedPreferences::class.java.name &&
                it.paramTypeNames == listOf(TEXT.name) && Modifier.isStatic(it.modifiers)
        }?.let(::reflect)
    }.getOrNull()
    if (dispatcher != null) return { dispatcher.invoke(null, ENV) as SharedPreferences }
    for (name in listOf("e9.a", "com.oplus.mmkvlibrary.mmkv.MMKVSharedPreferences")) {
        val type = type(name) ?: continue
        val getter = type.declaredMethods.singleOrNull {
            it.returnType == SharedPreferences::class.java &&
                it.parameterTypes.contentEquals(arrayOf(Context::class.java, TEXT, BOOL))
        }?.apply { isAccessible = true } ?: continue
        return { host ->
            val owner = if (Modifier.isStatic(getter.modifiers)) null else type.getDeclaredConstructor().newInstance()
            getter.invoke(owner, host, ENV, true) as SharedPreferences
        }
    }
    return { it.getSharedPreferences(ENV, Context.MODE_PRIVATE) }
}

internal fun AppHost.gameDeveloper() {
    val entry = exact(SETTINGS, JUMP, UNIT)
    val controller = DeveloperDialogs(this, preferenceReader())
    val resume = Activity::class.java.getDeclaredMethod("onPostResume")
    val destroy = Activity::class.java.getDeclaredMethod("onDestroy")
    after(resume) { call, _ ->
        (call.thisObject as? Activity)?.takeIf { it.packageName == Hosts.Game }?.let(controller::resume)
    }
    after(destroy) { call, _ -> controller.destroy(call.thisObject) }
    guarded(entry, Option.GameDeveloper) { call ->
        val activity = controller.current()
        if (activity == null) call.proceed() else {
            activity.runOnUiThread { controller.show(activity) }
            null
        }
    }
    check(installed(resume, destroy))
    onOptionChange(Option.GameDeveloper) { active ->
        if (!active) Handler(Looper.getMainLooper()).post { controller.dismiss() }
    }
    deoptimize(entry)
    // The version row owns the tap counter. 11.3 dispatches through an interface,
    // so the concrete no-op alone has no callers in the DEX.
    bind("game developer version row") {
        callers(symbols.data(entry), 2)
        entry.declaringClass.interfaces.mapNotNull { it.declares(JUMP, UNIT) }
            .forEach { callers(symbols.data(it), 2) }
    }
    type("com.nearme.gamespace.desktopspace.setting.ui.a")?.let { fragment ->
        (listOf(fragment) + fragment.declaredClasses).flatMap { it.declaredMethods.toList() }.forEach(::deoptimize)
    }
}

private class DeveloperDialogs(
    private val host: AppHost,
    private val preferences: (Activity) -> SharedPreferences,
) {
    private var owner = WeakReference<Activity>(null)
    private var dialog: Dialog? = null
    private var picker: Dialog? = null

    fun current() = owner.get()?.takeUnless { it.isDestroyed || it.isFinishing }
    fun resume(activity: Activity) {
        if (owner.get() !== activity) dismiss()
        owner = WeakReference(activity)
    }
    fun destroy(activity: Any?) {
        if (owner.get() !== activity) return
        dismiss()
        owner.clear()
    }
    fun dismiss() {
        picker?.dismiss()
        dialog?.dismiss()
        picker = null
        dialog = null
    }

    private fun action(activity: Activity, block: () -> Unit): Boolean {
        if (current() !== activity || !host.enabled(Option.GameDeveloper)) return false
        return runCatching(block).onFailure {
            val message = HostLabels(activity)[R.string.game_assistant_developer_failed,
                "无法打开或保存此选项", "Could not open or save this option"]
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
        }.isSuccess
    }

    fun show(activity: Activity) {
        action(activity) {
            val items = categories.mapNotNull { runCatching { activity.readCategory(it) }.getOrNull() }
            check(items.isNotEmpty())
            val labels = HostLabels(activity)
            dismiss()
            dialog = AlertDialog.Builder(activity)
                .setTitle(labels[R.string.game_assistant_developer_title, "游戏助手开发者模式", "Game Assistant developer mode"])
                .setItems(items.map { it.title }.toTypedArray()) { _, index ->
                    action(activity) { open(activity, items[index]) }
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    private fun open(activity: Activity, group: Category) {
        val prefs = preferences(activity)
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val margin = (20 * resources.displayMetrics.density).toInt()
            setPadding(margin, 0, margin, 0)
        }
        for (option in group.controls) {
            val key = option.key
            if (option.entries == null) {
                val selected = runCatching { prefs.getBoolean(key, option.initial.toBoolean()) }.getOrNull() ?: continue
                content.addView(Switch(activity).apply {
                    text = option.title
                    minimumHeight = (48 * resources.displayMetrics.density).toInt()
                    isChecked = selected
                    var saving = false
                    setOnCheckedChangeListener { button, value ->
                        if (saving) return@setOnCheckedChangeListener
                        if (!action(activity) {
                            check(prefs.edit().putBoolean(key, value).commit())
                        }) {
                            saving = true
                            try { button.isChecked = !value } finally { saving = false }
                        }
                    }
                })
            } else {
                content.addView(Button(activity).apply {
                    text = option.title
                    setOnClickListener { action(activity) { choose(activity, prefs, option) } }
                })
            }
        }
        check(content.childCount > 0)
        dialog = AlertDialog.Builder(activity).setTitle(group.title)
            .setView(ScrollView(activity).apply { addView(content) })
            .setPositiveButton(android.R.string.ok, null).show()
        val hint = HostLabels(activity)[R.string.game_assistant_developer_restart,
            "修改后请重启游戏助手", "Restart Game Assistant after changes"]
        Toast.makeText(activity, hint, Toast.LENGTH_LONG).show()
    }

    private fun choose(activity: Activity, prefs: SharedPreferences, option: Control) {
        val key = option.key
        val values = checkNotNull(option.values)
        val numeric = gameIntegerChoice(key)
        val current = if (numeric) prefs.getInt(key, option.initial.toInt()).toString()
            else prefs.getString(key, option.initial)
        picker?.dismiss()
        picker = AlertDialog.Builder(activity).setTitle(option.title)
            .setSingleChoiceItems(checkNotNull(option.entries), values.indexOfFirst { it == current }) { view, index ->
                if (action(activity) {
                    val edit = prefs.edit()
                    if (numeric) edit.putInt(key, values[index].toInt()) else edit.putString(key, values[index])
                    check(edit.commit())
                }) view.dismiss()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }
}
