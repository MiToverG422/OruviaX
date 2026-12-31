package com.mi.oruviax

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mi.oruviax.launcher.layout.LayoutSymbols
import com.mi.oruviax.scopes.Hosts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Read-only checks of the actual DEX files on the ColorOS 17.0.2.301 fixture. */
@RunWith(AndroidJUnit4::class)
class WaveBindingsTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun sample(pkg: String, version: String, verify: LayoutSymbols.() -> Unit) {
        val info = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
        assumeTrue("$pkg $version fixture missing", info?.versionName == version)
        LayoutSymbols(context.classLoader, checkNotNull(info?.applicationInfo).sourceDir).use { it.verify() }
    }

    private fun LayoutSymbols.expect(owner: String, method: String, result: String, vararg params: String) {
        val matches = dex.findMethod {
            matcher { declaredClass = owner; name = method; returnType = result; paramTypes(params.toList()) }
        }
        assertEquals("$owner.$method", 1, matches.size)
    }

    @Test fun gameSkin() = sample(Hosts.Game, "11.3.3") {
        val markers = arrayOf("OnePlus Ace Pro Genshin Impact Limited Edition", "genshin-hutao")
        val candidates = find(*markers).filter { it.paramCount == 0 && it.returnTypeName == "java.lang.String" }
        assertTrue(candidates.size >= 2)
        val getter = find(*markers, "skin_switch", "skin_name").single {
            it.paramCount == 0 && it.returnTypeName == "java.lang.String"
        }
        assertTrue(candidates.any { it.descriptor == getter.descriptor })
    }

    @Test fun mobile() = sample(Hosts.Telephony, "17.13.0") {
        for (page in listOf("OPSimInfoActivity", "OplusSimInfoActivity")) {
            val owner = "com.android.simsettings.activity.$page\$a"
            for (name in listOf("u", "K", "L", "s", "a")) expect(owner, name, "void", "int", "boolean")
            for (name in listOf("C", "g", "p")) expect(owner, name, "void", "int", "java.lang.String", "boolean")
        }
        expect("st2", "onBindViewHolder", "void", "androidx.recyclerview.widget.d0", "int")
        expect("com.coui.appcompat.preference.COUIPreference", "i", "void", "java.lang.CharSequence")
    }

    @Test fun permission() = sample(Hosts.Permission, "17.02.002") {
        expect("com.oplusos.securitypermission.permission.ui.AppStartConfirmDialogActivity",
            "onCreate", "void", "android.os.Bundle")
    }

    @Test fun controller() = sample(Hosts.Controller, "17.00.002") {
        expect("ka.a", "f", "boolean")
    }

    @Test fun engineer() = sample(Hosts.Engineer, "17.0.0") {
        expect("com.oplus.engineermode.entrance.EngineerFragmentCompat",
            "removeUnnecessaryPreference", "void", "java.lang.String")
    }

    @Test fun wallpaper() = sample(Hosts.Wallpapers, "17.05.0013") {
        expect("com.oplus.wallpapers.rely.utils.AppFeatureUtil", "q0", "boolean")
    }

    @Test fun pictorial() = sample(Hosts.Pictorial, "40.10.21.1") {
        val bitmap = "android.graphics.Bitmap"
        expect("com.heytap.pictorial.utils.n0", "k", bitmap, "android.content.Context",
            bitmap, "java.lang.String", "int", "int", "int", "int", "int")
    }

    @Test fun quickApp() = sample(Hosts.QuickApp, "11.3.2") {
        expect("com.nearme.instant.platform.dispatch.activity.HapDispatcherActivity",
            "onCreate", "void", "android.os.Bundle")
    }

    @Test fun translation() = sample(Hosts.Translation, "17.4.2") {
        val mapping = find(" can not find version list").single { it.className.startsWith("com.coloros.translate.screen.") }
        assertEquals("invokeSuspend", mapping.name)
        assertTrue("specific_class" in mapping.usingStrings)
        assertTrue(mapping.invokes.any { it.name == "requestSpecificViewExtract" })
    }

    @Test fun filePicker() = sample(Hosts.FileManager, "17.17.0") {
        val card = find("PickerSecureAccessHelper", "shouldShowCard=", "PickerSecureAccessCardView")
            .single { it.returnTypeName == "void" && it.paramCount == 3 }
        assertEquals("kl1", card.className)
        assertEquals("e", card.name)
    }

    @Test fun framework() {
        assumeTrue(Build.MODEL == "PYB110" && Build.DISPLAY.contains("17.0.2.301"))
        LayoutSymbols(context.classLoader, "/system/framework/services.jar").use {
            val wm = "com.android.server.wm.WindowManagerService"
            it.expect(wm, "systemReady", "void")
            it.expect(wm, "getInitialDisplayDensity", "int", "int")
            it.expect(wm, "getBaseDisplayDensity", "int", "int")
            it.expect(wm, "setForcedDisplayDensityForUser", "void", "int", "int", "int")
            it.expect(wm, "clearForcedDisplayDensityForUser", "void", "int", "int")
        }
        LayoutSymbols(context.classLoader, "/system/framework/oplus-services.jar").use {
            val controller = "com.android.server.am.OplusActivityStartController"
            it.expect(controller, "init", "void", "android.content.Context")
            it.expect(controller, "onUserRemoved", "void", "int")
        }
    }
}
