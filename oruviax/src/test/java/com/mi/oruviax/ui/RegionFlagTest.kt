package com.mi.oruviax.ui

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class RegionFlagTest {
    private fun resolve(vararg properties: Pair<String, String>) =
        homeRegionCode(Locale.US, mapOf(*properties)::get)

    @Test fun nvIdWinsOverRegionAndLocale() {
        assertEquals("CN", resolve("ro.build.oplus_nv_id" to " 10010111 ", "ro.oplus.regionmark" to "IN"))
        assertEquals("GDPR_EU", resolve("ro.build.oplus_nv_id" to "01000100"))
        assertEquals("GDPR_EUROPE", resolve("ro.build.oplus_nv_id" to "10001101"))
        assertEquals("TW", resolve("ro.build.oplus_nv_id" to "00011010"))
    }

    @Test fun oplusPropertiesAreReadInOrderBeforeLocaleFallback() {
        assertEquals("IN", resolve("ro.build.oplus_nv_id" to "unknown", "ro.oplus.regionmark" to "india",
            "ro.vendor.oplus.regionmark" to "TW"))
        assertEquals("HK", resolve("ro.oplus.regionmark" to "  ", "ro.oplus.region" to "Hong_Kong"))
        assertEquals("NP", resolve("ro.product.locale.region" to "ne-NP"))
        assertEquals("GLO", resolve("persist.sys.oplus.region" to "EUEX"))
        assertEquals("NV 11111111", resolve("ro.build.oplus_nv_id" to "11111111"))
        assertEquals("US", resolve("ro.build.oplus_nv_id" to "null"))
        assertEquals("XX", homeRegionCode(Locale.ROOT) { null })
    }

    @Test fun onlyAvailableFlagsHaveSeparateArtwork() {
        fun region(code: String) = formatHomeRegion(code, Locale.US) { "label" }
        assertEquals(HomeRegion("CN China", "🇨🇳"), region("CN"))
        assertEquals(HomeRegion("NP Nepal", "🇳🇵"), region("NP"))
        assertEquals(HomeRegion("GDPR label", "🇪🇺"), region("GDPR_EUROPE"))
        assertEquals(HomeRegion("GLO label 🌐"), region("GLO"))
        assertEquals(HomeRegion("LATAM label"), region("LATAM"))
        assertEquals(HomeRegion("NV 11111111"), region("NV 11111111"))
        assertEquals(HomeRegion("XX"), region("XX"))
    }
}
