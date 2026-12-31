package com.mi.oruviax.launcher.icons

import android.view.ViewGroup
import com.mi.oruviax.launcher.tryLauncherAction
import java.lang.reflect.Field

/** Profile objects are shared across the launcher. Lend values to synchronous
 * animation construction only, and never mutate a cached preview transform. */
private class ProfileEdits {
    private val restores = ArrayList<() -> Unit>(4)
    fun set(owner: Any?, field: Field?, next: Int) {
        if (owner == null || field == null || field.type != Integer.TYPE || !field.declaringClass.isInstance(owner)) return
        val old = field.getInt(owner)
        if (next <= 0 || next == old) return
        field.setInt(owner, next)
        restores.add { if (field.getInt(owner) == next) field.setInt(owner, old) }
    }
    fun restore() = restores.asReversed().forEach { tryLauncherAction("restore folder profile", it) }
}
private data class Drawing(val manager: Any, val ratio: Float)

internal fun IconHost.installFolderMotion() {
    val base = require(FOLDER + "FolderAnimationManager")
    val maker = type(FOLDER + "OplusFolderAnimationManager") ?: base
    val factory = checkNotNull(maker.method("getAnimator"))
    val content = base.slot("mContent")
    val page = checkNotNull(content.type.method("getCurrentCellLayout"))
    val cell = require(HOME + "CellLayout")
    val children = checkNotNull(cell.method("getShortcutsAndWidgets"))
    val bubble = require(BUBBLE)
    val iconSize = bubble.slot("mIconSize")
    val profile = base.slot("mDeviceProfile")
    val folderParam = profile.type.field("mFolderParam")
    val iconParam = profile.type.field("mIconParam")
    val animWidth = (folderParam?.type ?: profile.type).field("folderCellWidthPx", "l")
    val animHeight = (folderParam?.type ?: profile.type).field("folderCellHeightPx", "m")
    val animSize = (iconParam?.type ?: profile.type).slot("folderIconSizePx", "d")
    check(animSize.type == Integer.TYPE)
    val folder = base.field("mFolder")
    val icon = folder?.type?.field("mFolderIcon")
    val verifier = icon?.type?.field("mPreviewVerifier")
    val organizer = content.type.field("mOrganizer")
    val limit = organizer?.type?.field("mMaxItemsPerPage")
    val width = cell.slot("mCellWidth")
    val height = cell.slot("mCellHeight")
    val active = ThreadLocal<Drawing>()
    val grid = settings[IconOption.Grid]
    around(factory) { call ->
        val manager = call.thisObject ?: return@around call.proceed()
        if (active.get() != null) return@around call.proceed()
        val view = content.get(manager) ?: return@around call.proceed()
        val layout = page.invoke(view) ?: return@around call.proceed()
        val items = children.invoke(layout) as? ViewGroup ?: return@around call.proceed()
        val child = (0 until items.childCount).firstNotNullOfOrNull {
            items.getChildAt(it).takeIf(bubble::isInstance)
        } ?: return@around call.proceed()
        val dp = profile.get(manager) ?: return@around call.proceed()
        val iconOwner = iconParam?.get(dp) ?: dp
        val actual = iconSize.getInt(child)
        val native = animSize.getInt(iconOwner)
        if (actual <= 0 || native <= 0) return@around call.proceed()
        val edits = ProfileEdits()
        try {
            if (grid) {
                val geometry = folderParam?.get(dp) ?: dp
                edits.set(geometry, animWidth, width.getInt(layout))
                edits.set(geometry, animHeight, height.getInt(layout))
                val model = folder?.get(manager)?.let { icon?.get(it) }?.let { verifier?.get(it) }
                edits.set(model, limit, organizer?.get(view)?.let { limit?.getInt(it) } ?: 0)
            }
            edits.set(iconOwner, animSize, actual)
            active.set(Drawing(manager, native.toFloat() / actual))
            call.proceed()
        } finally {
            active.remove()
            edits.restore()
        }
    }
    deopt(maker.name, "getAnimator", "getFullFolderAnimatorSet")
    deopt(FOLDER + "FolderExtImplV2", "getFolderAnimator")
    val helper = type(FOLDER + "big.FolderOpenAnimHelper") ?: return
    val owner = helper.slot("folderAnimationManager")
    helper.methodsNamed("getFolderAnimParma", "getFolderAnimParam").forEach { method ->
        val params = method.returnType.field("previewItemDrawingParams") ?: return@forEach
        val copy = params.type.method("copy") ?: return@forEach
        val scale = params.type.slot("scale")
        if (scale.type != java.lang.Float.TYPE || copy.returnType != params.type) return@forEach
        after(method) { call, data ->
            val pass = active.get() ?: return@after
            if (pass.ratio == 1f || data == null || owner.get(call.thisObject) !== pass.manager) return@after
            val original = params.get(data) ?: return@after
            val adjusted = copy.invoke(original) ?: return@after
            if (original !== adjusted) {
                scale.setFloat(adjusted, scale.getFloat(original) * pass.ratio)
                params.set(data, adjusted)
            }
        }
    }
}
