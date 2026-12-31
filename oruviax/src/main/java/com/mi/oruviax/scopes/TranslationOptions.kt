package com.mi.oruviax.scopes

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import com.mi.oruviax.launcher.icons.methodsNamed
import org.luckypray.dexkit.result.MethodData
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantReadWriteLock

private const val SCREEN = "com.coloros.translate.screen."
private const val VERSION_LIST = " can not find version list"

internal fun AppHost.translationOptions() {
    group("floating translation layout", Option.TranslationFloat) {
        val data = lookup("boolean", emptyList(), "this is zoom window")
        // 17.4.2 places the utility in the default package, but the two callers are still named.
        check(data.invokes.any { it.className == "android.app.OplusActivityManager" && it.name == "getAllTopAppInfos" })
        val sites = data.callers.filter { it.className.startsWith(SCREEN) }.distinctBy { it.descriptor }
        val detector = reflect(data)
        check(Modifier.isStatic(detector.modifiers) && sites.isNotEmpty())
        val entries = sites.map { it.className to it.name }.toSet()
        guarded(detector, Option.TranslationFloat) { call ->
            val value = call.proceed()
            if (value == true && Thread.currentThread().stackTrace.any { (it.className to it.methodName) in entries })
                false else value
        }
        callers(data, 2)
    }
    group("app blacklist translation bypass", Option.TranslationBlacklist) { translationBlacklist() }
    group("restricted page translation bypass", Option.TranslationRestrictedPages) { translationRestrictedPages() }
    group("landscape translation layout", Option.TranslationLandscape) { landscapeTranslation() }
    group("browser translation versions", Option.TranslationBrowser) { browserTranslation() }
}

private fun AppHost.translationBlacklist() {
    // Legacy builds keep this instance method under com.coloros.translate.*; 17.4.2 moves it to a static helper.
    val data = lookup("boolean", emptyList(), "Top Component Name is empty!", "isContainsInAppBlackList exception ")
    val method = reflect(data)
    constant(method, Option.TranslationBlacklist, false)
    deoptimize(method)
    callers(data, 2)
}

private fun AppHost.translationRestrictedPages() {
    val serviceName = SCREEN + "ScreenTranslationService"
    val guards = symbols.find("screen not support full")
    // Legacy builds invoke a static boolean() getter on ScreenTranslationService.
    val legacy = guards.flatMap { it.invokes }.distinctBy { it.descriptor }.singleOrNull {
        it.className == serviceName && it.returnTypeName == "boolean" && it.paramCount == 0
    }
    if (legacy != null) {
        val method = reflect(legacy)
        check(Modifier.isStatic(method.modifiers))
        constant(method, Option.TranslationRestrictedPages, false)
        deoptimize(method)
        callers(legacy, 2)
        return
    }
    // 17.4.2 inlines the getter into direct reads of ScreenTranslationService's static AtomicBoolean flag.
    val flagField = guards.flatMap { it.usingFields }.map { it.field }.distinctBy { it.descriptor }.single {
        it.className == serviceName && it.typeName == AtomicBoolean::class.java.name
    }.getFieldInstance(loader).apply { isAccessible = true }
    fun clearFlag() {
        runCatching { (flagField.get(null) as? AtomicBoolean)?.set(false) }
    }
    if (enabled(Option.TranslationRestrictedPages)) clearFlag()
    val observer = require(serviceName + "\$AppSwitchObserver")
    val entries = observer.methodsNamed("onActivityEnter", "onAppEnter").filter { it.parameterCount == 1 }
    check(entries.isNotEmpty())
    for (entry in entries) {
        after(entry) { _, _ ->
            if (enabled(Option.TranslationRestrictedPages)) clearFlag()
        }
        check(installed(entry))
        deoptimize(entry)
    }
    onOptionChange(Option.TranslationRestrictedPages) { active ->
        if (active) clearFlag()
    }
}

private fun AppHost.landscapeTranslation() {
    val startup = lookup("void", listOf("android.content.Intent"), "onCreate, landscape status, stop self")
    val fullscreen = symbols.find("startFullScreenTranslation, landscape , return").single { it.returnTypeName == "void" }
    check(startup.className == SCREEN + "ScreenTranslationService")
    val names = fullscreen.invokes.mapTo(hashSetOf()) { it.descriptor }
    val common = startup.invokes.distinctBy { it.descriptor }.filter {
        it.descriptor in names && it.returnTypeName == "boolean" && it.paramTypeNames == listOf(Context::class.java.name)
    }
    fun readsVersion(data: MethodData) = data.invokes.any {
        it.className == "com.oplus.os.OplusBuild" && it.name == "getOplusOSVERSION"
    }
    // Older versions ask whether landscape is supported. With the OS branch inlined, 17.4.2
    // instead asks whether to use the compact screen layout at both entry points.
    val legacy = common.singleOrNull(::readsVersion)
    val query = legacy ?: common.single {
        readsVersion(startup) && readsVersion(fullscreen) && "responsiveUIConfig" in it.usingStrings
    }
    val compact = reflect(query)
    check(Modifier.isStatic(compact.modifiers))
    val entering = ThreadLocal<Boolean>()
    for (entry in listOf(startup, fullscreen)) {
        val method = reflect(entry)
        guarded(method, Option.TranslationLandscape) { call -> entering.during(true) { call.proceed() } }
        deoptimize(method)
        callers(entry)
    }
    val supported = legacy != null
    guarded(compact, Option.TranslationLandscape) { call ->
        val value = call.proceed()
        if (entering.get() == true && (call.getArg(0) as? Context)?.resources?.configuration?.orientation ==
            Configuration.ORIENTATION_LANDSCAPE) supported else value
    }
}

/** Preserve explicit, version-independent and still-supported class mappings. */
internal class TranslationVersions(owner: Class<*>, usedFields: Set<String>? = null) {
    private val maps = owner.declaredFields.filter {
        Modifier.isStatic(it.modifiers) && Map::class.java.isAssignableFrom(it.type) &&
            (usedFields == null || it.name in usedFields)
    }.onEach { it.isAccessible = true }
    private val guard = owner.declaredFields.single {
        Modifier.isStatic(it.modifiers) && it.type == ReentrantReadWriteLock::class.java
    }.apply { isAccessible = true }

    fun outdated(pkg: String, version: Long, selected: String): Boolean {
        if (pkg.isBlank() || version <= 0 || selected.isBlank()) return false
        val lock = (guard.get(null) as? ReentrantReadWriteLock)?.readLock() ?: return false
        if (!lock.tryLock()) return false
        return try {
            val data = maps.mapNotNull { it.get(null) as? Map<*, *> }
            if (data.any { it[pkg] is String || it["$pkg:$version"] is String }) return false
            val list = data.mapNotNull { it[pkg] as? List<*> }.singleOrNull() ?: return false
            val highest = list.maxOfOrNull { (it as? Number)?.toLong() ?: return false } ?: return false
            highest in 1L until version
        } finally {
            lock.unlock()
        }
    }
}

private class TranslationRequest(var pkg: String = "", var version: Long = 0)

/** Reversibly unlocks the inlined 17.4.2 cloud whitelist map without mutating the default table. */
internal class BrowserAllowAllMap(
    initial: Map<*, *>,
    private val active: () -> Boolean,
) : LinkedHashMap<Any?, Any?>(initial) {
    override fun isEmpty(): Boolean = if (active()) false else super.isEmpty()
    override fun get(key: Any?): Any? =
        super.get(key) ?: if (active() && key is String && key.isNotBlank()) "" else null
}

private fun AppHost.browserTranslation() {
    val mapping = symbols.find(VERSION_LIST).single { it.className.startsWith(SCREEN) }
    if (mapping.returnTypeName == TEXT.name && mapping.paramTypeNames == listOf(TEXT.name, "long")) {
        val allow = symbols.dex.findMethod {
            matcher { declaredClass = mapping.className; returnType = "boolean"; paramTypes(TEXT.name) }
        }.singleOrNull()
        if (allow != null) {
            val allowMethod = reflect(allow)
            check(Modifier.isStatic(allowMethod.modifiers))
            guarded(allowMethod, Option.TranslationBrowser) { call ->
                if (!(call.getArg(0) as? String).isNullOrBlank()) true else call.proceed()
            }
            deoptimize(allowMethod)
            callers(allow, 2)
        }
        val method = reflect(mapping)
        val versions = TranslationVersions(method.declaringClass)
        guarded(method, Option.TranslationBrowser) { call ->
            val value = call.proceed() as? String ?: return@guarded null
            val pkg = call.getArg(0) as? String ?: return@guarded value
            val version = call.getArg(1) as? Long ?: return@guarded value
            if (runCatching { versions.outdated(pkg, version, value) }.getOrDefault(false)) "" else value
        }
        callers(mapping, 2)
        return
    }
    // 17.4.2 inlines both browser whitelist and version mapping. Unlock non-whitelisted browsers
    // by wrapping the mutable cloud whitelist LinkedHashMap read by the gate, and clear outdated
    // specific_class overrides on the same coroutine invocation that resolved the app version.
    check(mapping.name == "invokeSuspend" && "specific_class" in mapping.usingStrings)
    val fields = mapping.usingFields.map { it.field }.distinctBy { it.descriptor }
    val config = fields.single {
        it.typeName == ReentrantReadWriteLock::class.java.name && it.className.startsWith(SCREEN)
    }
    val configClass = require(config.className)
    bind("browser whitelist unlock") {
        val gate = symbols.find(" not support browser translate, index:").single {
            it.className.startsWith(SCREEN) && it.returnTypeName == "void" && it.paramTypeNames == listOf("boolean")
        }
        val lockField = config.getFieldInstance(loader).apply { isAccessible = true }
        val mapFields = gate.usingFields.map { it.field }.distinctBy { it.descriptor }.filter {
            it.className == config.className && it.typeName == LinkedHashMap::class.java.name
        }.map { it.getFieldInstance(loader).apply { isAccessible = true } }
        val cloudField = mapFields.single { Modifier.isStatic(it.modifiers) && !Modifier.isFinal(it.modifiers) }
        fun ensureWrapped() {
            val writeLock = (lockField.get(null) as? ReentrantReadWriteLock)?.writeLock() ?: return
            writeLock.lock()
            try {
                val current = cloudField.get(null) as? Map<*, *> ?: return
                if (current !is BrowserAllowAllMap) {
                    cloudField.set(null, BrowserAllowAllMap(current) { enabled(Option.TranslationBrowser) })
                }
            } finally {
                writeLock.unlock()
            }
        }
        ensureWrapped()
        val refresh = symbols.find("refresh browser white list config ").singleOrNull {
            it.className == config.className && it.paramCount == 1
        }
        if (refresh != null) {
            val refreshMethod = reflect(refresh)
            after(refreshMethod) { _, _ -> ensureWrapped() }
            deoptimize(refreshMethod)
        }
        val gateMethod = reflect(gate)
        guarded(gateMethod, Option.TranslationBrowser) { call ->
            if (call.getArg(0) == false) ensureWrapped()
            call.proceed()
        }
        deoptimize(gateMethod)
    }
    // This class also contains the app list and default tables. Read only the active lookup maps.
    val versions = TranslationVersions(configClass,
        fields.filter { it.className == config.className }.mapTo(hashSetOf()) { it.name })
    val reads = mapping.invokes.distinctBy { it.descriptor }
    val versionLookup = reads.single { method ->
        method.returnTypeName == "long" && method.paramTypeNames == listOf(TEXT.name) &&
            method.invokes.any { it.className == "android.content.pm.PackageInfo" && it.name == "getLongVersionCode" }
    }
    val request = reflect(reads.single {
        it.className == "com.oplus.viewextract.ViewExtractSDK" && it.name == "requestSpecificViewExtract" &&
            it.paramCount == 3 && it.paramTypeNames[1] == Bundle::class.java.name
    })
    val current = ThreadLocal<TranslationRequest>()
    val entry = reflect(mapping)
    guarded(entry, Option.TranslationBrowser) { call -> current.during(TranslationRequest()) { call.proceed() } }
    after(reflect(versionLookup)) { call, result ->
        val read = current.get() ?: return@after
        read.pkg = call.getArg(0) as? String ?: ""
        read.version = result as? Long ?: 0
    }
    guarded(request, Option.TranslationBrowser) { call ->
        val read = current.get() ?: return@guarded call.proceed()
        val source = call.getArg(1) as? Bundle ?: return@guarded call.proceed()
        val selected = source.getString("specific_class") ?: return@guarded call.proceed()
        if (!runCatching { versions.outdated(read.pkg, read.version, selected) }.getOrDefault(false))
            return@guarded call.proceed()
        val args = call.args.toTypedArray()
        args[1] = Bundle(source).apply { putString("specific_class", "") }
        call.proceed(args)
    }
    deoptimize(entry)
}
