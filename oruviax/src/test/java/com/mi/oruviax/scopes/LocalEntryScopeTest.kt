package com.mi.oruviax.scopes

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class LocalEntryScopeTest {
    private val entry = LocalEntrySite("sample.Picker", "open")
    private val helper = LocalEntrySite("sample.Helper", "check")
    private val query = LocalEntrySite("sample.Query", "build")
    private val verifier = LocalEntrySite("sample.Verifier", "verify")
    private val sites = setOf(entry, helper, query, verifier)
    private fun frames(vararg calls: LocalEntrySite) = calls.map { StackTraceElement(it.owner, it.method, "Sample.kt", 1) }.toTypedArray()

    @Test fun disabledAndUnscopedCallsDoNotReadStacks() {
        val scope = LocalEntryScope(sites)
        assertFalse(scope.consume { error("No active entry") })
        scope.enter(entry, false) { assertFalse(scope.consume { error("Disabled") }) }
        assertFalse(scope.consume { error("Entry already finished") })
    }

    @Test fun onlyOneDirectEntryReadChangesAndReportedStateRemainsNative() {
        val scope = LocalEntryScope(sites)
        scope.enter(entry, true) {
            fun nativeCheck(vararg path: LocalEntrySite) = !scope.consume { frames(*path) }
            assertTrue(nativeCheck(query, entry))
            assertTrue(nativeCheck(verifier, entry))
            assertFalse(nativeCheck(entry))
            val report = mapOf("isLocked" to !nativeCheck(entry), "isRooted" to true)
            assertEquals(mapOf("isLocked" to false, "isRooted" to true), report)
            assertTrue(nativeCheck(verifier, entry))
            assertTrue(nativeCheck(query, entry))
        }
        assertFalse(scope.consume { frames(entry) })
    }

    @Test fun unexpectedCallerOrMissingFrameUsesNativeCheckWithoutSpendingPermit() {
        val scope = LocalEntryScope(sites)
        scope.enter(entry, true) {
            assertFalse(scope.consume { emptyArray() })
            assertFalse(scope.consume { frames(query) })
            assertFalse(scope.consume { frames(query, entry) })
            assertTrue(scope.consume { frames(entry) })
        }
    }

    @Test fun indirectHelperAndFallbackModesRemainOneShot() {
        val scope = LocalEntryScope(sites)
        scope.enter(setOf(helper), true) {
            assertFalse(scope.consume { frames(query, helper, entry) })
            assertTrue(scope.consume { frames(helper, entry) })
            assertFalse(scope.consume { frames(helper, entry) })
        }
        scope.enter(null, true) {
            assertTrue(scope.consume { error("Fallback mode does not require stack inspection") })
            assertFalse(scope.consume { error("Fallback permit already spent") })
        }
    }

    @Test fun exceptionsAndNestedEntriesRestoreTheirOwnState() {
        val scope = LocalEntryScope(sites)
        scope.enter(entry, true) {
            scope.enter(entry, false) { assertFalse(scope.consume { frames(entry) }) }
            assertThrows(IllegalStateException::class.java) {
                scope.enter(entry, true) {
                    assertTrue(scope.consume { frames(entry) })
                    error("Closed picker")
                }
            }
            assertTrue(scope.consume { frames(entry) })
            scope.enter(entry, true) { assertTrue(scope.consume { frames(entry) }) }
            assertFalse(scope.consume { frames(entry) })
        }
        assertThrows(IllegalStateException::class.java) { scope.enter(entry, true) { error("Cancelled") } }
        assertFalse(scope.consume { frames(entry) })
    }

    @Test fun independentThreadsCannotUseTheEntryPermit() {
        val scope = LocalEntryScope(sites)
        var otherThread: Boolean? = null
        scope.enter(entry, true) {
            Thread { otherThread = scope.consume { frames(entry) } }.also { it.start(); it.join() }
            assertEquals(false, otherThread)
            assertTrue(scope.consume { frames(entry) })
        }
    }

    @Test fun rootAndBootloaderOptionsAreIndependentAndIgnoreRemovedLocalKey() {
        val state = Options.read(mapOf("ota_local_bootloader_entry" to true, "ota_block_system_update" to true))
        assertFalse(state.on(Option.HideRoot))
        assertFalse(state.on(Option.HideBootloader))
        assertTrue(state.on(Option.StopVersions))
        val rootOnly = state.change(Option.HideRoot, 1)
        assertTrue(rootOnly.on(Option.HideRoot))
        assertFalse(rootOnly.on(Option.HideBootloader))
        val both = rootOnly.change(Option.HideBootloader, 1)
        assertTrue(both.on(Option.HideRoot))
        assertTrue(both.on(Option.HideBootloader))
        assertEquals(state[Option.LocalUpdate], both[Option.LocalUpdate])
    }

    @Test fun rootAndBootloaderReportSwitchesPreserveWireTypesAndStayIndependent() {
        val text = """{"isRooted":true,"isLocked":false,"isUnlocked":"true","isUnlock":1,"type":"1","appIsRooted":true,"last_install_failed":true}"""
        val original = Json.parseToJsonElement(text) as JsonObject
        for (root in listOf(false, true)) for (bootloader in listOf(false, true)) {
            val changed = Json.parseToJsonElement(maskSecurityReport(text, root, bootloader)) as JsonObject
            assertEquals(JsonPrimitive(!root), changed["isRooted"])
            assertEquals(JsonPrimitive(bootloader), changed["isLocked"])
            assertEquals(JsonPrimitive((!bootloader).toString()), changed["isUnlocked"])
            assertEquals(JsonPrimitive(if (bootloader) 0 else 1), changed["isUnlock"])
            for (key in listOf("type", "appIsRooted", "last_install_failed")) assertEquals(key, original[key], changed[key])
        }
        assertEquals(text, maskSecurityReport(text, false, false))
    }

    @Test fun securityReportPreservesAllSupportedWireTypes() {
        for (key in listOf("isRooted", "isLocked", "isUnlocked", "isUnlock")) {
            val expectedTrue = key == "isLocked"
            listOf(
                "true" to expectedTrue.toString(),
                "false" to expectedTrue.toString(),
                "1" to if (expectedTrue) "1" else "0",
                "0" to if (expectedTrue) "1" else "0",
                "\"1\"" to if (expectedTrue) "\"1\"" else "\"0\"",
                "\"0\"" to if (expectedTrue) "\"1\"" else "\"0\"",
                "\"true\"" to "\"$expectedTrue\"",
                "\"false\"" to "\"$expectedTrue\"",
            ).forEach { (input, expected) ->
                assertEquals("{\"$key\":$expected}", maskSecurityReport("{\"$key\":$input}", true, true))
            }
        }
    }

    @Test fun nestedReportsProtectedAttestationAndUnexpectedTypesAreHandledSafely() {
        for (value in listOf("null", "\"unknown\"", "17", "[]", "{}")) {
            val text = "{\"isRooted\":$value,\"isLocked\":$value,\"isUnlocked\":$value,\"isUnlock\":$value,\"device_state\":\"unlocked\"}"
            assertEquals(Json.parseToJsonElement(text), Json.parseToJsonElement(maskSecurityReport(text, true, true)))
        }
        val text = """{"isLocked":false,"type":"1","reports":[{"isRooted":"1","isLocked":false}],"attestation":{"isLocked":false,"isRooted":true},"attestationInfo":{"isUnlock":"1"},"signedPayload":{"isUnlocked":true},"signature":"keep","certificate":"keep"}"""
        val original = Json.parseToJsonElement(text) as JsonObject
        val changed = Json.parseToJsonElement(maskSecurityReport(text, true, true)) as JsonObject
        assertEquals(JsonPrimitive(true), changed["isLocked"])
        assertEquals(JsonPrimitive("1"), changed["type"])
        assertEquals(JsonPrimitive(true), ((changed["reports"] as JsonArray)[0] as JsonObject)["isLocked"])
        assertEquals(JsonPrimitive("0"), ((changed["reports"] as JsonArray)[0] as JsonObject)["isRooted"])
        for (key in listOf("attestation", "attestationInfo", "signedPayload", "signature", "certificate")) {
            assertEquals(key, original[key], changed[key])
        }
    }

    @Test fun combinedUpdaterRequestRewriteMergesSecurityMaskAndOpexCheckInSinglePass() {
        val v6 = """{"isRooted":"1","isLocked":false,"type":"1","opex":{"check":true}}"""
        val rewritten = checkNotNull(rewriteUpdaterRequest(v6, "/update/v6", hideRoot = true, hideBootloader = true, blockFiles = true))
        val parsed = Json.parseToJsonElement(rewritten) as JsonObject
        assertEquals(JsonPrimitive("0"), parsed["isRooted"])
        assertEquals(JsonPrimitive(true), parsed["isLocked"])
        assertEquals(JsonPrimitive("1"), parsed["type"])
        assertEquals(JsonPrimitive(false), (parsed["opex"] as JsonObject)["check"])

        val otherPath = checkNotNull(rewriteUpdaterRequest(v6, "/feedback/v2", hideRoot = true, hideBootloader = false, blockFiles = true))
        val otherParsed = Json.parseToJsonElement(otherPath) as JsonObject
        assertEquals(JsonPrimitive("0"), otherParsed["isRooted"])
        assertEquals(JsonPrimitive(false), otherParsed["isLocked"])
        assertEquals(JsonPrimitive(true), (otherParsed["opex"] as JsonObject)["check"])

        assertNull(rewriteUpdaterRequest("""{"mode":0,"opex":{"check":false}}""", "/update/v6", hideRoot = true, hideBootloader = true, blockFiles = true))
        assertNull(rewriteUpdaterRequest("""{"opex":{"check":true}}""", "/feedback/v2", hideRoot = false, hideBootloader = false, blockFiles = true))
    }

    @Test fun securityRewriteRejectsOversizedExcessiveDepthOrBrokenJson() {
        assertThrows(IllegalArgumentException::class.java) {
            maskSecurityReport("[".repeat(40) + "1" + "]".repeat(40), true, true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            maskSecurityReport("[" + "0,".repeat(8192) + "0]", false, true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            rewriteUpdaterRequest("{\"a\":\"" + "x".repeat(MAX_UPDATER_REPORT_LENGTH) + "\"}", "/update/v6", true, false, false)
        }
        assertThrows(SerializationException::class.java) {
            maskSecurityReport("{broken", false, true)
        }
    }
}
