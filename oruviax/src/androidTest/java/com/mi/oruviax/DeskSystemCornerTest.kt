package com.mi.oruviax

import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeskSystemCornerTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val prefs = "feature_desk_corner_test"

    @After fun cleanup() {
        rule.activity.deleteSharedPreferences(prefs)
    }

    @Test fun launcherReadAndLocalOverride() {
        val resolver = rule.activity.contentResolver
        val expected = readDeskSystemLayout(resolver)
        val font = runCatching { Settings.System.getString(resolver, "customize_uxicon_font") }
        val columns = runCatching { Settings.System.getString(resolver, "layout_cellcount_x") }
        val size = runCatching { Settings.Secure.getString(resolver, "layout_icon_size") }
        Log.i("DeskSystemCorner", "app layout=$expected font=$font columns=$columns size=$size")
        assertEquals(deskSystemCorner(readDeskUxConfig(resolver)), expected.corner)
        columns.getOrNull()?.toIntOrNull()?.takeIf { it in 3..5 }?.let { assertEquals(it, expected.columns) }
        rule.activity.deleteSharedPreferences(prefs)
        val storage = DeskStorage(rule.activity, prefs)
        var displayed: DeskStyle? = null
        rule.runOnUiThread {
            rule.activity.setContent {
                val resolved = storage.effectiveStyle(rememberDeskSystemLayout())
                SideEffect { displayed = resolved }
            }
        }
        val custom = expected.copy(corner = (expected.corner + 1) % 3)
        rule.runOnIdle {
            assertEquals(expected, displayed)
            storage.changeFollowSystem(false)
            storage.changeStyle(custom)
        }
        rule.runOnIdle {
            assertEquals(custom, displayed)
            storage.changeFollowSystem(true)
        }
        rule.runOnIdle { assertEquals(expected, displayed) }
        val restored = DeskStorage(rule.activity, prefs)
        assertTrue(restored.followSystem)
        restored.changeFollowSystem(false)
        assertEquals(custom, restored.effectiveStyle(expected))
    }

    @Test fun oldCustomValuesBecomeManualAndGlowAloneKeepsFollowing() {
        val context = rule.activity
        fun loadLegacy(raw: String): DeskStorage {
            val old = context.getSharedPreferences(prefs, Context.MODE_PRIVATE)
            old.edit().clear().putString("style", raw).apply()
            return DeskStorage(context, prefs)
        }
        val custom = loadLegacy("""{"columns":5,"folderLight":false,"iconGlow":false}""")
        assertFalse(custom.followSystem)
        assertEquals(DeskStyle(columns = 5, corner = 0, folderLight = false, iconGlow = false), custom.style)
        assertEquals(custom.style, DeskStorage(context, prefs).effectiveStyle(DeskStyle(corner = 2)))
        for (i in 0..2) {
            val explicit = loadLegacy("""{"corner":$i}""")
            assertFalse(explicit.followSystem)
            assertEquals(i, explicit.style.corner)
        }
        val glow = loadLegacy("""{"iconGlow":false}""")
        assertTrue(glow.followSystem)
        assertEquals(DeskStyle(corner = 2, iconGlow = false), glow.effectiveStyle(DeskStyle(corner = 2)))
        assertTrue(loadLegacy("{}").followSystem)
    }
}
