package com.mi.oruviax.scopes

import org.junit.Assert.*
import org.junit.Test

class MobileNetworkOptionsTest {
    @Test fun masksNumericLabelsIncludingBidiFormattingButNotStatusText() {
        assertTrue(looksLikeSimNumber("\u202a+00 (123) 456-7890\u202c"))
        assertTrue(looksLikeSimNumber("123****5678"))
        assertFalse(looksLikeSimNumber(null))
        assertFalse(looksLikeSimNumber("5G"))
        assertFalse(looksLikeSimNumber("SIM 1 · 12345"))
        assertFalse(looksLikeSimNumber("310260 T-Mobile"))
    }
}
