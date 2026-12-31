package com.mi.oruviax.diagnostics

import com.mi.oruviax.R
import com.mi.oruviax.launcher.LAUNCHER_GROUP
import com.mi.oruviax.launcher.LAUNCHER_PACKAGE
import com.mi.oruviax.scopes.APP_GROUP
import com.mi.oruviax.scopes.Hosts
import com.mi.oruviax.scopes.Target
import org.junit.Assert.assertEquals
import org.junit.Test

class FeatureReceiptsTest {
    private fun event(
        kind: String, detail: String, key: String = "flag",
        generation: Long = 10, process: String = Hosts.Weather,
    ) = DiagEvent(generation + 1, generation, process, kind, key, detail, 0)

    private val received = event("config", "current", APP_GROUP)
    private val complete = event("initialization", "", Hosts.Weather)
    private fun status(vararg rows: DiagEvent) =
        FeatureReceiptIndex(rows.toList()).status("flag", Target.Weather, "current").status

    @Test fun aConfigurationReceiptIsNeverProofOfRegistration() {
        assertEquals(R.string.config_no_record, status())
        assertEquals(R.string.config_no_record, status(received))
        assertEquals(R.string.config_not_loaded, status(received, complete))
        assertEquals(R.string.config_not_loaded, status(event("safe_mode", "Manual protection active")))
        assertEquals(R.string.config_no_record, status(event("safe_mode", "Crash protection ready")))
        assertEquals(R.string.config_unmatched, status(received, event("feature_init", "unmatched")))
        assertEquals(R.string.config_failed, status(received, event("feature_init", "failed")))
        assertEquals(R.string.config_bound, status(received, event("feature_init", "bound")))
    }

    @Test fun discardOldProcessGenerationsAndStaleConfiguration() {
        val old = event("feature_init", "bound", generation = 9)
        assertEquals(R.string.config_not_loaded, status(old, received, complete))
        assertEquals(R.string.config_pending, status(received.copy(detail = "old"), event("feature_init", "bound")))
        assertEquals(R.string.config_no_record, status(received, event("feature_init", "bound", key = "other")))
    }

    @Test fun launcherAndSecondaryBatteryProcessesStaySeparate() {
        val rows = listOf(
            event("config", "desktop", LAUNCHER_GROUP, process = LAUNCHER_PACKAGE),
            event("feature_init", "bound", process = LAUNCHER_PACKAGE),
            event("feature_init", "unmatched", process = Hosts.SharedPower),
        )
        val records = FeatureReceiptIndex(rows)
        assertEquals(R.string.config_bound, records.status("flag", Target.Desktop, "desktop").status)
        assertEquals(R.string.config_unmatched, records.status("flag", Target.Battery, "current").status)
        assertEquals(R.string.config_no_record, records.status("flag", Target.Framework, "current").status)
    }
}
