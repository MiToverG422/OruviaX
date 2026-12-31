package com.mi.oruviax.scopes

import android.Manifest
import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.methodsNamed
import com.mi.oruviax.launcher.icons.slot
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val MAGAZINE = "com.heytap.pictorial."
private const val KEYGUARD = "com.oplus.systemui.keyguard."
private const val ROTATION = KEYGUARD + "wallpaper.pictorial."
private const val HELPER = ROTATION + "PictorialWallpaperHelper"
private const val CLOCK = KEYGUARD + "clockstyle.KeyguardStyleClockControllerImpl"

internal fun AppHost.pictorialOptions() {
    when (name) {
        Hosts.Pictorial -> {
            group("magazine save", Option.PictorialWatermark) { pictorialSave() }
            group("magazine apply", Option.PictorialSync) {
                val methods = WallpaperManager::class.java.methodsNamed("setStream", "setBitmap").filter {
                    it.parameterCount >= 4 && it.parameterTypes.slice(1..3) == listOf(Rect::class.java, BOOL, INT)
                }
                check(methods.isNotEmpty())
                methods.forEach { method ->
                    guarded(method, Option.PictorialSync) { call ->
                        if (call.getArg(3) != WallpaperManager.FLAG_LOCK) call.proceed()
                        else call.proceed(call.args.toTypedArray().apply {
                            this[3] = WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM
                        })
                    }
                }
            }
        }
        Hosts.Ui -> {
            group("magazine rotation", Option.PictorialSync, Option.PictorialColor) { pictorialChanges() }
            group("magazine screen off", Option.PictorialOff) { pictorialOff() }
            group("magazine clock", Option.PictorialClock) { pictorialStyle() }
        }
    }
}

private fun AppHost.pictorialSave() {
    val save = require(MAGAZINE + "ui.media.SavePictureManager").methodsNamed("saveBitmap").single {
        it.parameterCount == 6 && it.parameterTypes[3] == Bitmap::class.java
    }
    // 40.10 renamed BitmapUtils to n0. Resolve future renames only inside this save operation.
    val signature = arrayOf(Context::class.java, Bitmap::class.java, TEXT, INT, INT, INT, INT, INT)
    val compose = listOf("BitmapUtils", "n0").firstNotNullOfOrNull { simple ->
        type(MAGAZINE + "utils." + simple)?.declares("k", Bitmap::class.java, *signature)
    } ?: reflect(symbols.data(save).invokes.distinctBy { it.descriptor }.single {
        it.className.startsWith(MAGAZINE + "utils.") && it.returnTypeName == Bitmap::class.java.name &&
            it.paramTypeNames == signature.map { parameter -> parameter.name }
    })
    val inSave = ThreadLocal<Boolean>()
    guarded(save, Option.PictorialWatermark) { call -> inSave.during(true) { call.proceed() } }
    guarded(compose, Option.PictorialWatermark) { call ->
        val source = call.getArg(1) as? Bitmap
        if (inSave.get() != true || source == null || source.isRecycled) return@guarded call.proceed()
        // The caller recycles the output and source independently.
        runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: call.proceed()
    }
    deoptimize(save)
}

private fun AppHost.pictorialStyle() {
    bind("magazine style controller") {
        val check = exact(ROTATION + "PictorialMediator", "isAutoPlaySwitchOn", BOOL)
        guarded(check, Option.PictorialClock) { call ->
            if (Thread.currentThread().stackTrace.any { it.className == CLOCK || it.className.startsWith("$CLOCK\$") })
                false else call.proceed()
        }
        deopt(CLOCK, "loadDeepSceneryImage", "loadClock", "loadConfig", "onInit", "sendKeyguardStateCommands")
    }
    type("com.oplus.keyguard.plugin.ClockPlugin")?.declares("setPictorialAutoPlayEnable", UNIT, BOOL)?.let {
        guarded(it, Option.PictorialClock) { call -> call.proceed(arrayOf<Any>(false)) }
    }
}

private fun AppHost.pictorialOff() {
    val helper = require(HELPER)
    val update = checkNotNull(helper.declares("updateAndFetchWallpaper", UNIT, TEXT, BOOL))
    val active = checkNotNull(helper.declares("isEnableLockScreen", BOOL))
    val requested = ThreadLocal<Boolean>()
    guarded(update, Option.PictorialOff) { call ->
        if (call.getArg(0) != "screen_off") return@guarded call.proceed()
        if (requested.get() != null) requested.set(true)
        call.proceed(arrayOf<Any>("screen_off", true))
    }
    val observer = type("$HELPER\$3") ?: return
    val outer = observer.field("this\$0")?.takeIf { it.type == helper } ?: return
    val off = observer.declares("onScreenTurnedOff", UNIT) ?: return
    guarded(off, Option.PictorialOff) { call ->
        requested.during(false) {
            val result = call.proceed()
            if (requested.get() != true && enabled(Option.PictorialOff)) bind("prepare magazine wallpaper") {
                val owner = outer.get(call.thisObject)
                if (active.invoke(owner) == true) update.invoke(owner, "screen_off", true)
            }
            result
        }
    }
    deoptimize(off)
}

private fun AppHost.pictorialChanges() {
    val helper = require(HELPER)
    val current = checkNotNull(helper.declares("getCurrentSourceKey", TEXT))
    val snapshot = checkNotNull(helper.declares("copyWallpaperBitmapSafely", Bitmap::class.java))
    val context = helper.slot("mContext")
    val queue = HomeWallpaperQueue(this)
    val main = Handler(Looper.getMainLooper())
    val lastColor = AtomicReference<String>()
    val clock = AtomicReference(WeakReference<Any>(null))
    type(CLOCK)?.let { controller ->
        (controller.declaredConstructors.toList() +
            controller.methodsNamed("updateDynamicMixColorState", "loadClock", "loadConfig", "onInit")).forEach {
            after(it) { call, _ -> call.thisObject?.let { owner -> clock.set(WeakReference(owner)) } }
        }
    }
    onOptionChange(Option.PictorialColor) { lastColor.set(null) }
    onOptionChange(Option.PictorialSync) { queue.reset() }
    after(snapshot) { call, result ->
        val image = result as? Bitmap ?: return@after
        if (image.isRecycled || !(enabled(Option.PictorialSync) || enabled(Option.PictorialColor))) return@after
        val key = (current.invoke(call.thisObject) as? String)?.takeIf { it.isNotBlank() } ?: return@after
        if (enabled(Option.PictorialColor) && lastColor.getAndSet(key) != key) main.post {
            if (enabled(Option.PictorialColor) && lastColor.get() == key) bind("refresh magazine colors") {
                try {
                    val owner = clock.get().get() ?: existingClock().also { clock.set(WeakReference(it)) }
                    owner.javaClass.method("updateDynamicMixColorState")?.invoke(owner)
                    val delivery = owner.javaClass.slot("wallpaperDeliveryController").get(owner)
                    checkNotNull(delivery.javaClass.method("handleWallpaperBitmapRequest")).invoke(delivery)
                } catch (error: Throwable) {
                    lastColor.compareAndSet(key, null)
                    throw error
                }
            }
        }
        if (enabled(Option.PictorialSync)) queue.submit(key, context.get(call.thisObject) as Context, image)
    }
    val changed = helper.declares("onWallpaperChange", UNIT, INT) ?: return
    val isActive = checkNotNull(helper.declares("isEnableLockScreen", BOOL))
    after(changed) { call, _ ->
        if ((enabled(Option.PictorialSync) || enabled(Option.PictorialColor)) && isActive.invoke(call.thisObject) == true)
            (snapshot.invoke(call.thisObject) as? Bitmap)?.recycle()
    }
    deoptimize(changed)
    deopt("$HELPER\$\$ExternalSyntheticLambda1", "onTypeChange")
}

private fun AppHost.existingClock(): Any {
    val dependency = require("com.android.systemui.DependencyEx").slot("sDependency").get(null)
    val type = require("com.android.keyguard.OplusKeyguardDependencyEx")
    val owner = dependency.javaClass.getMethod("getDependency", Class::class.java).invoke(dependency, type)
    return checkNotNull(type.getMethod("getKeyguardStyleClockController").invoke(owner))
}

/** WallpaperManager can block while encoding. Retain at most one replacement frame during a write. */
private class HomeWallpaperQueue(private val app: AppHost) {
    private class Frame(val key: String, val context: Context, val image: Bitmap)
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "OruviaX-Wallpaper").apply { isDaemon = true } }
    private val running = AtomicBoolean()
    private val latest = AtomicReference<Frame>()
    private val revision = AtomicReference<String>()

    @Synchronized fun reset() {
        revision.set(null)
        latest.getAndSet(null)?.image?.recycle()
    }

    @Synchronized fun submit(key: String, context: Context, source: Bitmap) {
        if (key == revision.get() || !app.enabled(Option.PictorialSync)) return
        val copy = source.copy(Bitmap.Config.ARGB_8888, false) ?: return
        revision.set(key)
        latest.getAndSet(Frame(key, context, copy))?.image?.recycle()
        schedule()
    }

    @SuppressLint("MissingPermission")
    private fun schedule() {
        if (!running.compareAndSet(false, true)) return
        worker.execute {
            try {
                while (true) {
                    val frame = latest.getAndSet(null) ?: break
                    try {
                        if (app.enabled(Option.PictorialSync) && revision.get() == frame.key &&
                            frame.context.checkSelfPermission(Manifest.permission.SET_WALLPAPER) == PackageManager.PERMISSION_GRANTED) {
                            WallpaperManager.getInstance(frame.context)
                                .setBitmap(frame.image, null, true, WallpaperManager.FLAG_SYSTEM)
                        }
                    } catch (error: Throwable) {
                        revision.compareAndSet(frame.key, null)
                        app.bind("apply magazine wallpaper") { throw error }
                    } finally {
                        frame.image.recycle()
                    }
                }
            } finally {
                running.set(false)
                if (latest.get() != null) schedule()
            }
        }
    }
}
