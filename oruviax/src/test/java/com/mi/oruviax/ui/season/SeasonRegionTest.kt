package com.mi.oruviax.ui.season

import com.mi.oruviax.ui.season.SeasonDivision.None
import com.mi.oruviax.ui.season.SeasonDivision.North
import com.mi.oruviax.ui.season.SeasonDivision.South
import com.mi.oruviax.ui.season.SeasonDivision.SolarTerms
import org.junit.Assert.assertEquals
import org.junit.Test

class SeasonRegionTest {
    @Test fun geographicZoneOverridesSystemRegion() {
        for (id in listOf("Asia/Tokyo", "Asia/Seoul", "Europe/Paris",
            "America/New_York", "America/Toronto", "America/Indiana/Indianapolis")) {
            assertEquals(id, North, inferSeasonDivision(id, "AU"))
        }
        for (id in listOf("Australia/Sydney", "Australia/Perth", "Pacific/Auckland",
            "Pacific/Chatham", "Africa/Johannesburg", "America/Argentina/Buenos_Aires")) {
            assertEquals(id, South, inferSeasonDivision(id, "CN"))
        }
    }

    @Test fun chineseRegionsUseSolarTermsIncludingAliasesAndFixedZoneFallbacks() {
        for (id in listOf("Asia/Shanghai", "Asia/Urumqi", "Asia/Chongqing", "Asia/Kashgar", "Asia/Harbin",
            "Asia/Hong_Kong", "Asia/Macau", "Asia/Macao", "Asia/Taipei", "Hongkong", "ROC", "PRC")) {
            assertEquals(id, SolarTerms, inferSeasonDivision(id, "GB"))
        }
        for (region in listOf("cn", "HK", "MO", "TW")) {
            assertEquals(region, SolarTerms, inferSeasonDivision("GMT+08:00", region))
        }
    }

    @Test fun equatorialAndTropicalLocationsDoNotInheritAnotherRegionsSnow() {
        for (id in listOf("Asia/Singapore", "Asia/Jakarta", "Africa/Nairobi", "Pacific/Honolulu",
            "America/Guayaquil", "America/Bogota", "Australia/Darwin", "Asia/Bangkok")) {
            assertEquals(id, None, inferSeasonDivision(id, "US"))
        }
    }

    @Test fun geographicallyBroadCountriesNeedAQualifiedZone() {
        assertEquals(South, inferSeasonDivision("America/Sao_Paulo", "BR"))
        assertEquals(None, inferSeasonDivision("America/Manaus", "BR"))
        assertEquals(None, inferSeasonDivision("America/Boa_Vista", "BR"))
        assertEquals(None, inferSeasonDivision("GMT-03:00", "BR"))
    }

    @Test fun aliasesMatchCanonicalZoneEvenWhenCountryDisagrees() {
        for ((alias, canonical) in listOf(
            "PRC" to "Asia/Shanghai", "ROK" to "Asia/Seoul", "Japan" to "Asia/Tokyo",
            "US/Pacific" to "America/Los_Angeles", "US/Hawaii" to "Pacific/Honolulu",
            "Singapore" to "Asia/Singapore", "NZ" to "Pacific/Auckland",
            "Australia/NSW" to "Australia/Sydney", "Brazil/East" to "America/Sao_Paulo",
        )) {
            assertEquals(alias, inferSeasonDivision(canonical, ""), inferSeasonDivision(alias, ""))
        }
    }

    @Test fun nonGeographicAndUnknownIdsOnlyUseSystemRegion() {
        for (id in listOf("UTC", "Etc/GMT-8", "GMT+08:00", "+08:00", "Europe/Unknown", "")) {
            assertEquals(id, South, inferSeasonDivision(id, " nz "))
            assertEquals(id, SolarTerms, inferSeasonDivision(id, "cn"))
            assertEquals(id, None, inferSeasonDivision(id, "SG"))
            assertEquals(id, None, inferSeasonDivision(id, "ZZ"))
            assertEquals(id, None, inferSeasonDivision(id, ""))
        }
    }
}
