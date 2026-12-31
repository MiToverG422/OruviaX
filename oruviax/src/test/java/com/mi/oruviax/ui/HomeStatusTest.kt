package com.mi.oruviax.ui

import com.mi.oruviax.access.AccessSnapshot
import com.mi.oruviax.access.FrameworkState
import com.mi.oruviax.access.RootState
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStatusTest {
    @Test fun frameworkBuildIsOptionalAndNeverAppendedTwice() {
        val info = FrameworkState.Connected(102, "LSPosed", "2.2.0-it", 7899)
        assertEquals("2.2.0-it (7899)", info.versionWithBuild())
        assertEquals("2.2.0-it (7899)", info.copy(version = "2.2.0-it (7899)").versionWithBuild())
        assertEquals("2.2.0-it", info.copy(versionCode = -1).versionWithBuild())
        assertEquals("7899", info.copy(version = "unknown").versionWithBuild())
        assertEquals(null, info.copy(version = " ", versionCode = 0).versionWithBuild())
    }

    @Test fun dawnToneFollowsTheHomeStatusSnapshot() {
        val connected = FrameworkState.Connected(102, "LSPosed", "test")
        for (root in RootState.entries) {
            assertEquals(DawnTone.Grey, AccessSnapshot(root, FrameworkState.Checking).tone)
            assertEquals(DawnTone.Grey, AccessSnapshot(root, FrameworkState.Unknown).tone)
        }
        assertEquals(DawnTone.Red, AccessSnapshot(RootState.Granted, FrameworkState.Incompatible(101)).tone)
        assertEquals(DawnTone.Red, AccessSnapshot(RootState.Denied, connected).tone)
        assertEquals(DawnTone.Grey, AccessSnapshot(RootState.TimedOut, connected).tone)
        assertEquals(DawnTone.Dynamic, AccessSnapshot(RootState.Granted, connected).tone)
    }
}
