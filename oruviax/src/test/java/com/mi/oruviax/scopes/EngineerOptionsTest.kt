package com.mi.oruviax.scopes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EngineerOptionsTest {
    @Test fun previewsOnlyApplyToKnownRowsInTheHostUi() {
        val names = listOf(
            "RpmbKey", "SOTERKey", "IFAAKey", "CryptoKey", "WidevineL1Key", "HdcpKey", "GoogleKey",
            "FidoKey", "PKICert", "PKIGroupCert", "Fido2Key", "RkpDefaultKey", "RkpWidevineKey",
            "StrongBoxKey", "DPHDCPKey", "RkpAvfKey",
        )
        val prefix = Hosts.Engineer + ".security.KeyInstanceImpl\$"
        val options = names.map { checkNotNull(engineerLabelOption(prefix + it)) }
        assertEquals(Option.entries.filter { it.isKeyLabel }, options)
        assertNull(engineerLabelOption("other.host.KeyInstanceImpl\$RpmbKey"))
        assertNull(engineerLabelOption(prefix + "Unknown"))
        assertNull(engineerLabelOption(prefix + ""))
    }
}
