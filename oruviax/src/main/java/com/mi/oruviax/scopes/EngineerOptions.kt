package com.mi.oruviax.scopes

import android.app.Activity
import android.content.res.XmlResourceParser
import android.graphics.Color
import android.os.Handler
import android.view.View
import android.widget.TextView
import com.mi.oruviax.launcher.icons.methodsNamed
import com.mi.oruviax.launcher.icons.slot
import java.lang.reflect.Method

private const val ENGINEER = "com.oplus.engineermode."
private const val LABELS = ENGINEER + "security."

internal fun AppHost.engineerOptions() {
    group("engineering menu rows", Option.EngineerHidden) { engineerMenus() }
    group("engineering status labels", Option.EngineerStatus) { engineerLabels() }
}

private fun AppHost.menuCallers(method: Method) = bind("engineering callers " + method.name) {
    symbols.data(method).callers.distinctBy { it.descriptor }.filter {
        it.className.startsWith(ENGINEER) && !it.name.startsWith("<")
    }.forEach { runCatching { reflect(it) }.getOrNull()?.let(::deoptimize) }
}

private fun AppHost.engineerMenus() {
    val preference = require("androidx.preference.Preference")
    val fragment = require(ENGINEER + "entrance.EngineerFragmentCompat")
    val remove = checkNotNull(fragment.declares("removeUnnecessaryPreference", UNIT, TEXT))
    guarded(remove, Option.EngineerHidden) { null }
    menuCallers(remove)
    preference.declares("setVisible", UNIT, BOOL)?.let { visible ->
        guarded(visible, Option.EngineerHidden) { call ->
            if (call.getArg(0) == false) call.proceed(arrayOf<Any>(true)) else call.proceed()
        }
        menuCallers(visible)
    }
    type(ENGINEER + "modeltest.ModelTestItemParser")?.let { parserClass ->
        parserClass.methodsNamed("checkFeatureSupport").filter { it.returnType == BOOL }.forEach { checkMethod ->
            constant(checkMethod, Option.EngineerHidden, true)
            menuCallers(checkMethod)
        }
        val itemClass = type(ENGINEER + "modeltest.ModelTestItem")
        val itemCtor = itemClass?.declaredConstructors?.singleOrNull {
            it.parameterCount == 8 && (0..6).all { idx -> it.parameterTypes[idx] == TEXT }
        }?.apply { isAccessible = true }
        if (itemCtor != null) {
            parserClass.methodsNamed("parseModelTestItem").filter {
                it.parameterTypes.firstOrNull() == XmlResourceParser::class.java && it.returnType == itemClass
            }.forEach { parseMethod ->
                guarded(parseMethod, Option.EngineerHidden) { call ->
                    val xml = call.getArg(0) as? XmlResourceParser ?: return@guarded call.proceed()
                    fun attr(name: String) = xml.getAttributeValue(null, name)
                    runCatching {
                        itemCtor.newInstance(
                            attr("name"), attr("index"), attr("markposition"),
                            attr("platform"), attr("region"), attr("feature"), attr("title"), null,
                        )
                    }.getOrElse { call.proceed() }
                }
                menuCallers(parseMethod)
            }
        }
    }
}

internal fun engineerLabelOption(className: String): Option? {
    val prefix = LABELS + "KeyInstanceImpl\$"
    if (!className.startsWith(prefix)) return null
    val name = className.removePrefix(prefix)
    return Option.entries.firstOrNull { it.isKeyLabel && it.name == "Status$name" }
}

/** The row consumes a UI message. The summary uses a string from the host's resources. */
internal enum class EngineerLabel(val rowMessage: Int, private val summaryName: String, private val color: Int) {
    Failed(1, "key_status_fail", Color.RED),
    Passed(0, "key_status_pass", Color.GREEN),
    Unsupported(2, "key_status_not_support", Color.GREEN);

    fun showRow(handler: Handler, progress: View): Boolean {
        if (!handler.sendEmptyMessage(rowMessage)) return false
        if (android.os.Looper.myLooper() == handler.looper) progress.visibility = View.GONE
        else handler.post { progress.visibility = View.GONE }
        return true
    }

    fun summaryId(label: TextView) = label.resources.getIdentifier(summaryName, "string", Hosts.Engineer)

    fun showSummary(label: TextView, stringId: Int) {
        label.setTextColor(color)
        label.setText(stringId)
    }

    companion object {
        fun forMode(mode: Int): EngineerLabel? = when (mode) {
            1 -> Failed
            2 -> Passed
            3 -> Unsupported
            else -> null
        }
    }
}

private fun AppHost.engineerLabels() {
    fun choice(key: Any?): EngineerLabel? {
        val option = engineerLabelOption(key?.javaClass?.name ?: return null) ?: return null
        return EngineerLabel.forMode(prefs[option])
    }

    bind("engineering item label") {
        val row = require(LABELS + "view.WriteKeyItemView")
        val handlerField = row.slot("initKeyStatusHandler")
        val progressField = row.slot("progressBar")
        val methods = row.methodsNamed("initKeyStatus").filter { it.returnType == UNIT && it.parameterCount > 0 }
        check(methods.isNotEmpty())
        for (method in methods) {
            guarded(method, Option.EngineerStatus) { call ->
                val status = choice(call.getArg(0)) ?: return@guarded call.proceed()
                val handler = handlerField.get(call.thisObject) as? Handler ?: return@guarded call.proceed()
                val progress = progressField.get(call.thisObject) as? View ?: return@guarded call.proceed()
                if (status.showRow(handler, progress)) null else call.proceed()
            }
            menuCallers(method)
        }
    }
    bind("engineering summary label") {
        val owner = require(LABELS + "RPMBStatusActivity")
        val methods = owner.methodsNamed("loadKeyStatus").filter {
            it.returnType == UNIT && it.parameterCount == 2 && it.parameterTypes[1] == TextView::class.java
        }
        check(methods.isNotEmpty())
        for (method in methods) {
            guarded(method, Option.EngineerStatus) { call ->
                val status = choice(call.getArg(0)) ?: return@guarded call.proceed()
                val activity = call.thisObject as? Activity ?: return@guarded call.proceed()
                val label = call.getArg(1) as? TextView ?: return@guarded call.proceed()
                val id = status.summaryId(label)
                if (id == 0 || activity.isFinishing || activity.isDestroyed) return@guarded call.proceed()
                activity.runOnUiThread {
                    if (!activity.isFinishing && !activity.isDestroyed) status.showSummary(label, id)
                }
                null
            }
            menuCallers(method)
        }
    }
}
