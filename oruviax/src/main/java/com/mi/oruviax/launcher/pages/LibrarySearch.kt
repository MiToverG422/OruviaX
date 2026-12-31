package com.mi.oruviax.launcher.pages

import android.graphics.*
import android.view.View
import com.mi.oruviax.launcher.icons.*
import com.mi.oruviax.launcher.layout.*
import java.lang.reflect.Modifier
import java.util.WeakHashMap

internal fun LibraryHost.installSearchLayout() {
    val widths = ThreadLocal<Int>()
    type(HOME + "taskbar.TaskbarUtils")?.methodsNamed("getScreenWidth")?.filter { it.returnType == INT }
        ?.forEach { method -> around(method) { widths.get()?.takeIf { it > 0 } ?: it.proceed() } }
    val search = require(SEARCH + "LauncherAppsSearchContainerLayout")
    val methods = search.methodsNamed("setupColorFilter", "resetColorFilter", "inflateSearchViewAnimate\$1",
        "inflateSearchViewAnimate", "onLayout", "resetSearchBoxToOriginalWidthInNonColorMode", "onSearchBarClick") +
        type(SEARCH + "LauncherTaskbarAppsSearchContainerLayout")?.methodsNamed("onSearchResult").orEmpty()
    for (method in methods) {
        if (Modifier.isStatic(method.modifiers)) continue
        if (method.name.startsWith("reset")) bind("library search width") { api.deoptimize(method) }
        around(method) { call ->
            val view = call.thisObject as? View ?: return@around call.proceed()
            if (creating.get() == null && fromView(view) == null) return@around call.proceed()
            val width = view.layoutParams?.width?.takeIf { it > 0 } ?: view.width
            widths.during(width) { asDrawer { call.proceed() } }
        }
    }
    type(SEARCH + "SearchListUtils")?.methodsNamed("getSearchListTargetTranslateY")
        ?.filter { it.parameterCount > 1 && it.returnType == FLOAT }?.forEach { method ->
            around(method) { if (fromView(it.getArg(1)) != null) 0f else it.proceed() }
        }
    bind("library keyboard") { installKeyboard() }
    bind("search bar background") {
        val bar = require("com.coui.appcompat.searchview.COUISearchBar")
        val rect = bar.slot("mBackgroundRect")
        val layout = bar.entry("onLayout", BOOL, INT, INT, INT, INT)
        if (layout.declaringClass == bar) after(layout) { call, _ ->
            fromView(call.thisObject)?.liveLayout()?.syncSearch(rect.get(call.thisObject) as Rect)
        }
    }
    type(APPS + "BaseAllAppsContainerView\$AdapterHolder")?.method("applyPadding")?.let { padding ->
        after(padding) { call, _ -> fromView(call.thisObject.member("mRecyclerView"))?.liveLayout()?.onGlobalLayout() }
    }
    type(APPS + "colorfilter.OplusColorFilterPagedView")?.methodsNamed("updateLayoutForPage",
        "updateListLayoutParam", "updateTitleLayoutParam", "updateSwitchPageAnimParam")?.forEach { method ->
        after(method) { call, _ ->
            val view = if (Modifier.isStatic(method.modifiers)) call.args.firstOrNull() else call.thisObject
            fromView(view)?.liveLayout()?.onGlobalLayout()
        }
    }
    type(HOME + "uioverrides.states.OplusAllAppsState")?.method("getWorkspaceScrimColor", require(HOME + "Launcher"))
        ?.let { method -> around(method) { if (fromActivity(it.getArg(0))?.active == true) Color.TRANSPARENT else it.proceed() } }
    type(APPS + "BaseAllAppsContainerView")?.method("drawOnScrim", Canvas::class.java)?.let { method ->
        around(method) { if (fromView(it.thisObject) != null) null else it.proceed() }
    }
    bind("library list fade") { installListFade() }
}

private fun LibraryHost.installKeyboard() {
    val callback = require(SEARCH + "TranslateInsetsAnimationCallback")
    val field = callback.slot("view")
    for (method in callback.methodsNamed("onPrepare", "onStart", "onProgress", "onEnd",
        "startSearchViewAndRecyclerViewAnim", "updateTranslateY")) {
        val params = method.parameterTypes
        // Old launchers used (dy, listDy, ...); 17.6.3 interleaves visibility flags (Z F Z F).
        val shift = when {
            method.name != "updateTranslateY" -> emptyList()
            params.contentEquals(arrayOf(BOOL, FLOAT, BOOL, FLOAT)) -> listOf(1, 3)
            params.take(2) == listOf(FLOAT, FLOAT) -> listOf(0, 1)
            else -> emptyList()
        }
        val start = method.name == "startSearchViewAndRecyclerViewAnim" && params.firstOrNull() == INT
        around(method) { call ->
            val view = field.get(call.thisObject) as? View ?: return@around call.proceed()
            val layout = fromView(view)?.liveLayout() ?: return@around call.proceed()
            asDrawer {
                if (start || shift.isNotEmpty()) {
                    val args = call.args.toTypedArray()
                    if (start) args[0] = view.paddingBottom - layout.imeMargin
                    for (i in shift) args[i] = 0f
                    call.proceed(args)
                } else call.proceed()
            }
        }
    }
}

private class Fade(val start: Int, val end: Int) {
    val mask = LinearGradient(0f, 0f, 0f, 1f, intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT),
        floatArrayOf(0f, (start.toFloat() / end.coerceAtLeast(1)).coerceAtMost(.9999f), 1f), Shader.TileMode.CLAMP)
}

private fun LibraryHost.installListFade() {
    val list = require(APPS + "OplusAllAppsRecyclerView")
    val refresh = list.slot("mNeedRefreshFadeHeight")
    val top = list.slot("mTopFadeHeight")
    val bottom = list.slot("mBottomFadeHeight")
    val shade = list.slot("mTopFadeShader")
    val stops = list.slot("mCustomTopFadeHeight")
    val lowerStops = list.slot("mCustomBottomFadeHeight")
    val saved = WeakHashMap<View, Fade>()
    for (method in list.methodsNamed("getTopFadeHeightLimit", "getBottomFadeLimit")) {
        if (method.returnType != INT) continue
        around(method) { call ->
            val view = call.thisObject as View
            val layout = fromView(view)?.liveLayout() ?: return@around call.proceed()
            if (method.name == "getBottomFadeLimit") view.height
            else (layout.content - layout.top(view)).coerceIn(0, view.height)
        }
    }
    val draw = list.getDeclaredMethod("draw", Canvas::class.java)
    around(draw) { call ->
        val view = call.thisObject as View
        val layout = fromView(view)?.liveLayout() ?: return@around call.proceed()
        val y = layout.top(view)
        val end = (layout.content - y).coerceIn(0, view.height)
        val start = (layout.status - y).coerceIn(0, end)
        val fade = saved[view]?.takeIf { it.start == start && it.end == end }
            ?: Fade(start, end).also { saved[view] = it }
        if (shade.get(view) !== fade.mask || refresh.getBoolean(view) || bottom.getInt(view) != 0) {
            val heights = stops.get(view) as? IntArray
            if (heights != null && heights.size >= 3) {
                heights[0] = start
                heights[1] = 0
                heights[2] = end - start
                (lowerStops.get(view) as? IntArray)?.fill(0)
                top.setInt(view, end)
                bottom.setInt(view, 0)
                shade.set(view, fade.mask)
                refresh.setBoolean(view, false)
                view.isVerticalFadingEdgeEnabled = false
            }
        }
        val canvas = call.getArg(0) as Canvas
        val save = canvas.save()
        try {
            canvas.clipRect(view.scrollX, view.scrollY, view.scrollX + view.width, view.scrollY + view.height)
            call.proceed()
        } finally { canvas.restoreToCount(save) }
    }
}
