package com.mi.oruviax.scopes

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.mi.oruviax.R
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.slot
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import java.util.function.Consumer

internal object AppLockDelayRules {
    const val NATIVE_MODE = "access_control_lock_mode"
    const val DELAY = "onextbox_app_lock_delay_ms"
    const val ROW = "key_app_lock_time"
    val durations = listOf(60_000L, 300_000L)

    fun token(delay: Long) = "oruviax_app_lock_after_$delay"
    fun fromToken(value: Any?): Long? = durations.firstOrNull {
        value == token(it) || value == "onextbox_app_lock_after_$it"
    }
    fun valid(delay: Long) = delay.takeIf { it in durations } ?: 0L
    fun selected(context: Context): Long =
        if (Settings.Secure.getInt(context.contentResolver, NATIVE_MODE, 1) == 0)
            valid(Settings.Secure.getLong(context.contentResolver, DELAY, 0L))
        else 0L

    fun label(context: Context, delay: Long): String {
        val minutes = (delay / 60_000).toInt()
        return HostLabels(context).format(
            R.string.app_lock_delay_after_minutes,
            "退出应用 %d 分钟后",
            "%d min after leaving app",
            minutes,
        )
    }

    fun saveError(context: Context): String = HostLabels(context)[
        R.string.app_lock_delay_save_failed,
        "无法保存应用锁延时设置",
        "Could not save app lock timeout",
    ]
}

internal object AppLockDelayMenuOptions {
    data class Options(val entries: Array<CharSequence>, val values: Array<CharSequence>)

    fun build(
        entries: Array<CharSequence>,
        values: Array<CharSequence>,
        enabled: Boolean,
        label: (Long) -> String,
    ): Options {
        require(entries.size == 2 && values.size == 2)
        return if (enabled) {
            Options(
                entries + AppLockDelayRules.durations.map(label),
                values + AppLockDelayRules.durations.map(AppLockDelayRules::token),
            )
        } else {
            Options(entries.copyOf(), values.copyOf())
        }
    }

    fun persist(value: String, nativeExitValue: String): String =
        if (AppLockDelayRules.fromToken(value) != null) nativeExitValue else value
}

/** Owns deadlines only; it never creates an authentication grant. */
internal class AppLockDelayPolicy(private val capacity: Int = 256) {
    companion object {
        fun isVisibilityExit(reason: Any?) = reason == "notVisible"
    }

    data class Key(val user: Int, val pkg: String)
    data class Lease(val start: Long, val deadline: Long, val serial: Long) {
        val duration: Long get() = deadline - start
        fun expired(now: Long) = now < start || now >= deadline
        fun requiresRelock(now: Long, selectedDelay: Long) = expired(now) || selectedDelay != duration
    }

    private val leases = linkedMapOf<Key, Lease>()
    private var serial = 0L

    @Synchronized fun defer(key: Key, now: Long, delay: Long, authenticated: Boolean): Lease? {
        if (!authenticated || key.user < 0 || key.pkg.isBlank() || now < 0 || AppLockDelayRules.valid(delay) == 0L) {
            return null
        }
        leases[key]?.let { return it.takeUnless { old -> old.requiresRelock(now, delay) } }
        if (leases.size >= capacity || now > Long.MAX_VALUE - delay) return null
        return Lease(now, now + delay, ++serial).also { leases[key] = it }
    }

    @Synchronized fun current(key: Key) = leases[key]
    @Synchronized fun hasPending() = leases.isNotEmpty()
    @Synchronized fun cancel(key: Key) = leases.remove(key)
    @Synchronized fun snapshot(): Map<Key, Lease> = leases.toMap()
    @Synchronized fun forget(user: Int, pkg: String?, allUsers: Boolean) {
        leases.keys.removeAll { allUsers || (it.user == user && (pkg == null || it.pkg == pkg)) }
    }
}

private var appLockMenuInstalled = false

internal fun AppHost.appLockDelayMenu() {
    if (name != Hosts.SafeCenter || appLockMenuInstalled) return
    // Install even when disabled so stale custom values are never persisted and live toggle-on works.
    appLockMenuInstalled = true
    bindFeature("app lock delay menu", Option.AppLockDelay) {
        AppLockMenuSession(this).install()
    }
}

private class AppLockMenuSession(private val host: AppHost) {
    private data class Row(val entries: Array<CharSequence>, val values: Array<CharSequence>, val groups: IntArray?)

    private val rows = WeakHashMap<Any, Row>()
    private val main = Handler(Looper.getMainLooper())
    private var updating = false
    private val refreshAll = Runnable { rows.keys.toList().forEach(::refresh) }

    private lateinit var getKey: java.lang.reflect.Method
    private lateinit var getContext: java.lang.reflect.Method
    private lateinit var getEntries: java.lang.reflect.Method
    private lateinit var getEntryValues: java.lang.reflect.Method
    private lateinit var isPersistent: java.lang.reflect.Method
    private lateinit var setEntryValues: java.lang.reflect.Method
    private lateinit var setEntries: java.lang.reflect.Method
    private lateinit var setValue: java.lang.reflect.Method
    private lateinit var setAssignment: java.lang.reflect.Method
    private lateinit var groupIdsField: java.lang.reflect.Field

    private fun matches(row: Any?) = row != null && getKey.invoke(row) == AppLockDelayRules.ROW
    private fun context(row: Any) = getContext.invoke(row) as Context

    @Suppress("UNCHECKED_CAST")
    private fun remember(row: Any): Row? {
        rows[row]?.let { return it }
        val entries = getEntries.invoke(row) as? Array<CharSequence> ?: return null
        val values = getEntryValues.invoke(row) as? Array<CharSequence> ?: return null
        if (entries.size != 2 || values.size != 2 || isPersistent.invoke(row) != true) return null
        val groups = (groupIdsField.get(row) as? IntArray)?.copyOf()
        return Row(entries.copyOf(), values.copyOf(), groups).also { rows[row] = it }
    }

    private fun selected(row: Any, state: Row): String {
        val context = context(row)
        val delay = if (host.enabled(Option.AppLockDelay)) AppLockDelayRules.selected(context) else 0L
        return if (delay != 0L) AppLockDelayRules.token(delay)
        else state.values[if (Settings.Secure.getInt(context.contentResolver, AppLockDelayRules.NATIVE_MODE, 1) == 1) 1 else 0].toString()
    }

    private fun refresh(row: Any) {
        if (updating) return
        runCatching {
            val state = remember(row) ?: return
            val enabled = host.enabled(Option.AppLockDelay)
            val options = AppLockDelayMenuOptions.build(state.entries, state.values, enabled) {
                AppLockDelayRules.label(context(row), it)
            }
            updating = true
            try {
                val groups = state.groups?.let { original ->
                    IntArray(options.entries.size) { index -> original.getOrElse(index) { -1 } }
                }
                groupIdsField.set(row, groups)
                // COUI rebuilds popup titles in both setters; labels must be applied last.
                setEntryValues.invoke(row, options.values)
                setEntries.invoke(row, options.entries)
                val value = selected(row, state)
                setValue.invoke(row, value)
                val index = options.values.indexOfFirst { it.toString() == value }.coerceAtLeast(0)
                setAssignment.invoke(row, options.entries[index])
            } finally {
                updating = false
            }
        }.onFailure { Log.w("OruviaX-AppLock", "Lock-time menu refresh failed", it) }
    }

    fun install() {
        val menu = host.require("com.coui.appcompat.preference.COUIMenuPreference")
        val preference = host.require("androidx.preference.Preference")
        getKey = checkNotNull(preference.method("getKey"))
        getContext = checkNotNull(preference.method("getContext"))
        getEntries = checkNotNull(menu.method("getEntries"))
        getEntryValues = checkNotNull(menu.method("getEntryValues"))
        isPersistent = checkNotNull(preference.method("isPersistent"))
        setEntryValues = menu.getDeclaredMethod("setEntryValues", Array<CharSequence>::class.java).apply { isAccessible = true }
        setEntries = menu.getDeclaredMethod("setEntries", Array<CharSequence>::class.java).apply { isAccessible = true }
        setValue = menu.getDeclaredMethod("setValue", TEXT).apply { isAccessible = true }
        setAssignment = checkNotNull(menu.method("setAssignment", CharSequence::class.java))
        groupIdsField = menu.slot("mGroupIds")
        val change = preference.getDeclaredMethod("callChangeListener", Any::class.java).apply { isAccessible = true }
        val persist = preference.getDeclaredMethod("persistString", TEXT).apply { isAccessible = true }

        host.after(setEntryValues) { call, _ ->
            if (!updating) runCatching { call.thisObject?.takeIf(::matches)?.let(::refresh) }
        }
        host.around(setValue) { call ->
            if (updating) return@around call.proceed()
            val row = call.thisObject
            val args = call.args.toTypedArray()
            if (row != null && matches(row)) {
                runCatching {
                    val state = remember(row) ?: return@runCatching
                    if (host.enabled(Option.AppLockDelay) || AppLockDelayRules.fromToken(args[0]) != null) {
                        args[0] = selected(row, state)
                    }
                }
            }
            val result = call.proceed(args)
            if (row != null && !updating) runCatching { if (matches(row)) refresh(row) }
            result
        }
        // Never persist extension tokens into native preferences so uninstall remains safe.
        host.around(persist) { call ->
            val raw = call.getArg(0)
            if (AppLockDelayRules.fromToken(raw) == null) return@around call.proceed()
            val row = call.thisObject ?: return@around false
            if (!matches(row)) return@around call.proceed()
            val stock = runCatching { remember(row)?.values?.firstOrNull()?.toString() }.getOrNull()
                ?: return@around false
            val args = call.args.toTypedArray()
            args[0] = AppLockDelayMenuOptions.persist(raw as String, stock)
            call.proceed(args)
        }
        host.around(change) { call ->
            if (!host.enabled(Option.AppLockDelay)) return@around call.proceed()
            val row = call.thisObject ?: return@around call.proceed()
            if (!menu.isInstance(row) || !matches(row) || remember(row) == null) return@around call.proceed()
            val delay = AppLockDelayRules.fromToken(call.getArg(0))
            val context = context(row)
            val saved = runCatching {
                if (delay == null) {
                    check(Settings.Secure.putLong(context.contentResolver, AppLockDelayRules.DELAY, 0L))
                    false
                } else {
                    // All custom choices retain the stock immediate mode as the fallback.
                    check(Settings.Secure.putLong(context.contentResolver, AppLockDelayRules.DELAY, 0L))
                    check(Settings.Secure.putInt(context.contentResolver, AppLockDelayRules.NATIVE_MODE, 0))
                    check(Settings.Secure.putLong(context.contentResolver, AppLockDelayRules.DELAY, delay))
                    true
                }
            }.onFailure {
                runCatching {
                    Toast.makeText(context, AppLockDelayRules.saveError(context), Toast.LENGTH_LONG).show()
                    refresh(row)
                }
                Log.w("OruviaX-AppLock", "Lock-time selection was not saved", it)
            }
            if (saved.isFailure) false
            else if (saved.getOrThrow()) true
            else call.proceed()
        }
        listOf(setEntryValues, setValue, change, persist).forEach(host::deoptimize)
        host.onOptionChange(Option.AppLockDelay) {
            main.removeCallbacks(refreshAll)
            main.post(refreshAll)
        }
    }
}

internal fun AppHost.appLockDelaySystem() = group("app lock delay", Option.AppLockDelay) {
    AppLockSystemSession(this).install()
}

private class AppLockSystemSession(private val host: AppHost) {
    private val policy = AppLockDelayPolicy()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val tasks = hashMapOf<AppLockDelayPolicy.Key, Runnable>()
    private val clearing = ThreadLocal<Any?>()
    private val bypass = ThreadLocal<Boolean>()
    private var service = WeakReference<Any>(null)
    @Volatile private var observedContext: Context? = null
    private var observerFailed = false
    @Volatile private var ready = false

    private lateinit var nativeClear: java.lang.reflect.Method
    private lateinit var changeUserState: java.lang.reflect.Method
    private lateinit var getUserStateLocked: java.lang.reflect.Method
    private lateinit var contextField: java.lang.reflect.Field
    private lateinit var atmsField: java.lang.reflect.Field
    private lateinit var rootWindowField: java.lang.reflect.Field
    private lateinit var globalLockField: java.lang.reflect.Field
    private lateinit var registerObserver: java.lang.reflect.Method
    private lateinit var getIntForUser: java.lang.reflect.Method
    private lateinit var getLongForUser: java.lang.reflect.Method
    private lateinit var pkgField: java.lang.reflect.Field
    private lateinit var userIdField: java.lang.reflect.Field
    private lateinit var visibleRequestedField: java.lang.reflect.Field
    private lateinit var forAllTasks: java.lang.reflect.Method
    private lateinit var shouldBeVisible: java.lang.reflect.Method
    private lateinit var topRunningActivity: java.lang.reflect.Method

    private val secureObserver by lazy {
        object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean, uri: Uri?) { requestDrain() }
        }
    }
    private val drainTask = Runnable { if (ready) service.get()?.let(::drain) }

    private fun requestDrain() {
        if (ready) {
            main.removeCallbacks(drainTask)
            main.post(drainTask)
        }
    }

    @Synchronized private fun remember(owner: Any) {
        if (!ready) return
        if (service.get() !== owner) service = WeakReference(owner)
        if (!host.enabled(Option.AppLockDelay) || observedContext != null || observerFailed) return
        val context = contextField.get(owner) as Context
        runCatching {
            for (key in listOf(AppLockDelayRules.DELAY, AppLockDelayRules.NATIVE_MODE)) {
                registerObserver.invoke(context.contentResolver, Settings.Secure.getUriFor(key), false, secureObserver, -1)
            }
            observedContext = context
        }.onFailure {
            runCatching { context.contentResolver.unregisterContentObserver(secureObserver) }
            observerFailed = true
            Log.w("OruviaX-AppLock", "Delay observer unavailable; retaining immediate relock", it)
        }
    }

    private fun delay(owner: Any, user: Int): Long {
        if (!host.enabled(Option.AppLockDelay) || !ready || observedContext == null) return 0L
        val context = contextField.get(owner) as Context
        val userState = changeUserState.invoke(owner, user) ?: return 0L
        val ownerId = userState.javaClass.slot("mUserHandle").getInt(userState)
        val mode = getIntForUser.invoke(null, context.contentResolver, AppLockDelayRules.NATIVE_MODE, 1, ownerId)
        if (mode != 0) return 0L
        val millis = getLongForUser.invoke(null, context.contentResolver, AppLockDelayRules.DELAY, 0L, ownerId) as? Number
            ?: return 0L
        return AppLockDelayRules.valid(millis.toLong())
    }

    private fun authenticated(owner: Any, key: AppLockDelayPolicy.Key): Boolean {
        val state = getUserStateLocked.invoke(owner, key.user) ?: return false
        val pass = state.javaClass.slot("mAccessControlPassPackages").get(state) as? Map<*, *>
        return pass?.containsKey(key.pkg) == true
    }

    private fun cancel(key: AppLockDelayPolicy.Key) {
        policy.cancel(key)
        tasks.remove(key)?.let(main::removeCallbacks)
    }

    private fun revoke(owner: Any, key: AppLockDelayPolicy.Key) {
        bypass.set(true)
        try {
            nativeClear.invoke(owner, key.pkg, key.user)
        } finally {
            bypass.remove()
        }
        cancel(key)
    }

    private fun visible(owner: Any, key: AppLockDelayPolicy.Key): Boolean {
        var found = false
        val atms = atmsField.get(owner) ?: return false
        val root = rootWindowField.get(atms) ?: return false
        forAllTasks.invoke(root, Consumer<Any> { task ->
            if (!found && shouldBeVisible.invoke(task, null) == true) {
                topRunningActivity.invoke(task, true)?.let { record ->
                    found = pkgField.get(record) == key.pkg && userIdField.getInt(record) == key.user
                }
            }
        })
        return found
    }

    private fun withLocks(owner: Any, action: () -> Unit) {
        val atms = checkNotNull(atmsField.get(owner))
        val global = checkNotNull(globalLockField.get(atms))
        synchronized(global) { synchronized(owner) { action() } }
    }

    private fun schedule(owner: Any, key: AppLockDelayPolicy.Key, lease: AppLockDelayPolicy.Lease): Boolean {
        if (tasks.containsKey(key)) return true
        val task = Runnable {
            if (!ready) return@Runnable
            runCatching {
                withLocks(owner) {
                    if (policy.current(key) != lease) return@withLocks
                    if (runCatching { delay(owner, key.user) }.getOrDefault(0L) != lease.duration) revoke(owner, key)
                    else if (runCatching { visible(owner, key) }.getOrDefault(false)) cancel(key)
                    else revoke(owner, key)
                }
            }.onFailure { Log.w("OruviaX-AppLock", "Could not expire native grant; next access requires verification", it) }
        }
        tasks[key] = task
        if (main.postDelayed(task, (lease.deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0))) return true
        tasks.remove(key)
        policy.cancel(key)
        return false
    }

    private fun drain(owner: Any) = withLocks(owner) {
        policy.snapshot().keys.forEach { key ->
            runCatching { revoke(owner, key) }
                .onFailure { Log.w("OruviaX-AppLock", "Native grant cleanup failed", it) }
        }
    }

    fun install() {
        val ownerClass = host.require("com.android.server.wm.OplusAccessControlManagerService")
        val activityClass = host.require("com.android.server.wm.ActivityRecord")
        val taskClass = host.require("com.android.server.wm.Task")

        val clear = ownerClass.getDeclaredMethod("clearAccessControlPassPackages", taskClass, TEXT, INT, TEXT, activityClass)
        nativeClear = ownerClass.getDeclaredMethod("clearPassPackages", TEXT, INT).apply { isAccessible = true }
        val access = ownerClass.getDeclaredMethod("isEncryptPass", TEXT, INT)
        val resumed = ownerClass.getDeclaredMethod("interceptResumeActivity", activityClass, INT)
        val visibleInner = activityClass.getDeclaredMethod("setVisibilityInner", BOOL)
        val setVisibility = activityClass.getDeclaredMethod("setVisibility", BOOL)
        val add = ownerClass.getDeclaredMethod("addEncryptPass", TEXT, INT, INT)
        val remove = ownerClass.getDeclaredMethod("removeAccessControlPassAsUser", TEXT, INT, BOOL)

        changeUserState = ownerClass.getDeclaredMethod("changeUserState", INT).apply { isAccessible = true }
        getUserStateLocked = ownerClass.getDeclaredMethod("getUserStateLocked", INT).apply { isAccessible = true }
        contextField = ownerClass.slot("mContext")
        atmsField = ownerClass.slot("mAtms")
        rootWindowField = atmsField.type.slot("mRootWindowContainer")
        globalLockField = atmsField.type.slot("mGlobalLock")
        pkgField = activityClass.slot("packageName")
        userIdField = activityClass.slot("mUserId")
        visibleRequestedField = activityClass.slot("mVisibleRequested")
        forAllTasks = checkNotNull(rootWindowField.type.method("forAllTasks", Consumer::class.java))
        shouldBeVisible = checkNotNull(taskClass.method("shouldBeVisible", activityClass))
        topRunningActivity = checkNotNull(taskClass.method("topRunningActivity", BOOL))
        registerObserver = checkNotNull(
            android.content.ContentResolver::class.java.method(
                "registerContentObserver", Uri::class.java, BOOL, ContentObserver::class.java, INT,
            ),
        )
        getIntForUser = checkNotNull(
            Settings.Secure::class.java.method("getIntForUser", android.content.ContentResolver::class.java, TEXT, INT, INT),
        )
        getLongForUser = checkNotNull(
            Settings.Secure::class.java.method("getLongForUser", android.content.ContentResolver::class.java, TEXT, java.lang.Long.TYPE, INT),
        )

        host.around(clear) { call ->
            val owner = call.thisObject ?: return@around call.proceed()
            runCatching { remember(owner) }
            val previous = clearing.get()
            clearing.set(if (AppLockDelayPolicy.isVisibilityExit(call.getArg(3))) owner else null)
            try {
                call.proceed()
            } finally {
                if (previous == null) clearing.remove() else clearing.set(previous)
            }
        }
        host.around(nativeClear) { call ->
            val owner = call.thisObject ?: return@around call.proceed()
            if (!ready || !host.enabled(Option.AppLockDelay) || bypass.get() == true || clearing.get() !== owner) {
                return@around call.proceed()
            }
            val pkg = call.getArg(0) as? String ?: return@around call.proceed()
            val key = AppLockDelayPolicy.Key(call.getArg(1) as Int, pkg)
            val deferred = runCatching {
                if (!ready || bypass.get() == true || clearing.get() !== owner) false
                else synchronized(owner) {
                    val millis = delay(owner, key.user)
                    val lease = policy.defer(key, SystemClock.elapsedRealtime(), millis, authenticated(owner, key))
                    if (lease == null) {
                        cancel(key)
                        false
                    } else {
                        schedule(owner, key, lease)
                    }
                }
            }.getOrDefault(false)
            if (deferred) null else call.proceed()
        }
        host.around(access) { call ->
            val owner = call.thisObject ?: return@around call.proceed()
            runCatching { remember(owner) }
            if (policy.hasPending()) {
                val pkg = call.getArg(0) as? String
                if (pkg != null) {
                    val key = AppLockDelayPolicy.Key(call.getArg(1) as Int, pkg)
                    val failedRevoke = synchronized(owner) {
                        val lease = policy.current(key)
                        if (lease != null && lease.requiresRelock(
                                SystemClock.elapsedRealtime(),
                                runCatching { delay(owner, key.user) }.getOrDefault(0L),
                            )
                        ) {
                            runCatching { revoke(owner, key) }.isFailure
                        } else {
                            false
                        }
                    }
                    if (failedRevoke) return@around false
                }
            }
            call.proceed()
        }
        host.around(resumed) { call ->
            if (ready && policy.hasPending()) {
                runCatching {
                    val owner = call.thisObject ?: return@runCatching
                    val record = call.getArg(0) ?: return@runCatching
                    val pkg = pkgField.get(record) as? String ?: return@runCatching
                    val key = AppLockDelayPolicy.Key(userIdField.getInt(record), pkg)
                    synchronized(owner) {
                        val lease = policy.current(key) ?: return@synchronized
                        if (lease.requiresRelock(
                                SystemClock.elapsedRealtime(),
                                runCatching { delay(owner, key.user) }.getOrDefault(0L),
                            )
                        ) {
                            revoke(owner, key)
                        }
                    }
                }
            }
            call.proceed()
        }
        host.after(visibleInner) { call, _ ->
            if (!ready || call.getArg(0) != true || !policy.hasPending()) return@after
            runCatching {
                val owner = service.get() ?: return@runCatching
                val record = call.thisObject ?: return@runCatching
                if (visibleRequestedField.get(record) != true) return@runCatching
                val pkg = pkgField.get(record) as? String ?: return@runCatching
                synchronized(owner) {
                    val key = AppLockDelayPolicy.Key(userIdField.getInt(record), pkg)
                    val lease = policy.current(key) ?: return@synchronized
                    if (runCatching { delay(owner, key.user) }.getOrDefault(0L) != lease.duration) revoke(owner, key)
                    else if (!lease.expired(SystemClock.elapsedRealtime()) && authenticated(owner, key)) cancel(key)
                }
            }
        }
        host.after(add) { call, _ ->
            val owner = call.thisObject ?: return@after
            val pkg = call.getArg(0) as? String ?: return@after
            synchronized(owner) { cancel(AppLockDelayPolicy.Key(call.getArg(2) as Int, pkg)) }
        }
        host.after(remove) { call, _ ->
            val owner = call.thisObject ?: return@after
            synchronized(owner) {
                val pkg = call.getArg(0) as? String
                val user = call.getArg(1) as Int
                val all = call.getArg(2) == true
                policy.snapshot().keys.filter { all || (it.user == user && it.pkg == pkg) }.forEach(::cancel)
            }
        }
        listOf(clear, nativeClear, access, resumed, visibleInner, setVisibility, add, remove).forEach(host::deoptimize)
        host.onOptionChange(Option.AppLockDelay) { requestDrain() }
        ready = true
    }
}
