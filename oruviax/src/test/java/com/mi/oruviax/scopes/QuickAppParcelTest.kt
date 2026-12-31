package com.mi.oruviax.scopes

import org.junit.Assert.*
import org.junit.Test

class QuickAppParcelTest {
    private val number = "SF12345678901"
    private val link = QuickAppParcel.destination(number)

    @Test fun onlyExplicitlyMarkedParcelCardsRedirect() {
        val uri = "weixin://app?waybillno=$number"
        fun cardLink(link: String?, extras: Map<String, String>) = QuickAppParcel.cardLink(link, extras.keys, extras::get)
        assertNull(cardLink(uri, emptyMap()))
        for (key in listOf("HAP_PACKAGE", "EXTRA_CALLING_QUICK_PKG", "EXTRA_CALLING_PKG")) {
            val card = mapOf(key to QuickAppParcel.APP)
            assertEquals(link, cardLink(uri, card))
            assertEquals(link, cardLink(null, card + ("trackingNo" to number)))
            assertNull(cardLink(link, card))
            assertEquals(QuickAppParcel.destination(null), cardLink("weixin://app", card))
        }
    }

    @Test fun onlyNativeQuickAppLinksWithAValidNumberRedirectOnce() {
        val source = "hap://app/other/pages/search?expressNo=$number"
        assertEquals(link, QuickAppParcel.platformLink(source))
        assertEquals(number, QuickAppParcel.pendingNumber(link))
        assertNull(QuickAppParcel.platformLink(link))
        assertNull(QuickAppParcel.platformLink(source.replace("hap:", "https:")))
        assertNull(QuickAppParcel.platformLink(source.replace(number, "invalid")))
        assertNull(QuickAppParcel.pendingNumber(link.replace(QuickAppParcel.APP, "other")))
        assertNull(QuickAppParcel.pendingNumber(link.replace("expressSearch", "expressList")))
    }

    @Test fun unrelatedCardsAndMalformedCodesAreIgnored() {
        assertNull(QuickAppParcel.miniProgram(listOf("pages/detail?expressNo=$number"), false))
        assertNull(QuickAppParcel.miniProgram(listOf("pages/other?sceneid=card"), true))
        assertNull(QuickAppParcel.miniProgram(listOf("expressNo=1234"), true))
        assertEquals(link, QuickAppParcel.miniProgram(listOf("pages/query?expressNo=$number&sceneid=card"), false))
        assertEquals(link, QuickAppParcel.miniProgram(listOf("waybillNo=$number"), true))
    }
}
