package com.mi.oruviax.scopes

import android.content.Intent
import android.net.Uri

internal enum class SideKeyAction(val id: String) {
    Stock("stock"), None("none"), WeChatScan("wechat_scan"), WeChatPay("wechat_pay"),
    AlipayScan("alipay_scan"), AlipayPay("alipay_pay"), AlipayTransit("alipay_transit"),
    Flashlight("flashlight"), MediaPlayPause("media_play_pause"), MediaPrevious("media_previous"),
    MediaNext("media_next"), Notifications("notifications"), ControlCenter("control_center"),
    Screenshot("screenshot"), LockScreen("lock_screen"), DoNotDisturb("do_not_disturb"), App("app");

    companion object {
        fun parse(id: String?, fallback: SideKeyAction = None): SideKeyAction =
            entries.firstOrNull { it.id == id } ?: fallback
    }
}

internal enum class SideKeyGesture(val id: String) { Single("single"), Double("double"), Long("long") }

internal data class SideKeyBinding(val action: SideKeyAction, val packageName: String = "")

internal data class SideKeyConfig(
    val enabled: Boolean = false,
    val single: SideKeyBinding = SideKeyBinding(SideKeyAction.Stock),
    val double: SideKeyBinding = SideKeyBinding(SideKeyAction.None),
    val long: SideKeyBinding = SideKeyBinding(SideKeyAction.Stock),
    val longMillis: Long = 495,
    val doubleMillis: Long = 300,
) {
    fun binding(gesture: SideKeyGesture): SideKeyBinding = when (gesture) {
        SideKeyGesture.Single -> single
        SideKeyGesture.Double -> double
        SideKeyGesture.Long -> long
    }

    fun withBinding(gesture: SideKeyGesture, value: SideKeyBinding): SideKeyConfig {
        val action = if (gesture == SideKeyGesture.Double && value.action == SideKeyAction.Stock) {
            SideKeyAction.None
        } else {
            value.action
        }
        val cleaned = SideKeyBinding(action, value.packageName.takeIf(SideKeyRules::validPackage).orEmpty())
        return when (gesture) {
            SideKeyGesture.Single -> copy(single = cleaned)
            SideKeyGesture.Double -> copy(double = cleaned)
            SideKeyGesture.Long -> copy(long = cleaned)
        }
    }

    fun normalized(): SideKeyConfig = SideKeyConfig(
        enabled = enabled,
        single = SideKeyBinding(single.action, single.packageName.takeIf(SideKeyRules::validPackage).orEmpty()),
        double = SideKeyBinding(
            if (double.action == SideKeyAction.Stock) SideKeyAction.None else double.action,
            double.packageName.takeIf(SideKeyRules::validPackage).orEmpty(),
        ),
        long = SideKeyBinding(long.action, long.packageName.takeIf(SideKeyRules::validPackage).orEmpty()),
        longMillis = SideKeyRules.longInterval(longMillis.toInt()).toLong(),
        doubleMillis = SideKeyRules.doubleInterval(doubleMillis.toInt()).toLong(),
    )

    fun values(): Map<String, Any> {
        val clean = normalized()
        return buildMap {
            put(Option.SideKey.key, clean.enabled)
            put(LONG_MILLIS, clean.longMillis.toInt())
            put(DOUBLE_MILLIS, clean.doubleMillis.toInt())
            for (gesture in SideKeyGesture.entries) {
                val entry = clean.binding(gesture)
                put(actionKey(gesture), entry.action.id)
                put(packageKey(gesture), entry.packageName)
            }
        }
    }

    companion object {
        const val LONG_MILLIS = "side_key_long_millis"
        const val DOUBLE_MILLIS = "side_key_double_millis"
        fun actionKey(gesture: SideKeyGesture) = "side_key_${gesture.id}_action"
        fun packageKey(gesture: SideKeyGesture) = "side_key_${gesture.id}_package"
        private fun defaultAction(gesture: SideKeyGesture) =
            if (gesture == SideKeyGesture.Double) SideKeyAction.None else SideKeyAction.Stock

        private val actionKeys = SideKeyGesture.entries.associateBy(::actionKey)
        private val packageKeys = SideKeyGesture.entries.associateBy(::packageKey)
        val keys: Set<String> = buildSet {
            add(Option.SideKey.key)
            add(LONG_MILLIS)
            add(DOUBLE_MILLIS)
            addAll(actionKeys.keys)
            addAll(packageKeys.keys)
        }

        fun owns(key: String) = key in keys

        fun accepts(key: String, value: Any?): Boolean = when (key) {
            Option.SideKey.key -> value is Boolean
            LONG_MILLIS -> value is Int && value in SideKeyRules.longIntervals
            DOUBLE_MILLIS -> value is Int && value in SideKeyRules.doubleIntervals
            in actionKeys -> {
                val gesture = actionKeys.getValue(key)
                value is String && SideKeyAction.entries.any { it.id == value } &&
                    !(gesture == SideKeyGesture.Double && value == SideKeyAction.Stock.id)
            }
            in packageKeys -> value is String && (value.isEmpty() || SideKeyRules.validPackage(value))
            else -> false
        }

        fun fromValues(values: Map<String, *>): SideKeyConfig {
            fun readBinding(gesture: SideKeyGesture): SideKeyBinding {
                val parsed = SideKeyAction.parse(values[actionKey(gesture)] as? String, defaultAction(gesture))
                val action = if (gesture == SideKeyGesture.Double && parsed == SideKeyAction.Stock) {
                    SideKeyAction.None
                } else {
                    parsed
                }
                val pkg = (values[packageKey(gesture)] as? String)?.takeIf(SideKeyRules::validPackage).orEmpty()
                return SideKeyBinding(action, pkg)
            }
            return SideKeyConfig(
                enabled = values[Option.SideKey.key] == true,
                single = readBinding(SideKeyGesture.Single),
                double = readBinding(SideKeyGesture.Double),
                long = readBinding(SideKeyGesture.Long),
                longMillis = SideKeyRules.longInterval(values[LONG_MILLIS] as? Int ?: 495).toLong(),
                doubleMillis = SideKeyRules.doubleInterval(values[DOUBLE_MILLIS] as? Int ?: 300).toLong(),
            )
        }
    }
}

internal sealed interface SideKeyCommand {
    data object StockTap : SideKeyCommand
    data object StockLongDown : SideKeyCommand
    data object StockLongUp : SideKeyCommand
    data class Run(val binding: SideKeyBinding) : SideKeyCommand
}

internal object SideKeyRules {
    const val RAW_KEY = 780
    const val TAP_KEY = 781
    const val LONG_KEY = 782
    const val BROADCAST = "com.mi.oruviax.action.SIDE_KEY_ACTION"
    const val PERMISSION = "android.permission.STATUS_BAR_SERVICE"
    val longIntervals = listOf(350, 495, 650, 800, 1000)
    val doubleIntervals = listOf(200, 300, 400, 500)

    fun longInterval(value: Int): Int = value.takeIf { it in longIntervals } ?: 495
    fun doubleInterval(value: Int): Int = value.takeIf { it in doubleIntervals } ?: 300
    fun validPackage(value: String): Boolean = value.length <= 200 &&
        value.matches(Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+"))
}

internal object SideKeyPresetIntents {
    const val WECHAT = "com.tencent.mm"
    const val ALIPAY = "com.eg.android.AlipayGphone"

    fun candidates(action: SideKeyAction): List<Intent> = when (action) {
        SideKeyAction.WeChatScan -> listOf(
            Intent("com.tencent.mm.action.BIZSHORTCUT").setPackage(WECHAT)
                .putExtra("LauncherUI.From.Scaner.Shortcut", true),
            Intent("com.tencent.mm.ui.ShortCutDispatchAction").setPackage(WECHAT)
                .putExtra("LauncherUI.Shortcut.LaunchType", "launch_type_scan"),
        )
        SideKeyAction.WeChatPay -> listOf(
            Intent("com.tencent.mm.ui.ShortCutDispatchAction").setPackage(WECHAT)
                .putExtra("LauncherUI.Shortcut.LaunchType", "launch_type_offline_wallet"),
            Intent("com.nearme.pay.qrcode").setPackage(WECHAT)
                .putExtra("extra_channel", "wxpay").putExtra("extra_pkg_name", "com.android.systemui"),
        )
        SideKeyAction.AlipayScan -> listOf(alipay("10000007"))
        SideKeyAction.AlipayPay -> listOf(alipay("20000056"))
        SideKeyAction.AlipayTransit -> listOf(alipay("200011235"))
        else -> emptyList()
    }.map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) }

    private fun alipay(id: String) = Intent(
        Intent.ACTION_VIEW,
        Uri.parse("alipays://platformapi/startapp?appId=$id"),
    ).setPackage(ALIPAY)
}

internal class SideKeyGestureMachine {
    private data class Tap(val config: SideKeyConfig, val deadline: Long)
    private var pressed: SideKeyConfig? = null
    private var downAt = 0L
    private var longFired = false
    private var pending: Tap? = null
    private var previousTap: Tap? = null

    val isPressed: Boolean get() = pressed != null
    val isIdle: Boolean get() = pressed == null && pending == null && previousTap == null
    val nextDeadline: Long?
        get() = pressed?.takeUnless { longFired }?.let { downAt + it.longMillis } ?: pending?.deadline

    fun down(now: Long, config: SideKeyConfig): List<SideKeyCommand> = buildList {
        addAll(advance(now))
        if (pressed != null) return@buildList
        pending?.let { tap ->
            if (tap.config == config && now < tap.deadline) previousTap = tap
            else addAll(run(tap.config.single))
        }
        pending = null
        pressed = config
        downAt = now
        longFired = false
    }

    fun up(now: Long, cancelled: Boolean = false): List<SideKeyCommand> = buildList {
        val config = pressed ?: return@buildList
        if (cancelled) {
            if (longFired && config.long.action == SideKeyAction.Stock) add(SideKeyCommand.StockLongUp)
            previousTap?.let { pending = it }
        } else {
            addAll(advance(now))
            if (longFired) {
                if (config.long.action == SideKeyAction.Stock) add(SideKeyCommand.StockLongUp)
            } else if (previousTap != null) {
                addAll(run(config.double))
            } else if (config.double.action != SideKeyAction.None) {
                pending = Tap(config, now + config.doubleMillis)
            } else addAll(run(config.single))
        }
        pressed = null
        previousTap = null
        longFired = false
        addAll(advance(now))
    }

    fun advance(now: Long): List<SideKeyCommand> = buildList {
        val config = pressed
        if (config != null && !longFired && now >= downAt + config.longMillis) {
            previousTap?.let { addAll(run(it.config.single)) }
            previousTap = null
            longFired = true
            if (config.long.action == SideKeyAction.Stock) add(SideKeyCommand.StockLongDown)
            else addAll(run(config.long))
        }
        pending?.takeIf { now >= it.deadline }?.let { tap ->
            pending = null
            addAll(run(tap.config.single))
        }
    }

    fun reset() {
        pressed = null
        pending = null
        previousTap = null
        longFired = false
    }

    private fun run(binding: SideKeyBinding): List<SideKeyCommand> = when (binding.action) {
        SideKeyAction.Stock -> listOf(SideKeyCommand.StockTap)
        SideKeyAction.None -> emptyList()
        else -> listOf(SideKeyCommand.Run(binding))
    }
}
