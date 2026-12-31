package com.mi.oruviax.launcher.icons

import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import androidx.core.graphics.ColorUtils
import java.util.WeakHashMap

/** Do not overwrite BitmapInfo.color: it is shared with themed icons and launch animations. */
internal class BadgePalette(private val host: IconHost) {
    private val info = host.require(HOME + "model.data.ItemInfoWithIcon")
    private val bitmap = info.slot("bitmap")
    private val icon = bitmap.type.field("icon")
    private val color = bitmap.type.field("color")
    private val extractor = host.type(HOME + "icons.ColorExtractor")
    private val dominant = extractor?.method("findDominantColorByHue", Bitmap::class.java)
    private val reader by lazy { extractor?.getDeclaredConstructor()?.newInstance() }
    private val bubble = host.require(BUBBLE)
    private val activity = bubble.field("mActivity")
    private val getIcon = bubble.method("getIcon")
    private val fast = host.type(HOME + "icons.FastBitmapDrawable")
    private val fastColor = fast?.method("getIconColor")
    private val folder = host.require(FOLDER + "FolderIcon")
    private val folderOwner = folder.field("mActivity")
    private val model = folder.field("mInfo")
    private val contents = model?.type?.field("contents")
    private val query = host.type(HOME + "views.ActivityContext")?.method("getDotInfoForItem", host.require(ITEM))
    private val badgeType = query?.returnType?.method("getBadgeType")
    private val visible = query?.returnType?.method("canShowDot")
    private val shortcut = host.type(HOME + "viewcontainer.ShortcutContainer")
    private val app = shortcut?.method("getApplicationChild")
    private val shortcutInfo = shortcut?.field("mInfo")
    private val entry = shortcutInfo?.type?.method("getApplicationItem")
    private val colors = WeakHashMap<Bitmap, Int>()

    private fun Int.usable() = this != Color.BLACK && Color.alpha(this) == 255
    private fun extract(source: Bitmap): Int {
        val read = dominant ?: return 0
        if (source.isRecycled) return 0
        return colors.getOrPut(source) {
            runCatching {
                val pixels = if (source.config == Bitmap.Config.HARDWARE)
                    source.copy(Bitmap.Config.ARGB_8888, false) ?: return@runCatching 0 else source
                try { read.invoke(reader, pixels) as Int }
                finally { if (source !== pixels) pixels.recycle() }
            }.getOrDefault(0)
        }
    }
    fun item(value: Any?): Int? {
        if (!info.isInstance(value)) return null
        val data = bitmap.get(value) ?: return null
        val raw = color?.getInt(data)?.takeIf { it.usable() }
            ?: (icon?.get(data) as? Bitmap)?.let(::extract)?.takeIf { it.usable() } ?: return null
        return ColorUtils.compositeColors(0x8affffff.toInt(), raw)
    }
    private fun firstNotified(owner: Any?, items: Any?): Int? {
        if (owner == null || items !is Iterable<*>) return null
        for (child in items) {
            if (!info.isInstance(child)) continue
            val status = query?.invoke(owner, child) ?: continue
            if (visible?.invoke(status) == true || badgeType?.invoke(status) == 1) item(child)?.let { return it }
        }
        return null
    }
    fun resolve(view: Any?): Int? {
        if (view !is View) return null
        if (folder.isInstance(view)) {
            val items = model?.get(view)?.let { contents?.get(it) }
            return firstNotified(folderOwner?.get(view), items)
        }
        if (shortcut?.isInstance(view) == true) {
            val child = app?.invoke(view)
            if (child !== view && bubble.isInstance(child)) resolve(child)?.let { return it }
            return item(shortcutInfo?.get(view)?.let { entry?.invoke(it) })
        }
        val tag = view.tag
        item(tag)?.let { return it }
        if (!bubble.isInstance(view)) return null
        if (tag is List<*>) return firstNotified(activity?.get(view), tag)
        val image = getIcon?.invoke(view) ?: return null
        if (fast?.isInstance(image) != true) return null
        return (fastColor?.invoke(image) as? Int)?.takeIf { it.usable() }
    }
}

internal fun numberInk(background: Int): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(background, hsl)
    hsl[2] = .22f
    while (hsl[2] > 0f) {
        val color = ColorUtils.HSLToColor(hsl)
        if (ColorUtils.calculateContrast(color, background) >= 4.5) return color
        hsl[2] -= .02f
    }
    return Color.BLACK
}
