package com.mi.oruviax.scopes

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import org.luckypray.dexkit.result.MethodData

private const val PLAYER = "com.oplus.games.musicplayer.main."

internal fun AppHost.gameMusic() {
    group("game music card", Option.GameMusic) {
        val resolver = symbols.find("whitelistedPackages loaded size=").singleOrNull { it.paramCount == 0 }
        if (resolver == null) sharedMusicCard() else legacyMusicCard(resolver)
    }
}

// Games 11.2+ shares the media-app catalogue with volume and audio-gain features.
// The two music-card readers alone receive an expanded view of supported players.
private fun AppHost.sharedMusicCard() {
    val sessions = lookup("java.lang.Object", listOf("java.lang.Object"),
        "buildMediaAppModelList start", "media_controller_config_black")
    val dispatch = symbols.find("actualDispatchController. controller = ", "MediaControllerManager")
        .single { it.returnTypeName == "void" && it.paramCount == 1 }
    val readers = listOf(sessions, dispatch)
    check(sessions.name == "invokeSuspend" && readers.all { it.className.startsWith(PLAYER) })
    val common = readers.map { reader -> reader.usingFields.map { it.field }.associateBy { it.descriptor } }
    val fields = common.first().filterKeys { it in common.last() }.values.map { it.getFieldInstance(loader) }
    val players = fields.single { it.type == Set::class.java && !Modifier.isStatic(it.modifiers) }
    val source = fields.single { field ->
        Modifier.isStatic(field.modifiers) && field.type.isInterface &&
            field.type.methods.any { it.name == "getValue" && it.parameterCount == 0 && it.returnType == Any::class.java }
    }.apply { isAccessible = true }
    val resolve = source.type.getMethod("getValue").apply { isAccessible = true }
    val filter = GameMusicRead(players) { enabled(Option.GameMusic) }
    readers.forEach { data ->
        guarded(reflect(data), Option.GameMusic) { call ->
            val config = runCatching { resolve.invoke(source.get(null)) }.getOrNull()
            filter.read(config) { call.proceed() }
        }
        callers(data)
    }
}

private fun player(candidate: Any?) = candidate is String && candidate.isNotEmpty()

private class CardSet(private val stock: Set<*>, private val active: () -> Boolean) : Set<Any?> by stock {
    override fun contains(element: Any?) = if (active()) player(element) else stock.contains(element)
    override fun equals(other: Any?) = stock == other
    override fun hashCode() = stock.hashCode()
    override fun toString() = stock.toString()
}

private class CardList(private val stock: List<*>, private val active: () -> Boolean) : List<Any?> by stock {
    override fun contains(element: Any?) = if (active()) player(element) else stock.contains(element)
    override fun equals(other: Any?) = stock == other
    override fun hashCode() = stock.hashCode()
    override fun toString() = stock.toString()
}

/** Multiple readers may overlap. Never hold the lock while the player calls into the host,
 * and never overwrite a replacement config if the host refreshed its catalogue mid-read. */
internal class GameMusicRead(private val field: Field, private val enabled: () -> Boolean) {
    private val active = ThreadLocal<Boolean>()
    private var readers = 0
    private var target: Any? = null
    private var original: Set<*>? = null
    private var view: Set<*>? = null

    init { field.isAccessible = true }

    fun <T> read(config: Any?, block: () -> T): T {
        if (config == null || !runCatching { enter(config) }.getOrDefault(false)) return block()
        return try {
            active.during(true, block)
        } finally {
            leave(config)
        }
    }

    @Synchronized private fun enter(config: Any): Boolean {
        val current = field.get(config) as? Set<*> ?: return false
        if (readers == 0) {
            val temporary = CardSet(current) { active.get() == true && enabled() }
            field.set(config, temporary)
            target = config
            original = current
            view = temporary
        } else if (target !== config || current !== view) return false
        readers++
        return true
    }

    @Synchronized private fun leave(config: Any) {
        if (--readers > 0) return
        try {
            if (field.get(config) === view) field.set(config, original)
        } finally {
            target = null
            original = null
            view = null
        }
    }
}

private fun AppHost.legacyMusicCard(resolver: MethodData) {
    val scope = ThreadLocal<Boolean>()
    fun reading() = scope.get() == true && enabled(Option.GameMusic)
    val names = symbols.find("media_controller_config").single {
        it.paramCount == 0 && it.returnTypeName == "java.util.List" && "media_controller_config_black" !in it.usingStrings
    }
    val controllers = symbols.find("getMediaAppsFromControllers begin sessionCount=").single {
        it.paramTypeNames == listOf("java.util.Collection", "android.content.pm.PackageManager",
            "android.content.res.Resources")
    }
    guarded(reflect(names), Option.GameMusic) { call ->
        val result = call.proceed()
        if (result is List<*> && reading()) CardList(result, ::reading) else result
    }
    guarded(reflect(controllers), Option.GameMusic) { call -> scope.during(true) { call.proceed() } }

    if (resolver.returnTypeName == "java.util.Set") {
        guarded(reflect(resolver), Option.GameMusic) { call ->
            val result = call.proceed()
            if (result is Set<*>) CardSet(result) { enabled(Option.GameMusic) } else result
        }
    } else {
        // Early 11.x writes the set into a static cache instead of returning it.
        val cache = resolver.usingFields.map { it.field }.distinctBy { it.descriptor }
            .filter { it.typeName == "java.util.Set" && it.className != resolver.className }
            .map { it.getFieldInstance(loader) }.single { Modifier.isStatic(it.modifiers) }.apply { isAccessible = true }
        val config = resolver.invokes.distinctBy { it.descriptor }.single {
            it.returnTypeName == "java.lang.Object" && it.paramCount == 3 &&
                it.paramTypeNames.take(2) == listOf("java.lang.String", "java.util.Map")
        }
        fun wrap(stock: Set<*>) = if (stock is CardSet) stock else CardSet(stock) { enabled(Option.GameMusic) }
        guarded(reflect(config), Option.GameMusic) { call ->
            val result = call.proceed()
            if (reading() && call.getArg(0) == "media_controller_config" && result is Set<*>) wrap(result)
            else result
        }
        guarded(reflect(resolver), Option.GameMusic) { call ->
            synchronized(cache) {
                val current = cache.get(null)
                if (current is Set<*> && current !is CardSet) cache.set(null, wrap(current))
            }
            scope.during(true) { call.proceed() }
        }
    }
    listOf(names, controllers, resolver).forEach { callers(it) }
}
