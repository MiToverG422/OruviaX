package com.mi.oruviax.scopes

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.methodsNamed
import com.mi.oruviax.launcher.icons.slot
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.function.Consumer
import java.util.function.IntFunction

private const val PANEL = "com.android.systemui.statusbar.policy."
private const val PANEL_CLOCK = PANEL + "Clock"
private const val SINGLE = "com.oplus.systemui.shared.clocks.SingleClockView"
private const val CLOCKS = "com.oplus.keyguard.clock."
private const val BASE = CLOCKS + "base."
private const val DIGITAL = CLOCKS + "digital."
private const val CONTAINER = "com.oplus.keyguard.ui.StylePluginContainer"
private val hourDigits = setOf("HOUR_TENS", "HOUR_ONES")

private fun Context.redHour() = Settings.System.getInt(contentResolver, "oneplus_red_one_enable", 0) == 1
private fun Any.readMember(name: String) = javaClass.field(name)?.get(this)
private fun Any.clockCall(name: String, vararg args: Any?) = javaClass.methodsNamed(name)
    .singleOrNull { it.parameterCount == args.size }?.apply { isAccessible = true }?.invoke(this, *args)

/** Non-OnePlus hosts omit registration of the existing clock listeners. Only follow the OEM setting. */
internal fun AppHost.wallpaperClocks() {
    val session = ClockBindings(this)
    if (name == Hosts.Ui) {
        bind("red hour panel") { session.panel() }
        bind("red hour single clock") { session.single() }
        type("com.oplus.keyguard.plugin.AbstractSubPlugin")?.method("getView", INT)?.let { getter ->
            after(getter) { call, result ->
                if (enabled(Option.WallpaperRed)) {
                    (result as? View)?.let(session::root)
                    session.proxy(call.thisObject?.javaClass?.method("getPluginInstance")?.invoke(call.thisObject))
                }
            }
        }
    } else {
        type(CONTAINER)?.methodsNamed("setPluginInstance")?.filter { it.parameterCount == 1 }?.forEach {
            after(it) { call, _ -> if (enabled(Option.WallpaperRed)) session.proxy(call.getArg(0)) }
        }
    }
    val main = Handler(Looper.getMainLooper())
    fun update() {
        main.post { bind("red hour views") { session.refresh() } }
    }
    onOptionChange(Option.WallpaperRed) { update() }
    update()
}

private class ClockBindings(private val host: AppHost) {
    private val panels = WeakHashMap<View, Boolean>()
    private val plugins = WeakHashMap<Any, Boolean>()
    private val boundLoaders = mutableSetOf<ClassLoader>()
    private val active get() = host.enabled(Option.WallpaperRed)

    fun panel() {
        val clock = host.require(PANEL_CLOCK)
        host.after(checkNotNull(clock.declares("onAttachedToWindow", UNIT))) { call, _ ->
            if (active) panelListener(call.thisObject as View, true)
        }
        host.after(checkNotNull(clock.declares("onDetachedFromWindow", UNIT))) { call, _ ->
            panelListener(call.thisObject as View, false)
        }
    }

    private fun panelListener(view: View, attach: Boolean) {
        if (attach == panels.containsKey(view)) return
        val observer = host.require(PANEL + "RedOneStyleObserver").getMethod("getInstance").invoke(null) ?: return
        val listener = view.readMember("mRedOneStyleObserver") ?: return
        val event = if (attach) "addListener" else "removeListener"
        val change = observer.javaClass.methods.single { it.name == event && it.parameterCount == 2 &&
            it.parameterTypes[1].isInstance(listener) }
        change.invoke(observer, view.context, listener)
        if (attach) {
            panels[view] = true
            observer.javaClass.method("onChange", BOOL)?.invoke(observer, false)
        } else panels.remove(view)
    }

    fun single() {
        val owner = host.require(SINGLE)
        val mode = owner.slot("mClockMode")
        val hour = owner.slot("mHour")
        val text = owner.slot("mTimeHour")
        val style = host.require("com.oplus.keyguard.utils.KeyguardUtils").slot("Companion").get(null)
        val render = style.javaClass.getMethod("getSpannedHourString", Context::class.java, TEXT)
        host.after(checkNotNull(owner.declares("updateTime", UNIT))) { call, _ ->
            val view = call.thisObject as? View ?: return@after
            if (!active || mode.get(view) != 0) return@after
            val value = hour.get(view) as? String ?: return@after
            if ('1' in value && view.context.redHour()) {
                val label = text.get(view) as? TextView ?: return@after
                label.text = render.invoke(style, view.context, value) as? CharSequence ?: return@after
            }
        }
    }

    fun refresh() {
        if (!active) {
            panels.keys.toList().forEach { host.bind("red hour panel detach") { panelListener(it, false) } }
            plugins.keys.toList().forEach { host.bind("red hour plugin detach") { pluginListener(it, false) } }
        }
        // On live activation, recover already attached clocks without creating a second plugin.
        val wm = host.require("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null) ?: return
        fun visit(view: View) {
            when (view.javaClass.name) {
                PANEL_CLOCK -> if (active && view.isAttachedToWindow) panelListener(view, true)
                SINGLE -> view.javaClass.method("updateTime")?.invoke(view)
                CONTAINER -> if (active) proxy(view.javaClass.method("getPluginInstance")?.invoke(view))
                BASE + "ui.view.ClockViewRoot", DIGITAL + "ui.view.ClockViewRoot" -> {
                    if (active) root(view)
                    return
                }
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) visit(view.getChildAt(index))
        }
        (wm.readMember("mViews") as? List<*>)?.filterIsInstance<View>()?.forEach(::visit)
    }

    private fun captured(value: Any, match: (Any) -> Boolean): Any? {
        if (match(value)) return value
        return value.javaClass.declaredFields.firstNotNullOfOrNull {
            if (Modifier.isStatic(it.modifiers) || it.type.isPrimitive) null
            else runCatching { it.apply { isAccessible = true }.get(value) }.getOrNull()?.takeIf(match)
        }
    }

    fun proxy(value: Any?) {
        val transport = value?.let { captured(it) { item -> item is IntFunction<*> } } ?: return
        captured(transport, ::isClock)?.let { pluginListener(it, true) }
    }

    private fun isClock(value: Any) =
        value.javaClass.name == BASE + "BaseClockImpl" || value.javaClass.name == DIGITAL + "DigitalClockImpl"

    fun root(view: View) {
        if (view.javaClass.name != DIGITAL + "ui.view.ClockViewRoot" && view.javaClass.name != BASE + "ui.view.ClockViewRoot") return
        view.javaClass.classLoader?.let(::install)
        val instance = view.readMember("wallpaperFrameBindListener")?.takeIf(::isClock)
            ?: view.readMember("intentListener")?.let { captured(it, ::isClock) }
        if (instance != null) pluginListener(instance, true)
    }

    private fun install(loader: ClassLoader) {
        if (!boundLoaders.add(loader)) return
        for (name in listOf(BASE + "BaseClockImpl", DIGITAL + "DigitalClockImpl")) {
            val owner = runCatching { loader.loadClass(name) }.getOrNull() ?: continue
            owner.method("getView", INT)?.let { method ->
                host.after(method) { call, _ -> if (active) call.thisObject?.let { pluginListener(it, true) } }
            }
            owner.methodsNamed("release").forEach { release ->
                host.after(release) { call, _ -> call.thisObject?.let(plugins::remove) }
            }
        }
        host.bind("red hour digital layers") { host.digitalHour(loader) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun pluginListener(instance: Any, attach: Boolean) {
        if (plugins.containsKey(instance) == attach || (attach && instance.readMember("observersReleased") == true)) return
        val loader = instance.javaClass.classLoader ?: return
        install(loader)
        val listener = instance.readMember("onePlusRedOneSwitchListener") as? Consumer<Boolean> ?: return
        val context = instance.readMember("pluginContext") as? Context ?: return
        val observer = loader.loadClass(CLOCKS + "common.observer.OnePlusRedOneSwitchObserver")
        if (attach) {
            val utils = loader.loadClass(CLOCKS + "common.util.CommonUtils").slot("INSTANCE").get(null) ?: return
            val user = utils.javaClass.method("getUserId")?.invoke(utils) as? Int ?: return
            observer.methods.single { it.name == "addListener" && it.parameterCount == 3 }
                .invoke(null, listener, context, user)
            plugins[instance] = true
        } else {
            observer.methods.single { it.name == "removeListener" && it.parameterCount == 1 }.invoke(null, listener)
            plugins.remove(instance)
        }
        listener.accept(attach && context.redHour())
    }
}

private fun AppHost.digitalHour(plugin: ClassLoader) {
    val owner = plugin.loadClass(DIGITAL + "ui.controller.DigitalClockColorCoordinator")
    val view = owner.slot("viewRoot")
    val option = Option.WallpaperRed
    owner.declares("syncRedOneEnableFromColorConfig", UNIT, BOOL)?.let {
        guarded(it, option) { call ->
            val root = view.get(call.thisObject) as? View ?: return@guarded call.proceed()
            call.proceed(arrayOf<Any>(root.context.redHour()))
        }
    }
    owner.methodsNamed("setKeyguardColorConfig", "setLauncherColorConfig").filter { it.parameterCount == 1 }.forEach {
        guarded(it, option) { call ->
            val root = view.get(call.thisObject) as? View ?: return@guarded call.proceed()
            val config = call.getArg(0) ?: return@guarded call.proceed()
            val red = root.context.redHour()
            if (config.clockCall("isRedOneEnable") == red) return@guarded call.proceed()
            val replacement = config.clockCall("copy", config.clockCall("getBlendMode"), config.clockCall("isMixColor"), red)
            if (replacement == null) call.proceed() else call.proceed(arrayOf(replacement))
        }
    }
    owner.methodsNamed("isRedOneHourMask", "resolveUseOnePlusRedLayer").filter {
        it.returnType == BOOL && it.parameterCount in listOf(1, 3)
    }.forEach { method ->
        guarded(method, option) { call ->
            val native = call.proceed()
            val digit = call.getArg(0) as? TextView ?: return@guarded native
            if (native == true || digit.text.toString() != "1" || !digit.context.redHour()) return@guarded native
            if (method.parameterCount == 1) digit.clockCall("shouldDeferMixRenderEffectToRedOneHour") == true
            else call.getArg(1) == true && (call.getArg(2) as? Enum<*>)?.name in hourDigits &&
                digit.clockCall("isHourText") == true
        }
    }
    // The glass renderer can build the final targets directly from a mask, skipping the scene setters.
    owner.methodsNamed("getColorTarget", "buildColorTargetsFromMaskMap").filter { it.returnType == List::class.java }.forEach {
        guarded(it, option) { call ->
            val targets = call.proceed() as? List<*> ?: return@guarded null
            runCatching {
                var corrected: MutableList<Any?>? = null
                for ((index, target) in targets.withIndex()) {
                    if (target == null) continue
                    val digit = target.clockCall("getView") as? TextView ?: continue
                    val glass = target.clockCall("getGlass") ?: continue
                    val region = glass.clockCall("getRegion") as? Enum<*> ?: continue
                    if (region.name !in hourDigits) continue
                    val red = digit.text.toString() == "1" && digit.context.redHour()
                    if (glass.clockCall("getUseOnePlusRedLayer") == red) continue
                    val layer = glass.clockCall("copy", region, red) ?: continue
                    val copy = target.clockCall("copy", digit, target.clockCall("getMaskColor"),
                        target.clockCall("getKey"), layer) ?: continue
                    val result = corrected ?: targets.toMutableList().also { corrected = it }
                    result[index] = copy
                }
                corrected ?: targets
            }.getOrDefault(targets)
        }
    }
    val root = plugin.loadClass(DIGITAL + "ui.view.ClockViewRoot")
    val state = plugin.loadClass(DIGITAL + "domain.state.ClockViewRootState")
    val tick = root.declares("tryApplyLightweightTimeUpdate", BOOL, state) ?: return
    val coordinator = root.declaredMethods.singleOrNull { it.returnType == owner && it.parameterCount == 0 &&
        it.name.startsWith("getDigitalClockColorCoordinator") }?.apply { isAccessible = true } ?: return
    after(tick) { call, changed ->
        val clock = call.thisObject as? View ?: return@after
        if (!enabled(option) || changed != true || !clock.context.redHour()) return@after
        val current = call.getArg(0) ?: return@after
        if (current.clockCall("isRedOneEnable") != true) return@after
        val colors = coordinator.invoke(clock) ?: return@after
        colors.clockCall("syncRedOneEnableFromColorConfig", true)
        colors.clockCall("requestRefreshColorIfNeed", current, true)
    }
}
