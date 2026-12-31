package com.mi.oruviax.scopes

import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.ServiceState
import android.telephony.SubscriptionInfo
import android.util.Log
import com.mi.oruviax.launcher.icons.method
import java.lang.reflect.Method

/** Display identity only; never contains subscriber identifiers or radio configuration. */
internal object OperatorIdentityRules {
    data class Profile(val region: String, val numeric: String, val name: String)
    data class Publication(
        val profiles: Map<Int, Profile> = emptyMap(),
        val attributionAppIds: Set<Int>? = null,
    ) {
        val preserveCallRegion get() = attributionAppIds != null
        fun profilesForApp(appId: Int) = if (attributionAppIds?.contains(appId) == true) emptyMap() else profiles
    }

    val regions = listOf("tw", "hk", "cn", "us")
    val properties = listOf(
        "gsm.sim.operator.numeric", "gsm.sim.operator.alpha", "gsm.sim.operator.iso-country",
        "gsm.operator.numeric", "gsm.operator.alpha", "gsm.operator.iso-country",
    )
    private val numericPattern = Regex("[0-9]{5,6}")

    fun valid(profile: Profile): Boolean = profile.region in regions &&
        numericPattern.matches(profile.numeric) && when (profile.region) {
            "tw" -> profile.numeric.startsWith("466")
            "hk" -> profile.numeric.startsWith("454")
            "cn" -> profile.numeric.startsWith("460")
            "us" -> profile.numeric.length == 6 && profile.numeric.take(3).toInt() in 310..316
            else -> false
        } && profile.name.isNotBlank() && profile.name.toByteArray().size <= 40 &&
        profile.name.none { it.isISOControl() }

    fun activeProfiles(config: OperatorConfig): Map<Int, Profile> = buildMap {
        if (!config.enabled) return@buildMap
        for (slot in 0..1) {
            val entry = config.profile(slot) ?: continue
            val profile = Profile(entry.region, entry.numeric, entry.name)
            if (valid(profile)) put(slot, profile)
        }
    }

    // Android sysprop lists escape both commas and backslashes; preserve empty SIM slots.
    fun decode(value: String): List<String> {
        if (value.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        val part = StringBuilder()
        var escaped = false
        value.forEach { c ->
            when {
                escaped -> { part.append(c); escaped = false }
                c == '\\' -> escaped = true
                c == ',' -> { result += part.toString(); part.clear() }
                else -> part.append(c)
            }
        }
        if (escaped) part.append('\\')
        result += part.toString()
        return result
    }

    fun encode(parts: List<String>) = parts.joinToString(",") { it.replace("\\", "\\\\").replace(",", "\\,") }

    fun transform(original: Map<String, String>, profile: Profile?): Map<String, String> {
        if (profile == null || !valid(profile)) return original
        val count = original.values.maxOfOrNull { decode(it).size } ?: 0
        return transformSlots(original, (0 until count).associateWith { profile })
    }

    fun transformSlots(
        original: Map<String, String>,
        profiles: Map<Int, Profile>,
        preserveCallRegion: Boolean = false,
    ): Map<String, String> {
        if (profiles.isEmpty()) return original
        return properties.associateWith { key ->
            // Property readers do not supply a caller UID. Keep the native per-slot location
            // fields intact when the system dialer needs them to query number attribution.
            if (preserveCallRegion && !key.endsWith(".alpha")) return@associateWith original.getValue(key)
            val prefix = if (key.startsWith("gsm.sim.")) "gsm.sim.operator" else "gsm.operator"
            val numeric = decode(original["$prefix.numeric"].orEmpty())
            val values = decode(original[key].orEmpty()).toMutableList()
            numeric.forEachIndexed { slot, real ->
                val profile = profiles[slot]?.takeIf(::valid) ?: return@forEachIndexed
                val replacement = when {
                    key.endsWith("numeric") -> profile.numeric
                    key.endsWith("alpha") -> profile.name
                    else -> profile.region
                }
                if (numericPattern.matches(real) && real.any { it != '0' }) {
                    while (values.size <= slot) values += ""
                    values[slot] = replacement
                }
            }
            // Android mutable system properties have a 91-byte value limit.
            encode(values).also { require(it.toByteArray().size <= 91) { "Identity exceeds the system property limit" } }
        }
    }
}

/** Journaled, compare-before-restore property transaction. Callers serialize all operations. */
internal class OperatorIdentityProperties(
    private val read: (String) -> String,
    private val write: (String, String) -> Unit,
    private val persist: (Map<String, Record>) -> Unit,
    initial: Map<String, Record> = emptyMap(),
) {
    data class Record(val original: String, val applied: String, val previous: String? = null)
    private val records = initial.filterKeys { it in OperatorIdentityRules.properties }.toMutableMap()
    val hasOverrides: Boolean get() = records.isNotEmpty()

    fun actual(key: String, observed: String): String = records[key]?.let {
        if (observed == it.applied || observed == it.previous) it.original else observed
    } ?: observed

    fun afterNativeWrite(key: String, value: String) {
        val old = records[key] ?: return
        if (old.original == value) return
        val next = records.toMutableMap().apply { put(key, old.copy(original = value)) }
        persist(next)
        records.clear()
        records.putAll(next)
    }

    /** One WAL transaction instead of persisting a native update and then another publication. */
    fun refreshAfterNativeWrite(
        key: String,
        value: String,
        profiles: Map<Int, OperatorIdentityRules.Profile>,
        preserveCallRegion: Boolean = false,
    ) {
        records[key]?.let { records[key] = it.copy(original = value) }
        refreshSlots(profiles, preserveCallRegion)
    }

    fun refresh(profile: OperatorIdentityRules.Profile?) {
        if (profile == null && !hasOverrides) return
        refreshWith { OperatorIdentityRules.transform(it, profile) }
    }

    fun refreshSlots(profiles: Map<Int, OperatorIdentityRules.Profile>, preserveCallRegion: Boolean = false) {
        if (profiles.isEmpty() && !hasOverrides) return
        refreshWith { OperatorIdentityRules.transformSlots(it, profiles, preserveCallRegion) }
    }

    private fun refreshWith(transform: (Map<String, String>) -> Map<String, String>) {
        val current = OperatorIdentityRules.properties.associateWith(read)
        val original = current.mapValues { (key, value) -> actual(key, value) }
        val target = transform(original)
        val journal = original.mapNotNull { (key, value) ->
            if (value == target[key]) null else key to Record(value, target.getValue(key))
        }.toMap()
        if (current == target && records == journal) return
        // Keep old applied values until a restore has actually completed. A crash at any point
        // can therefore recover the last owned value without overwriting a newer native value.
        val pending = records.toMutableMap().apply {
            journal.forEach { (key, value) -> put(key, value.copy(previous = current[key])) }
        }
        persist(pending)
        records.clear()
        records.putAll(pending)
        target.forEach { (key, value) ->
            if (current[key] != value) {
                write(key, value)
                check(read(key) == value) { "Property update was not retained: $key" }
            }
        }
        persist(journal)
        records.clear()
        records.putAll(journal)
    }
}

private var operatorInstalled = false

internal fun AppHost.operatorPresentation() {
    if (name != Hosts.Telephony || operatorInstalled) return
    operatorInstalled = true
    bindFeature("operator identity", Option.OperatorIdentity) {
        OperatorSession(this).install()
    }
}

/** System-wide property publication in com.android.phone, with genuine values retained internally. */
private class OperatorSession(private val host: AppHost) {
    private val lock = Any()
    private val bypass = ThreadLocal.withInitial { false }
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var engine: OperatorIdentityProperties? = null
    private val inactive = OperatorIdentityRules.Publication()
    @Volatile private var published = inactive
    private var application: Context? = null
    private var receiverRegistered = false
    private lateinit var propertyGet: Method
    private lateinit var propertySet: Method
    @Volatile private var configurationDirty = true
    private var configured = inactive

    private val update = Runnable { refreshSafely() }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            schedule(configurationChanged = intent?.action == TelecomManager.ACTION_DEFAULT_DIALER_CHANGED)
        }
    }

    fun install() {
        val properties = host.type("android.os.SystemProperties") ?: return
        propertyGet = properties.getDeclaredMethod("get", TEXT, TEXT).apply { isAccessible = true }
        val setter = properties.getDeclaredMethod("set", TEXT, TEXT).apply { isAccessible = true }
        propertySet = setter

        host.around(setter) { call ->
            val key = call.getArg(0) as? String
            if (bypass.get() == true || key !in OperatorIdentityRules.properties) call.proceed()
            else synchronized(lock) {
                val result = call.proceed()
                val current = engine
                val selected = configured
                if (current != null && (current.hasOverrides || selected.profiles.isNotEmpty())) {
                    runCatching {
                        raw {
                            current.refreshAfterNativeWrite(
                                key!!,
                                (call.getArg(1) as? String).orEmpty(),
                                selected.profiles,
                                selected.preserveCallRegion,
                            )
                        }
                        published = selected
                    }.onFailure(::restoreAfterFailure)
                }
                result
            }
        }
        properties.declaredMethods.filter { it.name == "get" && it.returnType == TEXT }.forEach { getter ->
            host.around(getter) { call ->
                val key = call.args.firstOrNull() as? String
                if (bypass.get() == true || key !in OperatorIdentityRules.properties) call.proceed()
                else synchronized(lock) {
                    val value = call.proceed() as String
                    engine?.actual(key!!, value) ?: value
                }
            }
        }
        listOf(
            "android.sysprop.TelephonyProperties",
            "android.internal.telephony.sysprop.TelephonyProperties",
            "android.telephony.TelephonyManager",
        ).forEach { ownerName ->
            host.type(ownerName)?.declaredMethods?.filter {
                it.name.contains("operator", true) || it.name.contains("CountryIso", true)
            }?.forEach(host::deoptimize)
        }
        installCountryService()
        installSubscriptionService()
        host.onConfigChange { old, next ->
            if (old.operator != next.operator) schedule(configurationChanged = true)
        }
        Application::class.java.declaredMethods.filter { it.name == "attach" }.forEach { method ->
            host.around(method) { call ->
                call.proceed().also { (call.args.firstOrNull() as? Context)?.let(::start) }
            }
        }
        val current = runCatching {
            host.require("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Context
        }.getOrNull()
        if (current != null) start(current)
    }

    @SuppressLint("MissingPermission")
    private fun installCountryService() {
        val owner = host.type("com.android.phone.PhoneInterfaceManager") ?: return
        owner.declaredMethods.filter { !it.isBridge && it.name == "getNetworkCountryIsoForPhone" }.forEach { method ->
            host.around(method) { call ->
                val result = call.proceed()
                val slot = call.args.firstOrNull() as? Int ?: return@around result
                synchronized(lock) {
                    val profile = callerProfiles()[slot] ?: return@around result
                    val numeric = raw { readProperty("gsm.operator.numeric") }
                    if (OperatorIdentityRules.decode(numeric).getOrNull(slot).isNullOrEmpty()) return@around result
                    if (result is String) profile.region else result
                }
            }
        }
        val subManager = host.type("android.telephony.SubscriptionManager")
        val getSlotIndex = subManager?.declares("getSlotIndex", INT, INT)
        owner.declaredMethods.filter {
            !it.isBridge && it.name in setOf("getServiceStateForSlot", "getServiceStateForSubscriber") &&
                it.returnType == ServiceState::class.java
        }.forEach { method ->
            host.around(method) { call ->
                val original = call.proceed() as? ServiceState ?: return@around null
                val profiles = callerProfiles()
                if (profiles.isEmpty()) return@around original
                try {
                    if (original.operatorNumeric.isNullOrEmpty()) return@around original
                    val argument = call.args.firstOrNull() as? Int ?: return@around original
                    val slot = if (method.name == "getServiceStateForSlot") argument else runCatching {
                        getSlotIndex?.invoke(null, argument) as? Int ?: -1
                    }.getOrDefault(-1)
                    val selected = profiles[slot] ?: return@around original
                    ServiceState(original).apply { setOperatorName(selected.name, selected.name, selected.numeric) }
                } catch (_: SecurityException) {
                    original
                }
            }
        }
    }

    private fun installSubscriptionService() {
        val owner = host.type("com.android.internal.telephony.subscription.SubscriptionManagerService") ?: return
        val builderClass = host.type("android.telephony.SubscriptionInfo\$Builder") ?: return
        val ctor = runCatching { builderClass.getDeclaredConstructor(SubscriptionInfo::class.java).apply { isAccessible = true } }.getOrNull() ?: return
        val setMcc = builderClass.method("setMcc", TEXT) ?: return
        val setMnc = builderClass.method("setMnc", TEXT) ?: return
        val setCountryIso = builderClass.method("setCountryIso", TEXT) ?: return
        val setCarrierName = builderClass.method("setCarrierName", CharSequence::class.java) ?: return
        val build = builderClass.method("build") ?: return

        val targets = setOf(
            "getActiveSubscriptionInfo",
            "getActiveSubscriptionInfoForSimSlotIndex",
            "getActiveSubscriptionInfoList",
            "getAllSubInfoList",
            "getAvailableSubscriptionInfoList",
        )
        owner.declaredMethods.filter { !it.isBridge && it.name in targets }.forEach { method ->
            host.around(method) { call ->
                val result = call.proceed()
                val selectedProfiles = callerProfiles()
                if (selectedProfiles.isEmpty()) return@around result
                fun copy(value: SubscriptionInfo): SubscriptionInfo {
                    if (value.simSlotIndex < 0 || value.mccString.isNullOrEmpty()) return value
                    val selected = selectedProfiles[value.simSlotIndex] ?: return value
                    return runCatching {
                        val builder = ctor.newInstance(value)
                        setMcc.invoke(builder, selected.numeric.take(3))
                        setMnc.invoke(builder, selected.numeric.drop(3))
                        setCountryIso.invoke(builder, selected.region)
                        setCarrierName.invoke(builder, selected.name)
                        build.invoke(builder) as SubscriptionInfo
                    }.getOrElse { value }
                }
                when (result) {
                    is SubscriptionInfo -> copy(result)
                    is List<*> -> result.map { if (it is SubscriptionInfo) copy(it) else it }
                    else -> result
                }
            }
        }
    }

    private fun callerProfiles(): Map<Int, OperatorIdentityRules.Profile> {
        val appId = Binder.getCallingUid() % 100000
        return if (appId < Process.FIRST_APPLICATION_UID) emptyMap() else published.profilesForApp(appId)
    }

    private fun start(context: Context) {
        synchronized(lock) {
            if (application != null) return
            runCatching {
                val protected = context.createDeviceProtectedStorageContext()
                val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
                check(boot >= 0) { "Boot identity unavailable; refusing unsafe property backup" }
                val journal = protected.getSharedPreferences("oruviax_network_identity_journal_v1", Context.MODE_PRIVATE)
                val saved = if (journal.getInt("boot", -1) != boot) emptyMap() else
                    OperatorIdentityRules.properties.mapNotNull { key ->
                        val original = journal.getString("$key.original", null) ?: return@mapNotNull null
                        val applied = journal.getString("$key.applied", null) ?: return@mapNotNull null
                        key to OperatorIdentityProperties.Record(original, applied, journal.getString("$key.previous", null))
                    }.toMap()
                engine = OperatorIdentityProperties(::readProperty, ::writeProperty, { records ->
                    val editor = journal.edit().clear().putInt("boot", boot)
                    records.forEach { (key, value) ->
                        editor.putString("$key.original", value.original)
                            .putString("$key.applied", value.applied)
                            .putString("$key.previous", value.previous)
                    }
                    check(editor.commit()) { "Cannot persist recovery journal" }
                }, saved)
                application = protected
            }.onFailure { Log.w("OruviaX-Operator", "Initialization failed; no new overrides will be applied", it) }
        }
        refreshSafely()
    }

    private fun attributionAppIds(context: Context): Set<Int> {
        val packages = listOfNotNull(
            "com.android.contacts",
            "com.android.providers.contacts",
            "com.android.incallui",
            "com.android.server.telecom",
            "com.oplus.phonenoareainquire",
            "com.ted.number",
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage,
        )
        return packages.mapNotNull { pkg ->
            try { context.packageManager.getPackageUid(pkg, 0) % 100000 }
            catch (_: PackageManager.NameNotFoundException) { null }
        }.toSet()
    }

    private fun updateReceiver(active: Boolean) {
        val context = application ?: return
        if (active == receiverRegistered) return
        if (active) {
            context.registerReceiver(receiver, IntentFilter().apply {
                addAction("android.intent.action.SIM_STATE_CHANGED")
                addAction("android.intent.action.SERVICE_STATE")
                addAction(TelecomManager.ACTION_DEFAULT_DIALER_CHANGED)
            }, Context.RECEIVER_EXPORTED)
        } else {
            context.unregisterReceiver(receiver)
        }
        receiverRegistered = active
    }

    private fun schedule(configurationChanged: Boolean = false) {
        if (configurationChanged) configurationDirty = true
        main.removeCallbacks(update)
        main.postDelayed(update, 100)
    }

    @Synchronized private fun refreshSafely() {
        if (bypass.get() == true || engine == null) return
        val configuration = if (configurationDirty) {
            configurationDirty = false
            runCatching {
                val op = host.prefs.operator
                val profiles = OperatorIdentityRules.activeProfiles(op)
                if (profiles.isEmpty()) inactive else OperatorIdentityRules.Publication(
                    profiles,
                    if (op.preserveCallRegion) attributionAppIds(checkNotNull(application)) else null,
                )
            }.getOrElse {
                configurationDirty = true
                Log.w("OruviaX-Operator", "Cannot read operator identity configuration", it)
                inactive
            }
        } else null
        synchronized(lock) {
            runCatching {
                if (configuration != null) configured = configuration
                val selected = configured
                raw { engine?.refreshSlots(selected.profiles, selected.preserveCallRegion) }
                published = selected
            }.onFailure(::restoreAfterFailure)
            runCatching { updateReceiver(configured.profiles.isNotEmpty() || engine?.hasOverrides == true) }
                .onFailure { Log.w("OruviaX-Operator", "Cannot update identity broadcast subscription", it) }
        }
    }

    private fun restoreAfterFailure(error: Throwable) {
        published = inactive
        Log.w("OruviaX-Operator", "Property refresh failed; attempting restoration", error)
        runCatching { raw { engine?.refresh(null) } }
            .onFailure { failure -> Log.w("OruviaX-Operator", "Restoration failed; recovery journal retained", failure) }
    }

    private fun readProperty(key: String) = propertyGet.invoke(null, key, "") as String
    private fun writeProperty(key: String, value: String) { propertySet.invoke(null, key, value) }
    private inline fun <T> raw(block: () -> T): T {
        val previous = bypass.get()
        bypass.set(true)
        return try { block() } finally { bypass.set(previous) }
    }
}
