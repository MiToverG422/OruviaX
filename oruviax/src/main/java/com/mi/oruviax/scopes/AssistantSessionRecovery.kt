package com.mi.oruviax.scopes

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.IInterface
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.method
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicBoolean

private const val SESSION_TAG = "OruviaX-Assistant"
private const val CALLBACK_DESCRIPTOR = "com.android.internal.app.IVoiceInteractionSessionShowCallback"
private const val SHOW_TIMEOUT_MS = 5_000L
private const val BIND_TIMEOUT_MS = 2_000L
private const val BIND_POLL_MS = 100L

/** Watches native Google assistant show callbacks and recovers a stale binding once on timeout. */
internal object AssistantSessionRecovery {
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val replaying = ThreadLocal<Boolean>()
    private var pending: ShowAttempt? = null

    fun prepare(stub: Any, method: Method, args: Array<Any?>, enabledForType: (Int) -> Boolean) {
        if (replaying.get() == true) return
        cancel()
        if (args.size != 5 || args[3] != null) return
        val bundle = args[0] as? Bundle ?: return
        val invocationType = bundle.getInt("invocation_type", 0)
        if (!enabledForType(invocationType)) return
        val component = currentComponent(stub) ?: return
        if (component.packageName != Hosts.GoogleApp) return
        val userId = readField(stub, "mCurUser") as? Int ?: return
        val savedArgs = args.copyOf().also { it[0] = Bundle(bundle) }
        val attempt = ShowAttempt(stub, method, savedArgs, component, userId, invocationType, 0, enabledForType)
        args[3] = attempt.callback
        handler.post { arm(attempt) }
    }

    fun finishRequest(callback: Any?, accepted: Boolean, error: Throwable?) {
        handler.post {
            val attempt = pending ?: return@post
            if (attempt.callback !== callback) return@post
            if (error != null) {
                attempt.cancel()
                pending = null
            } else if (!accepted) {
                attempt.complete(shown = false)
            }
        }
    }

    fun prepareCornerSession(impl: Any, bundle: Bundle?, enabledForCorner: Boolean) {
        if (bundle?.getInt("invocation_type", 0) != 1 || !enabledForCorner) return
        val component = readField(impl, "mComponent") as? ComponentName ?: return
        if (component.packageName != Hosts.GoogleApp) return
        val stub = readField(impl, "mServiceStub") ?: return
        synchronized(stub) {
            val session = readField(impl, "mActiveSession") ?: return
            val token = readField(session, "mToken") as? IBinder ?: return
            runCatching {
                impl.javaClass.method("finishLocked", IBinder::class.java, BOOL)?.invoke(impl, token, false)
            }
        }
    }

    fun cancel() {
        handler.post {
            pending?.cancel()
            pending = null
        }
    }

    fun cancelSession(stub: Any, token: Any?) {
        if (token == null) return
        val matches = runCatching {
            synchronized(stub) {
                val impl = readField(stub, "mImpl") ?: return@synchronized false
                val session = readField(impl, "mActiveSession") ?: return@synchronized false
                readField(session, "mToken") == token
            }
        }.getOrDefault(false)
        if (matches) cancel()
    }

    private fun currentComponent(stub: Any): ComponentName? = runCatching {
        val impl = readField(stub, "mImpl") ?: return@runCatching null
        readField(impl, "mComponent") as? ComponentName
    }.getOrNull()

    private fun arm(attempt: ShowAttempt) {
        pending?.cancel()
        pending = attempt
        if (!attempt.completed.get()) handler.postDelayed(attempt.timeout, SHOW_TIMEOUT_MS)
    }

    private class ShowAttempt(
        val stub: Any,
        val method: Method,
        val args: Array<Any?>,
        val component: ComponentName,
        val userId: Int,
        val invocationType: Int,
        val retry: Int,
        val enabledForType: (Int) -> Boolean,
    ) {
        private val startedAt = SystemClock.uptimeMillis()
        val completed = AtomicBoolean(false)
        val timeout = Runnable { complete(shown = false) }
        val callback: Any = createCallback(method.parameterTypes[3]) { complete(it) }

        fun cancel() {
            completed.set(true)
            handler.removeCallbacks(timeout)
        }

        fun complete(shown: Boolean) {
            if (!completed.compareAndSet(false, true)) return
            handler.post {
                handler.removeCallbacks(timeout)
                if (pending !== this) return@post
                if (shown) {
                    pending = null
                    if (retry > 0) {
                        Log.i(SESSION_TAG, "Recovered Google assistant session in ${SystemClock.uptimeMillis() - startedAt}ms")
                    }
                } else if (retry == 0) {
                    recover()
                } else {
                    pending = null
                    Log.w(SESSION_TAG, "Google assistant did not show after binding recovery")
                }
            }
        }

        private fun stillSelected(): Boolean = runCatching {
            synchronized(stub) {
                val impl = readField(stub, "mImpl") ?: return@synchronized false
                val context = readField(impl, "mContext") as? Context ?: return@synchronized false
                val getStringForUser = Settings.Secure::class.java.method(
                    "getStringForUser",
                    android.content.ContentResolver::class.java,
                    TEXT,
                    INT,
                ) ?: return@synchronized false
                val selected = getStringForUser.invoke(null, context.contentResolver, "voice_interaction_service", userId) as? String
                enabledForType(invocationType) &&
                    readField(stub, "mCurUser") == userId &&
                    currentComponent(stub) == component &&
                    selected?.let(ComponentName::unflattenFromString) == component &&
                    readField(stub, "mTemporarilyDisabled") != true
            }
        }.getOrDefault(false)

        private fun recover() {
            if (!stillSelected()) {
                pending = null
                return
            }
            val identity = Binder.clearCallingIdentity()
            try {
                synchronized(stub) {
                    stub.javaClass.method("switchImplementationIfNeeded", BOOL)?.invoke(stub, true)
                }
                Log.i(SESSION_TAG, "Rebuilding timed-out Google assistant service binding")
                waitForBinding(SystemClock.uptimeMillis() + BIND_TIMEOUT_MS)
            } catch (error: Throwable) {
                pending = null
                Log.w(SESSION_TAG, "Unable to rebuild assistant binding", error)
            } finally {
                Binder.restoreCallingIdentity(identity)
            }
        }

        private fun waitForBinding(deadline: Long) {
            if (pending !== this) return
            if (!stillSelected()) {
                pending = null
                return
            }
            val connected = runCatching {
                synchronized(stub) {
                    val impl = readField(stub, "mImpl") ?: return@synchronized false
                    readField(impl, "mService") != null
                }
            }.getOrDefault(false)
            if (!connected) {
                if (SystemClock.uptimeMillis() < deadline) {
                    handler.postDelayed({ waitForBinding(deadline) }, BIND_POLL_MS)
                } else {
                    pending = null
                    Log.w(SESSION_TAG, "Google assistant binding did not reconnect in time")
                }
                return
            }
            val retryArgs = args.copyOf().also {
                it[0] = Bundle(args[0] as Bundle).apply {
                    putLong("invocation_time_ms", SystemClock.elapsedRealtime())
                }
            }
            val next = ShowAttempt(stub, method, retryArgs, component, userId, invocationType, 1, enabledForType)
            retryArgs[3] = next.callback
            arm(next)
            val identity = Binder.clearCallingIdentity()
            replaying.set(true)
            try {
                method.isAccessible = true
                if (method.invoke(stub, *retryArgs) == false) next.complete(shown = false)
            } catch (error: Throwable) {
                next.cancel()
                pending = null
                Log.w(SESSION_TAG, "Failed to retry assistant session", error)
            } finally {
                replaying.remove()
                Binder.restoreCallingIdentity(identity)
            }
        }
    }

    private fun createCallback(callbackClass: Class<*>, onComplete: (Boolean) -> Unit): Any {
        val stubClass = Class.forName("$CALLBACK_DESCRIPTOR\$Stub", false, callbackClass.classLoader)
        fun transaction(name: String): Int =
            stubClass.getDeclaredField("TRANSACTION_$name").apply { isAccessible = true }.getInt(null)
        val shownCode = transaction("onShown")
        val failedCode = transaction("onFailed")
        val binder = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                if (code == IBinder.INTERFACE_TRANSACTION) {
                    reply?.writeString(CALLBACK_DESCRIPTOR)
                    return true
                }
                if (code == shownCode || code == failedCode) {
                    data.enforceInterface(CALLBACK_DESCRIPTOR)
                    onComplete(code == shownCode)
                    return true
                }
                return super.onTransact(code, data, reply, flags)
            }
        }
        return Proxy.newProxyInstance(callbackClass.classLoader, arrayOf(callbackClass)) { proxy, method, args ->
            when (method.name) {
                "asBinder" -> binder
                "onShown" -> onComplete(true)
                "onFailed" -> onComplete(false)
                "toString" -> "OruviaX-AssistantShowCallback"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                else -> null
            }
        }.also { binder.attachInterface(it as IInterface, CALLBACK_DESCRIPTOR) }
    }

    private fun readField(target: Any, name: String): Any? =
        runCatching { target.javaClass.field(name)?.get(target) }.getOrNull()
}
