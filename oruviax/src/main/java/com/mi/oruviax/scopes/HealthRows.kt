package com.mi.oruviax.scopes

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.mi.oruviax.R
import com.mi.oruviax.launcher.icons.methodsNamed
import com.mi.oruviax.launcher.icons.slot
import java.io.File
import java.text.NumberFormat
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal val healthItems = arrayOf(Option.Cycles, Option.Health, Option.Full, Option.Rated, Option.Typical, Option.CapacityPercent)

internal data class HealthData(
    val cycles: Int? = null, val health: Int? = null, val full: Int? = null,
    val rated: Int? = null, val typical: Int? = null
) {
    val ratio: Double? get() = if (full != null && full > 0 && rated != null && rated > 0)
        full.toDouble() / rated else null
}

internal fun validCapacity(value: Double?) = value?.takeIf { it in 1.0..100_000.0 }?.roundToInt()
internal fun readCycles(value: String?) = value?.trim()?.takeIf { it.all { c -> c in '0'..'9' } }?.toIntOrNull()

private fun readHealth(context: Context): HealthData {
    val battery = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    fun extra(key: String) = battery?.getIntExtra(key, -1)?.takeIf { it >= 0 }
    fun node(name: String) = runCatching { File("/sys/class/" + name).readText().trim() }.getOrNull()
    fun vendor(file: String) = validCapacity(node("oplus_chg/battery/" + file)?.toDoubleOrNull())
    fun standard(file: String) = validCapacity(node("power_supply/battery/" + file)?.toLongOrNull()?.div(1000.0))
    val profile = runCatching {
        context.classLoader.loadClass("com.android.internal.os.PowerProfile")
            .getConstructor(Context::class.java).newInstance(context)
    }.getOrNull()
    fun capacity(typical: Boolean) = runCatching {
        val obj = profile ?: return@runCatching null
        val value = if (typical) obj.javaClass.getMethod("getBatteryCapacity").invoke(obj)
            else obj.javaClass.getMethod("getAveragePower", TEXT).invoke(obj, "rated_capacity")
        validCapacity((value as Number).toDouble())
    }.getOrNull()
    val cycles = extra(BatteryManager.EXTRA_CYCLE_COUNT) ?: readCycles(node("power_supply/battery/cycle_count"))
        ?: runCatching {
            val manager = context.classLoader.loadClass("android.os.OplusBatteryManager")
            readCycles(manager.getMethod("getChgConfig", INT, TEXT, INT)
                .invoke(manager.getDeclaredConstructor().newInstance(), 20, "", 2) as? String)
        }.getOrNull()
    return HealthData(cycles, extra(BatteryManager.EXTRA_HEALTH),
        vendor("battery_fcc") ?: standard("charge_full") ?: validCapacity(node("power_supply/battery/batt_fcc")?.toDoubleOrNull()),
        capacity(false) ?: vendor("design_capacity") ?: standard("charge_full_design"), capacity(true))
}

/** The host Resources cannot resolve module IDs. Keep the fallback usable
 * if the ROM restricts package visibility inside the battery or updater app. */
internal class HostLabels(context: Context) {
    private val resources = runCatching { context.packageManager.getResourcesForApplication("com.mi.oruviax") }.getOrNull()
    private val chinese = context.resources.configuration.locales[0].language == "zh"
    operator fun get(id: Int, zh: String, en: String): String =
        runCatching { resources?.getString(id) }.getOrNull() ?: if (chinese) zh else en
    fun format(id: Int, zh: String, en: String, vararg args: Any): String =
        runCatching { resources?.getString(id, *args) }.getOrNull()
            ?: runCatching { String.format(if (chinese) zh else en, *args) }.getOrDefault(if (chinese) zh else en)
}

private fun HostLabels.title(key: Option) = when (key) {
    Option.Cycles -> this[R.string.battery_cycle_count_label, "循环次数", "Cycle count"]
    Option.Health -> this[R.string.battery_health_status_label, "健康状态", "Health"]
    Option.Full -> this[R.string.battery_health_full_charge_label, "充满容量", "Full charge"]
    Option.Rated -> this[R.string.battery_health_rated_label, "额定容量", "Rated capacity"]
    Option.Typical -> this[R.string.battery_health_typical_label, "典型容量", "Typical capacity"]
    else -> this[R.string.battery_health_calculated_label, "实际容量（计算）", "Actual capacity (calculated)"]
}

private fun HostLabels.status(health: Int) = when (health) {
    BatteryManager.BATTERY_HEALTH_GOOD -> this[R.string.battery_health_good, "良好", "Good"]
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> this[R.string.battery_health_overheat, "过热", "Overheated"]
    BatteryManager.BATTERY_HEALTH_DEAD -> this[R.string.battery_health_dead, "损坏", "Dead"]
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> this[R.string.battery_health_over_voltage, "电压过高", "Overvoltage"]
    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> this[R.string.battery_health_failure, "故障", "Failure"]
    BatteryManager.BATTERY_HEALTH_COLD -> this[R.string.battery_health_cold, "过冷", "Cold"]
    else -> this[R.string.battery_health_unknown, "未知", "Unknown"]
}

private class HealthColumn(context: Context, private val host: AppHost, root: ViewGroup, layout: Int,
                           nameId: Int, valueId: Int) : LinearLayout(context) {
    private val labels = HostLabels(context)
    private val original = List(root.childCount) { root.getChildAt(it) }
    private val inflater = LayoutInflater.from(context)
    private val first = inflater.inflate(layout, root, false) as ViewGroup
    private val rows = linkedMapOf<Option, Pair<View, TextView>>()
    private val line = LayoutParams.MATCH_PARENT
    private val wrap = LayoutParams.WRAP_CONTENT

    init {
        orientation = VERTICAL
        check(first.javaClass == root.javaClass && original.any { it.id == valueId } && original.any { it.id == nameId })
        // Inflate against the actual parent to get the host's ConstraintLayout.LayoutParams.
        val outer = first.layoutParams as ViewGroup.MarginLayoutParams
        outer.setMargins(0, 0, 0, 0)
        outer.marginStart = 0
        outer.marginEnd = 0
        layoutParams = outer
        first.removeAllViews()
        fun append(row: ViewGroup) {
            row.background = null
            row.setPadding(0, 0, 0, 0)
            addView(row, LayoutParams(line, wrap))
        }
        append(first)
        for (key in healthItems) {
            val row = inflater.inflate(layout, this, false) as ViewGroup
            row.findViewById<TextView>(nameId).text = labels.title(key)
            val value = row.findViewById<TextView>(valueId)
            value.setTextColor(root.findViewById<TextView>(valueId).textColors)
            rows[key] = row to value
            append(row)
        }
        // All validation and inflation completes before touching the stock children.
        try {
            root.removeAllViews()
            original.forEach { first.addView(it) }
            root.addView(this)
        } catch (failure: Throwable) {
            restore(root)
            throw failure
        }
    }

    fun restore(root: ViewGroup) {
        root.removeView(this)
        first.removeAllViews()
        for (view in original) if (view.parent == null) root.addView(view)
    }

    fun render(data: HealthData?) {
        val locale = resources.configuration.locales[0]
        val percent = NumberFormat.getPercentInstance(locale).apply {
            maximumFractionDigits = 2
            minimumFractionDigits = 2
        }
        for ((key, pair) in rows) {
            val (row, field) = pair
            row.visibility = if (host.enabled(key)) VISIBLE else GONE
            if (row.visibility != VISIBLE) continue
            field.text = when (key) {
                Option.Cycles -> data?.cycles?.toString()
                Option.Health -> data?.health?.let(labels::status)
                Option.Full -> data?.full?.let { "$it mAh" }
                Option.Rated -> data?.rated?.let { "$it mAh" }
                Option.Typical -> data?.typical?.let { "$it mAh" }
                Option.CapacityPercent -> data?.ratio?.let { percent.format(it) }
                else -> null
            } ?: if (data == null) "…" else labels[R.string.battery_cycle_count_unavailable, "无法获取", "Unavailable"]
        }
    }
}

internal fun AppHost.installHealthRows() {
    val main = Handler(Looper.getMainLooper())
    val worker = Executors.newSingleThreadExecutor { task -> Thread(task, "OruviaX-Health").apply { isDaemon = true } }
    val roots = WeakHashMap<ViewGroup, Unit>()
    var current: HealthData? = null
    var refreshing = false
    var next = 0L

    fun render(root: ViewGroup) {
        val column = root.getChildAt(0) as? HealthColumn
        if (!healthItems.any(::enabled)) {
            column?.restore(root)
            return
        }
        val context = root.context
        fun id(key: String, kind: String) = context.resources.getIdentifier(key, kind, Hosts.Battery)
        val card = column ?: HealthColumn(context, this, root, id("battery_health_data", "layout"),
            id("max_capacity_content", "id"), id("max_capacity_data", "id"))
        card.render(current)
        if (refreshing || SystemClock.elapsedRealtime() < next) return
        val app = context.applicationContext
        refreshing = true
        worker.execute {
            val reading = runCatching { readHealth(app) }.getOrDefault(HealthData())
            main.post {
                current = reading
                next = SystemClock.elapsedRealtime() + 15_000
                refreshing = false
                for (view in roots.keys.toList()) (view.getChildAt(0) as? HealthColumn)?.render(reading)
            }
        }
    }
    fun refresh() {
        for (root in roots.keys.toList()) bind("battery information refresh") { render(root) }
    }
    val bind = require(POWER_UI + "BatteryHealthDataPreference").methodsNamed("onBindViewHolder")
        .single { it.returnType == UNIT && it.parameterCount == 1 }
    val view = bind.parameterTypes.single().slot("itemView")
    after(bind) { call, _ ->
        val root = view.get(call.getArg(0)) as? ViewGroup ?: return@after
        roots[root] = Unit
        render(root)
    }
    check(installed(bind))
    for (key in healthItems) onOptionChange(key) { main.post { refresh() } }
    // On 1.3.7 onResume is inherited. Never hook AppCompatActivity globally.
    val activity = type(POWER_UI + "BatteryHealthActivity") ?: return
    val resume = activity.declares("onResume", UNIT)
    if (resume != null) after(resume) { _, _ -> refresh() }
    else activity.declares("onCreate", UNIT, Bundle::class.java)?.let { create ->
        after(create) { call, _ ->
            val page = call.thisObject as Activity
            page.window.decorView.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
                if (focused && !page.isDestroyed) refresh()
            }
        }
    }
}
