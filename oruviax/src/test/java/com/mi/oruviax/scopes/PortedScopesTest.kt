package com.mi.oruviax.scopes

import com.mi.oruviax.diagnostics.ConfigValuesPolicy
import org.junit.Assert.*
import org.junit.Test

class PortedScopesTest {
    @Test fun operatorIdentityEscapesListsAndTransformsPerSlot() {
        assertEquals(listOf("a,b", "", "c\\d"), OperatorIdentityRules.decode("a\\,b,,c\\\\d"))
        assertEquals("a\\,b,,c\\\\d", OperatorIdentityRules.encode(listOf("a,b", "", "c\\d")))

        val tw = OperatorIdentityRules.Profile("tw", "46692", "Chunghwa Telecom")
        val us = OperatorIdentityRules.Profile("us", "310260", "T-Mobile")
        assertTrue(OperatorIdentityRules.valid(tw))
        assertTrue(OperatorIdentityRules.valid(us))
        assertFalse(OperatorIdentityRules.valid(OperatorIdentityRules.Profile("us", "31026", "Short")))
        assertFalse(OperatorIdentityRules.valid(OperatorIdentityRules.Profile("cn", "46692", "Mismatch")))

        val original = mapOf(
            "gsm.sim.operator.numeric" to "46000,46001",
            "gsm.sim.operator.alpha" to "CMCC,CUCC",
            "gsm.sim.operator.iso-country" to "cn,cn",
            "gsm.operator.numeric" to "46000,",
            "gsm.operator.alpha" to "CMCC,",
            "gsm.operator.iso-country" to "cn,",
        )
        val dual = OperatorIdentityRules.transformSlots(original, mapOf(0 to tw, 1 to us))
        assertEquals("46692,310260", dual["gsm.sim.operator.numeric"])
        assertEquals("Chunghwa Telecom,T-Mobile", dual["gsm.sim.operator.alpha"])
        assertEquals("tw,us", dual["gsm.sim.operator.iso-country"])
        assertEquals("46692,", dual["gsm.operator.numeric"])
        assertEquals("Chunghwa Telecom,", dual["gsm.operator.alpha"])
        assertEquals("tw,", dual["gsm.operator.iso-country"])

        val keepCallRegion = OperatorIdentityRules.transformSlots(original, mapOf(0 to tw), preserveCallRegion = true)
        assertEquals("46000,46001", keepCallRegion["gsm.sim.operator.numeric"])
        assertEquals("cn,cn", keepCallRegion["gsm.sim.operator.iso-country"])
        assertEquals("Chunghwa Telecom,CUCC", keepCallRegion["gsm.sim.operator.alpha"])
    }

    @Test fun operatorPropertiesJournalRecoversAfterWriteFailure() {
        val props = mutableMapOf(
            "gsm.sim.operator.numeric" to "46000",
            "gsm.sim.operator.alpha" to "CMCC",
            "gsm.sim.operator.iso-country" to "cn",
            "gsm.operator.numeric" to "46000",
            "gsm.operator.alpha" to "CMCC",
            "gsm.operator.iso-country" to "cn",
        )
        var persisted = emptyMap<String, OperatorIdentityProperties.Record>()
        var failWrite = false
        val engine = OperatorIdentityProperties(
            read = { props.getValue(it) },
            write = { k, v ->
                if (failWrite) error("prop write rejected")
                props[k] = v
            },
            persist = { persisted = it },
        )
        val tw = OperatorIdentityRules.Profile("tw", "46692", "Chunghwa")
        engine.refreshSlots(mapOf(0 to tw))
        assertEquals("46692", props["gsm.sim.operator.numeric"])
        assertEquals("46000", engine.actual("gsm.sim.operator.numeric", props.getValue("gsm.sim.operator.numeric")))
        assertTrue(engine.hasOverrides)

        // Simulate native telephony update while write fails: genuine value must survive.
        props["gsm.operator.numeric"] = "46001"
        failWrite = true
        assertThrows(IllegalStateException::class.java) {
            engine.refreshAfterNativeWrite("gsm.operator.numeric", "46001", mapOf(0 to tw))
        }
        failWrite = false
        val recovered = OperatorIdentityProperties(
            read = { props.getValue(it) },
            write = { k, v -> props[k] = v },
            persist = { persisted = it },
            initial = persisted,
        )
        recovered.refresh(null)
        assertEquals("46001", props["gsm.operator.numeric"])
        assertEquals("46000", props["gsm.sim.operator.numeric"])
        assertFalse(recovered.hasOverrides)
    }

    @Test fun appLockDelayPolicyAndMenuOptionsEnforceDeadlinesAndSafePersistence() {
        assertTrue(AppLockDelayPolicy.isVisibilityExit("notVisible"))
        assertFalse(AppLockDelayPolicy.isVisibilityExit("screenOff"))

        val policy = AppLockDelayPolicy(capacity = 2)
        val k1 = AppLockDelayPolicy.Key(0, "com.example.one")
        assertNull(policy.defer(k1, 1000L, 60_000L, authenticated = false))
        assertNull(policy.defer(k1, 1000L, 12345L, authenticated = true))
        val lease = checkNotNull(policy.defer(k1, 1000L, 60_000L, authenticated = true))
        assertEquals(60_000L, lease.duration)
        assertFalse(lease.requiresRelock(60_999L, 60_000L))
        assertTrue(lease.requiresRelock(61_000L, 60_000L))
        assertTrue(lease.requiresRelock(5_000L, 300_000L))
        assertTrue(lease.requiresRelock(999L, 60_000L))

        val baseEntries = arrayOf<CharSequence>("Exit", "Lock")
        val baseValues = arrayOf<CharSequence>("exit", "lock")
        val expanded = AppLockDelayMenuOptions.build(baseEntries, baseValues, true) { "${it / 60_000}m" }
        assertEquals(4, expanded.entries.size)
        assertEquals(4, expanded.values.size)
        assertEquals("exit", AppLockDelayMenuOptions.persist(AppLockDelayRules.token(60_000L), "exit"))
        assertEquals("exit", AppLockDelayMenuOptions.persist("onextbox_app_lock_after_300000", "exit"))
        assertEquals("lock", AppLockDelayMenuOptions.persist("lock", "exit"))
    }

    @Test fun gameSafetyAndTranslationWhitelistMapsAreReversible() {
        assertEquals(0, gameSafetyStatus(blockRoot = true, status = 1))
        assertEquals(1, gameSafetyStatus(blockRoot = false, status = 1))
        assertEquals(2, gameSafetyStatus(blockRoot = true, status = 2))

        var enabled = true
        val map = BrowserAllowAllMap(mapOf("com.heytap.browser" to "custom")) { enabled }
        assertFalse(map.isEmpty())
        assertEquals("custom", map["com.heytap.browser"])
        assertEquals("", map["org.mozilla.firefox"])
        assertNull(map[""])

        enabled = false
        assertEquals("custom", map["com.heytap.browser"])
        assertNull(map["org.mozilla.firefox"])
        map.clear()
        assertTrue(map.isEmpty())
        enabled = true
        assertFalse(map.isEmpty())
        assertEquals("", map["com.android.chrome"])
    }

    @Test fun systemRootAndScreenCaptureRulesPreserveSafetyBoundaries() {
        var notified: Boolean? = null
        assertEquals(false, SystemRootDetectionRules.query(true) { true })
        assertEquals(true, SystemRootDetectionRules.query(false) { true })
        SystemRootDetectionRules.check(true, { notified = it }) { fail("must skip native probes") }
        assertEquals(false, notified)

        assertTrue(ScreenCaptureRules.canOverride(enabled = true, flags = 0x2000, policyAllows = true, sensitive = false))
        assertFalse(ScreenCaptureRules.canOverride(enabled = false, flags = 0x2000, policyAllows = true, sensitive = false))
        assertFalse(ScreenCaptureRules.canOverride(enabled = true, flags = 0x0, policyAllows = true, sensitive = false))
        assertFalse(ScreenCaptureRules.canOverride(enabled = true, flags = 0x2000, policyAllows = false, sensitive = false))
        assertFalse(ScreenCaptureRules.canOverride(enabled = true, flags = 0x2000, policyAllows = true, sensitive = true))
    }

    @Test fun sideKeyGestureMachineAndConfigValidation() {
        val cfg = SideKeyConfig(
            enabled = true,
            single = SideKeyBinding(SideKeyAction.WeChatScan),
            double = SideKeyBinding(SideKeyAction.AlipayPay),
            long = SideKeyBinding(SideKeyAction.Stock),
            longMillis = 495,
            doubleMillis = 300,
        )
        val machine = SideKeyGestureMachine()
        // Double press
        assertTrue(machine.down(100, cfg).isEmpty())
        assertTrue(machine.up(150).isEmpty())
        assertTrue(machine.down(300, cfg).isEmpty())
        assertEquals(listOf(SideKeyCommand.Run(SideKeyBinding(SideKeyAction.AlipayPay))), machine.up(350))
        assertTrue(machine.isIdle)

        // Single press fires after double-press timeout
        assertTrue(machine.down(1000, cfg).isEmpty())
        assertTrue(machine.up(1050).isEmpty())
        assertEquals(1350L, machine.nextDeadline)
        assertEquals(listOf(SideKeyCommand.Run(SideKeyBinding(SideKeyAction.WeChatScan))), machine.advance(1350))

        // Long press with Stock emits StockLongDown and StockLongUp
        assertTrue(machine.down(2000, cfg).isEmpty())
        assertEquals(listOf(SideKeyCommand.StockLongDown), machine.advance(2495))
        assertEquals(listOf(SideKeyCommand.StockLongUp), machine.up(2600))
        assertTrue(machine.isIdle)

        // ConfigValuesPolicy round-trip and validation
        val captured = ConfigValuesPolicy.capture(APP_GROUP, cfg.values())
        assertEquals(cfg, Options.read(captured).sideKey)
        assertThrows(IllegalArgumentException::class.java) {
            ConfigValuesPolicy.capture(APP_GROUP, mapOf(SideKeyConfig.actionKey(SideKeyGesture.Double) to SideKeyAction.Stock.id))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConfigValuesPolicy.capture(APP_GROUP, mapOf(SideKeyConfig.LONG_MILLIS to 999))
        }
    }
}
