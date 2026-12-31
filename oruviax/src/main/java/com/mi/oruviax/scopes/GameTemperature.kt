package com.mi.oruviax.scopes

import android.text.SpannableStringBuilder
import android.view.View
import android.widget.TextView
import java.lang.reflect.Method
import java.lang.reflect.Modifier

private const val LAYOUT = "business.toolpanel.layout."
private const val PANEL = LAYOUT + "PerfModeBigPanelLayout"
private const val TOOLS = LAYOUT + "PerfModeSmallToolbarLayout"
private const val AGENT = LAYOUT + "PerfModeSmallAgentToolbarLayout"
private const val MODEL = "business.edgepanel.PerfPanelViewModel"
private const val BATTERY = "battery"

internal fun AppHost.gameTemperature() {
    val readings by lazy(LazyThreadSafetyMode.NONE) {
        val getter = symbols.find(" isHighTemperature ").filter { it.returnTypeName == "boolean" }
            .flatMap { predicate ->
                predicate.invokes.filter {
                    it.className == predicate.className && it.paramCount == 0 && it.returnTypeName == "float"
                }
            }.distinctBy { it.descriptor }.single()
        GameReadings(require(MODEL), reflect(getter))
    }
    group("game panel temperature", Option.GameTemperature) { panelReadout(readings) }
    group("game tools temperature", Option.GameToolbarTemperature) { toolReadout(readings) }
    if (enabled(Option.GameToolbarTemperature) && type(AGENT) != null) {
        group("game agent toolbar temperature", Option.GameToolbarTemperature) { agentReadout(readings) }
    }
}

internal fun gameCelsius(value: Float) = if (value in 0f..100f) value.toInt().toString() else "--"

// Resolve methods without initializing host singletons during Application loading.
private class GameReadings(model: Class<*>, private val getter: Method) {
    private val instance = model.getField("INSTANCE")
    private val status = model.getMethod("getStatusList")
    private val battery = model.getMethod("getBatteryStatus")
    private val smallBattery = runCatching { model.getMethod("getSmallBatteryStatus") }.getOrDefault(battery)
    private val thermal = model.getMethod("getSmallTemperatureStatus")
    private val receiver: () -> Any? = run {
        val owner = getter.declaringClass
        val statics = owner.declaredFields.filter { Modifier.isStatic(it.modifiers) }
        val singleton = statics.singleOrNull { it.type == owner }
        when {
            Modifier.isStatic(getter.modifiers) -> ({ null })
            singleton != null -> {
                singleton.isAccessible = true
                ({ singleton.get(null) })
            }
            else -> {
                val (field, create) = statics.flatMap { f ->
                    f.type.declaredMethods.filter { m ->
                        Modifier.isPublic(m.modifiers) && !Modifier.isStatic(m.modifiers) && !m.isSynthetic &&
                            m.parameterCount == 0 && m.returnType == owner
                    }.map { f to it }
                }.single()
                field.isAccessible = true
                create.isAccessible = true
                ({ create.invoke(field.get(null)) })
            }
        }
    }
    init {
        check(instance.type == model && Modifier.isStatic(instance.modifiers))
        check(listOf(thermal, battery, smallBattery).all { it.returnType == Array<String>::class.java })
    }

    fun value() = runCatching { gameCelsius(getter.invoke(receiver()) as Float) }.getOrDefault("--")

    fun position() = (status.invoke(instance.get(null)) as List<*>).indexOf(BATTERY)

    @Suppress("UNCHECKED_CAST")
    private fun labels(method: Method) = (method.invoke(instance.get(null)) as Array<String>).also { check(it.size >= 2) }
    fun battery(small: Boolean) = labels(if (small) smallBattery else battery)
    fun temperature() = labels(thermal)
}

private fun AppHost.panelReadout(readings: GameReadings) {
    val init = symbols.find("initData.").single {
        it.className == PANEL && it.paramCount == 0 && it.returnTypeName == "void"
    }
    val attach = reflect(init)
    val fields = attach.declaringClass.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
    val labels = fields.filter { List::class.java.isAssignableFrom(it.type) }.onEach { it.isAccessible = true }
    val values = fields.filter { Map::class.java.isAssignableFrom(it.type) }.onEach { it.isAccessible = true }
    check(labels.size >= 2 && values.isNotEmpty())
    val update = exact(PANEL, "onUpdate", UNIT, TEXT, TEXT, BOOL)
    fun render(view: View) {
        view.post {
            if (!view.isAttachedToWindow) return@post
            bind("game panel labels") {
                val position = readings.position()
                if (position < 0) return@bind
                val battery = readings.battery(false)
                val thermal = readings.temperature()
                val active = enabled(Option.GameTemperature)
                val target = if (active) thermal else battery
                for (field in labels) {
                    val text = (field.get(view) as? List<*>)?.getOrNull(position) as? TextView ?: continue
                    when (text.text.toString()) {
                        battery[0], thermal[0] -> text.text = target[0]
                        battery[1], thermal[1] -> text.text = target[1]
                    }
                }
                if (active) {
                    val value = readings.value()
                    for (field in values) ((field.get(view) as? Map<*, *>)?.get(BATTERY) as? TextView)?.text = value
                }
            }
        }
    }
    after(attach) { call, _ -> if (enabled(Option.GameTemperature)) (call.thisObject as? View)?.let(::render) }
    around(update) { call ->
        if (call.getArg(0) != BATTERY) return@around call.proceed()
        // Replace the queued value as well as the two labels. On disable the next
        // native battery event supplies the real percentage and restores its unit.
        val result = if (enabled(Option.GameTemperature))
            call.proceed(arrayOf<Any>(BATTERY, readings.value(), false)) else call.proceed()
        (call.thisObject as? View)?.let(::render)
        result
    }
    check(installed(attach, update))
    callers(init, 2)
}

internal fun gameToolbarValue(types: List<Class<*>>): Int? = when (types) {
    listOf(TEXT, INT, TEXT, TEXT, BOOL) -> 0
    listOf(INT, TEXT, TEXT, TEXT, BOOL) -> 1
    else -> null
}

private fun AppHost.toolReadout(readings: GameReadings) {
    val format = require(TOOLS).declaredMethods.single {
        it.returnType == SpannableStringBuilder::class.java && gameToolbarValue(it.parameterTypes.toList()) != null
    }
    val index = checkNotNull(gameToolbarValue(format.parameterTypes.toList()))
    val update = symbols.find("onUpdate: key = ", " , value = ").single {
        it.className == TOOLS && it.paramTypeNames == listOf(TEXT.name, TEXT.name, "boolean") &&
            it.returnTypeName == "void"
    }
    guarded(format, Option.GameToolbarTemperature) { call ->
        val args = runCatching {
            val unit = (call.getArg(2) as? String)?.trim().orEmpty()
            val temp = readings.temperature()
            if (unit.isEmpty() || (unit != readings.battery(true)[1].trim() && unit != temp[1].trim())) null
            else call.args.toTypedArray().also {
                it[index] = readings.value()
                it[2] = temp[1]
                it[3] = temp[0]
                it[4] = false
            }
        }.getOrNull()
        if (args == null) call.proceed() else call.proceed(args)
    }
    guarded(reflect(update), Option.GameToolbarTemperature) { call ->
        if (call.getArg(0) == BATTERY) call.proceed(arrayOf(BATTERY, call.getArg(1), false)) else call.proceed()
    }
    callers(symbols.data(format), 2)
    callers(update, 2)
}

// The 11.3 agent variant no longer uses the Spannable formatter. It resolves a
// label pair by status key and queues that pair alongside the value.
private fun AppHost.agentReadout(readings: GameReadings) {
    val type = require(AGENT)
    val labels = type.declaredMethods.single {
        Modifier.isStatic(it.modifiers) && it.returnType == Array<String>::class.java &&
            it.parameterTypes.contentEquals(arrayOf(TEXT)) && symbols.data(it).invokes.any { called ->
                called.className == MODEL && called.name == "getSmallBatteryStatus"
            }
    }
    val update = type.declaredMethods.single {
        it.returnType == UNIT && it.parameterTypes.contentEquals(arrayOf(TEXT, TEXT, BOOL)) &&
            symbols.data(it).invokes.any { called -> called.className == AGENT && called.name == labels.name }
    }
    guarded(labels, Option.GameToolbarTemperature) { call ->
        if (call.getArg(0) == BATTERY) readings.temperature() else call.proceed()
    }
    guarded(update, Option.GameToolbarTemperature) { call ->
        if (call.getArg(0) == BATTERY) call.proceed(arrayOf<Any>(BATTERY, readings.value(), false)) else call.proceed()
    }
    callers(symbols.data(labels))
    callers(symbols.data(update))
}
