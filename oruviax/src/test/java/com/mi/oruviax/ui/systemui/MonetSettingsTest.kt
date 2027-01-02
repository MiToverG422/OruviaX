package com.mi.oruviax.ui.systemui

import com.mi.oruviax.R
import com.mi.oruviax.diagnostics.ConfigCodec
import com.mi.oruviax.diagnostics.LegacyFeatures
import com.mi.oruviax.scopes.APP_GROUP
import com.mi.oruviax.scopes.Hosts
import com.mi.oruviax.systemui.MonetSettings
import com.mi.oruviax.systemui.MonetSettings.Palette
import com.mi.oruviax.systemui.MonetSettings.Spec
import com.mi.oruviax.systemui.compat.HookConfigSnapshot
import org.junit.Assert.*
import org.junit.Test

class MonetSettingsTest {
    private val section = UiCatalog.sections.getValue("DynamicColor")

    @Test fun bothChoicesAreIndependentAndAllPalettesAreAvailableIn2026() {
        for (id in listOf(0, 1, 2, 3)) {
            val rows = section.rows(mapOf(MonetSettings.SPEC to id)).single().items.filter { it.kind == UiKind.Choice }
            val (spec, palette) = rows
            assertEquals(listOf(MonetSettings.SPEC, MonetSettings.PALETTE), rows.map { it.key })
            assertEquals(listOf(3, 1, 2, 0), spec.choices.map { it.first })
            assertEquals(R.string.su_monet_spec_2026, spec.choices.first().second)
            assertEquals((1..11).toList() + 0, palette.choices.map { it.first })
            for (item in rows) {
                assertEquals(UiKind.Choice, item.kind)
                assertEquals(setOf(Hosts.Ui), item.needs)
                assertEquals(0, item.default)
                assertNull(systemUiEdits(item, -1))
                for ((option, _) in item.choices) {
                    assertEquals(mapOf(item.key to option), systemUiEdits(item, option))
                }
            }
        }
    }

    @Test fun oldTonalSpotSwitchIsPreservedInTheMenuAndBothBackupFormats() {
        for (enabled in listOf(true, false)) {
            val stored = mapOf(MonetSettings.PALETTE to enabled)
            val expected = mapOf(MonetSettings.PALETTE to if (enabled) Palette.TONAL_SPOT.id else 0)
            assertEquals(expected.values.single(), section.rows(stored).single().items[1].default)
            assertEquals(expected, ConfigCodec.decode(APP_GROUP, ConfigCodec.encode(stored)))
            assertEquals(expected, LegacyFeatures.convert(stored).getValue(APP_GROUP))
        }
    }

    @Test fun hooksReadNewSelectionsAndOffWithoutReinstalling() {
        val previous = HookConfigSnapshot.identity
        try {
            HookConfigSnapshot.publish(mapOf(MonetSettings.PALETTE to true, MonetSettings.SPEC to 1))
            assertEquals(Palette.TONAL_SPOT, MonetSettings.palette())
            assertEquals(Spec.SPEC_2025, MonetSettings.spec())
            for (palette in Palette.entries) {
                val values = mapOf(MonetSettings.PALETTE to palette.id, MonetSettings.SPEC to 3)
                HookConfigSnapshot.publish(values)
                assertEquals(palette, MonetSettings.palette())
                assertEquals(Spec.SPEC_2026, MonetSettings.spec())
                assertEquals(values, ConfigCodec.decode(APP_GROUP, ConfigCodec.encode(values)))
            }
            HookConfigSnapshot.publish(mapOf(MonetSettings.SPEC to 2, MonetSettings.PALETTE to 0))
            assertNull(MonetSettings.palette())
            assertEquals(Spec.SPEC_2021, MonetSettings.spec())
            for (off in listOf(0, -1, 42)) {
                HookConfigSnapshot.publish(mapOf(MonetSettings.PALETTE to off, MonetSettings.SPEC to off))
                assertNull(MonetSettings.palette())
                assertNull(MonetSettings.spec())
            }
        } finally {
            @Suppress("UNCHECKED_CAST")
            HookConfigSnapshot.publish(previous as? Map<String, *> ?: mapOf("__systemui_ready" to false))
        }
    }
}
