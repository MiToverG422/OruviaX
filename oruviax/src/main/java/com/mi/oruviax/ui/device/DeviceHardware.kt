package com.mi.oruviax.ui.device

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import android.view.Display
import com.mi.oruviax.R
import com.mi.oruviax.ui.deviceSystemProperty
import java.io.File
import java.io.IOException
import java.util.Locale

// Use the app's own access only. Files under /proc and /sys need a bounded streaming read.
internal fun readDeviceNode(path: String): String? = try {
    File(path).inputStream().use { it.readNBytes(4096) }.toString(Charsets.UTF_8)
        .trim { it.isWhitespace() || it == '\u0000' }.ifEmpty { null }
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}

private fun bytes(value: Long, binary: Boolean = true): String {
    val unit = if (binary) 1024.0 else 1000.0
    return String.format(Locale.ROOT, "%.2f %s", value / unit / unit / unit, if (binary) "GiB" else "GB")
}

internal data class HardwareSection(val rows: List<Pair<String, String>>, val title: Int? = null) {
    val itemCount get() = rows.size + if (title != null) 1 else 0
}

internal fun readMemoryInfo(context: Context) = HardwareReader(context).memoryAndStorage()
internal fun readScreenInfo(context: Context) = listOf(HardwareSection(HardwareReader(context).screen()))

private class HardwareReader(private val context: Context) {
    private val unknown = context.getString(R.string.device_unknown_hardware)
    private infix fun Int.shows(value: String?) = context.getString(this) to (value ?: unknown)

    fun memoryAndStorage() = listOf(
        HardwareSection(memory(), R.string.device_ram_section),
        HardwareSection(storage(), R.string.device_storage_section),
    )

    private fun memory() = buildList {
        val ddr = readDeviceNode("/proc/devinfo/ddr")
        val type = HardwareInfoRules.field(readDeviceNode("/proc/devinfo/ddr_type"), "Device version")
        val chip = HardwareInfoRules.field(ddr, "Device manufacture")
        add(R.string.device_driver_type shows (type ?: HardwareInfoRules.field(ddr, "Device version")))
        add(R.string.device_manufacturer shows chip?.substringBefore('|'))
        add(R.string.device_ram_chip shows chip)
        val info = runCatching {
            val manager = context.getSystemService(ActivityManager::class.java) ?: return@runCatching null
            ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        }.getOrNull()
        add(R.string.device_ram_total shows info?.let { bytes(it.totalMem) })
        add(R.string.device_ram_usage shows info?.let {
            "${bytes(it.availMem)} / ${bytes((it.totalMem - it.availMem).coerceAtLeast(0))}"
        })
    }

    private fun storage() = buildList {
        val ufsInfo = readDeviceNode("/proc/devinfo/ufs")
        val ufs = ufsInfo != null || deviceSystemProperty("ro.boot.bootdevice")?.contains("ufs", true) == true
        fun disk(field: String) = readDeviceNode("/sys/class/block/sda/$field")
        fun mmc(field: String) = readDeviceNode("/sys/class/block/mmcblk0/$field")
        val name = mmc("device/name")
        add(R.string.device_type shows when {
            ufs -> "UFS"
            name != null -> "eMMC"
            else -> null
        })
        add(R.string.device_manufacturer shows (HardwareInfoRules.field(ufsInfo, "Device manufacture")
            ?: disk("device/vendor") ?: mmc("device/manfid")?.let { context.getString(R.string.device_vendor_id, it) }))
        add(R.string.device_model shows (HardwareInfoRules.field(ufsInfo, "Device version") ?: disk("device/model") ?: name))
        if (ufs) {
            val version = children("/sys/bus/platform/devices").filter { it.name.endsWith(".ufshc") }
                .plus(children("/sys/class/scsi_host").filter { it.name.startsWith("host") })
                .firstNotNullOfOrNull { readDeviceNode("$it/device_descriptor/specification_version") }
            add(R.string.device_ufs_version shows HardwareInfoRules.specification(version))
        }
        add(R.string.device_firmware shows disk("device/rev"))
        val sectors = (disk("size") ?: mmc("size"))?.toLongOrNull()
        add(R.string.device_storage_capacity shows sectors?.takeIf { it in 1..Long.MAX_VALUE / 512 }?.let {
            "${bytes(it * 512, false)}（${bytes(it * 512)}）"
        })
        add(R.string.device_data_partition shows runCatching {
            val fs = StatFs(Environment.getDataDirectory().path)
            "${bytes(fs.totalBytes)} / ${bytes(fs.availableBytes)}"
        }.getOrNull())
    }

    private fun children(path: String) = runCatching { File(path).listFiles() }.getOrNull().orEmpty().asSequence()

    fun screen() = buildList {
        val panel = readDeviceNode("/proc/devinfo/lcd")
        val maker = HardwareInfoRules.field(panel, "Device manufacture")
        val args = readDeviceNode("/proc/device-tree/chosen/bootargs")?.split(' ').orEmpty()
        val touch = HardwareInfoRules.touchPanelVendor(args.firstOrNull { it.startsWith("touch_panel0=") })
        val panelId = args.firstOrNull { it.startsWith("msm_drm.dsi_display0=") }
            ?.substringAfter('=')?.substringBefore(':')?.takeIf { it.matches(Regex("[a-zA-Z0-9_,.-]+")) && it !in listOf(".", "..") }
        val panelName = panelId?.let { id ->
            children("/proc/device-tree/soc").firstNotNullOfOrNull { readDeviceNode("$it/$id/qcom,mdss-dsi-panel-name") }
        }
        add(R.string.device_panel_vendor shows (HardwareInfoRules.panelVendor(maker)?.let(::vendor)
            ?: touch?.let { context.getString(R.string.device_touch_vendor_value, vendor(it)) }))
        add(R.string.device_panel_vendor_raw shows maker)
        add(R.string.device_panel_model shows HardwareInfoRules.field(panel, "Device version"))
        add(R.string.device_panel_name shows panelName)
        add(R.string.device_panel_material shows (HardwareInfoRules.panelSeries(panelName)
            ?.let { context.getString(R.string.device_driver_name_value, it) }
            ?: context.getString(R.string.device_panel_material_unknown)))
        runCatching {
            val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
            displayRows(requireNotNull(display))
        }.onFailure { add(R.string.device_display_capability shows null) }
    }

    @Suppress("DEPRECATION") // Physical metrics and panel luminance match ONextBox, independent of the app window.
    private fun MutableList<Pair<String, String>>.displayRows(display: Display) {
        val mode = display.mode
        val rates = HardwareInfoRules::rates
        add(R.string.device_display_mode shows
            "${mode.physicalWidth} × ${mode.physicalHeight} · ${rates(listOf(mode.refreshRate))} Hz")
        val modes = display.supportedModes.groupBy { it.physicalWidth to it.physicalHeight }
            .entries.sortedByDescending { it.key.first.toLong() * it.key.second }
        add(R.string.device_display_supported_modes shows modes.joinToString("\n") { (size, group) ->
            "${size.first} × ${size.second}: ${rates(group.map { it.refreshRate })} Hz"
        })
        add(R.string.device_display_render_rates shows "${rates(display.supportedRefreshRates.toList())} Hz")
        val metrics = DisplayMetrics().also(display::getRealMetrics)
        add(R.string.device_display_density shows String.format(Locale.ROOT, "%d dpi · %.2f×", metrics.densityDpi, metrics.density))
        add(R.string.device_physical_dpi shows context.getString(R.string.device_dpi_axes, metrics.xdpi, metrics.ydpi))
        val notReported = context.getString(R.string.device_support_not_reported)
        add(R.string.device_wide_color shows if (display.isWideColorGamut) context.getString(R.string.feature_esim_diag_yes) else notReported)
        val colors = runCatching { Display::class.java.getMethod("getSupportedColorModes").invoke(display) as IntArray }.getOrNull()
        add(R.string.device_color_modes shows HardwareInfoRules.colorModes(
            colors?.let { "supportedColorModes [${it.joinToString()}]" }, context.getString(R.string.device_native_color_mode),
        ) { context.getString(R.string.device_color_mode_value, it) })
        add(R.string.device_panel_depth shows context.getString(R.string.device_precision_unavailable))
        val hdr = display.hdrCapabilities
        val formats = hdr?.supportedHdrTypes?.joinToString(" / ") {
            when (it) {
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
                Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
                Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
                else -> context.getString(R.string.device_type_value, it)
            }
        }
        add(R.string.device_hdr_formats shows (formats?.takeIf(String::isNotBlank) ?: notReported))
        if (hdr != null) {
            fun nit(value: Float) = if (value.isFinite() && value >= 0) String.format(Locale.ROOT, "%.2f nit", value)
                else context.getString(R.string.home_info_unknown)
            add(R.string.device_hdr_luminance shows context.getString(R.string.device_hdr_luminance_values,
                nit(hdr.desiredMaxLuminance), nit(hdr.desiredMaxAverageLuminance), nit(hdr.desiredMinLuminance)))
        }
    }

    private fun vendor(name: String): String = when (name) {
        "BOE 京东方" -> context.getString(R.string.device_vendor_boe)
        "Tianma 天马" -> context.getString(R.string.device_vendor_tianma)
        "Samsung 三星" -> context.getString(R.string.device_vendor_samsung)
        "CSOT 华星光电" -> context.getString(R.string.device_vendor_csot)
        "Visionox 维信诺" -> context.getString(R.string.device_vendor_visionox)
        "Sharp 夏普" -> context.getString(R.string.device_vendor_sharp)
        "AUO 友达" -> context.getString(R.string.device_vendor_auo)
        else -> name
    }
}
