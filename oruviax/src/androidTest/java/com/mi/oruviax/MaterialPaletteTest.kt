package com.mi.oruviax

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mi.oruviax.ui.Accent
import com.mi.oruviax.ui.Appearance
import com.mi.oruviax.ui.LocalAppearance
import com.mi.oruviax.ui.UiStyle
import com.mi.oruviax.ui.material.ExpressiveKit
import com.mi.oruviax.ui.material.expressiveColors
import com.mi.uifoundation.ThemePalette
import com.mi.uifoundation.rememberSystemPaletteSeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MaterialPaletteTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun paletteChangesReachTheLiveThemeWithSystemAndManualSeeds() {
        val settings = mutableStateOf(Appearance(style = UiStyle.MD3E))
        val night = mutableStateOf(false)
        var observed = emptyList<Color>()
        var systemSeed = Color.Unspecified
        rule.runOnUiThread {
            rule.activity.setContent {
                val seed = rememberSystemPaletteSeed()
                CompositionLocalProvider(LocalAppearance provides settings.value) {
                    ExpressiveKit.Theme(night.value, Accent.Default) {
                        val roles = MaterialTheme.colorScheme
                        val palette = ExpressiveKit.palette
                        SideEffect {
                            systemSeed = seed
                            observed = listOf(palette.primary, palette.card, palette.secondary,
                                roles.secondary, roles.tertiary, roles.surfaceContainer, roles.primaryContainer)
                        }
                    }
                }
            }
        }
        for (dark in listOf(false, true)) for (dynamic in listOf(true, false)) {
            val manual = 0xFF00BCD4L
            val seed = if (dynamic) rule.runOnIdle { systemSeed } else Color(manual)
            val variants = ThemePalette.entries.associateWith { choice ->
                rule.runOnIdle {
                    night.value = dark
                    settings.value = settings.value.copy(materialDynamic = dynamic, materialSeed = manual,
                        materialPalette2026 = choice)
                }
                val colors = rule.runOnIdle { observed }
                val expected = expressiveColors(seed, dark, 2026, choice)
                assertEquals("$dark $dynamic $choice", listOf(expected.primary, expected.surfaceBright,
                    expected.onSurfaceVariant, expected.secondary, expected.tertiary,
                    expected.surfaceContainer, expected.primaryContainer), colors)
                colors
            }
            assertNotEquals(variants[ThemePalette.Monochrome], variants[ThemePalette.Vibrant])
            // Some families share primary. The three displayed swatches must still distinguish them.
            if (!dynamic) assertEquals(ThemePalette.entries.size,
                variants.values.map { listOf(it[0], it[3], it[4]) }.distinct().size)
        }
    }
}
