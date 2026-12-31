package com.mi.couiopen17

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class CouiOpen17RenderSessionTest {
    @Test fun workspaceRampKeepsBothSubpixelBreakpointsAndTheFullRadius() {
        assertEquals(0f, workspaceBlurRadius(0f), 0f)
        assertEquals(.16f, workspaceBlurRadius(.01f), .0001f)
        assertEquals(1.6f, workspaceBlurRadius(.02f), .0001f)
        assertEquals(80f, workspaceBlurRadius(1f), 0f)
        var previous = 0f
        for (i in 0..10000) {
            val p = i / 10000f
            val value = workspaceBlurRadius(p)
            assertTrue(value >= previous)
            assertEquals(workspaceBlurProgress(p) * 80f, value, if (p <= .025f) .101f else .501f)
            previous = value
        }
    }

    private val sdk = OplusVersion(40, 12)
    private val full = selectCouiOpen17Renderer(RenderRequest.Automatic, { sdk }) { true }

    @Test fun independentLaunchesReuseOnlyTheCurrentWorkspaceTable() {
        val session = CouiOpen17RenderSession()
        val builds = mutableListOf<Boolean>()
        fun launch() {
            session.workspaceBlur {
                builds.add(session.native)
                val lookup: WorkspaceBlurLookup = { null }
                lookup
            }
        }

        session.select(full)
        repeat(90) { launch() }
        assertEquals(listOf(true), builds)
        session.fail(RenderCapability.WINDOW, "window rejected")
        repeat(3) { launch() }
        session.select(full)
        launch()
        assertEquals(listOf(true, false, true), builds)

        session.clearWorkspaceBlur() // animation blur disabled outside a transition
        assertEquals(3, builds.size)
        launch()
        session.close()
        session.select(full)
        launch()
        assertEquals(listOf(true, false, true, true, true), builds)
    }

    @Test fun separateWindowsNeverShareWorkspaceFilters() {
        val sessions = listOf(CouiOpen17RenderSession(), CouiOpen17RenderSession())
        var builds = 0
        repeat(2) {
            for (session in sessions) {
                session.workspaceBlur {
                    builds++
                    val lookup: WorkspaceBlurLookup = { null }
                    lookup
                }
            }
        }
        assertEquals(2, builds)
    }

    @Test fun contourFollowsTheSameDistanceFunctionAsTheEdgeShader() {
        for (style in MaterialContour.entries) {
            val points = style.quarter
            for ((a, b) in points.zipWithNext()) {
                assertTrue(a.x >= b.x && a.y <= b.y)
            }
            for (point in points) {
                assertEquals(1f, point.x.pow(style.weight) + point.y.pow(style.weight), .00001f)
            }
        }
    }

    @Test fun builtInDoesNotTouchVendorInterfaces() {
        val choice = selectCouiOpen17Renderer(RenderRequest.Builtin, { error("read sdk") }) { error("probed") }
        assertFalse(choice.native)
        assertEquals("forced built-in", choice.reason)
    }

    @Test fun absentOldOrUnknownFrameworksNeverPass() {
        for (version in listOf(null, OplusVersion(38, 41), OplusVersion(39, 100), OplusVersion(40, 1))) {
            val choice = selectCouiOpen17Renderer(RenderRequest.Automatic, { version }) { true }
            assertFalse(choice.native)
            assertEquals(RenderCapability.SYSTEM, choice.capability)
        }
        val missing = selectCouiOpen17Renderer(RenderRequest.Automatic, { throw NoClassDefFoundError() }) { true }
        assertEquals(RenderCapability.SYSTEM, missing.capability)
        assertTrue(OplusVersion(41, 0).supportsMaterials)
    }

    @Test fun qualifiedVersionAloneOnlyStartsTheWindowProbe() {
        val waiting = selectCouiOpen17Renderer(RenderRequest.Automatic, { sdk })
        assertFalse(waiting.native)
        assertEquals(sdk, waiting.version)
        assertNull(waiting.capability)
        assertEquals("waiting for probe", waiting.reason)
    }

    @Test fun automaticAndValidationRequireTheSameCompleteSet() {
        for (request in listOf(RenderRequest.Automatic, RenderRequest.Validate)) {
            val checked = mutableListOf<RenderCapability>()
            val choice = selectCouiOpen17Renderer(request, { sdk }) { checked.add(it) }
            assertTrue(choice.native)
            assertEquals(sdk, choice.version)
            assertEquals(RenderCapability.entries - RenderCapability.SYSTEM, checked)
            assertFalse(selectCouiOpen17Renderer(request, { sdk }) { it != RenderCapability.BUTTON }.native)
        }
    }

    @Test fun baseMaterialVersionDoesNotGuaranteeTheCausticShadow() {
        for (version in listOf(OplusVersion(40, 2), OplusVersion(40, 11))) {
            assertTrue(version.supportsMaterials)
            val choice = selectCouiOpen17Renderer(RenderRequest.Automatic, { version }) { error("vendor call") }
            assertFalse(choice.native)
            assertEquals(RenderCapability.CHROME, choice.capability)
        }
        assertTrue(selectCouiOpen17Renderer(RenderRequest.Automatic, { OplusVersion(41, 0) }) { true }.native)
    }

    @Test fun partialSupportAndExceptionsAllFallBack() {
        val windowOnly = selectCouiOpen17Renderer(RenderRequest.Automatic, { sdk }) { it == RenderCapability.WINDOW }
        assertFalse(windowOnly.native)
        for (missing in RenderCapability.entries - RenderCapability.SYSTEM) {
            val denied = selectCouiOpen17Renderer(RenderRequest.Automatic, { sdk }) {
                if (it == missing) throw SecurityException()
                true
            }
            assertFalse(denied.native)
            assertEquals(missing, denied.capability)
            val missingMethod = selectCouiOpen17Renderer(RenderRequest.Automatic, { sdk }) {
                if (it == missing) throw NoSuchMethodError()
                true
            }
            assertFalse(missingMethod.native)
            assertEquals(missing, missingMethod.capability)
            val stub = selectCouiOpen17Renderer(RenderRequest.Automatic, { sdk }) { it != missing }
            assertFalse(stub.native)
            assertEquals(missing, stub.capability)
        }
        assertTrue(full.native)
    }

    @Test fun partialPopupRollsBackBeforePublishingTheSwitch() {
        val history = mutableListOf<String>()
        val session = CouiOpen17RenderSession { history.add(if (it.native) "native" else "builtin") }
        session.select(full)
        assertTrue(session.bind("bar", RenderCapability.CHROME, { history.add("bar") }) { true })
        assertTrue(session.bind("button", RenderCapability.DIALOG, { history.add("button"); error("stale") }) { true })
        assertFalse(session.bind("popup", RenderCapability.POPUP, { history.add("popup") }) { false })
        assertFalse(session.native)
        assertEquals(RenderCapability.POPUP, session.decision.capability)
        assertFalse(session.bind("new", RenderCapability.DIALOG, { error("unexpected") }) { error("retry") })
        session.close()
        assertEquals(listOf("native", "popup", "button", "bar", "builtin"), history)
    }

    @Test fun releaseAndFailureAreIdempotentUntilExplicitRevalidation() {
        val session = CouiOpen17RenderSession()
        session.select(full)
        var cleared = 0
        assertTrue(session.bind("old", RenderCapability.CHROME, { cleared++ }) { true })
        session.release("old")
        session.release("old")
        assertFalse(session.bind("new", RenderCapability.POPUP, { cleared++ }) { throw SecurityException() })
        session.fail(RenderCapability.DIALOG, "second failure")
        assertEquals(RenderCapability.POPUP, session.decision.capability)
        session.select(full)
        assertTrue(session.bind("fresh", RenderCapability.CHROME, { cleared++ }) { true })
        session.close()
        assertEquals(3, cleared)
        assertFalse(session.native)
    }

    @Test fun retryOnlyAfterPermissionOrWindowChangesAndRebindOnSameFrame() {
        val session = CouiOpen17RenderSession()
        var probes = 0
        var cleared = 0
        val gate = RenderWindowGate(session, sdk) { probes++; full }
        fun ready() = gate.update(true, true, true)
        gate.update(false, false, true)
        gate.update(true, false, true)
        gate.update(true, true, false)
        assertEquals(0, probes)
        ready()
        assertTrue(session.native)
        assertTrue(session.bind("bar", RenderCapability.CHROME, { cleared++ }) { true })
        val generation = session.generation
        gate.update(true, true, false)
        assertEquals(1, cleared)
        assertFalse(session.native)
        assertEquals(RenderCapability.WINDOW, session.decision.capability)
        ready()
        assertEquals(generation + 1, session.generation)
        assertTrue(session.bind("popup", RenderCapability.POPUP, { cleared++ }) { true })
        session.fail(RenderCapability.POPUP, "lost drawable")
        repeat(100) { ready() }
        assertEquals(2, probes)
        assertEquals(2, cleared)
        assertEquals("lost drawable", session.decision.reason)
        gate.update(false, true, true)
        ready()
        assertEquals(3, probes)
        assertTrue(session.native)
        assertEquals(generation + 2, session.generation)
    }

    @Test fun rejectedProbeNeverPublishesNativeAndDoesNotRetryPerLayout() {
        val decisions = mutableListOf<RenderDecision>()
        val session = CouiOpen17RenderSession { decisions.add(it) }
        var attempts = 0
        val gate = RenderWindowGate(session, sdk) {
            attempts++
            selectCouiOpen17Renderer(RenderRequest.Automatic, { sdk }) { it != RenderCapability.POPUP_SHADOW }
        }
        repeat(100) { gate.update(true, true, true) }
        assertEquals(1, attempts)
        assertFalse(decisions.single().native)
        assertEquals(RenderCapability.POPUP_SHADOW, decisions.single().capability)
    }

    @Test fun vendorSettersMayRejectWithoutThrowing() {
        class Vendor {
            fun voidSetter() = Unit
            fun accepted() = true
            fun rejected() = false
        }
        val vendor = Vendor()
        vendor.javaClass.getMethod("voidSetter").invokeOplus(vendor)
        vendor.javaClass.getMethod("accepted").invokeOplus(vendor)
        val session = CouiOpen17RenderSession()
        session.select(full)
        var cleared = false
        assertFalse(session.bind(vendor, RenderCapability.BUTTON, { cleared = true }) {
            vendor.javaClass.getMethod("rejected").invokeOplus(vendor)
            true
        })
        assertTrue(cleared)
        assertFalse(session.native)
        assertEquals(RenderCapability.BUTTON, session.decision.capability)
    }

    class Writer(private val count: Int) {
        fun writeToFloatArray(out: FloatArray, offset: Int) {
            repeat(count) { out[offset + it] = it.toFloat() }
        }
    }

    class Both {
        fun toFloatArray() = floatArrayOf(42f)
        fun writeToFloatArray(out: FloatArray, offset: Int) { out[offset] = -1f }
    }

    @Test fun windowBlurAcceptsTheFullPublicWriterButNotPartialData() {
        assertArrayEquals(FloatArray(18) { it.toFloat() }, serializedWindowBlur(Writer(18)), 0f)
        assertNull(serializedWindowBlur(Writer(17)))
        assertArrayEquals(floatArrayOf(42f), serializedWindowBlur(Both()), 0f)
        assertThrows(NoSuchMethodException::class.java) { serializedWindowBlur(Any()) }
    }

    @Test fun windowReadbackChecksTheInstalledRadiusAndAllFourCorners() {
        val blend = floatArrayOf(.1f, .2f, .3f, .4f)
        val mix = floatArrayOf(.5f, .6f, .7f, .8f)
        val fields = floatArrayOf(2f, 0f, 1f, 4f, *blend, *mix, 0f, 0f, 0f, 0f, 2.5f, 1f)
        val corners = FloatArray(8) { 47.5f }.joinToString()
        val description = "BackgroundBlurDrawable{blurRadius=160, corners={$corners}, " +
            "color={0.0,0.0,0.0,0.0}, blurParams={${fields.contentToString()}}, alpha=255, visible=true}"
        fun decode(value: String) = installedWindowBlur(value, 160, 47.5f)
        val encoded = checkNotNull(decode(description))
        assertArrayEquals(fields, encoded, 0f)
        assertTrue(matchesWindowBlur(encoded, 4, blend, mix, 2.5f))
        assertNull(decode(description.replace("160,", "0,")))
        assertNull(decode(description.replaceFirst("47.5", "47.0")))
        assertNull(decode(description.replace("2.5", "NaN")))
        assertNull(decode(description.replace("2.5,", "")))
        assertNull(decode(description.replace("]}", ", 0.0]}")))
        assertNull(decode(description.substringBefore("]}")))
        assertNull(decode("Drawable"))
    }

    @Test fun verifyMaterialRoundTripRejectsMissingOrOverriddenParameters() {
        val blend = floatArrayOf(.1f, .2f, .3f, .4f)
        val mix = floatArrayOf(.5f, .6f, .7f, .8f)
        val encoded = floatArrayOf(2f, 0f, 1f, 4f, *blend, *mix, 0f, 0f, 0f, 0f, 2.5f, 1f)
        fun matches(values: FloatArray) = matchesWindowBlur(values, 4, blend, mix, 2.5f)
        assertTrue(matches(encoded))
        assertFalse(matches(encoded.copyOf(17)))
        for (index in listOf(0, 3, 4, 7, 8, 11, 16, 17)) {
            assertFalse(matches(encoded.copyOf().apply { this[index] = 0f }))
        }
    }
}
