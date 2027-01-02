package com.mi.oruviax.ui.systemui

import com.mi.oruviax.R
import com.mi.oruviax.scopes.Hosts
import com.mi.oruviax.systemui.MonetSettings
import org.junit.Assert.*
import org.junit.Test

class MonetSettingsTest {
    private val section = UiCatalog.sections.getValue("DynamicColor")

    @Test fun specMenuKeepsTheStoredIdsAndOffers2026() {
        for (id in listOf(0, 1, 2, 3)) {
            val rows = section.rows(mapOf(MonetSettings.SPEC to id)).single().items.filter { it.kind == UiKind.Choice }
            val spec = rows.single { it.key == MonetSettings.SPEC }
            assertEquals(listOf(3, 1, 2, 0), spec.choices.map { it.first })
            assertEquals(R.string.su_monet_spec_2026, spec.choices.first().second)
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
}
