package com.mi.oruviax.scopes

import android.graphics.drawable.Drawable
import android.os.Bundle
import java.lang.reflect.Modifier

// Persisted names from ONextBox. A zero selection uses the ordinary built-in artwork.
internal val gameSkins = listOf("default", "gungod-comp", "gungod-snipe", "genshin-hutao",
    "genshin-xiangling", "genshin-keqing", "genshin-shenlilinghua", "naruto")

internal fun AppHost.gameOptions() {
    if (name != Hosts.Game) return
    group("game recommendation dialog", Option.GamePromotions) {
        val data = symbols.find("isDialogShow  return").single {
            it.className.startsWith("business.module.toolsrecommend.") &&
                it.returnTypeName == "void" && it.paramCount == 12
        }
        val show = reflect(data)
        val args = show.parameterTypes
        check((4..9).all { args[it] == TEXT })
        val index = when {
            args[11] == INT -> 10
            args[10] == Boolean::class.javaObjectType -> 11
            else -> error("Unrecognized recommendation callback")
        }
        val callback = args[index].getMethod("invoke", Any::class.java).apply { isAccessible = true }
        guarded(show, Option.GamePromotions) { call ->
            // Match the native no-show branch without invoking dismiss or confirmation actions.
            call.getArg(index)?.let { callback.invoke(it, false) }
            null
        }
        callers(data)
    }
    group("game recommendation cards", Option.GamePromotions) {
        val data = lookup("boolean", emptyList(), "isSupportShowGameCenterCard: isShowGameCenterCard = ")
        constant(reflect(data), Option.GamePromotions, false)
        callers(data)
    }
    group("game welfare notifications", Option.GamePromotions) {
        val data = symbols.find("checkAndSendWelfareNotification installGameList isNotEmpty").single {
            it.className.startsWith("business.notification.") && it.returnTypeName == "java.lang.Object" &&
                it.paramTypeNames.singleOrNull() in setOf("kotlin.coroutines.Continuation",
                    "kotlin.coroutines.jvm.internal.ContinuationImpl")
        }
        constant(reflect(data), Option.GamePromotions, gameUnit())
        callers(data)
    }
    group("game GT startup animation", Option.GameStartup) {
        val data = symbols.find("Creating startup animation").single {
            it.className.substringAfterLast('.').startsWith("StartupAnimationFeature") &&
                ((it.returnTypeName == "void" && it.paramTypeNames == listOf(TEXT.name, Drawable::class.java.name)) ||
                    (it.name == "invokeSuspend" && it.returnTypeName == "java.lang.Object" &&
                        it.paramTypeNames == listOf("java.lang.Object")))
        }
        constant(reflect(data), Option.GameStartup, if (data.returnTypeName == "void") null else gameUnit())
        callers(data)
    }
    group("game local skin", Option.GameSkins) {
        val legacy = type("com.coloros.gamespaceui.helper.d")?.declares("g", TEXT)
            ?.takeIf { type("business.gamedock.sort.AppDataProviderCommon") != null }
        val getter = legacy ?: run {
            // Games 11.3.3 split the selected artwork and the device default into two similar
            // getters. The selected artwork is the one reading both local skin preferences.
            val markers = arrayOf("OnePlus Ace Pro Genshin Impact Limited Edition", "genshin-hutao")
            val candidates = symbols.find(*markers).filter { it.paramCount == 0 && it.returnTypeName == TEXT.name }
            reflect(candidates.singleOrNull() ?: lookup(TEXT.name, emptyList(), *markers, "skin_switch", "skin_name"))
        }
        check(Modifier.isStatic(getter.modifiers))
        guarded(getter, Option.GameSkins) { gameSkins.getOrNull(prefs[Option.GameSkin])?.takeUnless { it == "default" }.orEmpty() }
        deoptimize(getter)
        if (legacy != null) {
            deopt(legacy.declaringClass.name, "r")
            deopt("business.GameSpaceApplication", "G")
            type("business.util.j0")?.declaredMethods?.forEach(::deoptimize)
        }
        bind("game skin callers") { callers(symbols.data(getter), 2) }
    }
    gameSidebar()
    gameMusic()
    gameTemperature()
    group("game root safety", Option.GameBlockRoot) { gameRootSafety() }
    group("game developer settings", Option.GameDeveloper) { gameDeveloper() }
}

internal fun gameSafetyStatus(blockRoot: Boolean, status: Int): Int =
    if (blockRoot && status == 1) 0 else status

private fun AppHost.gameRootSafety() {
    var hooked = 0
    // Legacy 10.x local root probes (3..5 static boolean() methods alongside "/system/app/Superuser.apk").
    bind("game local root probes") {
        val anchor = symbols.find("/system/app/Superuser.apk").singleOrNull {
            it.returnTypeName == "boolean" && it.paramCount == 0
        } ?: return@bind
        val owner = reflect(anchor).declaringClass
        val probes = owner.declaredMethods.filter {
            Modifier.isStatic(it.modifiers) && !it.isBridge && it.returnType == BOOL && it.parameterCount == 0
        }
        if (probes.size in 3..5) {
            probes.forEach { method ->
                constant(method, Option.GameBlockRoot, false)
                deoptimize(method)
                hooked++
            }
            owner.declaredMethods.forEach(::deoptimize)
            symbols.dex.findMethod {
                matcher { declaredClass = owner.name; returnType = "boolean"; paramTypes() }
            }.forEach { callers(it) }
        }
    }
    // UserCenter root check (present in both 10.x and 11.x).
    type("com.platform.usercenter.tools.device.UCDeviceInfoUtil")?.declares("isRoot", BOOL)?.let { isRoot ->
        constant(isRoot, Option.GameBlockRoot, false)
        deoptimize(isRoot)
        hooked++
    }
    // COSA CoolEx safety bundle (legacy exact COSASDKManager.getSupportCoolEx or 11.x obfuscated getter).
    val coolExData = symbols.find("getSupportCoolEx bundle = ").singleOrNull {
        it.returnTypeName == Bundle::class.java.name && it.paramCount == 0
    }
    val coolEx = type("com.oplus.cosa.COSASDKManager")?.declares("getSupportCoolEx", Bundle::class.java)
        ?: coolExData?.let(::reflect)
    if (coolEx != null) {
        guarded(coolEx, Option.GameBlockRoot) { call ->
            val result = call.proceed()
            if (result is Bundle && result.getInt("isSafe") == 1) {
                Bundle(result).apply { putInt("isSafe", 0) }
            } else {
                result
            }
        }
        deoptimize(coolEx)
        if (coolExData != null) callers(coolExData)
        else bind("game coolEx callers") { callers(symbols.data(coolEx)) }
        hooked++
    }
    // GameFilter safety status callbacks (both 10.x and 11.x).
    val callbacks = symbols.dex.findMethod {
        matcher { name = "safetyStatusChange"; returnType = "void"; paramTypes(TEXT.name, "int") }
    }.filter { it.className.startsWith("business.module.gamefilter.") }
    val seen = mutableSetOf<java.lang.reflect.Method>()
    for (data in callbacks) {
        val method = reflect(data)
        if (!seen.add(method)) continue
        guarded(method, Option.GameBlockRoot) { call ->
            val args = call.args.toTypedArray()
            args[1] = gameSafetyStatus(true, args[1] as Int)
            call.proceed(args)
        }
        deoptimize(method)
        callers(data)
        hooked++
    }
    for (fallback in listOf("business.module.gamefilter.GameFilterFeature", "business.module.gamefilter.global.GameGlobalFilterFeature")) {
        val method = type(fallback)?.declares("safetyStatusChange", UNIT, TEXT, INT) ?: continue
        if (!seen.add(method)) continue
        guarded(method, Option.GameBlockRoot) { call ->
            val args = call.args.toTypedArray()
            args[1] = gameSafetyStatus(true, args[1] as Int)
            call.proceed(args)
        }
        deoptimize(method)
        hooked++
    }
    check(hooked > 0)
}

// Coroutine hooks must return the game's own Unit singleton, including in minified builds.
private fun AppHost.gameUnit(): Any {
    val owner = symbols.find("kotlin.Unit").singleOrNull {
        it.name == "toString" && it.paramCount == 0 && it.returnTypeName == TEXT.name
    }?.let { reflect(it).declaringClass } ?: type("kotlin.q") ?: require("kotlin.Unit")
    return checkNotNull(owner.declaredFields.single { it.type == owner && Modifier.isStatic(it.modifiers) }
        .apply { isAccessible = true }.get(null))
}
