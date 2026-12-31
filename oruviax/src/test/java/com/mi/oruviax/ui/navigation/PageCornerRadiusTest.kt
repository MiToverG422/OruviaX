package com.mi.oruviax.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageCornerRadiusTest {
    @Test fun rotationAndMissingCornersDoNotRequireManufacturerResources() {
        assertEquals(84, pageCornerRadiusPx(false, 100, 84, 0, 100))
        assertEquals(84, pageCornerRadiusPx(false, 0, 100, 100, 84))
        assertNull(pageCornerRadiusPx(false, 0, 0, 0, 0))
    }

    @Test fun aWindowedPageNeverFallsBackToTheFullscreenLauncherRadius() {
        assertEquals(0, pageCornerRadiusPx(true, 106, 106, 106, 106))
        assertEquals(0, pageCornerRadiusPx(true, 0, 0, 0, 0))
    }
}
