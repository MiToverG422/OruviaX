package com.mi.oruviax.ui

import android.content.Context
import androidx.core.content.edit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

private const val SearchHistoryKey = "searchHistory"

/** Store the whole arrangement under one key, including the order inside every folder. */
internal class DeskStorage(
    context: Context, preferencesName: String = "feature_desk", preview: Boolean = false,
) {
    // Share style preferences, but never normalize the user's saved folders
    // against a different set of ids during the layout trial.
    val tiles = if (preview) FeatureTile.previews else FeatureTile.shortcuts
    private val layoutKey = if (preview) "layout_onextbox" else "layout"
    private val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    // Search terms belong to the feature page, independent of either arrangement and style.
    private val history = DeskSearchHistory(
        try {
            preferences.getString(SearchHistoryKey, null)
        } catch (_: ClassCastException) {
            null
        },
    ) { raw ->
        preferences.edit {
            if (raw == null) remove(SearchHistoryKey) else putString(SearchHistoryKey, raw)
        }
    }
    val searchHistory: List<String> get() = history.entries
    fun recordSearch(term: String) = history.record(term)
    fun removeSearch(term: String) = history.remove(term)
    fun clearSearchHistory() = history.clear()

    var style by mutableStateOf(DeskFactoryStyle)
        private set
    var followSystem by mutableStateOf(true)
        private set

    init {
        val raw = runCatching { preferences.getString("style", null) }.getOrNull()
        val mode = runCatching { preferences.getString("styleMode", null) }.getOrNull()
        val saved = DeskCodec.style(raw)
        // The old JSON omitted enabled effects. Keep its original decoding defaults
        // for existing manual layouts, even on phones that ship with effects off.
        val legacyManual = mode == null && raw != null &&
            (saved.copy(iconGlow = true) != DeskStyle() || DeskCodec.hasExplicitCorner(raw))
        followSystem = mode != "Manual" && !legacyManual
        style = if (raw != null && (!followSystem || mode == "Follow")) saved
            else DeskFactoryStyle.copy(iconGlow = saved.iconGlow)
    }

    fun effectiveStyle(system: DeskStyle) =
        if (followSystem) system.copy(iconGlow = style.iconGlow) else style

    // Following only changes which profile is displayed. Never seed the manual values
    // from the current desktop, even on first expansion or after a full reset.
    fun changeFollowSystem(enabled: Boolean) = saveStyle(style, follow = enabled)

    fun changeStyle(value: DeskStyle) = saveStyle(value.normalised(), follow = false)

    fun changeGlow(enabled: Boolean) = saveStyle(style.copy(iconGlow = enabled), followSystem)

    fun resetStyle() = saveStyle(DeskFactoryStyle, follow = true)

    private fun saveStyle(next: DeskStyle, follow: Boolean) {
        if (style == next && followSystem == follow) return
        style = next
        followSystem = follow
        preferences.edit {
            putString("style", Json.encodeToString(next))
            putString("styleMode", if (follow) "Follow" else "Manual")
        }
    }

    fun load(columns: Int, ids: List<String>): DeskLayout {
        val raw = try {
            preferences.getString(layoutKey, null)
        } catch (_: ClassCastException) {
            null
        }
        return DeskCodec.decode(raw, columns, ids)
    }

    // An absent arrangement flows in catalog order at every grid width.
    fun resetLayout() = preferences.edit { remove(layoutKey) }

    fun save(layout: DeskLayout) {
        val raw = DeskCodec.encode(layout)
        preferences.edit { putString(layoutKey, raw) }
    }
}

internal class DeskSearchHistory(raw: String?, private val persist: (String?) -> Unit) {
    var entries by mutableStateOf(decode(raw))
        private set

    fun record(term: String) {
        val word = term.trim()
        if (word.isEmpty() || entries.firstOrNull() == word) return
        save((listOf(word) + (entries - word)).take(Limit))
    }

    fun remove(term: String) {
        val word = term.trim()
        if (word in entries) save(entries - word)
    }

    fun clear() = save(emptyList())

    private fun save(next: List<String>) {
        entries = next
        persist(if (next.isEmpty()) null else Json.encodeToString(next))
    }

    private companion object {
        const val Limit = 40

        fun decode(raw: String?): List<String> {
            if (raw == null) return emptyList()
            val array = try {
                Json.parseToJsonElement(raw) as? JsonArray
            } catch (_: IllegalArgumentException) {
                null
            } ?: return emptyList()
            return array.asSequence()
                .filterIsInstance<JsonPrimitive>()
                .filter { it.isString }
                .map { it.content.trim() }
                .filter { it.isNotEmpty() }
                .distinct().take(Limit).toList()
        }
    }
}

internal object DeskCodec {
    @Serializable
    private data class Snapshot(val version: Int, val layout: DeskLayout)

    private const val Version = 1
    private val json = Json { ignoreUnknownKeys = true }

    // Explicit corner 0 was distinct from the old automatic setting.
    fun hasExplicitCorner(raw: String): Boolean = runCatching {
        Json.parseToJsonElement(raw).jsonObject["corner"]?.toString()?.toIntOrNull()?.let { it in 0..2 } == true
    }.getOrDefault(false)

    fun style(raw: String?): DeskStyle = try {
        raw?.let { json.decodeFromString<DeskStyle>(it).normalised() } ?: DeskStyle()
    } catch (_: IllegalArgumentException) {
        DeskStyle()
    }

    fun encode(layout: DeskLayout): String = json.encodeToString(Snapshot(Version, layout))

    fun decode(raw: String?, columns: Int, ids: List<String>): DeskLayout {
        val saved = try {
            raw?.let { json.decodeFromString<Snapshot>(it) }
        } catch (_: IllegalArgumentException) {
            null
        }
        return if (saved?.version == Version) saved.layout.fit(columns, ids)
        else DeskLayout.initial(columns, ids)
    }
}
