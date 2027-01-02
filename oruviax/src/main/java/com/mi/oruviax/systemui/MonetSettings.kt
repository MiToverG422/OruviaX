package com.mi.oruviax.systemui

import com.mi.oruviax.R
import com.mi.oruviax.systemui.compat.HookConfigSnapshot

internal object MonetSettings {
    const val SPEC = "systemui_monet_color_spec_mode"
    const val OFF = 0

    enum class Spec(val id: Int, val label: Int) {
        SPEC_2026(3, R.string.su_monet_spec_2026),
        SPEC_2025(1, R.string.su_monet_spec_2025),
        SPEC_2021(2, R.string.su_monet_spec_2021),
    }

    fun spec(): Spec? {
        val id = HookConfigSnapshot.int(SPEC, OFF)
        return Spec.entries.firstOrNull { it.id == id }
    }
}
