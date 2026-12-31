package com.mi.couiopen17

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SliderDragMotionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun nearGrabFollowsDirectlyEvenAcrossSubsequentLargeMoves() {
        rule.runOnUiThread {
            val motion = CouiOpen17SliderMotion(.5f)
            motion.move(.51f, 99, 1000f)
            assertEquals(.51f, motion.fraction, .0001f)
            motion.move(.883f, 99, 1000f)
            motion.updateModel(.88f)
            assertEquals(.883f, motion.fraction, .0001f)
            motion.release(.88f)
            assertEquals(.88f, motion.fraction, .0001f)
            motion.dispose()
        }
    }

    @Test fun distantGrabCanReleaseBeforeTheFirstFrameOrCatchUpAndFollow() {
        lateinit var motion: CouiOpen17SliderMotion
        rule.runOnUiThread {
            motion = CouiOpen17SliderMotion(.05f)
            motion.move(.73f, 99, 1000f)
            assertEquals(.05f, motion.fraction, .0001f)
            motion.release(.84f)
            assertEquals(.84f, motion.fraction, .0001f)
            motion.move(.52f, 99, 1000f)
            motion.move(.33f, 99, 1000f)
        }
        try {
            rule.waitUntil(3000) { motion.fraction == .33f }
            rule.runOnUiThread {
                motion.move(.713f, 99, 1000f)
                assertEquals(.713f, motion.fraction, .0001f)
                motion.release(null)
                motion.updateModel(.33f)
            }
            rule.waitUntil(3000) { motion.fraction == .33f }
        } finally {
            rule.runOnUiThread { motion.dispose() }
        }
    }
}
