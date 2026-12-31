package com.mi.oruviax.scopes

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.mi.oruviax.launcher.icons.field
import com.mi.oruviax.launcher.icons.method
import com.mi.oruviax.launcher.icons.methodsNamed

private const val DISPATCHER = "com.nearme.instant.platform.dispatch.activity.HapDispatcherActivity"
private val deliveryApps = setOf("com.tencent.mm", "com.eg.android.AlipayGphone", "com.taobao.taobao",
    "com.cainiao.wireless", "com.jingdong.app.mall", "com.sf.activity", "com.fcbox.hiveconsumer")

internal fun AppHost.quickAppOptions() = group("parcel tracking", Option.Express) {
    val session = ParcelSession()
    onOptionChange(Option.Express) { if (!it) session.receive(null) }
    for (owner in listOf(Activity::class.java, ContextWrapper::class.java)) {
        for (start in owner.methodsNamed("startActivity", "startActivityForResult")) {
            if (start.parameterTypes.firstOrNull() != Intent::class.java || start.returnType != UNIT) continue
            guarded(start, Option.Express) { call ->
                val source = call.getArg(0) as? Intent ?: return@guarded call.proceed()
                val link = runCatching { parcelLink(source) }.getOrNull() ?: return@guarded call.proceed()
                val replacement = parcelIntent(link, source.flags)
                call.proceed(call.args.toTypedArray().apply { this[0] = replacement })
            }
        }
    }
    bind("parcel mini program") { parcelMiniPrograms() }
    if (name == Hosts.QuickApp) {
        bind("parcel links") { parcelDispatcher(session) }
        bind("parcel app handlers") { parcelHandlers(session) }
        bind("parcel search") { parcelSearch(session) }
    }
}

private fun parcelIntent(link: String, flags: Int) =
    Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(Hosts.QuickApp)
        .addFlags(flags and (Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))

private fun AppHost.parcelLink(source: Intent): String? {
    if (name == Hosts.QuickApp)
        return if (source.action == Intent.ACTION_VIEW) QuickAppParcel.platformLink(source.dataString) else null
    if (!source.hasExtra("HAP_PACKAGE") && !source.hasExtra("EXTRA_CALLING_QUICK_PKG") &&
        !source.hasExtra("EXTRA_CALLING_PKG") && !source.hasExtra("EXTRA_FROM")) return null
    val bundle = source.extras ?: return null
    return QuickAppParcel.cardLink(source.dataString, bundle.keySet(), bundle::getString)
}

private fun AppHost.parcelMiniPrograms() {
    val current = require("android.app.ActivityThread").declares("currentApplication", Application::class.java) ?: return
    val sdk = "com.tencent.mm.opensdk.openapi."
    for (owner in listOf("BaseWXApiImplV10", "WXApiImplV10")) {
        val methods = type(sdk + owner)?.methodsNamed("sendReq") ?: continue
        for (send in methods.filter { it.returnType == BOOL && it.parameterCount == 1 }) {
            guarded(send, Option.Express) { call ->
                val request = call.getArg(0) ?: return@guarded call.proceed()
                if (!request.javaClass.name.contains("LaunchMiniProgram")) return@guarded call.proceed()
                val texts = listOf("path", "extData", "messageExt", "extInfo").mapNotNull {
                    request.javaClass.field(it)?.get(request) as? String
                }
                val fromCard = Throwable().stackTrace.any {
                    it.className.contains("hapjs.card") || it.className.contains("oplus.card") || it.className.contains("pantanal")
                }
                val link = QuickAppParcel.miniProgram(texts, fromCard) ?: return@guarded call.proceed()
                val app = current.invoke(null) as? Application ?: return@guarded call.proceed()
                if (runCatching { app.startActivity(parcelIntent(link, Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)
                    false else call.proceed()
            }
        }
    }
}

private class ParcelSession {
    class Search(val number: String, val deadline: Long)
    private val handler = Handler(Looper.getMainLooper())
    private val expire = Runnable { pending = null }
    @Volatile var inParcel = false
    @Volatile var pending: Search? = null
    @Volatile var keyboardUntil = 0L

    fun receive(uri: String?) {
        inParcel = QuickAppParcel.expressPage(uri)
        val now = SystemClock.uptimeMillis()
        handler.removeCallbacks(expire)
        pending = QuickAppParcel.pendingNumber(uri)?.let { Search(it, now + 6000) }
        pending?.let { handler.postAtTime(expire, it.deadline) }
        keyboardUntil = if (pending != null) now + 2000 else 0
    }

    fun active(context: Context?): Boolean {
        var cursor = context
        repeat(8) {
            val current = cursor
            if (current is Activity) {
                val uri = current.intent?.dataString
                return if (uri == null) inParcel else QuickAppParcel.expressPage(uri)
            }
            cursor = (current as? ContextWrapper)?.baseContext ?: return inParcel
        }
        return inParcel
    }
}

private fun AppHost.parcelDispatcher(session: ParcelSession) {
    val dispatcher = require(DISPATCHER)
    // 11.3.2 inherits onNewIntent. Older versions handle both entry paths directly.
    for (owner in listOf(dispatcher, Activity::class.java)) {
        val methods = listOfNotNull(owner.declares("onCreate", UNIT, Bundle::class.java),
            owner.declares("onNewIntent", UNIT, Intent::class.java))
        for (method in methods) guarded(method, Option.Express) { call ->
            val activity = call.thisObject as Activity
            val fresh = method.name == "onNewIntent"
            val intent = (if (fresh) call.getArg(0) as? Intent else activity.intent) ?: return@guarded call.proceed()
            val route = if (dispatcher.isInstance(activity)) parcelLink(intent) else null
            val redirected = route?.let { parcelIntent(it, intent.flags) }
            val uri = redirected?.dataString ?: intent.dataString
            if (uri != null || dispatcher.isInstance(activity)) session.receive(uri)
            if (redirected != null) {
                activity.intent = redirected
                if (fresh) return@guarded call.proceed(arrayOf(redirected))
            }
            call.proceed()
        }
    }
}

private fun AppHost.parcelHandlers(session: ParcelSession) {
    // Limit the alternative-handler list to the express Quick App. Global package
    // visibility, other Quick Apps and non-parcel launches are untouched.
    for (name in listOf("org.hapjs.pm.DefaultNativePackageProviderImpl", "org.hapjs.common.utils.PackageUtils")) {
        val provider = type(name) ?: continue
        val context = Context::class.java
        for (method in listOfNotNull(provider.declares("hasPackageInstalled", BOOL, context, TEXT),
            provider.declares("getPackageInfo", PackageInfo::class.java, context, TEXT, INT))) {
            guarded(method, Option.Express) { call ->
                val pkg = call.getArg(1) as? String
                if (pkg in deliveryApps && session.active(call.getArg(0) as? Context)) {
                    if (method.returnType == BOOL) false else null
                } else call.proceed()
            }
        }
        val installedApps = provider.methodsNamed("packagesInstalled").singleOrNull {
            it.parameterCount == 2 && it.parameterTypes.first() == context &&
                (it.returnType == Any::class.java || it.returnType == List::class.java)
        } ?: continue
        guarded(installedApps, Option.Express) { call ->
            val result = call.proceed()
            if (result is List<*> && session.active(call.getArg(0) as? Context) &&
                result.any { it is String && it in deliveryApps }) result.filterNot { it is String && it in deliveryApps }
            else result
        }
    }
}

private fun AppHost.parcelSearch(session: ParcelSession) {
    val attach = checkNotNull(EditText::class.java.method("onAttachedToWindow"))
    after(attach) { call, _ ->
        val pending = session.pending ?: return@after
        val input = call.thisObject as? EditText ?: return@after
        if (!enabled(Option.Express) || !session.active(input.context)) return@after
        input.postDelayed(object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                if (session.pending !== pending || !enabled(Option.Express) || !input.isAttachedToWindow) return
                if (now >= pending.deadline) {
                    session.pending = null
                    return
                }
                if (!input.isShown || !input.isEnabled || input.text?.toString() != pending.number) {
                    input.postDelayed(this, 100)
                    return
                }
                if (!session.active(input.context)) return
                session.pending = null
                session.keyboardUntil = now + 20
                bind("submit parcel search") {
                    for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
                        input.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_ENTER))
                    input.context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(input.windowToken, 0)
                }
            }
        }, 20)
    }
    for (show in InputMethodManager::class.java.methodsNamed("showSoftInput")) {
        if (show.returnType != BOOL || show.parameterTypes.firstOrNull() != View::class.java) continue
        guarded(show, Option.Express) { call ->
            val input = call.getArg(0) as? EditText
            if (input != null && SystemClock.uptimeMillis() < session.keyboardUntil && session.active(input.context)) false
            else call.proceed()
        }
    }
    for (toggle in InputMethodManager::class.java.methodsNamed("toggleSoftInput", "toggleSoftInputFromWindow")) {
        if (toggle.returnType != UNIT) continue
        guarded(toggle, Option.Express) { call ->
            if (SystemClock.uptimeMillis() < session.keyboardUntil && session.inParcel) null
            else call.proceed()
        }
    }
}
