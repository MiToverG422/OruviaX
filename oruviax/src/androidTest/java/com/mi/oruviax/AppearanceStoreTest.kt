package com.mi.oruviax

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.couiopen17.CouiOpen17AccentPreset
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.AppearanceStore
import com.mi.oruviax.ui.Mode
import com.mi.oruviax.ui.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceStoreTest {
    @Test fun featureBackgroundKeepsItsLegacyCouiValueAcrossStyleChanges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test_feature_background"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            val store = AppearanceStore(prefs)
            for (old in listOf(null, true, false)) {
                prefs.edit {
                    clear()
                    if (old != null) putBoolean("flowBackground", old)
                }
                for (other in listOf(UiStyle.ORUVIA, UiStyle.MD3E)) {
                    val otherStyle = store.read(other)
                    assertFalse(otherStyle.showsFeatureBackground)
                    store.save(otherStyle.copy(flowBackground = old != true))
                    assertFalse(store.read().showsFeatureBackground)
                    assertEquals(old, prefs.all["flowBackground"])
                }
                val coui = store.read(UiStyle.COUI)
                assertEquals(old ?: true, coui.showsFeatureBackground)
                store.save(coui.copy(flowBackground = !coui.showsFeatureBackground))
                assertEquals(!coui.showsFeatureBackground, store.read().showsFeatureBackground)
            }
        } finally {
            prefs.edit(commit = true) { clear() }
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun oruviaKeepsOnlySignalRedWithoutRewritingCoui() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "oruvia_palette_test"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            prefs.edit(commit = true) { clear() }
            val store = AppearanceStore(prefs)
            val coui = store.read(UiStyle.COUI).copy(mode = Mode.Dark, couiMonet = true, couiSpec = 2,
                couiKeyColor = 0xff00aaaa.toInt(), couiAccent = CouiOpen17AccentPreset.Green)
            store.save(coui)
            prefs.edit {
                putString("ORUVIA.accent", Accent.Mint.name)
                putString("ORUVIA.couiAccent", CouiOpen17AccentPreset.Blue.name)
                putBoolean("ORUVIA.couiMonet", true)
                putInt("ORUVIA.couiKeyColor", 0xff3482ff.toInt())
            }
            val oruvia = store.read(UiStyle.ORUVIA)
            assertEquals(Accent.Default, oruvia.accent)
            assertEquals(null, oruvia.couiKeyColor)
            assertEquals(CouiOpen17AccentPreset.Red, oruvia.couiAccent)
            assertFalse(oruvia.couiMonet)
            val light = oruvia.copy(mode = Mode.Light)
            assertEquals(light, oruvia.withMode(Mode.Light.ordinal + Mode.entries.size))
            store.save(light.copy(couiAccent = CouiOpen17AccentPreset.Blue, couiMonet = true))
            assertEquals(light, store.read())
            assertEquals(coui, store.read(UiStyle.COUI))
            store.save(coui)
            assertEquals(light, store.read(UiStyle.ORUVIA))
        } finally {
            // Drain queued apply() writes before deleting this test-only file.
            prefs.edit(commit = true) { clear() }
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun classicIsTheDefaultAndBothStylesRememberTheChosenCard() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "home_card_migration_test"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            val store = AppearanceStore(prefs)
            for (oldChoice in listOf(null, false, true)) {
                prefs.edit {
                    clear()
                    if (oldChoice != null) {
                        putBoolean("homeDeviceCard", oldChoice)
                        putString("COUI.mode", Mode.Dark.name)
                    }
                }
                val initial = store.read(UiStyle.COUI)
                assertTrue(initial.homeClassicCard)
                assertTrue(store.read(UiStyle.MD3E).homeClassicCard)
                store.save(initial.copy(homeClassicCard = false))
                assertFalse(prefs.contains("homeDeviceCard"))
                assertFalse(store.read(UiStyle.MD3E).homeClassicCard)
                store.save(store.read(UiStyle.MD3E).copy(homeClassicCard = true))
                assertTrue(store.read(UiStyle.COUI).homeClassicCard)
                assertEquals(if (oldChoice == null) Mode.System else Mode.Dark, store.read(UiStyle.COUI).mode)
            }
        } finally {
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun obsoleteCouiVariantFlagDoesNotChangeStyleOrOverwritePersonalization() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "appearance_variant_migration_test"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            prefs.edit {
                clear()
                putString("style", UiStyle.COUI.name)
                putBoolean("coui16", true)
                putString("COUI.mode", Mode.Dark.name)
                putString("COUI.accent", Accent.Violet.name)
                putBoolean("COUI.hideLabels", true)
                putBoolean("classicIcon", true)
                putBoolean("app_coloros17_smoother_card_corners", true)
                putString("MD3E.mode", Mode.Light.name)
            }
            val store = AppearanceStore(prefs)
            val restored = store.read()
            assertEquals(UiStyle.COUI, restored.style)
            assertEquals(Mode.Dark, restored.mode)
            assertEquals(Accent.Violet, restored.accent)
            assertTrue(restored.hideLabels && restored.classicIcon && restored.smoother)
            store.save(store.read(UiStyle.MD3E))
            assertEquals(Mode.Light, store.read().mode)
            assertEquals(restored, store.read(UiStyle.COUI))
        } finally {
            context.deleteSharedPreferences(name)
        }
    }

    @Test fun removedStyleReturnsToCouiWithoutLeakingItsLegacySettings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "appearance_migration_test"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            prefs.edit {
                clear()
                putString("style", "RemovedStyle")
                putString("mode", Mode.Dark.name)
                putBoolean("hideLabels", true)
                putString("COUI.accent", Accent.Violet.name)
                putString("MD3E.mode", Mode.Light.name)
            }
            val store = AppearanceStore(prefs)
            val restored = store.read()
            assertEquals(UiStyle.COUI, restored.style)
            assertEquals(Mode.System, restored.mode)
            assertFalse(restored.hideLabels)
            assertEquals(Accent.Violet, restored.accent)
            store.save(restored)
            assertEquals(UiStyle.COUI.name, prefs.getString("style", null))
            assertEquals(restored, store.read())
            assertEquals(Mode.Light, store.read(UiStyle.MD3E).mode)
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}
