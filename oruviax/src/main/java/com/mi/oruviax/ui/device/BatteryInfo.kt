package com.mi.oruviax.ui.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.BatteryManager.*
import com.mi.oruviax.R
import com.mi.oruviax.ui.device.BatteryRules.capacity
import com.mi.oruviax.ui.device.BatteryRules.cycles
import com.mi.oruviax.ui.device.BatteryRules.number
import com.mi.oruviax.ui.device.BatteryRules.percent
import com.mi.oruviax.ui.device.BatteryRules.text
import com.mi.oruviax.ui.device.BatteryRules.watts

// Optional properties queried through BatteryManager on builds that expose them.
private const val MANUFACTURED = 7
private const val FIRST_USE = 8
private const val STATE_OF_HEALTH = 10
private const val SERIAL_NUMBER = 11
private const val PART_STATUS = 12

/** Read once per refresh on the device details IO dispatcher. No persistent receiver. */
internal fun readBatteryInfo(context: Context) = listOf(HardwareSection(BatterySnapshot(context).rows()))

private class BatterySnapshot(private val context: Context) {
    private val manager = context.getSystemService(BatteryManager::class.java)
    private val intent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    private fun supply(name: String) = BatteryRules.supply(readDeviceNode("/sys/class/power_supply/$name/uevent"))
    private val battery = supply("battery")
    private val usb = supply("usb")
    private val wireless = supply("wireless")
    private val status = extra(EXTRA_STATUS) ?: property(BATTERY_PROPERTY_STATUS)?.toInt()
    private val missing = context.getString(R.string.device_missing_permission)

    fun rows() = buildList {
        addAll(state())
        addAll(health())
        addAll(charging())
        addAll(identity())
    }

    private infix fun Int.shows(value: String?) = context.getString(this) to (value ?: missing)
    private fun node(name: String) = text(readDeviceNode("/sys/class/oplus_chg/battery/$name"))
    private fun common(name: String) = text(readDeviceNode("/sys/class/oplus_chg/common/$name"))
    private fun supplyFile(path: String) = text(readDeviceNode("/sys/class/power_supply/$path"))
    private fun extra(key: String) = intent?.getIntExtra(key, Int.MIN_VALUE)?.takeUnless { it == Int.MIN_VALUE }
    private fun property(id: Int): Long? = runCatching { manager?.getLongProperty(id) }.getOrNull()
        ?.takeUnless { it == Long.MIN_VALUE || it == Long.MAX_VALUE || it == Int.MIN_VALUE.toLong() }

    private fun code(raw: String?) = raw?.let { context.getString(R.string.device_raw_code, it) }
    private fun measure(value: Double?, unit: String) = value?.let {
        BatteryRules.format(it) + (if (unit == "%") "" else " ") + unit
    }

    private fun yesNo(raw: String?) = when (raw?.lowercase()) {
        "1", "true" -> context.getString(R.string.common_yes)
        "0", "false" -> context.getString(R.string.common_no)
        else -> null
    }

    private fun date(vendor: String, standard: String, id: Int): String? {
        val oplus = node(vendor)
        BatteryRules.date(oplus)?.let { return it }
        val system = supplyFile("battery/$standard")
        BatteryRules.date(system)?.let { return it }
        val reported = property(id)?.takeIf { it > 0 }?.toString()
        BatteryRules.date(reported)?.let { return it }
        return listOfNotNull(oplus, system, reported)
            .firstOrNull { it != "0" && it != "-1" && it != Long.MIN_VALUE.toString() }
            ?.let { context.getString(R.string.device_raw_date, it) }
    }

    private fun identity(): List<Pair<String, String>> {
        val gauge = readDeviceNode("/proc/devinfo/gauge")
        val serial = text(runCatching { manager?.getStringProperty(SERIAL_NUMBER) }.getOrNull())
            ?: node("battery_sn") ?: battery["SERIAL_NUMBER"]
            ?: supplyFile("battery/serial_number") ?: supplyFile("bms/serial_number")
        val maker = battery["MANUFACTURER"] ?: supplyFile("battery/manufacturer") ?: supplyFile("bms/manufacturer")
        return listOf(
            R.string.device_battery_serial shows serial,
            R.string.device_battery_ic_serial shows node("batt_ic_sn"),
            R.string.device_battery_manufacture_date shows date("battery_manu_date", "manufacture_date", MANUFACTURED),
            R.string.device_battery_first_use shows date("battery_first_usage_date", "first_usage_date", FIRST_USE),
            R.string.device_cell_manufacturer shows maker,
            R.string.device_battery_system_model shows battery["MODEL_NAME"],
            R.string.device_battery_type shows node("battery_type"),
            R.string.device_battery_chemistry shows (text(intent?.getStringExtra(EXTRA_TECHNOLOGY)) ?: battery["TECHNOLOGY"]),
            R.string.device_battery_chem_id shows BatteryRules.chemistryId(node("battery_chem_id")),
            R.string.device_gauge_model shows text(HardwareInfoRules.field(gauge, "Device version")),
            R.string.device_gauge_vendor shows text(HardwareInfoRules.field(gauge, "Device manufacture")),
            R.string.device_gauge_type shows code(node("gauge_type")),
            R.string.device_battery_auth shows when (node("authenticate")) {
                "1" -> context.getString(R.string.device_auth_pass)
                "0" -> context.getString(R.string.device_auth_fail)
                else -> null
            },
            R.string.device_battery_part_status shows when (property(PART_STATUS)) {
                1L -> context.getString(R.string.device_part_original)
                2L -> context.getString(R.string.device_part_replaced)
                else -> null
            },
        )
    }

    private fun health(): List<Pair<String, String>> {
        val condition = when (extra(EXTRA_HEALTH)) {
            BATTERY_HEALTH_GOOD -> context.getString(R.string.battery_health_good)
            BATTERY_HEALTH_OVERHEAT -> context.getString(R.string.battery_health_overheat)
            BATTERY_HEALTH_DEAD -> context.getString(R.string.battery_health_dead)
            BATTERY_HEALTH_OVER_VOLTAGE -> context.getString(R.string.battery_health_over_voltage)
            BATTERY_HEALTH_UNSPECIFIED_FAILURE -> context.getString(R.string.battery_health_failure)
            BATTERY_HEALTH_COLD -> context.getString(R.string.battery_health_cold)
            else -> battery["HEALTH"]
        }
        val systemFull = capacity(battery["CHARGE_FULL"], micro = true)
        val systemDesign = capacity(battery["CHARGE_FULL_DESIGN"], micro = true)
        val full = capacity(node("battery_fcc")) ?: systemFull
        val design = capacity(node("design_capacity")) ?: systemDesign
        val counter = property(BATTERY_PROPERTY_CHARGE_COUNTER)?.takeIf { it >= 0 }?.toDouble()
            ?: number(battery["CHARGE_COUNTER"])
        val soh = percent(node("battery_soh")) ?: percent(property(STATE_OF_HEALTH)?.toString())
        val count = cycles(battery["CYCLE_COUNT"]) ?: cycles(node("battery_cc")) ?: cycles(extra(EXTRA_CYCLE_COUNT)?.toString())
        fun cycleLabel(value: Long?) = value?.let {
            context.resources.getQuantityString(R.plurals.device_cycles_count, it.toInt(), it)
        }

        // ONextBox keeps rated and typical capacity separate from the fuel gauge's FCC.
        val profile = runCatching {
            Class.forName("com.android.internal.os.PowerProfile").getConstructor(Context::class.java).newInstance(context)
        }.getOrNull()
        fun profileCapacity(rated: Boolean): Double? {
            if (profile == null) return null
            return runCatching {
                val value = if (rated) {
                    profile.javaClass.getMethod("getAveragePower", String::class.java).invoke(profile, "rated_capacity")
                } else {
                    profile.javaClass.getMethod("getBatteryCapacity").invoke(profile)
                }
                capacity(value?.toString())
            }.getOrNull()
        }
        return listOf(
            R.string.battery_health_status_label shows condition,
            R.string.device_battery_soh shows measure(soh, "%"),
            R.string.device_battery_ui_soh shows measure(percent(node("battery_ui_soh")), "%"),
            R.string.device_battery_cycles shows cycleLabel(count),
            R.string.device_battery_ui_cycles shows cycleLabel(cycles(node("battery_ui_cc"))),
            R.string.device_battery_fcc shows measure(full, "mAh"),
            R.string.device_battery_design shows measure(design, "mAh"),
            R.string.device_battery_rated shows measure(profileCapacity(rated = true), "mAh"),
            R.string.device_battery_typical shows measure(profileCapacity(rated = false), "mAh"),
            R.string.device_battery_ratio shows measure(BatteryRules.ratio(full, design), "%"),
            R.string.device_battery_system_fcc shows measure(systemFull, "mAh"),
            R.string.device_battery_system_design shows measure(systemDesign, "mAh"),
            R.string.device_battery_qmax shows measure(capacity(node("battery_qmax")), "mAh"),
            R.string.device_battery_rm shows measure(number(node("battery_rm"))?.takeIf { it >= 0 }, "mAh"),
            R.string.device_battery_charge_counter shows measure(counter?.div(1000)?.takeIf { it in 0.0..100_000.0 }, "mAh"),
            R.string.device_battery_used_flag shows node("battery_used_flag"),
        )
    }

    private fun powerSource(): String? {
        val plugged = extra(EXTRA_PLUGGED)
        val sources = buildList {
            if (plugged != null) {
                if (plugged and BATTERY_PLUGGED_AC != 0) add(context.getString(R.string.device_source_ac))
                if (plugged and BATTERY_PLUGGED_USB != 0) add("USB")
                if (plugged and BATTERY_PLUGGED_WIRELESS != 0) add(context.getString(R.string.device_source_wireless))
                if (plugged and BATTERY_PLUGGED_DOCK != 0) add(context.getString(R.string.device_source_dock))
            } else {
                if (usb["ONLINE"] == "1") add("USB")
                if (wireless["ONLINE"] == "1") add(context.getString(R.string.device_source_wireless))
            }
        }
        if (sources.isNotEmpty()) return sources.joinToString(" / ")
        return if (plugged == null) null else context.getString(R.string.device_source_none)
    }

    private fun state(): List<Pair<String, String>> {
        val present = intent?.takeIf { it.hasExtra(EXTRA_PRESENT) }?.getBooleanExtra(EXTRA_PRESENT, false)?.toString()
        val level = extra(EXTRA_LEVEL) ?: battery["CAPACITY"]?.toIntOrNull()
        val scale = extra(EXTRA_SCALE) ?: 100
        val percent = level?.takeIf { it >= 0 && scale > 0 }?.let { it * 100.0 / scale }
        val temperature = extra(EXTRA_TEMPERATURE)?.toDouble() ?: number(battery["TEMP"])
        val voltage = extra(EXTRA_VOLTAGE)?.takeIf { it > 0 }?.div(1000.0)
            ?: number(battery["VOLTAGE_NOW"])?.div(1e6)
        val current = property(BATTERY_PROPERTY_CURRENT_NOW)?.toDouble() ?: number(battery["CURRENT_NOW"])
        val energy = property(BATTERY_PROPERTY_ENERGY_COUNTER)?.takeIf { it > 0 }
        return listOf(
            R.string.device_battery_level shows measure(percent, "%"),
            R.string.device_battery_status shows when (status) {
                BATTERY_STATUS_CHARGING -> context.getString(R.string.device_status_charging)
                BATTERY_STATUS_DISCHARGING -> context.getString(R.string.device_status_discharging)
                BATTERY_STATUS_NOT_CHARGING -> context.getString(R.string.device_status_not_charging)
                BATTERY_STATUS_FULL -> context.getString(R.string.device_status_full)
                else -> battery["STATUS"]
            },
            R.string.device_battery_power_source shows powerSource(),
            R.string.device_battery_temperature shows measure(temperature?.div(10), "°C"),
            R.string.device_battery_voltage shows measure(voltage, "V"),
            R.string.device_battery_ocv shows measure(number(battery["VOLTAGE_OCV"])?.div(1e6), "V"),
            R.string.device_battery_current shows measure(current?.div(1000), "mA"),
            R.string.device_battery_average_current shows measure(property(BATTERY_PROPERTY_CURRENT_AVERAGE)?.div(1000.0), "mA"),
            R.string.device_battery_power shows measure(watts(voltage, current), "W"),
            R.string.device_battery_energy shows measure(energy?.div(1e9), "Wh"),
            R.string.device_battery_min_voltage shows measure(number(battery["VOLTAGE_MIN_DESIGN"])?.div(1e6), "V"),
            R.string.device_battery_undervoltage shows measure(number(node("vbat_uv"))?.div(1000), "V"),
            R.string.device_battery_gauge_voltage shows measure(number(node("gauge_vbat"))?.div(1000), "V"),
            R.string.device_battery_present shows yesNo(present ?: battery["PRESENT"]),
        )
    }

    private fun charging(): List<Pair<String, String>> {
        fun maxInput(key: String, field: String) = extra(key)?.takeIf { it > 0 }?.toDouble()
            ?: number(usb[field])?.takeIf { it > 0 }
        fun capability(key: String) = measure(number(common(key))?.takeIf { it > 0 }?.div(1000), "W")
        val voltage = number(usb["VOLTAGE_NOW"])?.div(1e6)
        val current = number(usb["CURRENT_NOW"])
        val maxVoltage = maxInput("max_charging_voltage", "VOLTAGE_MAX")?.div(1e6)
        val maxCurrent = maxInput("max_charging_current", "CURRENT_MAX")
        val remaining = runCatching { manager?.computeChargeTimeRemaining() }.getOrNull()
        val estimate = when {
            remaining != null && remaining > 0 -> context.getString(R.string.device_minutes_estimate, (remaining + 59_999) / 60_000)
            status == BATTERY_STATUS_FULL -> context.getString(R.string.device_status_full)
            else -> null
        }
        return listOf(
            R.string.device_usb_online shows yesNo(usb["ONLINE"]),
            R.string.device_usb_type shows (BatteryRules.usbType(usb["USB_TYPE"]) ?: usb["REAL_TYPE"]),
            R.string.device_usb_voltage shows measure(voltage, "V"),
            R.string.device_usb_current shows measure(current?.div(1000), "mA"),
            R.string.device_usb_power shows measure(watts(voltage, current), "W"),
            R.string.device_input_current_max shows measure(maxCurrent?.div(1e6), "A"),
            R.string.device_input_voltage_max shows measure(maxVoltage, "V"),
            R.string.device_input_power_max shows measure(watts(maxVoltage, maxCurrent), "W"),
            R.string.device_usb_current_limit shows measure(number(usb["INPUT_CURRENT_LIMIT"])?.div(1e6), "A"),
            R.string.device_fast_charging shows yesNo(node("fast_charge")),
            R.string.device_vooc_active shows yesNo(node("voocchg_ing")),
            R.string.device_pps_active shows yesNo(node("ppschg_ing")),
            R.string.device_adapter_power shows capability("adapter_power"),
            R.string.device_charging_capability shows capability("device_power"),
            R.string.device_charging_technology shows code(node("charge_technology")),
            R.string.device_charging_protocol shows code(common("protocol_type")),
            R.string.device_wireless_online shows yesNo(wireless["ONLINE"]),
            R.string.device_time_to_full shows estimate,
        )
    }
}
