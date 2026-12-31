package com.mi.oruviax.scopes

import org.junit.Assert.*
import org.junit.Test

class DisplayDensityTest {
    private val enabled = Options().change(Option.Density, 1)
    private val adjusted = enabled.change(Option.DensityValue, 420)
    private val request = DensityRequest(0, 2, Option.DensityValue, "test")
    private val saved = DensityStatus(2, 480, "test", original = 440, target = 420, active = true)

    @Test fun switchOnlySavesTheUsersExistingOverride() {
        val action = request.copy(action = Option.Density)
        val plan = requireNotNull(densityPlan(null, action, 2, 480, 440, enabled))
        assertNull(plan.write)
        assertEquals(440, plan.status.original)
        assertEquals(440, plan.status.target)
        assertTrue(plan.status.active)
    }

    @Test fun adjustmentsAreIdempotentAndSwitchOffRestores() {
        val plan = requireNotNull(densityPlan(null, request, 2, 480, 440, adjusted))
        assertEquals(420, plan.write)
        assertEquals(saved, plan.status)
        assertNull(densityPlan(saved, request, 2, 480, 420, adjusted))
        val stop = requireNotNull(densityPlan(saved, request.copy(action = Option.Density, id = "off"),
            2, 480, 420, Options()))
        assertEquals(440, stop.write)
        assertFalse(stop.status.active)
    }

    @Test fun restoreAndRebootRespectSubsequentExternalChanges() {
        val stop = densityPlan(saved, request.copy(action = Option.Density, id = "off"), 2, 480, 460, Options())
        assertNull(requireNotNull(stop).write)
        val plan = densityPlan(saved, request, 3, 480, 460, adjusted.change(Option.DensityKeep, 1))
        assertNull(requireNotNull(plan).write)
        assertFalse(plan.status.active)
        val next = densityPlan(saved, request.copy(id = "next"), 2, 480, 460, adjusted)
        assertEquals(460, requireNotNull(next).status.original)
    }

    @Test fun keepOnlyReappliesAMatchingLiveRequestOnBoot() {
        val keep = adjusted.change(Option.DensityKeep, 1)
        assertEquals(440, densityPlan(saved, request, 3, 480, 420, adjusted)?.write)
        assertEquals(420, densityPlan(saved, request, 3, 480, 480, keep)?.write)
        assertNull(densityPlan(saved, request, 3, 480, 420, keep)?.write)
        assertNull(densityPlan(saved.copy(id = "other"), request, 3, 480, 480, keep)?.write)
        assertNull(densityPlan(saved.copy(success = false), request, 3, 480, 480, keep)?.write)
        assertNull(densityPlan(null, request, 3, 480, 480, keep)?.write)
    }

    @Test fun physicalDensityMeansClearOverrideAndInvalidRepliesAreIgnored() {
        val plan = densityPlan(null, request, 2, 480, 440, enabled.change(Option.DensityValue, 480))
        assertEquals(0, requireNotNull(plan).write)
        assertEquals(saved, DensityStatus.decode(saved.encode()))
        assertNull(DensityStatus.decode(saved.copy(original = 2000).encode()))
        assertNull(DensityRequest.decode("0|2|malformed|unknown"))
    }
}
