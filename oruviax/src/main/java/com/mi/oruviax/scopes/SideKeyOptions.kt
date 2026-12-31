package com.mi.oruviax.scopes

import android.app.Application
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserHandle
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import com.mi.oruviax.R
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.slot

private const val SIDE_KEY_STRATEGY = "com.android.server.policy.StrategyActionButtonKeyLaunchApp"

internal fun AppHost.sideKeySystem() = group("dedicated side key", Option.SideKey) {
    val strategyClass = type(SIDE_KEY_STRATEGY) ?: return@group
    val intercept = strategyClass.getDeclaredMethod(
        "actionInterceptKeyBeforeQueueing",
        KeyEvent::class.java, INT, INT, BOOL, BOOL,
    )
    check(intercept.returnType == INT)
    val owner = SideKeySystemOwner(this, strategyClass)
    around(intercept) { call ->
        val event = call.getArg(0) as? KeyEvent ?: return@around call.proceed()
        if (event.keyCode != SideKeyRules.RAW_KEY) return@around call.proceed()
        val strategy = call.thisObject ?: return@around call.proceed()
        val consumed = runCatching { owner.handle(strategy, event) }.onFailure {
            owner.abort()
            Log.w("OruviaX-SideKey", "Side key handler failed, native dispatch retained", it)
        }.getOrDefault(false)
        if (consumed) 0 else call.proceed()
    }
    check(installed(intercept))
    deoptimize(intercept)
    onOptionChange(Option.SideKey) { active ->
        if (!active) owner.abort()
    }
}

private class SideKeySystemOwner(private val host: AppHost, strategyClass: Class<*>) {
    private val getContext = checkNotNull(strategyClass.method("getContext"))
    private val checkConditions = strategyClass.getDeclaredMethod("checkInterceptConditions", BOOL).apply { isAccessible = true }
    private val nativePressed = strategyClass.slot("mHasProcessedDownEvent")
    private val inject = checkNotNull(strategyClass.method("injectActionButtonPressKeyEvent", KeyEvent::class.java))
    private val currentUser = checkNotNull(host.require("android.app.ActivityManager").method("getCurrentUser"))
    private val userOf = checkNotNull(UserHandle::class.java.method("of", INT))
    private val sendBroadcastAsUser = checkNotNull(
        Context::class.java.method("sendBroadcastAsUser", Intent::class.java, UserHandle::class.java, TEXT),
    )
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val machine = SideKeyGestureMachine()
    private var context: Context? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var stockLong = false
    private var stockDownAt = 0L
    private var suppressUp = false
    private var pressExpiresAt: Long? = null

    private val timer = Runnable {
        synchronized(this) {
            runCatching {
                val now = SystemClock.uptimeMillis()
                if (host.enabled(Option.SideKey) && (pressExpiresAt == null || now < pressExpiresAt!!)) {
                    emit(machine.advance(now))
                } else {
                    suppressUp = machine.isPressed
                    emit(machine.up(now, cancelled = true))
                    machine.reset()
                    pressExpiresAt = null
                }
                schedule()
            }.onFailure {
                abort()
                Log.w("OruviaX-SideKey", "Side key timer failed", it)
            }
        }
    }

    @Synchronized fun handle(strategy: Any, event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) suppressUp = false
        if (event.action == KeyEvent.ACTION_UP && suppressUp) {
            suppressUp = false
            return true
        }
        if (nativePressed.getBoolean(strategy)) return false
        if (!machine.isPressed && !host.enabled(Option.SideKey)) return false
        if (event.repeatCount != 0) return true
        val now = SystemClock.uptimeMillis()
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (machine.isPressed) return true
                val ctx = getContext.invoke(strategy) as? Context ?: return false
                if (checkConditions.invoke(strategy, true) != null) return true
                context = ctx
                if (wakeLock == null) {
                    wakeLock = ctx.getSystemService(PowerManager::class.java)
                        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OruviaX:SideKey")
                }
                if (wakeLock?.isHeld != true) wakeLock?.acquire(5000)
                pressExpiresAt = now + 5000
                emit(machine.down(now, host.prefs.sideKey))
            }
            KeyEvent.ACTION_UP -> {
                if (!machine.isPressed) return true
                emit(machine.up(now, event.isCanceled || !host.enabled(Option.SideKey)))
                pressExpiresAt = null
            }
            else -> return false
        }
        schedule()
        return true
    }

    private fun schedule() {
        handler.removeCallbacks(timer)
        listOfNotNull(machine.nextDeadline, pressExpiresAt).minOrNull()?.let { handler.postAtTime(timer, it) }
        if (machine.isIdle && wakeLock?.isHeld == true) wakeLock?.release()
    }

    private fun emit(commands: List<SideKeyCommand>) {
        commands.forEach { command ->
            when (command) {
                SideKeyCommand.StockTap -> {
                    nativeEvent(SideKeyRules.TAP_KEY, KeyEvent.ACTION_DOWN)
                    nativeEvent(SideKeyRules.TAP_KEY, KeyEvent.ACTION_UP)
                }
                SideKeyCommand.StockLongDown -> {
                    stockDownAt = SystemClock.uptimeMillis()
                    stockLong = true
                    nativeEvent(SideKeyRules.LONG_KEY, KeyEvent.ACTION_DOWN)
                }
                SideKeyCommand.StockLongUp -> {
                    nativeEvent(SideKeyRules.LONG_KEY, KeyEvent.ACTION_UP)
                    stockLong = false
                }
                is SideKeyCommand.Run -> {
                    val ctx = context ?: return@forEach
                    val user = userOf.invoke(null, currentUser.invoke(null)) as UserHandle
                    val intent = Intent(SideKeyRules.BROADCAST).setPackage(Hosts.Ui)
                        .putExtra("action", command.binding.action.id)
                        .putExtra("package", command.binding.packageName)
                        .putExtra("timestamp", SystemClock.uptimeMillis())
                    sendBroadcastAsUser.invoke(ctx, intent, user, SideKeyRules.PERMISSION)
                }
            }
        }
    }

    private fun nativeEvent(code: Int, action: Int) {
        val now = SystemClock.uptimeMillis()
        inject.invoke(
            null,
            KeyEvent(
                if (code == SideKeyRules.LONG_KEY) stockDownAt else now,
                now, action, code, 0, 0, -1, 0, 0, 257,
            ),
        )
    }

    @Synchronized fun abort() {
        handler.removeCallbacks(timer)
        if (stockLong) runCatching { nativeEvent(SideKeyRules.LONG_KEY, KeyEvent.ACTION_UP) }
        stockLong = false
        machine.reset()
        pressExpiresAt = null
        suppressUp = false
        if (wakeLock?.isHeld == true) runCatching { wakeLock?.release() }
    }
}

internal fun AppHost.sideKeySystemUi() = group("side key actions", Option.SideKey) {
    val owner = SideKeySystemUiOwner(this)
    // ColorOS 17 renamed SystemUIApplication to SystemUIApplicationImpl; hook Application.onCreate
    // and check ActivityThread.currentApplication() to work across ColorOS 14-17.
    val onCreate = Application::class.java.getDeclaredMethod("onCreate")
    after(onCreate) { call, _ ->
        val app = call.thisObject as? Application ?: return@after
        if (app.packageName == Hosts.Ui) owner.attach(app)
    }
    val current = runCatching {
        require("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Context
    }.getOrNull()
    if (current?.packageName == Hosts.Ui) owner.attach(current)
}

private class SideKeySystemUiOwner(private val host: AppHost) {
    @Volatile private var context: Context? = null
    private val main = Handler(Looper.getMainLooper())
    private var cameras: CameraManager? = null
    private val torchStates = mutableMapOf<String, Boolean>()

    private val torch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            torchStates[cameraId] = enabled
        }
        override fun onTorchModeUnavailable(cameraId: String) {
            torchStates.remove(cameraId)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != SideKeyRules.BROADCAST || !host.enabled(Option.SideKey)) return
            val age = SystemClock.uptimeMillis() - intent.getLongExtra("timestamp", -1)
            if (age !in 0..2000) return
            val action = SideKeyAction.parse(intent.getStringExtra("action"))
            runCatching {
                execute(context, SideKeyBinding(action, intent.getStringExtra("package").orEmpty()))
            }.onFailure {
                Log.w("OruviaX-SideKeyUI", "Side key action ${action.id} failed", it)
                toast(context, R.string.side_key_action_failed, "侧键操作执行失败", "Side key action failed")
            }
        }
    }

    @Synchronized fun attach(ctx: Context) {
        if (context != null) return
        runCatching {
            ctx.registerReceiver(
                receiver,
                IntentFilter(SideKeyRules.BROADCAST),
                SideKeyRules.PERMISSION,
                main,
                Context.RECEIVER_EXPORTED,
            )
            context = ctx
            cameras = ctx.getSystemService(CameraManager::class.java)
            runCatching { cameras?.registerTorchCallback(torch, main) }
                .onFailure { Log.w("OruviaX-SideKeyUI", "Flashlight state listener unavailable", it) }
        }.onFailure { Log.w("OruviaX-SideKeyUI", "Could not register side key receiver", it) }
    }

    private fun execute(ctx: Context, binding: SideKeyBinding) {
        when (binding.action) {
            SideKeyAction.Stock, SideKeyAction.None -> Unit
            SideKeyAction.Flashlight -> {
                val manager = checkNotNull(cameras)
                val candidates = manager.cameraIdList.filter {
                    manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
                val id = candidates.firstOrNull {
                    manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                        CameraCharacteristics.LENS_FACING_BACK
                } ?: candidates.firstOrNull() ?: error("No flashlight")
                check(id in torchStates) { "Flashlight state is unavailable" }
                manager.setTorchMode(id, torchStates[id] != true)
            }
            SideKeyAction.MediaPlayPause, SideKeyAction.MediaPrevious, SideKeyAction.MediaNext -> {
                val code = when (binding.action) {
                    SideKeyAction.MediaPrevious -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    SideKeyAction.MediaNext -> KeyEvent.KEYCODE_MEDIA_NEXT
                    else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                }
                val audio = checkNotNull(ctx.getSystemService(AudioManager::class.java))
                val now = SystemClock.uptimeMillis()
                audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
                audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
            }
            SideKeyAction.LockScreen -> {
                val power = checkNotNull(ctx.getSystemService(PowerManager::class.java))
                PowerManager::class.java.getMethod("goToSleep", java.lang.Long.TYPE)
                    .invoke(power, SystemClock.uptimeMillis())
            }
            SideKeyAction.DoNotDisturb -> {
                val manager = checkNotNull(ctx.getSystemService(NotificationManager::class.java))
                manager.setInterruptionFilter(
                    if (manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL)
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    else NotificationManager.INTERRUPTION_FILTER_ALL,
                )
            }
            SideKeyAction.Notifications, SideKeyAction.ControlCenter -> {
                val locked = ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
                if (locked) {
                    toast(ctx, R.string.side_key_unlock_required, "请先解锁屏幕", "Unlock device first")
                    wake(ctx)
                    return
                }
                val status = ctx.getSystemService("statusbar") ?: error("No status bar service")
                if (binding.action == SideKeyAction.Notifications) {
                    status.javaClass.getMethod("expandNotificationsPanel").invoke(status)
                } else {
                    status.javaClass.getMethod("expandSettingsPanel", TEXT).invoke(status, null)
                }
            }
            SideKeyAction.Screenshot -> {
                if (ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) {
                    toast(ctx, R.string.side_key_unlock_required, "请先解锁屏幕", "Unlock device first")
                    return
                }
                val type = host.require("com.oplus.screenshot.OplusScreenshotManager")
                val manager = type.getMethod("getInstance").invoke(null)
                type.getMethod("takeScreenshot", Bundle::class.java).invoke(
                    manager,
                    Bundle().apply { putString("screenshot_source", "OruviaX_side_key") },
                )
            }
            else -> launch(ctx, binding)
        }
    }

    private fun launch(ctx: Context, binding: SideKeyBinding) {
        val choices = if (binding.action == SideKeyAction.App) {
            if (!SideKeyRules.validPackage(binding.packageName)) {
                toast(ctx, R.string.side_key_select_app, "请先选择应用", "Select an app first")
                return
            }
            listOfNotNull(ctx.packageManager.getLaunchIntentForPackage(binding.packageName))
        } else {
            SideKeyPresetIntents.candidates(binding.action)
        }
        val intent = choices.firstOrNull { candidate ->
            val activity = ctx.packageManager.resolveActivity(candidate, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            activity?.enabled == true && activity.exported && activity.packageName == candidate.`package`
        } ?: run {
            toast(ctx, R.string.side_key_app_unavailable, "目标应用未安装或不可用", "Target app unavailable")
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val starterType = host.require("com.android.systemui.plugins.ActivityStarter")
        val dependency = host.require("com.android.systemui.Dependency")
        val starter = runCatching {
            dependency.getMethod("get", Class::class.java).invoke(null, starterType)
        }.getOrElse {
            val instance = checkNotNull(dependency.slot("sDependency").get(null))
            runCatching {
                dependency.getDeclaredMethod("getDependencyInner", Any::class.java).apply { isAccessible = true }
                    .invoke(instance, starterType)
            }.getOrElse {
                val lazy = checkNotNull(dependency.field("mActivityStarter")?.get(instance))
                lazy.javaClass.getMethod("get").invoke(lazy)
            }
        }
        wake(ctx)
        starterType.getMethod("postStartActivityDismissingKeyguard", Intent::class.java, INT)
            .invoke(starter, intent, 0)
    }

    private fun wake(ctx: Context) {
        val power = ctx.getSystemService(PowerManager::class.java) ?: return
        if (!power.isInteractive) {
            PowerManager::class.java.getMethod("wakeUp", java.lang.Long.TYPE, INT, TEXT)
                .invoke(power, SystemClock.uptimeMillis(), 2, "OruviaX:SideKey")
        }
    }

    private fun toast(ctx: Context, id: Int, zh: String, en: String) {
        Toast.makeText(ctx, HostLabels(ctx)[id, zh, en], Toast.LENGTH_SHORT).show()
    }
}
