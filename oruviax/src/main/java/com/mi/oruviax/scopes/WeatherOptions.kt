package com.mi.oruviax.scopes

import android.app.Activity
import android.content.Context
import com.mi.oruviax.launcher.icons.methodsNamed
import java.lang.reflect.Modifier

private const val WEATHER = "com.oplus.weather."
private const val FEATURES = WEATHER + "utils.AppFeatureUtils"
private const val CONFIG = WEATHER + "uiconfig.UIConfigManager"

internal fun AppHost.weatherOptions() {
    fun flag(owner: String, getter: String, option: Option, value: Boolean) {
        group("weather $getter of $owner", option) {
            val target = type(owner)?.methodsNamed(getter).orEmpty().filter {
                it.returnType == BOOL && (it.parameterCount == 0 ||
                    it.parameterTypes.contentEquals(arrayOf(Context::class.java)))
            }
            check(target.isNotEmpty())
            target.forEach { constant(it, option, value) }
        }
    }
    val ads = Option.WeatherAds
    for (getter in listOf("isSupportOplusAd", "isShowNoticeAd")) flag(FEATURES, getter, ads, false)
    flag(WEATHER + "utils.ObjectConstructInjector", "isSupportOplusAd", ads, false)
    for (getter in listOf("getHotRecommendSwitch", "getWonderfulRecommendSwitch", "getWeatherHotListSwitch"))
        flag(CONFIG, getter, ads, false)
    flag(WEATHER + "ad.OperationsCardAdManager", "canRequestAds", ads, false)
    group("weather campaigns", ads) {
        val manager = WEATHER + "ad.OperationsCardAdManager"
        val get = exact(manager, "getOperationsCardAd", List::class.java)
        guarded(get, ads) { arrayListOf<Any>() }
        type(WEATHER + "ad.OPPOFeedAdManager")?.declares("canRequestAds", BOOL, TEXT)
            ?.let { constant(it, ads, false) }
        deopt(manager, "requestAdIfNeed")
    }
    group("weather opening", ads) {
        val manager = require(WEATHER + "ad.splash.SplashAdManager")
        val show = manager.methodsNamed("createSplashView").single {
            it.returnType == UNIT && it.parameterCount == 2 &&
                Activity::class.java.isAssignableFrom(it.parameterTypes[0])
        }
        // Function0 is renamed in 17.15.10. Resolve its interface from the
        // host signature so an ad-free launch still finishes exactly once.
        val callback = show.parameterTypes.last().methods.single {
            it.name == "invoke" && it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) && !it.isBridge
        }.apply { isAccessible = true }
        guarded(show, ads) { call ->
            val listener = call.getArg(1) ?: return@guarded call.proceed()
            callback.invoke(listener)
            null
        }
        deopt(WEATHER + "main.view.WeatherMainActivity", "loadExportSplashAd")
    }
    flag(FEATURES, "getNoOutLinkFeature", Option.WeatherBrowser, true)
    group("weather external links", Option.WeatherBrowser) {
        val browsers = require(WEATHER + "utils.LocalUtils").methodsNamed("jumpToBrowser").filter {
            it.returnType == UNIT && it.parameterTypes.firstOrNull() == Context::class.java &&
                TEXT in it.parameterTypes
        }
        check(browsers.isNotEmpty())
        browsers.forEach { constant(it, Option.WeatherBrowser, null) }
    }
    group("weather 15 day config", Option.WeatherDays) {
        constant(exact(CONFIG, "getLocalDay15ExpandConfig", BOOL), Option.WeatherDays, true)
        // The caller still validates the response length and device layout.
        deopt(CONFIG, "isAllow15DayExpand")
    }
    group("weather video card", Option.WeatherVideo) {
        val creator = require(WEATHER + "main.view.itemview.CctvWeatherForecastItemCreator")
        val create = creator.methodsNamed("create").single {
            it.parameterTypes.firstOrNull() == Context::class.java && !it.returnType.isPrimitive &&
                it.returnType.name.startsWith(WEATHER + "main.")
        }
        constant(create, Option.WeatherVideo, null)
        creator.declaredMethods.filter { it.name == "create" && it.isBridge }.forEach(::deoptimize)
    }
}
