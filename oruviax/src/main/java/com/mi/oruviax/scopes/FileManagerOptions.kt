package com.mi.oruviax.scopes

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.os.Binder
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import java.lang.reflect.Modifier

internal const val MT_FILES = "bin.mt.plus"
private const val PICKER_ACTIVITY = "com.oplus.filemanager.picker.PickerActivity"
private val documents = setOf("com.android.documentsui", "com.google.android.documentsui")
private val pickerActions = setOf(Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT,
    Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT_TREE)

internal fun AppHost.fileManagerOptions() {
    when (name) {
        Hosts.FileManager -> group("file picker tip", Option.FileTip) { pickerTip() }
        Hosts.System -> {
            group("file picker choice", Option.FilePicker, Option.MtManager) { pickerChoice() }
            group("MT Manager file requests", Option.MtManager) { mtRequests() }
        }
    }
}

private fun AppHost.pickerTip() {
    val fragment = require("androidx.fragment.app.FragmentActivity")
    val container = ViewGroup::class.java
    val helper = type("in.d")
    val card = type("jn.d")
    val callback = type("bz.l")
    // Older builds have a separate display predicate and card factory.
    val predicate = helper?.declares("l", BOOL, fragment, BOOL)
    if (predicate != null && card != null && callback != null && FrameLayout::class.java.isAssignableFrom(card) &&
        helper.declares("c", card, container, fragment, BOOL, callback) != null) {
        guarded(predicate, Option.FileTip) { call ->
            val activity = call.getArg(0) as? Context
            if (activity?.packageName == Hosts.FileManager) false else call.proceed()
        }
        return
    }
    // From 17.14 onward the predicate is inlined. Only change the explanatory card and
    // its layout inset. File permissions and the picker result are handled by the host.
    val picker = require(PICKER_ACTIVITY)
    val target = symbols.find("PickerSecureAccessHelper", "shouldShowCard=", "PickerSecureAccessCardView").single {
        it.returnTypeName == "void" && it.paramCount == 3 && it.paramTypeNames.take(2) == listOf(container.name, fragment.name)
    }
    val binder = reflect(target)
    val listener = binder.parameterTypes.last()
    val invoke = listener.getMethod("invoke", Any::class.java)
    check(Modifier.isStatic(binder.modifiers) && listener.isInterface && invoke.returnType == Any::class.java)
    guarded(binder, Option.FileTip) { call ->
        val activity = call.getArg(1) as? Context
        val view = call.getArg(0) as? ViewGroup
        if (activity?.packageName != Hosts.FileManager || !picker.isInstance(activity) || view == null ||
            !listener.isInstance(call.getArg(2))) return@guarded call.proceed()
        val before = view.visibility
        view.visibility = View.GONE
        try {
            invoke.invoke(call.getArg(2), 0)
            null
        } catch (_: ReflectiveOperationException) {
            view.visibility = before
            call.proceed()
        }
    }
    callers(target)
}

internal fun filePickerAction(action: String?) = action in pickerActions
internal fun stockFilePackage(packageName: String?) = packageName == Hosts.FileManager || packageName in documents

internal fun ActivityInfo.availablePicker() = enabled && exported && applicationInfo?.enabled == true && permission.isNullOrEmpty()

private fun AppHost.pickerChoice() {
    val intercept = exact("com.android.server.pm.OplusDefaultAppPolicyManager", "interceptPickerIntent",
        ResolveInfo::class.java, Intent::class.java, List::class.java)
    around(intercept) { call ->
        val original = call.proceed()
        val intent = call.getArg(0) as? Intent ?: return@around original
        if (!filePickerAction(intent.action) || intent.selector != null || intent.component != null ||
            intent.`package` != null) return@around original
        val choices = call.getArg(1) as? List<*> ?: return@around original
        if (enabled(Option.MtManager)) {
            val mt = choices.firstOrNull { choice ->
                val info = (choice as? ResolveInfo)?.activityInfo
                info?.packageName == MT_FILES && info.availablePicker() && info.applicationInfo.uid != Binder.getCallingUid()
            }
            if (mt != null) return@around mt
        }
        val selected = (original as? ResolveInfo)?.activityInfo
        val native = (choices.firstOrNull() as? ResolveInfo)?.activityInfo
        // null is the vendor policy's "use Android's resolver" response.
        if (enabled(Option.FilePicker) && selected?.packageName == Hosts.FileManager && selected.name == PICKER_ACTIVITY &&
            native != null && native.packageName in documents && native.availablePicker()) null else original
    }
}
