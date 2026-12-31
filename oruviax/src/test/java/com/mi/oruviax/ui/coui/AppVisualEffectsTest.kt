package com.mi.oruviax.ui.coui

import com.mi.couiopen17.CouiOpen17Effects
import com.mi.oruviax.ui.coui.VisualEffectMode.FollowSystem
import com.mi.oruviax.ui.coui.VisualEffectMode.Off
import com.mi.oruviax.ui.coui.VisualEffectMode.On
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVisualEffectsTest {
    private val system = SystemVisualEffects(
        backgroundBlur = true, outline = true, animationBlur = true, powerSave = false,
    )

    private fun SystemVisualEffects.effects(
        blur: VisualEffectMode = FollowSystem,
        stroke: VisualEffectMode = FollowSystem,
        animation: VisualEffectMode = FollowSystem,
        theme: Boolean = true,
        level: Int? = 1,
        texture: Boolean = true,
    ) = resolve(
        mapOf(
            AppVisualEffect.BackgroundBlur to blur,
            AppVisualEffect.Outline to stroke,
            AppVisualEffect.AnimationBlur to animation,
        ),
        theme, level, texture,
    )

    @Test fun oxygen15MissingStrokeKeepsBlurAndTouchLightOnly() {
        val effects = system.copy(outline = null).effects()
        assertFalse(effects.outline || effects.caustic)
        assertTrue(effects.backgroundBlur && effects.spotlight && effects.animationBlur)
    }

    @Test fun strokeAndTouchLightAreIndependent() {
        val effects = system.copy(backgroundBlur = null).effects()
        assertFalse(effects.backgroundBlur || effects.spotlight)
        assertTrue(effects.outline && effects.caustic)
        val withoutTexture = system.effects(texture = false)
        assertTrue(withoutTexture.backgroundBlur && withoutTexture.outline)
        assertFalse(withoutTexture.caustic || withoutTexture.spotlight)
    }

    @Test fun explicitModesOverrideSwitchesWithoutChangingOtherEffects() {
        val missing = system.copy(backgroundBlur = null, outline = null, animationBlur = false)
        assertEquals(CouiOpen17Effects(false, false, false), missing.effects())
        assertEquals(CouiOpen17Effects(), missing.effects(blur = On, stroke = On, animation = On))
        assertEquals(CouiOpen17Effects(false, false, false), system.effects(Off, Off, Off))
        assertEquals(CouiOpen17Effects(animationBlur = false), system.effects(animation = Off))
        assertEquals(Off, readVisualEffectMode(AppVisualEffect.BackgroundBlur, null, legacyBlur = false))
        assertEquals(On, readVisualEffectMode(AppVisualEffect.BackgroundBlur, "On", legacyBlur = false))
    }

    @Test fun materialRestrictionsDoNotStopPageAnimation() {
        val animationOnly = CouiOpen17Effects(backgroundBlur = false, outline = false)
        assertEquals(animationOnly, system.copy(powerSave = true).effects(blur = On, stroke = On))
        assertEquals(animationOnly, system.effects(theme = false))
        for (level in listOf(0, 3, 4)) assertEquals(animationOnly, system.effects(level = level))
        for (level in listOf(null, -1, 1, 2)) assertEquals(CouiOpen17Effects(), system.effects(level = level))
    }

    @Test fun vendorFeatureParsingDistinguishesFalseFromUnavailable() {
        assertEquals(true, textureFeatureValue("boolean:true"))
        assertEquals(false, textureFeatureValue("int:0;boolean:False;string:x"))
        for (value in listOf(null, "", "int:0", "boolean", "boolean:", "boolean:bad")) {
            assertNull(textureFeatureValue(value))
        }
    }
}
