package com.mi.oruviax.systemui

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.systemui.MonetSettings.Palette
import com.mi.oruviax.systemui.MonetSettings.Spec
import dalvik.system.PathClassLoader
import java.io.File
import java.util.Optional
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MonetSystemUiTest {
    private val loader by lazy {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getApplicationInfo("com.android.systemui",
            PackageManager.ApplicationInfoFlags.of(PackageManager.GET_SHARED_LIBRARY_FILES.toLong()))
        val paths = listOf(info.sourceDir) + info.splitSourceDirs.orEmpty() + info.sharedLibraryFiles.orEmpty()
        PathClassLoader(paths.joinToString(File.pathSeparator), ClassLoader.getSystemClassLoader())
    }

    @Test fun systemUiAcceptsEachFrameworkStyle() {
        val controller = loader.loadClass("com.android.systemui.theme.ThemeOverlayController")
        assertEquals(Integer.TYPE, controller.getDeclaredMethod("fetchThemeStyleFromSetting").returnType)
        val styles = MonetStyles(loader)
        val ids = Palette.entries.map { checkNotNull(styles[it]) { it.name } }
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(0, styles[Palette.SPRITZ])
        assertEquals(1, styles[Palette.TONAL_SPOT])
    }

    @Test fun forcedSpecRetainsTheSelectedPalettesInLightAndDarkSchemes() {
        val styles = MonetStyles(loader)
        val colors = loader.loadClass("com.android.systemui.monet.ColorScheme")
        val createStyle = colors.getConstructor(Integer.TYPE, Boolean::class.javaPrimitiveType,
            Integer.TYPE, Double::class.javaPrimitiveType)
        val material = colors.getMethod("getMaterialScheme")
        val scheme = loader.loadClass(MonetSchemeBinding.SCHEME)
        val constructor = scheme.declaredConstructors.single(MonetSchemeBinding::matches)
        val binding = MonetSchemeBinding(constructor)
        val fields = listOf("sourceColorHctList", "variant", "isDark", "contrastLevel", "platform", "specVersion",
            "primaryPalette", "secondaryPalette", "tertiaryPalette", "neutralPalette", "neutralVariantPalette",
            "errorPalette").map { scheme.getField(it) }
        val roles = listOf("getPrimary", "getPrimaryContainer", "getSurface", "getOnSurface",
            "getOnPrimaryContainer", "getTertiaryContainer", "getSurfaceContainer").map { scheme.getMethod(it) }
        for (dark in listOf(false, true)) {
            val results = mutableMapOf<Palette, List<Int>>()
            for (palette in Palette.entries) {
                val style = checkNotNull(styles[palette]) { palette.name }
                val native = material.invoke(createStyle.newInstance(0xff3467b9.toInt(), dark, style, 0.0))
                val source = fields.map { it.get(native) }.toMutableList()
                source[11] = Optional.of(source[11]!!)
                for (spec in Spec.entries) {
                    val args = binding.arguments(spec, source) ?: source.toTypedArray()
                    val result = constructor.newInstance(*args)
                    val label = "$palette/$spec dark=$dark"
                    assertEquals(label, spec.name, (fields[5].get(result) as Enum<*>).name)
                    for (index in 6..11) assertSame(label, fields[index].get(native), fields[index].get(result))
                    val argb = roles.map { it.invoke(result) as Int }
                    assertTrue(label, argb.all { it ushr 24 == 255 })
                    if (spec == Spec.SPEC_2026) results[palette] = argb
                }
            }
            assertNotEquals(results[Palette.CMF], results[Palette.TONAL_SPOT])
            assertNotEquals(results[Palette.CMF], results[Palette.MONOCHROMATIC])
        }
    }
}
