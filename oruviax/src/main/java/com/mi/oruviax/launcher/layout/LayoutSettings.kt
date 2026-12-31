package com.mi.oruviax.launcher.layout

import android.content.SharedPreferences
import java.util.UUID

internal const val GRID_KEY = "launcher_custom_grid_config"
internal const val APPLY_KEY = "launcher_custom_grid_apply_request"
private const val LABELS = "launcher_hide_widget_labels"
private const val SEARCH = "launcher_taskbar_search_box"
private const val COMPAT = "launcher_search_compatibility"
private const val CHINA_WIDTH = "launcher_dock_search_width_china"
private const val GOOGLE_WIDTH = "launcher_dock_search_width_google"
private const val TAP = "launcher_page_indicator_tap_target"
private const val DOCK = "launcher_dock"
private const val BLUR = "launcher_dock_blur"
private const val CORNERS = "launcher_dock_corner_mode"
private const val RADIUS = "launcher_dock_corner_radius_dp"
private const val EFFECTS = "launcher_force_blur"

internal enum class SearchProvider { Off, Google, China }
internal enum class DockCorners { System, Icon, Custom }

internal data class DesktopGrid(val enabled: Boolean = false, val columns: Int = 4, val rows: Int = 7) {
    val valid get() = columns in 3..6 && rows in 4..10
    fun encode() = "${if (enabled) 1 else 0}:$columns:$rows"
    companion object {
        fun decode(input: Any?): DesktopGrid {
            val data = (input as? String)?.split(':') ?: return DesktopGrid()
            if (data.size != 3 || data[0] !in listOf("0", "1")) return DesktopGrid()
            return DesktopGrid(data[0] == "1", data[1].toIntOrNull() ?: 0, data[2].toIntOrNull() ?: 0)
                .takeIf { it.valid } ?: DesktopGrid()
        }
    }
}

internal data class GridRequest(val token: String, val time: Long, val grid: DesktopGrid) {
    fun current(now: Long) = grid.enabled && grid.valid && time >= 0 && now - time in 0L until 120_000L
    fun encode() = "$token|$time|${grid.columns}|${grid.rows}"
    companion object {
        fun read(raw: Any?, grid: DesktopGrid): GridRequest? {
            val fields = (raw as? String)?.split('|') ?: return null
            if (!grid.enabled || fields.size != 4 || fields[2].toIntOrNull() != grid.columns ||
                fields[3].toIntOrNull() != grid.rows) return null
            val id = runCatching { UUID.fromString(fields[0]).toString() }.getOrNull() ?: return null
            if (id != fields[0]) return null
            return GridRequest(id, fields[1].toLongOrNull() ?: return null, grid)
        }
    }
}

internal data class LayoutSettings(
    val grid: DesktopGrid = DesktopGrid(),
    val hideLabels: Boolean = false,
    val search: SearchProvider = SearchProvider.Off,
    val repair: Boolean = false,
    val chinaWidth: Int = 100,
    val googleWidth: Int = 100,
    val googleTap: Boolean = false,
    val dock: Boolean = false,
    val dockBlur: Boolean = false,
    val corners: DockCorners = DockCorners.System,
    val radius: Int = 24,
    val forceBlur: Boolean = false,
) {
    val width get() = if (search == SearchProvider.Google) googleWidth else chinaWidth

    /** A grid request is issued once per explicit grid edit. A rollback must never start a migration. */
    fun writeChanges(old: LayoutSettings, edit: SharedPreferences.Editor, request: Boolean = true): Boolean {
        fun flag(key: String, value: Boolean, was: Boolean) {
            if (value != was) {
                if (value) edit.putBoolean(key, true) else edit.remove(key)
            }
        }
        fun number(key: String, value: Int, was: Int, default: Int = 0) {
            if (value != was) {
                if (value == default) edit.remove(key) else edit.putInt(key, value)
            }
        }
        if (grid != old.grid) {
            check(grid.valid)
            if (grid == DesktopGrid()) edit.remove(GRID_KEY) else edit.putString(GRID_KEY, grid.encode())
            if (request && grid.enabled) {
                // The record survives reboots, so time since boot cannot determine its age.
                val next = GridRequest(UUID.randomUUID().toString(), System.currentTimeMillis(), grid)
                edit.putString(APPLY_KEY, next.encode())
            } else edit.remove(APPLY_KEY)
        }
        flag(LABELS, hideLabels, old.hideLabels)
        number(SEARCH, search.ordinal, old.search.ordinal)
        flag(COMPAT, repair, old.repair)
        number(CHINA_WIDTH, chinaWidth, old.chinaWidth, 100)
        number(GOOGLE_WIDTH, googleWidth, old.googleWidth, 100)
        number(TAP, if (googleTap) 1 else 0, if (old.googleTap) 1 else 0)
        flag(DOCK, dock, old.dock)
        flag(BLUR, dockBlur, old.dockBlur)
        number(CORNERS, corners.ordinal, old.corners.ordinal)
        number(RADIUS, radius, old.radius, 24)
        flag(EFFECTS, forceBlur, old.forceBlur)
        return edit.commit()
    }

    companion object {
        fun read(values: Map<String, *>): LayoutSettings {
            fun int(key: String, fallback: Int = 0) = values[key] as? Int ?: fallback
            val search = if (values[SEARCH] == true) 1 else int(SEARCH)
            return LayoutSettings(
                grid = DesktopGrid.decode(values[GRID_KEY]), hideLabels = values[LABELS] == true,
                search = SearchProvider.entries.getOrNull(search) ?: SearchProvider.Off,
                repair = values[COMPAT] == true, chinaWidth = int(CHINA_WIDTH, 100).coerceIn(60, 120),
                googleWidth = int(GOOGLE_WIDTH, 100).coerceIn(60, 120), googleTap = int(TAP) == 1,
                dock = values[DOCK] == true, dockBlur = values[BLUR] == true,
                corners = DockCorners.entries.getOrNull(int(CORNERS)) ?: DockCorners.System,
                radius = int(RADIUS, 24).coerceIn(0, 64), forceBlur = values[EFFECTS] == true,
            )
        }
    }
}
