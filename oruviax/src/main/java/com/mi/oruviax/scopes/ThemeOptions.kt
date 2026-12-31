package com.mi.oruviax.scopes

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Process
import android.util.Log
import android.view.View
import android.widget.ImageView
import com.mi.oruviax.launcher.icons.*
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

private const val CARDS = "com.oppo.cdo.card.theme.dto."
private const val SPACE = "com.nearme.themespace."

internal fun AppHost.installNightTheme() {
    val owner = require("android.content.res.OplusBaseFile")
    val reject = checkNotNull(owner.declares("rejectTheme", BOOL, require("android.content.res.IResourcesImplExt"), TEXT))
    val default = checkNotNull(require("com.oplus.theme.OplusThirdPartUtil").declares("getDefaultTheme", BOOL, INT))
    check(Modifier.isStatic(default.modifiers))
    val uid = Process.myUid() / 100000
    around(reject) { call ->
        val native = call.proceed()
        if (native == true && enabled(Option.Night) && runCatching { default.invoke(null, uid) == false }
                .getOrDefault(false)) false else native
    }
    type("android.content.res.OplusThemeResources")?.method("checkUpdate")?.let(::deoptimize)
}

private val adNames = setOf("ad.AdCardDto", "ad.template.TemplateAdCardDTO", "SearchBannerAdCardDto", "GoodsAdCardDto")
private val cardLists = mapOf(
    "getCards" to listOf("page.HomePageDto", "page.ViewLayerWrapDto", "AssembleCardDto", "RichMultiCardDto"),
    "getTabs" to listOf("MultiTabCardDto", "MultiTabCardDtoV2"),
    "getRankCards" to listOf("RankListCardDto"),
    "getTopicList" to listOf("TopicListCardDto", "TopicListV2CardDto"),
    "getItems" to listOf("TabItemCardDto", "TabItemCardDtoV2")
)

internal fun AppHost.themeAds() {
    val ads = adNames.mapNotNull { type(CARDS + it) }
    if (ads.isNotEmpty()) for ((getter, containers) in cardLists) for (container in containers) {
        bind("theme cards $container") {
            val read = type(CARDS + container)?.method(getter) ?: return@bind
            if (read.returnType != List::class.java) return@bind
            around(read) { call ->
                val items = call.proceed()
                if (!enabled(Option.Ads) || items !is List<*>) return@around items
                items.withoutThemeAds { card -> ads.any { it.isInstance(card) } }
            }
        }
    }
    fun field(owner: String, getter: String, replacement: Any?) {
        val read = type(CARDS + owner)?.method(getter) ?: return
        if (replacement == null && read.returnType.isPrimitive) return
        if (replacement is Boolean && read.returnType != BOOL || replacement is Int && read.returnType != INT) return
        around(read) { if (enabled(Option.Ads)) replacement else it.proceed() }
    }
    field("page.HomePageDto", "getAdBanner", null)
    field("SplashDto", "getAdData", null)
    field("SplashDto", "getShowTime", 0)
    field("SplashDto", "getIsSkip", true)
    bind("store splash") { splash() }
    bind("store waterfall ads") { waterfallAds() }
    bind("store floating banner") { floatingBanner() }
    bind("store campaign icon") { campaignIcon() }
    bind("store detail corner") {
        val factory = type("gu.b") ?: return@bind
        val view = require(SPACE + "ui.ad.DetailCommonOperateView")
        val create = factory.declares("d", view, Context::class.java, require(CARDS + "CardDto")) ?: return@bind
        val targets = listOfNotNull(
            type(CARDS + "v1.RichImageCardDto")?.let { DetailPromotion.corner(it) },
            type(CARDS + "PhotoPrintCardDto")?.let { DetailPromotion.merchandise(it) })
        if (targets.isEmpty()) return@bind
        filterDetailPromotion(create, 1, targets)
        deopt(SPACE + "observer.OperateViewObserver", "p")
    }
    bind("store detail bar") {
        val mapper = type("nu.a") ?: return@bind
        val data = require("com.oppo.cdo.theme.domain.dto.response.HorizontalDto")
        val convert = mapper.declares("e", require("mu.a"), data) ?: return@bind
        filterDetailPromotion(convert, 0, listOf(DetailPromotion.bar(data)))
        deopt("ep.b", "a")
        deopt(SPACE + "fragments.m0", "z3")
    }
    bind("home marketing panel") {
        val activity = require("androidx.fragment.app.FragmentActivity")
        for ((owner, showName, finishName) in listOf(Triple("v8", "I1", "G1"), Triple("i7", "C1", "A1"))) {
            val panel = type(SPACE + "fragments." + owner) ?: continue
            val show = panel.declares(showName, UNIT, activity, TEXT, TEXT) ?: continue
            val done = panel.declares(finishName, UNIT, Activity::class.java) ?: continue
            if (!Modifier.isStatic(done.modifiers) || !Modifier.isStatic(show.modifiers)) continue
            around(show) { call ->
                if (enabled(Option.Ads) && runCatching { done.invoke(null, call.getArg(0)) }.isSuccess)
                    null else call.proceed()
            }
            deoptimize(show)
        }
    }
    bind("promotion popup") {
        val popup = require("com.oppo.cdo.theme.domain.dto.response.PromotionPopupDto")
        for (owner in listOf("uo.a\$c", "lo.a\$c", "xq.a\$c")) {
            val show = type(owner)?.declares("b", UNIT, popup) ?: continue
            around(show) { call ->
                if (enabled(Option.Ads)) call.proceed(arrayOfNulls<Any>(1)) else call.proceed()
            }
        }
    }
}

// The detail split accepts null from both the corner view factory and the
// horizontal model converter. Skip construction before animations and clicks
// are registered, including the transition from a download card to a mini bar.
private fun AppHost.filterDetailPromotion(method: Method, index: Int, promotions: List<DetailPromotion>) {
    check(!Modifier.isStatic(method.modifiers))
    val reported = ConcurrentHashMap.newKeySet<Int>()
    around(method) { call ->
        if (!enabled(Option.Ads)) return@around call.proceed()
        val item = call.getArg(index)
        val code = promotions.firstNotNullOfOrNull { it.matchCode(item) } ?: return@around call.proceed()
        if (reported.add(code)) Log.i("OruviaX-Theme", "Filtered detail promotion code=$code")
        null
    }
    check(installed(method))
}

// Filter before the split assigns positions. Hiding a bound download button
// would leave an empty, clickable tile and could affect its recycled views.
private fun AppHost.waterfallAds() {
    val feed = type(CARDS + "WaterfallCardDtoV2") ?: return
    val contents = feed.declares("getContents", List::class.java) ?: return
    val code = feed.method("getCode")?.takeIf { it.returnType == INT } ?: return
    val filter = WaterfallAds(type(CARDS + "item.CardItemDto") ?: return,
        type(CARDS + "AppCardDto"), type(CARDS + "ImageCardDto"), type(CARDS + "ad.AdCardDto"))
    val reported = AtomicBoolean()
    around(contents) { call ->
        val rows = call.proceed()
        if (!enabled(Option.Ads) || rows !is List<*> || rows.isEmpty()) return@around rows
        // The ring list uses a different splitter and does not assign these ad types.
        if (code.invoke(call.thisObject) == 1098) return@around rows
        val result = rows.withoutThemeAds(filter::matches)
        if (result !== rows && reported.compareAndSet(false, true))
            Log.i("OruviaX-Theme", "Filtered waterfall advertising cards")
        result
    }
    check(installed(contents))
    type("gg.t0")?.declaredMethods?.filter { method ->
        method.returnType == BOOL && method.parameterTypes.getOrNull(2)?.name == CARDS + "CardDto"
    }?.forEach(::deoptimize)
}

// HomeFloatBanner is loaded separately from the card feed. Image completion,
// scroll idle and PathCardsFragment all converge on the same show animation.
private fun AppHost.floatingBanner() {
    val view = type(SPACE + "ui.FloatLayoutView") ?: return
    if (!View::class.java.isAssignableFrom(view)) return
    val show = floatingBannerMethod(view, ImageView::class.java) ?: return
    around(show) { call ->
        val banner = call.thisObject as? View
        if (banner == null || !enabled(Option.Ads)) return@around call.proceed()
        banner.clearAnimation()
        banner.visibility = View.GONE
        null
    }
    check(installed(show))
    view.declares("n", UNIT)?.let(::deoptimize)
    type(SPACE + "fragments.PathCardsFragment")?.declares("H7", UNIT)?.let(::deoptimize)
    type(SPACE + "fragments.oa")?.declares("h6", UNIT)?.let(::deoptimize)
}

// Use the store's empty campaign state so TitleBarView can reclaim the space
// beside search. The task centre, search suggestions and tab strip are separate.
private fun AppHost.campaignIcon() {
    val view = type(SPACE + "ui.action_space_entrance.ActionSpaceIconView") ?: return
    val info = type("com.oppo.cdo.theme.domain.dto.response.InteractiveInfoDto") ?: return
    val setData = view.declares("setData", UNIT, info) ?: return
    if (Modifier.isStatic(setData.modifiers) || !View::class.java.isAssignableFrom(view)) return
    around(setData) { call ->
        if (enabled(Option.Ads)) call.proceed(arrayOfNulls<Any>(1)) else call.proceed()
    }
    check(installed(setData))
    view.declaredMethods.filter { Modifier.isStatic(it.modifiers) &&
        it.parameterTypes.contentEquals(arrayOf(view, info)) }.forEach(::deoptimize)
}

private fun AppHost.splash() {
    val fragment = require("androidx.fragment.app.FragmentActivity")
    val dto = require(CARDS + "SplashDto")
    for ((alias, requestName, callback) in listOf(Triple("v", "b", "r"), Triple("l", "a", "h"))) {
        val manager = type(SPACE + "ad." + alias) ?: continue
        val request = manager.declares(requestName, UNIT, fragment, INT, BOOL) ?: continue
        val handler = manager.onlyField(Handler::class.java)
        val client = manager.onlyField(require(SPACE + "ad." + callback))
        val emptyName = if (alias == "v") "R" else if (manager.declares("J", UNIT, dto) != null) "J" else "I"
        val finish = checkNotNull(manager.declares(emptyName, UNIT, dto))
        val showName = if (alias == "v") "Q" else if (emptyName == "J") "I" else "H"
        val show = checkNotNull(manager.declares(showName, UNIT, dto))
        check(listOf(request, show, finish).none { Modifier.isStatic(it.modifiers) })

        // The outer method can display a cached SDK ad before reaching the local-ad branch.
        // Complete on the host handler so both paths keep their normal lifecycle callbacks.
        around(show) { call ->
            val owner = call.thisObject ?: return@around call.proceed()
            val main = handler.get(owner) as? Handler
            if (!enabled(Option.Ads) || main == null || client.get(owner) == null)
                return@around call.proceed()
            if (Looper.myLooper() == main.looper) {
                main.removeMessages(4)
                finish.invoke(owner, null)
            } else if (!main.sendEmptyMessage(4)) {
                return@around call.proceed()
            }
            null
        }
        check(installed(show)) { "Splash display interception unavailable" }
        around(finish) { call ->
            if (enabled(Option.Ads)) call.proceed(arrayOfNulls<Any>(1)) else call.proceed()
        }

        // Skipping the request is optional. Even when a new release changes its
        // lifecycle task, the native request can run with both display guards.
        bind("store splash request") {
            val local = if (alias == "v") type(manager.name + "\$c") else null
            val lifecycle = splashLifecycleTask(request, local) ?: return@bind
            val requestEntries = listOfNotNull(request,
                if (alias == "v") manager.declares("c", UNIT, fragment, INT, BOOL, TEXT) else null)
            for (entry in requestEntries) around(entry) { call ->
                val owner = call.thisObject ?: return@around call.proceed()
                val main = handler.get(owner) as? Handler
                if (!enabled(Option.Ads) || main == null || client.get(owner) == null)
                    return@around call.proceed()
                val task = lifecycle.newInstance(owner, call.getArg(0)) as Runnable
                if (!main.post(task)) return@around call.proceed()
                if (!main.sendEmptyMessage(4)) {
                    main.removeCallbacks(task)
                    return@around call.proceed()
                }
                null
            }
        }
        val callers = if (alias == "v") {
            listOf("ad.m", "ad.p", "ad.l", "activities.ThemeActivity\$h")
        } else {
            listOf("ad.f", "activities.ThemeActivity\$k")
        }
        for (owner in listOf(manager) + callers.mapNotNull { type(SPACE + it) }) {
            owner.declaredMethods.filterNot { Modifier.isAbstract(it.modifiers) }.forEach(::deoptimize)
        }
        type(SPACE + "activities.ThemeActivity")?.declares("handleMessage", UNIT, Message::class.java)
            ?.let(::deoptimize)
        return
    }
}
