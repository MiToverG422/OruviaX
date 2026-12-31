package com.mi.couiopen17

import org.junit.Assert.assertEquals
import org.junit.Test

class AppBarBlurKernelTest {
    @Test fun nativeFloatConversionPreservesTheLastPair() {
        assertEquals(30f, AppBarBlurKernel.RadiusPx, 0f)
        assertEquals(16, AppBarBlurKernel.taps(AppBarBlurKernel.RadiusPx))
        assertEquals(0, AppBarBlurKernel.taps(0f))
    }

    @Test fun onlyTheVisibleBackdropContributesToTheBlurRadius() {
        assertEquals(AppBarBlurBounds(0, 374), AppBarBlurKernel.crop(-406f, 780, 2772))
        assertEquals(AppBarBlurBounds(0, 325), AppBarBlurKernel.crop(0f, 325, 2772))
        assertEquals(AppBarBlurBounds(0, 466), AppBarBlurKernel.crop(-265f, 731, 2772))
    }

    @Test fun fractionalAndOffscreenTransitionsStayWithinTheSource() {
        assertEquals(AppBarBlurBounds(0, 375), AppBarBlurKernel.crop(-405.8f, 780, 2772))
        assertEquals(AppBarBlurBounds(20, 326), AppBarBlurKernel.crop(20.5f, 325, 2772))
        assertEquals(AppBarBlurBounds(2601, 171), AppBarBlurKernel.crop(2601.7f, 325, 2772))
        assertEquals(0, AppBarBlurKernel.crop(-800f, 780, 2772).height)
        assertEquals(0, AppBarBlurKernel.crop(3000f, 325, 2772).height)
    }
}
